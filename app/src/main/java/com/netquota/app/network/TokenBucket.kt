package com.netquota.app.network

import kotlin.math.max
import kotlin.math.min

/**
 * Thread-safe Token Bucket rate limiter for bandwidth throttling.
 * Shared across active SOCKS5 relay streams so total throughput stays near the configured Kbps.
 */
class TokenBucket(initialKbps: Int) {

    @Volatile
    private var bytesPerSecond: Double = kbpsToBytesPerSec(initialKbps)

    @Volatile
    private var maxBurstBytes: Double = max(4096.0, bytesPerSecond * 0.5)

    private var availableTokens: Double = maxBurstBytes
    private var lastRefillNanos: Long = System.nanoTime()
    private val lock = Object()

    fun updateRateKbps(kbps: Int) {
        synchronized(lock) {
            bytesPerSecond = kbpsToBytesPerSec(kbps)
            maxBurstBytes = max(4096.0, bytesPerSecond * 0.5)
            availableTokens = min(availableTokens, maxBurstBytes)
            lock.notifyAll()
        }
    }

    /**
     * Blocks until [requested] bytes can be transmitted under the configured rate.
     */
    fun acquire(requested: Int) {
        if (requested <= 0) return
        val need = requested.toDouble()
        synchronized(lock) {
            while (true) {
                refillLocked()
                if (availableTokens >= need || bytesPerSecond <= 0) {
                    availableTokens -= need
                    return
                }
                val deficit = need - availableTokens
                val waitSec = deficit / bytesPerSecond
                val waitMs = max(1L, (waitSec * 1000.0).toLong().coerceAtMost(250L))
                try {
                    lock.wait(waitMs)
                } catch (_: InterruptedException) {
                    Thread.currentThread().interrupt()
                    return
                }
            }
        }
    }

    private fun refillLocked() {
        val now = System.nanoTime()
        val elapsedSec = (now - lastRefillNanos).coerceAtLeast(0L) / 1_000_000_000.0
        if (elapsedSec > 0) {
            availableTokens = min(maxBurstBytes, availableTokens + elapsedSec * bytesPerSecond)
            lastRefillNanos = now
        }
    }

    companion object {
        private fun kbpsToBytesPerSec(kbps: Int): Double {
            val safeKbps = kbps.coerceIn(16, 100_000)
            return (safeKbps * 1000.0) / 8.0
        }
    }
}
