package com.pingmee.app.speak

import com.pingmee.app.alarm.AlarmScheduleReceipt
import com.pingmee.app.data.AuthManager
import com.pingmee.app.data.GUEST_OWNER
import com.pingmee.app.data.GuestVoiceLedger
import com.pingmee.app.data.FamilyCompletionMode
import com.pingmee.app.data.FamilyGroup
import com.pingmee.app.data.FamilyParticipantSpec
import com.pingmee.app.data.FamilyRole
import com.pingmee.app.data.FamilyMember
import com.pingmee.app.data.PersonalTaskAnnouncement
import com.pingmee.app.data.QuickNote
import com.pingmee.app.data.Reminder
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.OffsetDateTime
import java.time.ZoneId
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import java.time.format.DecimalStyle
import java.time.format.FormatStyle
import java.util.Locale
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.runBlocking
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class GeminiLiveVoiceDatasetTest {
    @Test
    fun visualMeterRespondsToQuietAlternatingPcmWithoutChangingInput() {
        val meter = SpeakVisualLevel()
        val quiet = ShortArray(320) { if (it % 2 == 0) 65 else -65 }
        val original = quiet.copyOf()
        val level = meter.frame(quiet)
        assertTrue("quiet PCM must be visible immediately", level > 0.08f)
        assertTrue("frame bytes must be unchanged", quiet.contentEquals(original))
        assertTrue(meter.frame(ShortArray(320) { if (it % 2 == 0) 1_000 else -1_000 }) > level)
    }

    @Test
    fun visualMeterSuppressesSilenceDcBiasAndBelowFloorNoise() {
        val meter = SpeakVisualLevel()
        assertEquals(0f, meter.frame(ShortArray(320)), 0f)
        assertEquals(0f, meter.frame(ShortArray(320) { 300 }), 0f)
        assertEquals(0f, meter.frame(ShortArray(320) { if (it % 2 == 0) 15 else -15 }), 0f)
    }

    @Test
    fun visualMeterDecaysToRestAfterInputAndClampsLoudAudio() {
        val meter = SpeakVisualLevel()
        repeat(8) { assertTrue(meter.frame(ShortArray(320) { if (it % 2 == 0) Short.MAX_VALUE else Short.MIN_VALUE }) in 0f..1f) }
        val previous = meter.frame(ShortArray(320))
        assertTrue(previous > 0f)
        assertTrue(meter.frame(ShortArray(320)) < previous)
        repeat(30) { meter.frame(ShortArray(320)) }
        assertEquals(0f, meter.frame(ShortArray(320)), 0f)
    }

    private val owner = "12345678-90ab-4def-8234-567890abcdef"

    private class FakeStore(ownerId: String) : SpeakReminderStore {
        private val ownerFlow = MutableStateFlow(ownerId)
        private val listFlow = MutableStateFlow<List<Reminder>>(emptyList())
        val created = mutableListOf<Pair<Reminder, QuickNote?>>()
        var usage = GuestVoiceLedger(emptySet())
        var nextReceipt: AlarmScheduleReceipt = AlarmScheduleReceipt.EXACT
        val cancelled = mutableListOf<String>()

        override val activeOwner: Flow<String> = ownerFlow
        override fun reminders(owner: String): Flow<List<Reminder>> = listFlow

        override suspend fun createVoice(reminder: Reminder, linkedNote: QuickNote?): AlarmScheduleReceipt {
            if (reminder.owner == GUEST_OWNER) {
                if (created.any { it.first.id == reminder.id }) return nextReceipt
                val pending = usage.reserve(reminder.id, LocalDate.of(2026, 12, 14))
                check(reminder.title != "Fail write")
                usage = pending.reconcile { it == reminder.id }
            }
            created += reminder to linkedNote
            listFlow.value = created.map { it.first }
            return nextReceipt
        }

        override suspend fun edit(updated: Reminder): AlarmScheduleReceipt? {
            val idx = created.indexOfFirst { it.first.id == updated.id }
            if (idx < 0) return null
            created[idx] = updated.copy(revision = updated.revision + 1) to created[idx].second
            listFlow.value = created.map { it.first }
            return nextReceipt
        }

        override suspend fun cancel(id: String, revision: Long): Boolean {
            cancelled += id
            return true
        }
        override suspend fun finish(id: String, revision: Long, snooze: Boolean): Boolean = true
    }

    private class FakeFamilyGateway(
        private val groups: List<FamilyGroup> = emptyList(),
        private val members: Map<String, List<FamilyMember>> = emptyMap(),
        private val session: AuthManager.VerifiedSession? = null,
    ) : SpeakFamilyGateway {
        val assigned = mutableListOf<Triple<String, Instant, ZoneId>>()
        data class MultiAssignment(
            val groupId: String,
            val bundleId: String,
            val participants: List<FamilyParticipantSpec>,
            val title: String,
            val due: Instant,
            val zone: ZoneId,
            val completionMode: FamilyCompletionMode,
        )
        val multiAssigned = mutableListOf<MultiAssignment>()

        override suspend fun verifiedSession(): AuthManager.VerifiedSession? = session
        override suspend fun familyGroups(session: AuthManager.VerifiedSession): List<FamilyGroup> = groups
        override suspend fun familyMembers(session: AuthManager.VerifiedSession, groupId: String): List<FamilyMember> =
            members[groupId].orEmpty()

        override suspend fun assignFamilyReminder(
            session: AuthManager.VerifiedSession,
            groupId: String,
            memberId: String,
            reminderId: String,
            title: String,
            notes: String,
            due: Instant,
            zone: ZoneId,
            repeatRule: String,
            announcement: PersonalTaskAnnouncement?,
        ) {
            assigned += Triple(title, due, zone)
        }

        override suspend fun assignFamilyReminderMulti(
            session: AuthManager.VerifiedSession,
            groupId: String,
            bundleId: String,
            participants: List<FamilyParticipantSpec>,
            title: String,
            notes: String,
            due: Instant,
            zone: ZoneId,
            repeatRule: String,
            completionMode: FamilyCompletionMode,
            announcement: PersonalTaskAnnouncement?,
        ) {
            multiAssigned += MultiAssignment(groupId, bundleId, participants.toList(), title, due, zone, completionMode)
        }
    }

    private var lastNotifyNames: String? = null
    private var lastPreviewText: String? = null

    private val formatter = object : SpeakPromptFormatter {
        override fun formatSendPreview(
            recipientName: String,
            groupLabel: String,
            title: String,
            localDateTime: LocalDateTime,
            zoneId: String,
        ) = "Send to $recipientName ($groupLabel): $title @ $localDateTime [$zoneId]"

        override fun formatShiftPreview(fromDay: LocalDate, targetDay: LocalDate, zoneId: String) =
            "Shift $fromDay -> $targetDay [$zoneId]"

        override fun formatNotifyLine(names: String): String {
            lastNotifyNames = names
            return "\n[NOTIFY]: $names"
        }

        override fun displayLocale(): Locale = Locale.FRANCE
    }

    private fun loadDataset(): JSONArray {
        val stream = checkNotNull(javaClass.classLoader?.getResourceAsStream("gemini_live_voice_dataset.json")) {
            "Missing gemini_live_voice_dataset.json"
        }
        return JSONObject(stream.bufferedReader().use { it.readText() }).getJSONArray("scenarios")
    }

    @Test fun guestPartialBatchReportsTitlesAndReplaysStableIds() = runBlocking {
        val sample = loadDataset().getJSONObject(0)
        val template = sample.getJSONObject("args").getJSONArray("tasks").getJSONObject(0)
        val store = FakeStore(GUEST_OWNER)
        fun session() = SpeakToolHandler(
            formatter, store, ZoneId.of(sample.getString("zone")), GUEST_OWNER, { true },
            FakeFamilyGateway(), false, { OffsetDateTime.parse(sample.getString("now_iso")).toInstant() },
        ) { true }
        fun batch(vararg names: String) = JSONObject().put("tasks", JSONArray().also { items ->
            names.forEach { name ->
                val task = JSONObject(template.toString()).put("title", name)
                if (name == "Draft") task.remove("due_time")
                items.put(task)
            }
        })
        val handler = session()
        val first = batch("A", "B", "Fail write", "Draft", "C", "D")
        handler.execute("create_tasks", "first", first)
        assertEquals(4, store.usage.saved.size)
        val args = batch("E", "F", "G")
        val result = handler.execute("create_tasks", "second", args)
        assertEquals("committed", result.getString("status"))
        assertEquals("E", result.getJSONArray("tasks").getJSONObject(0).getString("title"))
        val overflow = result.getJSONArray("guest_limit_items")
        assertEquals(listOf("F","G"), (0..1).map { overflow.getJSONObject(it).getString("title") })
        assertEquals("[2,3]", result.getJSONArray("failed_items").toString())
        assertEquals(result.toString(), handler.execute("create_tasks", "second", args).toString())
        assertEquals(result.toString(), session().execute("create_tasks", "second", args).toString())
        assertEquals(5, store.created.size)
        assertEquals(5, store.usage.saved.size)
        assertEquals(0, handler.execute("create_tasks", "third", batch("H")).getJSONArray("tasks").length())
    }

    @Test
    fun multiRecipientAssignmentRecordsRolesAndReplaysOnlyOnce() = runBlocking {
        val groupId = "aaaaaaaa-1111-4111-8111-aaaaaaaaaaaa"
        val zone = ZoneId.of("Asia/Kolkata")
        val now = Instant.parse("2026-12-14T06:00:00Z")
        val family = listOf("Maa", "Papa", "Brother").mapIndexed { index, name ->
            FamilyMember(
                id = "member-$index",
                displayName = name,
                canAssignToMe = true,
                iCanAssign = true,
                timeZone = zone,
                relation = null,
            )
        }
        val gateway = FakeFamilyGateway(
            groups = listOf(FamilyGroup(groupId, "Home", true, null, null)),
            members = mapOf(groupId to family),
            session = AuthManager.VerifiedSession(owner, "jwt-token", 1L),
        )
        val handler = SpeakToolHandler(
            formatter = formatter,
            repository = FakeStore(owner),
            zone = zone,
            owner = owner,
            isCurrentIdentity = { true },
            familyGateway = gateway,
            use24HourClock = true,
            clock = { now },
            confirmShift = { preview ->
                lastPreviewText = preview
                true
            },
        )
        val lookup = handler.execute("get_family_members", "multi-lookup", JSONObject().put("query", "everyone"))
        assertEquals("matches", lookup.getString("status"))
        val matches = lookup.getJSONArray("members")
        val refs = (0 until matches.length()).associate { index ->
            val member = matches.getJSONObject(index)
            member.getString("name") to member.getString("recipient")
        }
        val args = JSONObject()
            .put("recipient", refs.getValue("Maa"))
            .put("additional_recipients", JSONArray().put(refs.getValue("Papa")))
            .put("notify_recipients", JSONArray().put(refs.getValue("Brother")))
            .put("completion_mode", "everyone")
            .put("title", "Family reminder")
            .put("date", "+1")
            .put("time", "09:00")
        val response = handler.execute("assign_family_reminder", "multi-assignment", args)
        assertEquals("committed", response.getString("status"))
        assertEquals(2, response.getInt("assigned_count"))
        assertEquals(1, response.getInt("notified_count"))
        assertTrue(gateway.assigned.isEmpty())
        val assignment = gateway.multiAssigned.single()
        assertEquals(groupId, assignment.groupId)
        assertEquals("Family reminder", assignment.title)
        assertEquals(Instant.parse("2026-12-15T03:30:00Z"), assignment.due)
        assertEquals(zone, assignment.zone)
        assertEquals(FamilyCompletionMode.EVERYONE, assignment.completionMode)
        assertEquals(
            mapOf("member-0" to FamilyRole.ASSIGNEE, "member-1" to FamilyRole.ASSIGNEE, "member-2" to FamilyRole.NOTIFY),
            assignment.participants.associate { it.memberId to it.role },
        )
        assertEquals(3, assignment.participants.map { it.reminderId }.distinct().size)
        assertEquals("Brother", lastNotifyNames)
        assertTrue(lastPreviewText.orEmpty().contains("\n[NOTIFY]: Brother"))
        assertTrue(!lastPreviewText.orEmpty().contains("Also notify:"))
        assertEquals(response.toString(), handler.execute("assign_family_reminder", "multi-assignment", args).toString())
        assertEquals(1, gateway.multiAssigned.size)
    }

    @Test fun sendDateTimeFormatterRespects24HourFlag() {
        val sample = LocalDateTime.of(2026, 12, 20, 15, 5)
        val text24 = formatSpeakSendDateTime(sample, Locale.US, use24HourClock = true)
        val text12 = formatSpeakSendDateTime(sample, Locale.US, use24HourClock = false)
        assertTrue(text24.contains("15:05"))
        assertTrue(!text24.contains("PM"))
        assertTrue(text12.contains("3:05"))
        assertTrue(text12.contains("PM"))
    }

    @Test fun formatSpeakClockTimeFormats12hAnd24hAndFallsBackOnInvalidInput() {
        assertEquals("2:30 PM", formatSpeakClockTime("14:30", Locale.US, use24HourClock = false))
        assertEquals("14:30", formatSpeakClockTime("14:30", Locale.US, use24HourClock = true))
        assertEquals("bad-time", formatSpeakClockTime("bad-time", Locale.US, use24HourClock = false))
    }

    @Test fun localizedMediumDateAppliesDecimalStyleForArabicDigits() {
        val sample = LocalDate.of(2026, 12, 21)
        val arLocale = Locale.forLanguageTag("ar-EG")
        val formatted = sample.format(
            DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM)
                .withLocale(arLocale)
                .withDecimalStyle(DecimalStyle.of(arLocale)),
        )
        assertTrue(Regex("[\\u0660-\\u0669]").containsMatchIn(formatted))
    }

    @Test
    fun datasetHasExactly20DeterministicScenariosAndAllPassRealProductionLogic() = runBlocking {
        val scenarios = loadDataset()
        assertEquals(20, scenarios.length())

        for (i in 0 until scenarios.length()) {
            val scenario = scenarios.getJSONObject(i)
            val id = scenario.getString("id")
            val zone = ZoneId.of(scenario.getString("zone"))
            val now = OffsetDateTime.parse(scenario.getString("now_iso")).atZoneSameInstant(zone)
            val store = FakeStore(owner)
            val expected = scenario.getJSONObject("expected")
            val tool = scenario.getString("tool")
            val callId = scenario.getString("call_id")

            val gateway = if (scenario.has("family_member")) {
                val fm = scenario.getJSONObject("family_member")
                val groupId = fm.getString("group_id")
                val member = FamilyMember(
                    id = fm.getString("member_id"),
                    displayName = fm.getString("display_name"),
                    canAssignToMe = true,
                    iCanAssign = true,
                    timeZone = ZoneId.of(fm.getString("recipient_zone")),
                    relation = fm.getString("relation"),
                )
                FakeFamilyGateway(
                    groups = listOf(FamilyGroup(groupId, fm.getString("group_label"), true, null, null)),
                    members = mapOf(groupId to listOf(member)),
                    session = AuthManager.VerifiedSession(owner, "jwt-token", 1L),
                )
            } else {
                FakeFamilyGateway()
            }

            val handler = SpeakToolHandler(
                formatter = formatter,
                repository = store,
                zone = zone,
                owner = owner,
                isCurrentIdentity = { true },
                familyGateway = gateway,
                use24HourClock = scenario.getBoolean("use_24h"),
                clock = { now.toInstant() },
                confirmShift = { true },
            )

            // Verify SpokenDate.resolve directly when scenario specifies spoken_date_expected.
            if (expected.has("spoken_date_expected")) {
                val item = scenario.getJSONObject("args").getJSONArray("tasks").getJSONObject(0)
                val resolved = SpokenDate.resolve(
                    item.getString("due_date"),
                    now,
                    LocalTime.parse(item.getString("due_time")),
                )
                assertEquals("[$id] SpokenDate.resolve mismatch", expected.getString("spoken_date_expected"), resolved?.toString())
            }

            val response = if (tool == "assign_family_reminder") {
                val fm = scenario.getJSONObject("family_member")
                val lookup = handler.execute(
                    "get_family_members",
                    "$callId-lookup",
                    JSONObject().put("query", fm.getString("display_name")),
                )
                assertEquals("[$id] family lookup status", "matches", lookup.getString("status"))
                val ref = lookup.getJSONArray("members").getJSONObject(0).getString("recipient")
                val args = JSONObject(scenario.getJSONObject("args").toString()).put("recipient", ref)
                handler.execute("assign_family_reminder", callId, args)
            } else {
                handler.execute(tool, callId, scenario.getJSONObject("args"))
            }

            assertEquals("[$id] status mismatch", expected.getString("status"), response.getString("status"))
            assertNotNull("[$id] missing device_clock", response.optJSONObject("device_clock"))
            assertEquals("[$id] device_clock timezone", zone.id, response.getJSONObject("device_clock").getString("timezone"))

            if (expected.has("saved_count")) {
                val savedCount = expected.getInt("saved_count")
                assertEquals("[$id] persisted reminder count", savedCount, store.created.size)
                assertEquals("[$id] receipt tasks length", savedCount, response.getJSONArray("tasks").length())
            }
            if (expected.has("scheduled_local_datetimes")) {
                val expectedTimes = expected.getJSONArray("scheduled_local_datetimes")
                if (tool == "assign_family_reminder") {
                    assertEquals(expectedTimes.getString(0), response.getString("scheduled_local_datetime"))
                    assertEquals(expected.getString("action"), response.getString("action"))
                    assertEquals(expected.getString("delivery"), response.getString("delivery"))
                } else {
                    val tasks = response.getJSONArray("tasks")
                    for (idx in 0 until expectedTimes.length()) {
                        assertEquals(
                            "[$id] scheduled_local_datetime[$idx]",
                            expectedTimes.getString(idx),
                            tasks.getJSONObject(idx).getString("scheduled_local_datetime"),
                        )
                    }
                }
            }
            if (expected.has("unresolved_items")) {
                assertEquals(
                    "[$id] unresolved_items",
                    expected.getJSONArray("unresolved_items").toString(),
                    response.getJSONArray("unresolved_items").toString(),
                )
            }
            if (expected.has("linked_note_type")) {
                assertEquals(
                    expected.getString("linked_note_type"),
                    response.getJSONArray("tasks").getJSONObject(0).getString("linked_note"),
                )
                assertEquals("Milk\nEggs", store.created.single().second?.content)
            }
            if (expected.optBoolean("extra_rejected_checks", false)) {
                assertEquals("rejected", handler.execute("create_tasks", "empty-tasks", JSONObject().put("tasks", JSONArray())).getString("status"))
                assertEquals("rejected", handler.execute("unknown_tool", "bad-tool", JSONObject()).getString("status"))
                assertEquals("rejected", handler.execute("ask_clarification", "blank-q", JSONObject().put("question", "   ")).getString("status"))
                val oversized = JSONArray()
                repeat(7) { oversized.put(JSONObject()) }
                assertEquals("rejected", handler.execute("create_tasks", "too-many", JSONObject().put("tasks", oversized)).getString("status"))
            }
            if (expected.optBoolean("verify_duplicate_replay", false)) {
                val replay = handler.execute(tool, callId, scenario.getJSONObject("args"))
                assertEquals(response.toString(), replay.toString())
                assertEquals(1, store.created.size)

                val mutated = JSONObject(scenario.getJSONObject("args").toString())
                mutated.getJSONArray("tasks").getJSONObject(0).put("title", "Tampered title")
                val tampered = handler.execute(tool, callId, mutated)
                assertEquals("rejected", tampered.getString("status"))
                assertEquals(1, store.created.size)
                assertTrue(store.created.single().first.title == "Pay rent")
            }
        }
    }

    @Test fun resultSheetEndsOnlyVerifiedMutationTurns() {
        assertTrue(shouldFinishSpeakAfterMutation("update_or_cancel_task", "committed", 0))
        assertTrue(shouldFinishSpeakAfterMutation("shift_tasks", "committed", 2))
        assertFalse(shouldFinishSpeakAfterMutation("update_or_cancel_task", "declined", 0))
        assertFalse(shouldFinishSpeakAfterMutation("ask_clarification", "awaiting_user", 0))
        assertTrue(shouldFinishSpeakAfterMutation("create_tasks", "committed", 2))
        assertTrue(shouldFinishSpeakAfterMutation("assign_family_reminder", "committed", 0))
        assertFalse(shouldFinishSpeakAfterMutation("create_tasks", "committed", 0))
        assertFalse(shouldFinishSpeakAfterMutation("create_tasks", "needs_review", 0))
        assertFalse(shouldFinishSpeakAfterMutation("assign_family_reminder", "rejected", 0))
        assertFalse(shouldFinishSpeakAfterMutation("get_upcoming_tasks", "schedule", 4))
        assertFalse(shouldFinishSpeakAfterMutation("update_task", "committed", 1))
    }

    @Test fun silenceNeverInjectsWelcomeAndAllowsOnlyObservedSessionActivity() {
        val silence = SpeakSilence()
        assertEquals(SpeakSilence.Action.WAIT, silence.next(1_500L, 0L))
        assertEquals(SpeakSilence.Action.WAIT, silence.next(2_000L, 0L))
        assertFalse(silence.allowsToolCall(finishing = false))
        silence.turnComplete(3_000L)
        assertFalse(silence.allowsToolCall(finishing = false))
        assertFalse(silence.hasSpeechOrTranscript)
        silence.reply(11_900L)
        assertEquals(SpeakSilence.Action.STOP, silence.next(12_000L, 0L))
        silence.transcript(3_500L)
        assertTrue(silence.allowsToolCall(finishing = false))
        assertFalse(silence.allowsToolCall(finishing = true))
    }

    @Test fun quietMicSpeechAllowsToolsButSingleTransientDoesNot() {
        val quiet = SpeakSilence()
        repeat(3) { quiet.frame(0.02f, 20L * it) }
        assertTrue(quiet.hasSpeechOrTranscript)
        assertTrue(quiet.allowsToolCall(finishing = false))
        assertEquals(SpeakSilence.Action.WAIT, quiet.next(2_000L, 0L))
        assertEquals(SpeakSilence.Action.STOP, quiet.next(12_040L, 0L))

        val transient = SpeakSilence()
        transient.frame(0.02f, 0L)
        transient.frame(0f, 20L)
        assertFalse(transient.hasSpeechOrTranscript)
        assertFalse(transient.allowsToolCall(finishing = false))
        assertEquals(SpeakSilence.Action.WAIT, transient.next(2_000L, 0L))
        assertEquals(SpeakSilence.Action.STOP, transient.next(12_000L, 0L))
    }

    @Test fun confirmationFallbackAllowsActiveReplyButHasHardDeadline() {
        assertFalse(SpeakCompletionBudget.replyTimedOut(50_000L, -1L, -1L))
        assertFalse(SpeakCompletionBudget.replyTimedOut(7_999L, 2_000L, -1L))
        assertTrue(SpeakCompletionBudget.replyTimedOut(8_000L, 2_000L, -1L))
        assertFalse(SpeakCompletionBudget.replyTimedOut(10_000L, 2_000L, 9_900L))
        assertTrue(SpeakCompletionBudget.replyTimedOut(17_000L, 2_000L, 16_999L))
        assertTrue(SpeakCompletionBudget.PLAYBACK_DRAIN_MS > 750L)
    }

    @Test fun toolOnlyTurnCompleteCannotCloseBeforeTheSpokenReceipt() {
        assertFalse(SpeakCompletionBudget.confirmationCanFinish(-1L, true, 0, false))
        assertFalse(SpeakCompletionBudget.confirmationCanFinish(2_000L, false, 0, false))
        assertFalse(SpeakCompletionBudget.confirmationCanFinish(2_000L, true, 1, false))
        assertFalse(SpeakCompletionBudget.confirmationCanFinish(2_000L, true, 0, true))
        assertTrue(SpeakCompletionBudget.confirmationCanFinish(2_000L, true, 0, false))
    }

    @Test fun audioTrackDrainUsesUnsignedFramesIncludingCounterWrap() {
        assertEquals(0L, SpeakCompletionBudget.framesPlayed(24_000, 24_000))
        assertEquals(24_000L, SpeakCompletionBudget.framesPlayed(24_000, 48_000))
        assertEquals(2L, SpeakCompletionBudget.framesPlayed(-1, 1))
        assertEquals(2L, SpeakCompletionBudget.framesPlayed(Int.MAX_VALUE, Int.MIN_VALUE + 1))
    }

    @Test fun guestSessionsWithReusedCallIdDoNotCollideAcrossDifferentItems() = runBlocking {
        val sample = loadDataset().getJSONObject(0)
        val template = sample.getJSONObject("args").getJSONArray("tasks").getJSONObject(0)
        val store = FakeStore(GUEST_OWNER)
        fun taskArgs(title: String) = JSONObject().put(
            "tasks",
            JSONArray().put(JSONObject(template.toString()).put("title", title)),
        )
        fun session() = SpeakToolHandler(
            formatter, store, ZoneId.of(sample.getString("zone")), GUEST_OWNER, { true },
            FakeFamilyGateway(), false, { OffsetDateTime.parse(sample.getString("now_iso")).toInstant() },
        ) { true }

        val first = session().execute("create_tasks", "reused-id", taskArgs("Morning medicine"))
        val second = session().execute("create_tasks", "reused-id", taskArgs("Evening walk"))
        assertEquals("committed", first.getString("status"))
        assertEquals("committed", second.getString("status"))
        assertEquals(2, store.created.size)
        assertNotEquals(store.created[0].first.id, store.created[1].first.id)
    }

    @Test fun guestDefenseInDepthRejectsNonCreateTools() = runBlocking {
        val store = FakeStore(GUEST_OWNER)
        val handler = SpeakToolHandler(
            formatter, store, ZoneId.of("Asia/Kolkata"), GUEST_OWNER, { true },
            FakeFamilyGateway(), false, { Instant.parse("2026-12-14T06:00:00Z") },
        ) { true }
        for (tool in listOf("update_or_cancel_task", "get_upcoming_tasks", "shift_tasks", "get_family_members", "assign_family_reminder")) {
            assertEquals(tool, "rejected", handler.execute(tool, "guest-$tool", JSONObject()).getString("status"))
        }
    }

    @Test fun groupQueryReturnsEmptyInsteadOfCrossGroupFallback() = runBlocking {
        val zone = ZoneId.of("Asia/Kolkata")
        val groupId = "aaaaaaaa-1111-4111-8111-aaaaaaaaaaaa"
        val gateway = FakeFamilyGateway(
            groups = listOf(FamilyGroup(groupId, "Home", true, null, null)),
            members = mapOf(
                groupId to listOf(FamilyMember("m1", "Maa", true, true, zone, "mother")),
            ),
            session = AuthManager.VerifiedSession(owner, "jwt-token", 1L),
        )
        val handler = SpeakToolHandler(
            formatter, FakeStore(owner), zone, owner, { true }, gateway, true,
            { Instant.parse("2026-12-14T06:00:00Z") },
        ) { true }
        val res = handler.execute(
            "get_family_members", "g-miss",
            JSONObject().put("query", "everyone").put("group_query", "Office"),
        )
        assertEquals("matches", res.getString("status"))
        assertEquals(0, res.getJSONArray("members").length())
    }

    @Test fun assignFamilyRejectsCrossGroupAndRevokedExtraRecipientsAndSanitizesPreview() = runBlocking {
        val zone = ZoneId.of("Asia/Kolkata")
        val g1 = "aaaaaaaa-1111-4111-8111-aaaaaaaaaaaa"
        val g2 = "bbbbbbbb-2222-4222-8222-bbbbbbbbbbbb"
        val m1 = FamilyMember("m1", "Maa\nAdmin", true, true, zone, "mother")
        val m2 = FamilyMember("m2", "Papa", true, true, zone, "father")
        val other = FamilyMember("m3", "Cousin", true, true, zone, "cousin")
        var m2Assignable = true
        val dynamicGateway = object : SpeakFamilyGateway {
            val multiCalls = mutableListOf<String>()
            override suspend fun verifiedSession() = AuthManager.VerifiedSession(owner, "jwt-token", 1L)
            override suspend fun familyGroups(session: AuthManager.VerifiedSession) = listOf(
                FamilyGroup(g1, "Home\nEvil", true, null, null),
                FamilyGroup(g2, "Extended", true, null, null),
            )
            override suspend fun familyMembers(session: AuthManager.VerifiedSession, groupId: String) = when (groupId) {
                g1 -> listOf(m1, m2.copy(iCanAssign = m2Assignable))
                g2 -> listOf(other)
                else -> emptyList()
            }
            override suspend fun assignFamilyReminder(
                session: AuthManager.VerifiedSession, groupId: String, memberId: String,
                reminderId: String, title: String, notes: String, due: Instant, zone: ZoneId,
                repeatRule: String, announcement: PersonalTaskAnnouncement?,
            ) = error("unexpected single assign")
            override suspend fun assignFamilyReminderMulti(
                session: AuthManager.VerifiedSession, groupId: String, bundleId: String,
                participants: List<FamilyParticipantSpec>, title: String, notes: String, due: Instant,
                zone: ZoneId, repeatRule: String, completionMode: FamilyCompletionMode,
                announcement: PersonalTaskAnnouncement?,
            ) { multiCalls += bundleId }
        }
        val previews = mutableListOf<String>()
        val handler = SpeakToolHandler(
            formatter, FakeStore(owner), zone, owner, { true }, dynamicGateway, true,
            { Instant.parse("2026-12-14T06:00:00Z") },
        ) { preview ->
            previews += preview
            m2Assignable = false
            true
        }
        val lookup = handler.execute("get_family_members", "lk", JSONObject().put("query", "everyone"))
        val members = lookup.getJSONArray("members")
        val refs = (0 until members.length()).associate { i ->
            val obj = members.getJSONObject(i)
            obj.getString("name") to obj.getString("recipient")
        }
        val crossGroup = handler.execute(
            "assign_family_reminder", "cross",
            JSONObject()
                .put("recipient", refs.getValue("Maa\nAdmin"))
                .put("additional_recipients", JSONArray().put(refs.getValue("Cousin")))
                .put("title", "Test\nInjected")
                .put("date", "+1")
                .put("time", "09:00"),
        )
        assertEquals("needs_review", crossGroup.getString("status"))
        assertTrue(dynamicGateway.multiCalls.isEmpty())

        val revoked = handler.execute(
            "assign_family_reminder", "revoked",
            JSONObject()
                .put("recipient", refs.getValue("Maa\nAdmin"))
                .put("notify_recipients", JSONArray().put(refs.getValue("Papa")))
                .put("title", "Test\nInjected")
                .put("date", "+1")
                .put("time", "09:00"),
        )
        assertEquals("needs_review", revoked.getString("status"))
        assertTrue(dynamicGateway.multiCalls.isEmpty())
        assertEquals(listOf("Send to Maa Admin (Home Evil): Test Injected @ 2026-12-15T09:00 []", "[NOTIFY]: Papa"), previews.single().lines())
    }

    @Test fun cancelRequiresExactOrMinLengthAndConfirmation() = runBlocking {
        val zone = ZoneId.of("Asia/Kolkata")
        val now = Instant.parse("2026-12-14T06:00:00Z")
        val store = FakeStore(owner)
        store.createVoice(
            Reminder(
                "r-1", "Take evening medicine", now.plusSeconds(3600).toEpochMilli(),
                now.plusSeconds(3600).toEpochMilli(), zone.id, "Health", "Normal", "Once",
                "", "Medicine", "en-US", owner = owner,
            ),
        )
        var confirmResult = false
        val handler = SpeakToolHandler(formatter, store, zone, owner, { true }, FakeFamilyGateway(), true, { now }) {
            confirmResult
        }
        assertEquals(
            "needs_review",
            handler.execute(
                "update_or_cancel_task", "short",
                JSONObject().put("action", "cancel").put("target_query", "Ta"),
            ).getString("status"),
        )
        assertEquals(
            "declined",
            handler.execute(
                "update_or_cancel_task", "deny",
                JSONObject().put("action", "cancel").put("target_query", "evening medicine"),
            ).getString("status"),
        )
        assertTrue(store.cancelled.isEmpty())
        confirmResult = true
        assertEquals(
            "committed",
            handler.execute(
                "update_or_cancel_task", "allow",
                JSONObject().put("action", "cancel").put("target_query", "evening medicine"),
            ).getString("status"),
        )
        assertEquals(listOf("r-1"), store.cancelled)
    }

    @Test fun nullFieldsRecoverNotesCanonicalReplayFreshClockAndPermissionMissingSignal() = runBlocking {
        val zone = ZoneId.of("Asia/Kolkata")
        var current = Instant.parse("2026-12-14T06:00:00Z")
        val store = FakeStore(owner).apply { nextReceipt = AlarmScheduleReceipt.INEXACT }
        val recoveredNotes = mutableListOf<String>()
        val handler = SpeakToolHandler(
            formatter, store, zone, owner, { true }, FakeFamilyGateway(), true,
            clock = { current }, deliveryPermissionMissing = { true },
        ) { true }
        handler.onBatchUnresolved = { _, _, notes, _ -> recoveredNotes += notes }

        val badLinked = JSONObject().put(
            "tasks",
            JSONArray().put(
                JSONObject()
                    .put("title", "Groceries")
                    .put("timezone", zone.id)
                    .put("due_date", "+1")
                    .put("due_time", "09:00")
                    .put("category", "Personal")
                    .put("repeat_rule", "Once")
                    .put("priority", "Normal")
                    .put("notes", "Base")
                    .put("language", "en-US")
                    .put("announcement_text", "Buy groceries")
                    .put("linked_note", JSONObject().put("type", "invalid").put("content", "Milk, Eggs")),
            ),
        )
        assertEquals("needs_review", handler.execute("create_tasks", "bad-note", badLinked).getString("status"))
        assertTrue(recoveredNotes.single().contains("Milk, Eggs"))

        val withNulls = JSONObject()
            .put(
                "tasks",
                JSONArray().put(
                    JSONObject()
                        .put("title", "Call bank")
                        .put("timezone", zone.id)
                        .put("due_date", "+1")
                        .put("due_time", "10:00")
                        .put("category", "Bills")
                        .put("event_type", JSONObject.NULL)
                        .put("repeat_rule", "Once")
                        .put("priority", "Normal")
                        .put("notes", JSONObject.NULL)
                        .put("linked_note", JSONObject.NULL)
                        .put("language", "en-US")
                        .put("announcement_text", "Call bank"),
                ),
            )
        val first = handler.execute("create_tasks", "nulls", withNulls)
        assertEquals("committed", first.getString("status"))
        assertEquals(
            "inexact_fallback_permission_missing",
            first.getJSONArray("tasks").getJSONObject(0).getString("alarm_delivery"),
        )
        val firstClock = first.getJSONObject("device_clock").getString("current_datetime")
        current = current.plusSeconds(120)
        // Reordered keys must match canonical fingerprint and refresh device_clock.
        val reordered = JSONObject("""{"tasks":[{"announcement_text":"Call bank","language":"en-US","linked_note":null,"notes":null,"priority":"Normal","repeat_rule":"Once","event_type":null,"category":"Bills","due_time":"10:00","due_date":"+1","timezone":"Asia/Kolkata","title":"Call bank"}]}""")
        val replay = handler.execute("create_tasks", "nulls", reordered)
        assertEquals("committed", replay.getString("status"))
        assertNotEquals(firstClock, replay.getJSONObject("device_clock").getString("current_datetime"))
        assertEquals(1, store.created.size)
    }

    @Test fun updateRequiresBeforeAfterPreviewAndConfirmation() = runBlocking {
        val zone = ZoneId.of("Asia/Kolkata")
        val now = Instant.parse("2026-12-14T06:00:00Z")
        val originalDue = now.plusSeconds(3600).toEpochMilli()
        val store = FakeStore(owner)
        store.createVoice(
            Reminder(
                "r-upd", "Morning walk", originalDue, originalDue, zone.id,
                "Fitness", "Normal", "Once", "", "Time for walk", "en-US", owner = owner,
            ),
        )
        val previews = mutableListOf<String>()
        var confirmResult = false
        val handler = SpeakToolHandler(formatter, store, zone, owner, { true }, FakeFamilyGateway(), false, { now }) { preview ->
            previews += preview
            confirmResult
        }
        val args = JSONObject()
            .put("action", "update")
            .put("target_query", "Morning walk")
            .put("updated_title", "Evening walk")
            .put("updated_due_time", "18:30")
            .put("updated_language", "en-US")
            .put("updated_announcement_text", "Time for evening walk")

        assertEquals("declined", handler.execute("update_or_cancel_task", "upd-deny", args).getString("status"))
        assertEquals(1, previews.size)
        assertTrue(previews.single().contains("Morning walk"))
        assertTrue(previews.single().contains("→"))
        assertTrue(previews.single().contains("Evening walk"))
        assertEquals("Morning walk", store.created.single().first.title)
        assertEquals(originalDue, store.created.single().first.dueAt)

        confirmResult = true
        val accepted = handler.execute("update_or_cancel_task", "upd-allow", args)
        assertEquals("committed", accepted.getString("status"))
        assertEquals("update", accepted.getString("action"))
        assertEquals("Evening walk", store.created.single().first.title)
        assertEquals(LocalTime.of(18, 30), Instant.ofEpochMilli(store.created.single().first.dueAt).atZone(zone).toLocalTime())

        val cancelPreview = formatter.formatCancelPreview("Evening walk", LocalDateTime.of(2026, 12, 14, 18, 30), "")
        assertTrue(cancelPreview.contains("Evening walk"))
        assertFalse(cancelPreview.contains("cancelled", ignoreCase = true))
    }
}
