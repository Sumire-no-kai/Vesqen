package io.github.sumirenokai.vesqen.service

import java.io.IOException
import java.net.HttpURLConnection
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * Ends a request at its deadline by disconnecting its connection, which ends a blocked read with an
 * IOException. The read timeout restarts with every byte, so a server that sends a few now and then
 * would otherwise hold its caller for the life of the process: the updater runs one operation at a
 * time (#194 S4), and a redemption keeps license updates waiting (#505 N4).
 */
internal class RequestDeadline {
    /** Its own scope: the request blocks its thread, so the watchdog runs elsewhere. */
    private val scope = CoroutineScope(Dispatchers.Default)

    @Volatile
    var connection: HttpURLConnection? = null

    @Volatile
    private var expired = false
    private var watchdog: Job? = null

    /** From the request only. */
    fun restart(timeoutMs: Long) {
        watchdog?.cancel()
        watchdog = scope.launch {
            delay(timeoutMs)
            expired = true
            connection?.disconnect()
        }
    }

    /** A read can still return after the disconnect, or the deadline passed before the connection was set. */
    fun check() {
        if (expired) throw IOException("Request passed its deadline")
    }

    fun cancel() {
        scope.cancel()
    }
}
