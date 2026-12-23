package com.pingmee.app.data

import com.pingmee.app.util.AppLog

import android.content.Context
import androidx.room.Dao
import androidx.room.Entity
import androidx.room.Query
import androidx.room.Upsert
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import com.google.firebase.FirebaseApp
import com.google.firebase.messaging.FirebaseMessaging
import com.google.firebase.messaging.FirebaseMessagingService
import com.google.firebase.messaging.RemoteMessage
import com.pingmee.app.PingMeeApp
import com.pingmee.app.alarm.AlarmScheduleReceipt
import com.pingmee.app.alarm.FamilySenderCheck
import com.pingmee.app.alarm.FamilySenderChecks
import com.pingmee.app.alarm.FamilySenderStatus
import com.pingmee.app.alarm.needsSenderAcceptanceCheck
import com.pingmee.app.data.AuthManager.VerifiedSession
import java.time.Instant
import java.util.UUID
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.withTimeoutOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import org.json.JSONObject
import org.json.JSONArray
import com.pingmee.app.BuildConfig
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

interface FamilyAlarmStore {
    /** Commit only this owner's latest revisions and cancel revoked or removed alarms. */
    suspend fun reconcile(authUserId: String, assignments: List<FamilyAssignment>): List<FamilyAlarmResult>

    /** Only invalidate occurrences positively identified by an authorized response. */
    suspend fun discardObsolete(owner: String, assignments: List<FamilyAssignment>)

    /** Commit one server-confirmed reply without removing unrelated alarms. */
    suspend fun applyRecipientReply(owner: String, assignment: FamilyAssignment)

    /** Completed occurrences awaiting an authorized cloud acknowledgment. */
    suspend fun pendingCompletions(authUserId: String): List<FamilyAlarm>

    /** Cancel this owner's alarms and clear downloaded remote data. Preserve offline drafts. */
    suspend fun clear(authUserId: String, keepPendingCompletions: Boolean = true)
}

data class FamilyAlarmResult(val id: String, val revision: Long, val delivery: FamilyDelivery)

class SyncManager(
    private val auth: AuthManager,
    private val rpc: SupabaseRpc,
    private val alarms: FamilyAlarmStore,
    private val context: Context,
) {
    private val familyLock = Mutex()
    private val refreshed = MutableSharedFlow<Unit>(extraBufferCapacity = 1)
    val familyChanges = refreshed.asSharedFlow()

    // A signal only invalidates cached state. The authenticated RPCs decide what changed.
    suspend fun observeChanges(owner: String, http: OkHttpClient) {
        if (owner == GUEST_OWNER) return
        val url = BuildConfig.PINGMEE_SUPABASE_URL + "/realtime/v1/websocket?vsn=1.0.0&apikey=" +
            android.net.Uri.encode(BuildConfig.PINGMEE_SUPABASE_KEY)
        val request = Request.Builder().url(url).build()
        var backoff = 2_000L
        while (true) {
            currentCoroutineContext().ensureActive()
            try {
                val session = auth.verifiedSession()?.takeIf { it.authUserId == owner } ?: return
                val signals = Channel<Unit>(Channel.CONFLATED)
                val topic = "realtime:pingmee.tasks.$owner"
                val target = JSONObject().put("event", "*").put("schema", "public")
                    .put("table", "pingmee_realtime_task_signal").put("filter", "account_id=eq.$owner")
                val config = JSONObject().put("postgres_changes", JSONArray().put(target))
                val join = JSONObject().put("topic", topic).put("event", "phx_join").put("ref", "1")
                    .put("payload", JSONObject().put("config", config).put("access_token", session.accessToken))
                val socket = http.newWebSocket(request, object : WebSocketListener() {
                    override fun onOpen(webSocket: WebSocket, response: Response) {
                        if (!auth.isCurrentVerifiedSession(session) || !webSocket.send(join.toString())) signals.close()
                    }
                    override fun onMessage(webSocket: WebSocket, text: String) {
                        val message = runCatching { JSONObject(text) }.getOrNull() ?: return
                        if (message.optString("topic") != topic) return
                        val payload = message.optJSONObject("payload") ?: return
                        when (message.optString("event")) {
                            "phx_reply" -> if (payload.optString("status") == "ok") signals.trySend(Unit) else signals.close()
                            "postgres_changes" -> if (payload.optJSONObject("data")?.optJSONObject("record")
                                ?.optString("account_id") == owner) signals.trySend(Unit)
                            "system" -> if (payload.optString("status") == "error") signals.close()
                            "phx_error", "phx_close" -> signals.close()
                        }
                    }
                    override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) { signals.close() }
                    override fun onClosing(webSocket: WebSocket, code: Int, reason: String) { signals.close() }
                })
                try {
                    var ref = 1
                    var deadline = android.os.SystemClock.elapsedRealtime() + 20_000L
                    while (auth.isCurrentVerifiedSession(session)) {
                        val remaining = deadline - android.os.SystemClock.elapsedRealtime()
                        val signal = withTimeoutOrNull(remaining) { signals.receiveCatching() }
                        if (signal == null) {
                            if (auth.verifiedSession()?.accessToken != session.accessToken) break
                            if (!socket.send(JSONObject().put("topic","phoenix").put("event","heartbeat")
                                .put("payload",JSONObject()).put("ref",(++ref).toString()).toString())) break
                            deadline = android.os.SystemClock.elapsedRealtime() + 20_000L
                        } else {
                            if (signal.isClosed) break
                            delay(600)
                            signals.tryReceive()
                            if (!auth.isCurrentVerifiedSession(session)) break
                            backoff = 2_000L
                            PersonalSyncWorker.enqueue(context, owner)
                            FamilySyncWorker.enqueue(context, owner)
                        }
                    }
                } finally {
                    signals.cancel()
                    socket.cancel()
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (failure: Exception) {
                AppLog.w("SyncManager", "observeChanges", failure)
                // WorkManager and offline alarms remain available during an outage.
            }
            delay(backoff)
            backoff = (backoff * 2).coerceAtMost(60_000L)
        }
    }

    suspend fun familyTasks(session: VerifiedSession) = familyLock.withLock {
        check(auth.isCurrentVerifiedSession(session))
        val tasks = readRecipientAcceptance(session, rpc.familyTasks(session))
        check(auth.isCurrentVerifiedSession(session))
        alarms.discardObsolete(session.authUserId, tasks)
        reconcileSenderChecks(session, tasks)
        tasks
    }

    internal suspend fun respondToFamilyAssignment(
        session: VerifiedSession,
        task: FamilyAssignment,
        action: FamilyAcceptanceAction,
    ): FamilyAcceptance = familyLock.withLock {
        check(auth.isCurrentVerifiedSession(session))
        check(task.recipientAcceptance == FamilyAcceptance.PENDING)
        val state = rpc.respondToFamilyAssignment(session, task, action)
        withContext(NonCancellable) {
            if (auth.isCurrentVerifiedSession(session)) {
                // Reject cancels immediately. Accept schedules only this occurrence.
                alarms.applyRecipientReply(session.authUserId, task.copy(recipientAcceptance = state))
                refreshed.tryEmit(Unit)
            }
        }
        state
    }

    // A transient failure is not proof of a legacy row. Do not create a new alarm
    // until the gate is known, while preserving an already stored exact occurrence.
    private suspend fun readRecipientAcceptance(
        session: VerifiedSession,
        tasks: List<FamilyAssignment>,
    ): List<FamilyAssignment> = coroutineScope {
        val eligible = tasks.indices.filter { tasks[it].usesRecipientAcceptance(Instant.now()) }
        if (eligible.isEmpty()) return@coroutineScope tasks
        suspend fun read(task: FamilyAssignment): FamilyAcceptanceRead? = try {
            rpc.familyRecipientAcceptance(session, task)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (failure: Exception) {
            AppLog.w("SyncManager", "readRecipientAcceptance", failure)
            null
        }
        val first = eligible.first()
        val firstRead = read(tasks[first])
        // The whole batch uses the same backend; avoid a 404 request per task.
        if (firstRead == FamilyAcceptanceRead.MissingEndpoint) return@coroutineScope tasks
        val resolved = tasks.toMutableList()
        resolved[first] = tasks[first].copy(recipientAcceptance =
            if (firstRead == null) FamilyAcceptance.UNVERIFIED else firstRead.forRecipient(tasks[first]))
        for (batch in eligible.drop(1).chunked(6)) {
            val replies = batch.map { index -> async { read(tasks[index]) } }.awaitAll()
            batch.zip(replies).forEach { (index, reply) ->
                val task = tasks[index]
                resolved[index] = task.copy(recipientAcceptance =
                    if (reply == null) FamilyAcceptance.UNVERIFIED else reply.forRecipient(task))
            }
        }
        resolved
    }

    suspend fun finishFamilyReminder(session: VerifiedSession, task: FamilyAssignment, decline: Boolean) =
        familyLock.withLock {
            check(auth.isCurrentVerifiedSession(session))
            require(task.recipientAcceptance == null || task.recipientAcceptance == FamilyAcceptance.ACCEPTED)
            rpc.finishFamilyReminder(session, task, decline)
            withContext(NonCancellable) {
                val ended = task.copy(status = if (decline) "declined" else "done")
                alarms.discardObsolete(session.authUserId, listOf(ended))
                refreshed.tryEmit(Unit)
            }
        }

    suspend fun refreshFamily(expectedOwner: String): Boolean {
        val session = auth.verifiedSession() ?: return false
        if (session.authUserId != expectedOwner) return false
        return familyLock.withLock {
            if (!auth.isCurrentVerifiedSession(session)) return@withLock false
            for (completion in alarms.pendingCompletions(session.authUserId)) {
                rpc.acknowledgeAlarmDone(session, completion)
            }
            repeat(2) {
                if (!auth.isCurrentVerifiedSession(session)) return@withLock false
                val assignments = readRecipientAcceptance(session, pullFamilyAlarms(session))
                if (!auth.isCurrentVerifiedSession(session)) return@withLock false

                val byId = assignments.associateBy(FamilyAssignment::id)
                var snapshotChanged = false
                val results = alarms.reconcile(session.authUserId, assignments)
                refreshed.tryEmit(Unit)
                for (result in results) {
                    currentCoroutineContext().ensureActive()
                    if (!auth.isCurrentVerifiedSession(session)) return@withLock false
                    val assignment = byId[result.id] ?: error("Unexpected Family alarm result")
                    check(assignment.revision == result.revision) { "Family alarm revision changed" }
                    val receipt = rpc.acknowledgeDelivery(session, assignment, result.delivery)
                    snapshotChanged = snapshotChanged || receipt.revision == null
                }
                if (!snapshotChanged) {
                    val now = System.currentTimeMillis()
                    val next = assignments.asSequence().filter { it.repeatRule != "Once" }
                        .map { it.due.toEpochMilli() }.filter { it > now }.minOrNull()
                    if (next != null) FamilySyncWorker.scheduleNext(context, expectedOwner, next - now)
                    // Recipient receipts are not delayed by fetching the independent sent-task snapshot.
                    val senderTasks = rpc.familyTasks(session)
                    if (!auth.isCurrentVerifiedSession(session)) return@withLock false
                    reconcileSenderChecks(session, senderTasks)
                    val nextSent = senderTasks.asSequence().filter {
                        it.direction == FamilyDirection.SENT && it.bundleId == null && it.repeatRule != "Once" &&
                            it.status == "active"
                    }.map { it.due.toEpochMilli() }.filter { it > now }.minOrNull()
                    if (nextSent != null && (next == null || nextSent < next)) {
                        FamilySyncWorker.scheduleNext(context, expectedOwner, nextSent - now)
                    }
                    return@withLock assignments.none { it.recipientAcceptance == FamilyAcceptance.UNVERIFIED }
                }
            }
            false
        }
    }

    private suspend fun reconcileSenderChecks(session: VerifiedSession, tasks: List<FamilyAssignment>) =
        withContext(Dispatchers.IO) {
            val app = context.applicationContext as? PingMeeApp ?: return@withContext
            if (auth.isCurrentVerifiedSession(session)) FamilySenderChecks.reconcile(app, session.authUserId, tasks)
        }

    internal suspend fun senderAcceptanceState(check: FamilySenderCheck): FamilySenderStatus = try {
        val session = auth.verifiedSession()
        when {
            session == null -> FamilySenderStatus.UNAVAILABLE
            session.authUserId != check.owner -> FamilySenderStatus.CLEAR
            else -> when (val result = rpc.familySenderAcceptance(session, check.id, check.revision)) {
                FamilyAcceptanceRead.NoCurrentAssignment -> FamilySenderStatus.CLEAR
                is FamilyAcceptanceRead.Confirmed -> {
                    if (!auth.isCurrentVerifiedSession(session) || result.due.toEpochMilli() != check.dueAt ||
                        result.status != FamilyAcceptance.PENDING
                    ) FamilySenderStatus.CLEAR else FamilySenderStatus.ACCEPTANCE_PENDING
                }
                FamilyAcceptanceRead.MissingEndpoint -> {
                    // Older backends can confirm transport only, never recipient acceptance.
                    val old = rpc.familySenderTask(session, check.id)
                    if (!auth.isCurrentVerifiedSession(session) || old == null ||
                        !old.needsSenderAcceptanceCheck() || FamilySenderCheck.from(check.owner, old) != check ||
                        old.delivery != FamilyDelivery.SYNC_PENDING
                    ) FamilySenderStatus.CLEAR else FamilySenderStatus.LEGACY_DELIVERY_PENDING
                }
            }
        }
    } catch (failure: CancellationException) {
        throw failure
    } catch (error: SupabaseHttpException) {
        if (error.status in setOf(401, 403)) FamilySenderStatus.CLEAR else FamilySenderStatus.UNAVAILABLE
    } catch (failure: Exception) {
        AppLog.w("SyncManager", "fetchSenderStatus", failure)
        FamilySenderStatus.UNAVAILABLE
    }

    suspend fun clearForSignOut(authUserId: String) = familyLock.withLock {
        (context.applicationContext as? PingMeeApp)?.let { FamilySenderChecks.clear(it, authUserId) }
        alarms.clear(authUserId)
    }

    suspend fun clearDeletedAccount(authUserId: String) = familyLock.withLock {
        (context.applicationContext as? PingMeeApp)?.let { FamilySenderChecks.clear(it, authUserId) }
        alarms.clear(authUserId, keepPendingCompletions = false)
    }

    suspend fun registerPush(session: VerifiedSession, installationId: String, token: String): Boolean =
        familyLock.withLock {
            if (!auth.isCurrentVerifiedSession(session) ||
                !FamilyPush.matchesInstallation(context, session.authUserId, installationId)
            ) return@withLock false
            rpc.registerFamilyPush(session, installationId, token)
            true
        }

    private suspend fun pullFamilyAlarms(session: VerifiedSession): List<FamilyAssignment> {
        val snapshot = mutableListOf<FamilyAssignment>()
        var lastId: String? = null
        repeat(100) {
            val page = rpc.familyAlarmPage(session, lastId)
            for (assignment in page) {
                val cursor = lastId
                check(cursor == null || assignment.id > cursor) { "Family alarm cursor did not advance" }
                lastId = assignment.id
                snapshot.add(assignment)
            }
            if (page.size < 100) return snapshot
        }
        error("Family alarm snapshot exceeded the paging limit")
    }
}

class FamilySyncWorker(context: Context, parameters: WorkerParameters) : CoroutineWorker(context, parameters) {
    override suspend fun doWork(): Result {
        val app = applicationContext as PingMeeApp
        val owner = inputData.getString(OWNER) ?: return Result.failure()
        val backend = app.backend ?: return Result.success()
        if (app.prefs.settings.first().activeAuthId != owner) return Result.success()
        if (inputData.getBoolean("rollover", false)) {
            enqueue(app, owner)
            return Result.success()
        }

        return try {
            if (inputData.getBoolean(REGISTER_PUSH, false)) {
                if (FirebaseApp.getApps(app).isEmpty()) return Result.success()
                val installation = FamilyPush.installationId(app, owner) ?: return Result.success()
                val session = backend.auth.verifiedSession()?.takeIf { it.authUserId == owner } ?: return Result.success()
                FamilyPush.rotateIfNeeded(app)
                @Suppress("DEPRECATION") // Token string required by Supabase push registration API.
                val token = suspendCancellableCoroutine<String> { continuation ->
                    FirebaseMessaging.getInstance().token.addOnCompleteListener { task ->
                        if (task.isSuccessful) continuation.resume(task.result)
                        else continuation.resumeWithException(task.exception ?: IllegalStateException("FCM token unavailable"))
                    }
                }
                if (app.prefs.settings.first().activeAuthId != owner) return Result.success()
                if (backend.sync.registerPush(session, installation, token)) enqueue(app, owner)
                return Result.success()
            }

            var retryCleanup = false
            for (installation in FamilyPush.pendingUnbinds(app, owner)) {
                val session = backend.auth.verifiedSession()?.takeIf { it.authUserId == owner } ?: return Result.success()
                // A failed cleanup must not block alarms for the current installation.
                try {
                    backend.rpc.unregisterFamilyPush(session, installation)
                    FamilyPush.unbound(app, owner, installation)
                } catch (failure: CancellationException) {
                    throw failure
                } catch (failure: SupabaseHttpException) {
                    retryCleanup = retryCleanup || failure.status !in 400..499 || failure.status in setOf(408, 429)
                } catch (failure: Exception) {
                    AppLog.w("SyncManager", "unbindPush", failure)
                    retryCleanup = true
                }
            }
            if (!backend.sync.refreshFamily(owner) || retryCleanup) retryLater() else Result.success()
        } catch (failure: CancellationException) {
            throw failure
        } catch (failure: SupabaseHttpException) {
            if (failure.status in 400..499 && failure.status !in setOf(408, 429)) finishWithPendingSync() else retryLater()
        } catch (failure: Exception) {
            AppLog.w("SyncManager", "syncFamily", failure)
            retryLater()
        }
    }

    private fun retryLater(): Result = if (runAttemptCount < 4) Result.retry() else finishWithPendingSync()

    // A later push or registration may already be queued behind this work item.
    private fun finishWithPendingSync() = Result.success(workDataOf("sync_pending" to true))

    companion object {
        private const val OWNER = "owner"
        private const val REGISTER_PUSH = "register_push"

        fun scheduleNext(context: Context, owner: String, delayMs: Long) {
            val work = OneTimeWorkRequestBuilder<FamilySyncWorker>()
                .setInputData(workDataOf(OWNER to owner, "rollover" to true))
                .setInitialDelay(delayMs + ALERT_WINDOW_MS, java.util.concurrent.TimeUnit.MILLISECONDS)
                .build()
            WorkManager.getInstance(context).enqueueUniqueWork("family-next-$owner", ExistingWorkPolicy.REPLACE, work)
        }

        fun enqueue(context: Context, owner: String, registerPush: Boolean = false) {
            val work = OneTimeWorkRequestBuilder<FamilySyncWorker>()
                .setInputData(workDataOf(OWNER to owner, REGISTER_PUSH to registerPush))
                .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
                .build()
            WorkManager.getInstance(context)
                .enqueueUniqueWork(name(owner, registerPush), ExistingWorkPolicy.APPEND_OR_REPLACE, work)
        }

        fun cancel(context: Context, owner: String) {
            val work = WorkManager.getInstance(context)
            work.cancelUniqueWork(name(owner, false))
            work.cancelUniqueWork(name(owner, true))
            work.cancelUniqueWork("family-next-$owner")
        }

        private fun name(owner: String, register: Boolean) =
            if (register) "family-registration-$owner" else "family-sync-$owner"
    }
}

object FamilyPush {
    fun owner(context: Context): String? = preferences(context).getString("owner", null)

    @Synchronized
    fun enable(context: Context, owner: String): Boolean {
        if (FirebaseApp.getApps(context).isEmpty()) return false
        this.owner(context)?.takeIf { it != owner }?.let { disable(context, it) }
        if (!preferences(context).edit().putString("owner", owner).commit()) return false
        FamilySyncWorker.enqueue(context, owner, registerPush = true)
        return true
    }

    @Synchronized
    fun disable(context: Context, owner: String): String? {
        if (this.owner(context) != owner) return null
        val prefs = preferences(context)
        val id = prefs.getString("installation_id", null)
        val edit = prefs.edit().remove("owner").remove("installation_id").putString("rotate", UUID.randomUUID().toString())
        // Rotate before any later registration. Never persist a JWT or replay under another owner.
        if (id != null) edit.putStringSet("unbind-$owner", pendingUnbinds(context, owner) + id)
        check(edit.commit())
        return id
    }

    fun pendingUnbinds(context: Context, owner: String): Set<String> =
        preferences(context).getStringSet("unbind-$owner", emptySet()).orEmpty().toSet()

    suspend fun rotateIfNeeded(context: Context) {
        val prefs = preferences(context)
        val marker = prefs.getString("rotate", null) ?: return
        // Supabase forbids reassigning an FCM token, including after an offline sign-out.
        @Suppress("DEPRECATION") // Required to force FCM registration token rotation until backend migrates off tokens.
        suspendCancellableCoroutine<Unit> { continuation ->
            FirebaseMessaging.getInstance().deleteToken().addOnCompleteListener { task ->
                if (task.isSuccessful) continuation.resume(Unit)
                else continuation.resumeWithException(IllegalStateException("FCM registration refresh unavailable"))
            }
        }
        synchronized(this) {
            if (prefs.getString("rotate", null) == marker) check(prefs.edit().remove("rotate").commit())
        }
    }

    @Synchronized
    fun unbound(context: Context, owner: String, installation: String) {
        val remaining = pendingUnbinds(context, owner) - installation
        val edit = preferences(context).edit()
        if (remaining.isEmpty()) edit.remove("unbind-$owner") else edit.putStringSet("unbind-$owner", remaining)
        check(edit.commit())
    }

    @Synchronized
    fun installationId(context: Context, owner: String): String? {
        val preferences = preferences(context)
        if (preferences.getString("owner", null) != owner) return null
        preferences.getString("installation_id", null)?.let { return it }
        return UUID.randomUUID().toString().also {
            check(preferences.edit().putString("installation_id", it).commit())
        }
    }

    @Synchronized
    fun matchesInstallation(context: Context, owner: String, installationId: String): Boolean {
        val preferences = preferences(context)
        return preferences.getString("owner", null) == owner &&
            preferences.getString("installation_id", null) == installationId
    }

    private fun preferences(context: Context) = context.getSharedPreferences("family-push", Context.MODE_PRIVATE)
}

class PingMeeMessagingService : FirebaseMessagingService() {
    override fun onMessageReceived(message: RemoteMessage) {
        if (message.data["type"] != "family_sync") return
        FamilyPush.owner(this)?.let { FamilySyncWorker.enqueue(this, it) }
    }

    @Deprecated("Deprecated in Firebase Messaging; required until backend migrates off FCM registration tokens.")
    override fun onNewToken(token: String) {
        FamilyPush.owner(this)?.let { FamilySyncWorker.enqueue(this, it, registerPush = true) }
    }
}

@Entity(tableName = "family_alarms", primaryKeys = ["owner", "id"])
data class FamilyAlarm(
    val owner: String,
    val id: String,
    val revision: Long,
    val title: String,
    val notes: String,
    val dueAt: Long,
    val zone: String,
    val senderName: String?,
    val senderRelation: String?,
    val fireAt: Long,
    val notified: Boolean = false,
    val done: Boolean = false,
    val missed: Boolean = false,
    internal val taskKey: String,
    val announcementText: String? = null,
    val announcementLanguage: String? = null,
)

@Dao
interface FamilyAlarmDao {
    @Query("SELECT * FROM family_alarms WHERE owner = :owner ORDER BY fireAt, id")
    fun observe(owner: String): Flow<List<FamilyAlarm>>

    @Query("SELECT * FROM family_alarms WHERE owner = :owner")
    suspend fun read(owner: String): List<FamilyAlarm>

    @Query("SELECT * FROM family_alarms WHERE owner = :owner AND id = :id")
    suspend fun find(owner: String, id: String): FamilyAlarm?

    @Query("SELECT * FROM family_alarms WHERE owner = :owner AND done = 1")
    suspend fun completions(owner: String): List<FamilyAlarm>

    @Upsert
    suspend fun save(alarm: FamilyAlarm)

    @Query("DELETE FROM family_alarms WHERE owner = :owner AND id = :id")
    suspend fun remove(owner: String, id: String)
}

interface FamilyAlarmCallbacks {
    fun schedule(alarm: FamilyAlarm): AlarmScheduleReceipt
    fun repeatAlert(alarm: FamilyAlarm) {}
    fun cancel(alarm: FamilyAlarm)
}

class RoomFamilyAlarmStore(
    private val dao: FamilyAlarmDao,
    private val activeOwner: suspend () -> String?,
    private val callbacks: FamilyAlarmCallbacks,
) : FamilyAlarmStore {
    private val lock = Mutex()

    fun observe(owner: String): Flow<List<FamilyAlarm>> = dao.observe(requireAccount(owner))

    override suspend fun discardObsolete(owner: String, assignments: List<FamilyAssignment>) = lock.withLock {
        if (activeOwner() != owner) return@withLock
        val byId = assignments.filter { it.direction == FamilyDirection.RECEIVED }.associateBy { it.id }
        for (alarm in dao.read(owner)) {
            val task = byId[alarm.id] ?: continue
            if (alarm.revision < task.revision || alarm.revision == task.revision &&
                (task.status != "active" || task.recipientAcceptance.withholdsAlarm())
            ) {
                dao.remove(owner, alarm.id)
                callbacks.cancel(alarm)
            } else if (alarm.revision == task.revision && task.delivery == FamilyDelivery.OVERDUE &&
                alarm.fireAt == alarm.dueAt && !alarm.notified && !alarm.done && !alarm.missed
            ) {
                dao.save(alarm.copy(missed = true))
                callbacks.cancel(alarm)
            }
        }
    }

    override suspend fun reconcile(
        authUserId: String,
        assignments: List<FamilyAssignment>,
    ): List<FamilyAlarmResult> = lock.withLock {
        val owner = requireAccount(authUserId)
        check(activeOwner() == owner) { "Family account changed" }
        check(assignments.all { it.direction == FamilyDirection.RECEIVED && it.status == "active" })
        val incoming = assignments.associateBy(FamilyAssignment::id)
        check(incoming.size == assignments.size)
        val current = dao.read(owner).associateBy(FamilyAlarm::id)

        for (old in current.values) {
            if (old.id !in incoming) {
                dao.remove(owner, old.id)
                callbacks.cancel(old)
            }
        }
        val results = mutableListOf<FamilyAlarmResult>()
        for (assignment in assignments) {
            currentCoroutineContext().ensureActive()
            check(activeOwner() == owner) { "Family account changed" }
            val old = current[assignment.id]
            if (old != null && assignment.revision < old.revision) continue
            reconcileOccurrence(owner, assignment, old)?.let(results::add)
        }
        results
    }

    override suspend fun applyRecipientReply(owner: String, assignment: FamilyAssignment) = lock.withLock {
        requireAccount(owner)
        if (activeOwner() != owner) return@withLock
        check(assignment.direction == FamilyDirection.RECEIVED && assignment.status == "active")
        check(assignment.recipientAcceptance in setOf(FamilyAcceptance.ACCEPTED, FamilyAcceptance.REJECTED))
        val old = dao.find(owner, assignment.id)
        if (old == null || old.revision <= assignment.revision) reconcileOccurrence(owner, assignment, old)
        Unit
        // The normal Family worker reports delivery after confirming the full snapshot.
    }

    private suspend fun reconcileOccurrence(
        owner: String,
        assignment: FamilyAssignment,
        old: FamilyAlarm?,
    ): FamilyAlarmResult? {
        val state = assignment.recipientAcceptance
        if (state.withholdsAlarm() || state == FamilyAcceptance.UNVERIFIED) {
            val sameOccurrence = old != null && old.revision == assignment.revision &&
                old.dueAt == assignment.due.toEpochMilli()
            if (old != null && (state.withholdsAlarm() || !sameOccurrence)) {
                dao.remove(owner, old.id)
                callbacks.cancel(old)
            }
            return null
        }
        val alarm = incomingAlarm(owner, assignment, old)
        if (alarm != old) dao.save(alarm)
        if (old != null && (old.revision != alarm.revision || !old.missed && alarm.missed)) callbacks.cancel(old)
        val delivery = refreshSchedule(alarm) ?: return null
        if (delivery == FamilyDelivery.OVERDUE && assignment.delivery == delivery) return null
        return FamilyAlarmResult(alarm.id, alarm.revision, delivery)
    }

    private fun FamilyAcceptance?.withholdsAlarm() =
        this == FamilyAcceptance.PENDING || this == FamilyAcceptance.REJECTED

    override suspend fun pendingCompletions(authUserId: String): List<FamilyAlarm> = lock.withLock {
        val owner = requireAccount(authUserId)
        if (activeOwner() == owner) dao.completions(owner) else emptyList()
    }

    override suspend fun clear(authUserId: String, keepPendingCompletions: Boolean) = lock.withLock {
        val owner = requireAccount(authUserId)
        for (alarm in dao.read(owner)) {
            if (!alarm.done || !keepPendingCompletions) {
                dao.remove(owner, alarm.id)
                callbacks.cancel(alarm)
            }
        }
    }

    suspend fun hasActiveAlert(owner: String, id: String, revision: Long, fireAt: Long): Boolean =
        lock.withLock { occurrence(owner, id, revision, fireAt)?.notified == true }

    suspend fun activeAlertTitle(owner: String, id: String, revision: Long, fireAt: Long): String? =
        lock.withLock { occurrence(owner, id, revision, fireAt)?.takeIf(FamilyAlarm::notified)?.title }

    suspend fun fire(
        owner: String,
        id: String,
        revision: Long,
        fireAt: Long,
        repeatAlert: Boolean = false,
        show: suspend (FamilyAlarm) -> Boolean,
    ): Boolean = lock.withLock {
        val alarm = occurrence(owner, id, revision, fireAt)?.takeIf { it.notified == repeatAlert } ?: return@withLock false
        val elapsed = System.currentTimeMillis() - alarm.fireAt
        if (repeatAlert) return@withLock elapsed >= 0L && show(alarm)
        if (elapsed < 0L) {
            callbacks.schedule(alarm)
            return@withLock false
        }
        if (elapsed >= ALERT_WINDOW_MS) {
            dao.save(alarm.copy(missed = true))
            callbacks.cancel(alarm)
            return@withLock false
        }
        if (!show(alarm)) return@withLock false
        dao.save(alarm.copy(notified = true))
        true
    }

    suspend fun finish(
        owner: String,
        id: String,
        revision: Long,
        fireAt: Long,
        snooze: Boolean,
    ): Boolean = lock.withLock {
        val alarm = occurrence(owner, id, revision, fireAt)
            ?.takeIf(FamilyAlarm::notified) ?: return@withLock false
        val updated = if (snooze) {
            alarm.copy(fireAt = System.currentTimeMillis() + 600_000L, notified = false)
        } else {
            alarm.copy(done = true)
        }
        dao.save(updated)
        callbacks.cancel(alarm)
        if (!updated.done) callbacks.schedule(updated)
        true
    }

    suspend fun restore(onMissed: suspend (String?, Int) -> Boolean): Unit = lock.withLock {
        val owner = activeOwner()
        val now = System.currentTimeMillis()
        val rows = owner?.let { dao.read(requireAccount(it)) }.orEmpty()
        val activeNotified = rows.filter { !it.done && it.notified && !it.missed }
        activeNotified.forEach { alarm ->
            if (activeOwner() == owner) callbacks.repeatAlert(alarm)
        }
        val pending = rows.filter { !it.done && !it.notified && !it.missed }
        val (missed, future) = pending.partition { now - it.fireAt >= ALERT_WINDOW_MS }
        future.forEach { alarm ->
            if (activeOwner() == owner) {
                val target = if (alarm.fireAt <= now) alarm.copy(fireAt = now + 500L) else alarm
                callbacks.schedule(target)
            }
        }
        for (alarm in missed) {
            dao.save(alarm.copy(missed = true))
            callbacks.cancel(alarm)
        }
        if (activeOwner() == owner) onMissed(owner, missed.size)
    }

    private suspend fun occurrence(owner: String, id: String, revision: Long, fireAt: Long): FamilyAlarm? {
        if (activeOwner() != owner) return null
        return dao.find(requireAccount(owner), id)?.takeIf {
            !it.done && !it.missed && it.revision == revision && it.fireAt == fireAt
        }
    }

    private fun incomingAlarm(owner: String, task: FamilyAssignment, old: FamilyAlarm?): FamilyAlarm {
        val prior = old?.takeIf { it.revision == task.revision }
        val due = task.due.toEpochMilli()
        val fireAt = prior?.fireAt ?: due
        val expired = fireAt <= System.currentTimeMillis() ||
            (task.delivery == FamilyDelivery.OVERDUE && fireAt == due)
        return FamilyAlarm(
            owner = owner,
            id = task.id,
            revision = task.revision,
            title = task.title,
            notes = task.notes,
            dueAt = due,
            zone = task.timeZone.id,
            senderName = task.senderName,
            senderRelation = task.senderRelation,
            announcementText = task.announcement?.text,
            announcementLanguage = task.announcement?.languageTag,
            fireAt = fireAt,
            notified = prior?.notified ?: false,
            done = prior?.done ?: false,
            missed = prior?.missed == true || (prior?.notified != true && prior?.done != true && expired),
            taskKey = task.taskKey,
        )
    }

    private fun refreshSchedule(alarm: FamilyAlarm): FamilyDelivery? {
        if (alarm.done || alarm.notified) return null
        if (alarm.missed) return FamilyDelivery.OVERDUE
        val now = System.currentTimeMillis()
        if (alarm.fireAt <= now) return FamilyDelivery.OVERDUE
        val receipt = try {
            callbacks.schedule(alarm)
        } catch (_: SecurityException) {
            AlarmScheduleReceipt.BLOCKED
        }
        // Snooze changes only local delivery. The server's original due time already passed.
        if (alarm.dueAt <= now) return null
        return when (receipt) {
            AlarmScheduleReceipt.ALARM_CLOCK, AlarmScheduleReceipt.EXACT -> FamilyDelivery.EXACT
            AlarmScheduleReceipt.INEXACT -> FamilyDelivery.INEXACT
            AlarmScheduleReceipt.BLOCKED -> FamilyDelivery.ALERTS_OFF
            AlarmScheduleReceipt.FAILED -> null
        }
    }

    private fun requireAccount(owner: String): String = UUID.fromString(owner).toString().also {
        require(it == owner)
    }
}

internal fun PersonalTaskData.toLocal(owner: String, id: String, revision: Long, language: String): Reminder {
    java.time.ZoneId.of(zone)
    require(state in setOf("pending", "notified", "missed", "done"))
    require(repeatRule in setOf("Once", "Daily", "Weekly", "Monthly", "Yearly"))
    require(event in setOf("", "Birthday", "Anniversary", "Other"))
    return Reminder(
        id, title, dueAt, anchorAt, zone,
        when (event) { "" -> category; "Other" -> "Event"; else -> event },
        priority, repeatRule, notes, announcement?.text.orEmpty(),
        announcement?.languageTag?.ifEmpty { language } ?: language,
        revision = revision, done = state == "done", notified = state == "notified",
        missed = state == "missed", owner = owner, eventCategory = category.takeIf { event.isNotEmpty() },
        advanceDays = advance, cloudAlarm = alarm,
    )
}

private fun Reminder.toCloud(): PersonalTaskData {
    val event = when (category) {
        "Birthday", "Anniversary" -> category
        "Event" -> "Other"
        else -> ""
    }
    val state = when {
        done -> "done"
        missed -> "missed"
        notified -> "notified"
        else -> "pending"
    }
    // V4 accepts separate announcement text on ordinary tasks only.
    val spoken = if (event.isNotEmpty() || announcementText.isBlank()) PersonalTaskAnnouncement("", "")
        else PersonalTaskAnnouncement(languageTag, announcementText)
    val alarm = cloudAlarm?.takeIf { event.isEmpty() }?.let {
        it.copy(
            followupAt = if (notified && it.followupAt >= dueAt) it.followupAt else 0,
            snoozedUntil = if (state == "pending" && it.snoozedUntil == dueAt) dueAt else 0,
        )
    }
    return PersonalTaskData(
        title, notes, dueAt, anchorAt, zone, state, priority,
        if (event.isEmpty()) category else eventCategory ?: "Personal",
        repeatRule, event, advanceDays, spoken, alarm,
    )
}

class PersonalSyncWorker(context: Context, parameters: WorkerParameters) : CoroutineWorker(context, parameters) {
    override suspend fun doWork(): Result {
        val app = applicationContext as PingMeeApp
        val owner = inputData.getString("owner") ?: return Result.failure()
        val backend = app.backend ?: return Result.success()
        if (owner == GUEST_OWNER || app.prefs.settings.first().activeAuthId != owner) return Result.success()
        return try {
            val session = backend.auth.verifiedSession()?.takeIf { it.authUserId == owner }
                ?: return Result.success()
            val rpc = backend.rpc
            val repo = app.reminders
            val conflicts = mutableSetOf<String>()
            var after = ""
            var rejected = false
            while (true) {
                val batch = repo.outbound(owner, after)
                for (change in batch) {
                    currentCoroutineContext().ensureActive()
                    val mutation = change.mutationId ?: continue
                    val result = try {
                        if (change.sent == null) {
                            rpc.deletePersonalTask(session, change.reminderId, change.cloudRevision, mutation)
                        } else {
                            rpc.savePersonalTask(session, change.reminderId, change.cloudRevision, mutation, change.sent.toCloud())
                        }
                    } catch (e: SupabaseHttpException) {
                        if (e.status !in setOf(400, 413, 422)) throw e
                        repo.reject(change)
                        rejected = true
                        continue
                    } catch (_: IllegalArgumentException) {
                        repo.reject(change)
                        rejected = true
                        continue
                    }
                    when (result) {
                        is PersonalTaskWriteResult.Applied -> repo.acknowledge(change, result.revision)
                        PersonalTaskWriteResult.Conflict -> conflicts.add(change.reminderId)
                    }
                }
                if (batch.size < 50) break
                after = batch.last().reminderId
            }

            val snapshot = mutableListOf<PersonalTaskRecord>()
            var token: String? = null
            var cursor: String? = null
            do {
                currentCoroutineContext().ensureActive()
                val page = rpc.readPersonalTasks(session, cursor)
                if (token != null && token != page.snapshotToken) return retryLater()
                token = page.snapshotToken
                snapshot.addAll(page.records)
                cursor = page.nextCursor
            } while (cursor != null)
            if (!backend.auth.isCurrentVerifiedSession(session)) return Result.success()
            repo.mergeSnapshot(owner, snapshot, conflicts)
            if (!rpc.syncNotes(session, app.notes)) return retryLater()
            if (conflicts.any { id -> snapshot.none { it.id == id } }) return retryLater()
            if (rejected) finishWithPendingSync() else Result.success()
        } catch (failure: CancellationException) {
            throw failure
        } catch (failure: SupabaseHttpException) {
            if (failure.status in 400..499 && failure.status !in setOf(408, 429)) finishWithPendingSync()
            else retryLater()
        } catch (failure: Exception) {
            AppLog.w("SyncManager", "syncPersonal", failure)
            retryLater()
        }
    }

    private fun retryLater() = if (runAttemptCount < 5) Result.retry() else finishWithPendingSync()

    // Room holds the unsuccessful changes. Finish this work item so queued refreshes can still run.
    private fun finishWithPendingSync() = Result.success(workDataOf("sync_pending" to true))

    companion object {
        fun enqueue(context: Context, owner: String) {
            if (owner == GUEST_OWNER) return
            val work = OneTimeWorkRequestBuilder<PersonalSyncWorker>()
                .setInputData(workDataOf("owner" to owner))
                .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
                .build()
            try {
                WorkManager.getInstance(context).enqueueUniqueWork(
                    "personal-sync-$owner", ExistingWorkPolicy.APPEND_OR_REPLACE, work,
                )
            } catch (_: IllegalStateException) {
                // Room retains pending edits for the next foreground refresh. Keep local alarm delivery independent.
            }
        }

        fun cancel(context: Context, owner: String) {
            WorkManager.getInstance(context).cancelUniqueWork("personal-sync-$owner")
        }
    }
}
