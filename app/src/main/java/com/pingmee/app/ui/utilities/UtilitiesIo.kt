package com.pingmee.app.ui.utilities

import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors
import kotlinx.coroutines.asCoroutineDispatcher

/** Serialize persisted utility writes on one process-wide background executor. */
internal object UtilitiesIo {
    val executor: ExecutorService = Executors.newSingleThreadExecutor { runnable ->
        Thread(runnable, "pingmee-utilities-io").apply { isDaemon = true }
    }
    val dispatcher = executor.asCoroutineDispatcher()
}