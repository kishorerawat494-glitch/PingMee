package com.pingmee.app.ui.data

import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import com.pingmee.app.R
import com.pingmee.app.feature.auth.AuthGateway
import com.pingmee.app.feature.auth.NativeUtilityRecords
import org.json.JSONObject

internal enum class UtilityError { ACCOUNT, HANDOFF, CONFLICT, INVALID, STORAGE }
internal class UtilityException(val kind: UtilityError, cause: Throwable? = null) : IllegalStateException(kind.name, cause)
internal data class UtilityMutation(val op: String, val payload: JSONObject)

internal class NativeUtilityStore(private val auth: AuthGateway, val scope: AccountScope) {
    fun read(kind: String): String = translate { auth.readNativeUtility(scope.owner, scope.binding, kind) }

    fun write(kind: String, expected: String, next: String, mutation: UtilityMutation? = null): Unit = translate {
        auth.writeNativeUtility(scope.owner, scope.binding, kind, expected, next, mutation?.op, mutation?.payload)
    }

    private inline fun <T> translate(action: () -> T): T = try { action() }
        catch (e: NativeUtilityRecords.Access) {
            throw UtilityException(when (e.failure) {
                NativeUtilityRecords.Failure.ACCOUNT -> UtilityError.ACCOUNT
                NativeUtilityRecords.Failure.HANDOFF -> UtilityError.HANDOFF
                NativeUtilityRecords.Failure.CONFLICT -> UtilityError.CONFLICT
                NativeUtilityRecords.Failure.INVALID -> UtilityError.INVALID
                NativeUtilityRecords.Failure.STORAGE -> UtilityError.STORAGE
            }, e)
        }
}

@Composable internal fun utilityErrorText(error: UtilityError): String = stringResource(when (error) {
    UtilityError.ACCOUNT -> R.string.pm_utility_sign_in
    UtilityError.HANDOFF -> R.string.pm_utility_handoff_required
    UtilityError.CONFLICT -> R.string.pm_action_unavailable_refresh_and_try_again
    UtilityError.INVALID -> R.string.pm_utility_invalid
    UtilityError.STORAGE -> R.string.pm_action_unavailable_refresh_and_try_again
})
