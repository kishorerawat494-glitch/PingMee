package com.pingmee.app.data

import java.io.IOException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SignInLoggingTest {
    @Test
    fun offlineOrMissingEndpointDoesNotDelayOrFailSignIn() = runBlocking {
        for (error in listOf(IOException("Offline"), SupabaseHttpException(404, "PGRST202"))) {
            val entered = CompletableDeferred<Unit>()
            val release = CompletableDeferred<Unit>()
            val job = launchSilentSignInLog(this) {
                entered.complete(Unit)
                release.await()
                throw error
            }
            try {
                withTimeout(5_000) { entered.await() }
                assertTrue(job.isActive)
                release.complete(Unit)
                withTimeout(5_000) { job.join() }
                assertFalse(job.isCancelled)
            } finally {
                job.cancelAndJoin()
            }
        }
    }

    @Test
    fun cancelledOwnerScopeDoesNotKeepLogging() = runBlocking {
        val entered = CompletableDeferred<Unit>()
        val job = launchSilentSignInLog(this) {
            entered.complete(Unit)
            awaitCancellation()
        }
        try {
            withTimeout(5_000) { entered.await() }
        } finally {
            job.cancelAndJoin()
        }
        assertTrue(job.isCancelled)
    }
}
