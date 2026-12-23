package com.noteflow.app.data

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.io.EOFException
import java.io.IOException
import java.io.InterruptedIOException
import java.net.ConnectException
import java.net.NoRouteToHostException
import java.net.PortUnreachableException
import java.net.SocketException
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import kotlin.coroutines.cancellation.CancellationException

enum class FailureKind {
    /** The coroutine was cancelled (debounce, screen left, refresh replaced). Never "offline". */
    CANCELLED,
    /** No network, DNS failure, timeout, connection refused/reset: the change is queued. */
    OFFLINE,
    /** The server answered with an HTTP error. */
    SERVER,
    OTHER
}

object SyncFailures {
    fun classify(error: Throwable): FailureKind {
        if (error is CancellationException) return FailureKind.CANCELLED
        if (error is ApiException) return FailureKind.SERVER
        if (error is IOException && error.message.equals("Canceled", ignoreCase = true)) return FailureKind.CANCELLED
        var cause: Throwable? = error
        var depth = 0
        while (cause != null && depth < 6) {
            when (cause) {
                is UnknownHostException, is ConnectException, is NoRouteToHostException,
                is PortUnreachableException, is SocketTimeoutException, is SocketException, is EOFException -> return FailureKind.OFFLINE
                is InterruptedIOException -> return FailureKind.OFFLINE
            }
            if (cause is IOException && cause.message?.contains("unexpected end of stream", ignoreCase = true) == true) {
                return FailureKind.OFFLINE
            }
            cause = cause.cause
            depth++
        }
        return FailureKind.OTHER
    }

    /** Message safe to show to people: never echoes the server address from low-level errors. */
    fun userMessage(error: Throwable, serverLabel: String, fallback: String = "Something went wrong. Please try again."): String =
        when (classify(error)) {
            FailureKind.SERVER -> error.message?.takeIf { it.isNotBlank() } ?: fallback
            FailureKind.OFFLINE -> "Can't reach $serverLabel. Check your connection."
            else -> fallback
        }

    /** Auto-retry backoff: 5 s → 10 s → 20 s → 40 s → 60 s (cap). */
    fun retryDelayMillis(attempt: Int): Long {
        val step = attempt.coerceIn(0, 4)
        return (5_000L shl step).coerceAtMost(60_000L)
    }
}

/**
 * Debounces work per key. A newer [submit] only cancels the pending *delay*; once the delay has
 * elapsed the action runs in its own job in [scope], so an in-flight request is never cancelled.
 */
class KeyedDebouncer(private val scope: CoroutineScope) {
    private class Pending(val timer: Job, val action: suspend () -> Unit)

    private val pending = HashMap<String, Pending>()

    fun submit(key: String, delayMillis: Long, action: suspend () -> Unit): Job {
        pending.remove(key)?.timer?.cancel()
        val timer = scope.launch {
            delay(delayMillis)
            if (pending[key]?.timer === coroutineContext[Job]) pending.remove(key)
            scope.launch { action() }
        }
        if (timer.isActive) pending[key] = Pending(timer, action)
        return timer
    }

    fun isPending(key: String): Boolean = pending[key]?.timer?.isActive == true

    /** Drops a pending (not yet started) action. */
    fun cancel(key: String) {
        pending.remove(key)?.timer?.cancel()
    }

    fun cancelAll() {
        pending.values.forEach { it.timer.cancel() }
        pending.clear()
    }

    /** Starts every pending action now instead of waiting for its delay. */
    fun flushAll() {
        val due = pending.values.toList()
        pending.clear()
        for (p in due) {
            p.timer.cancel()
            scope.launch { p.action() }
        }
    }
}
