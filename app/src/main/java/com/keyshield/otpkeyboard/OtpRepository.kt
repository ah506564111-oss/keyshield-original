package com.keyshield.otpkeyboard

import android.content.Context
import android.content.Intent

data class OtpEntry(
    val id: String,
    val code: String,
    val sourceLabel: String,
    val sender: String,
    val receivedAt: Long,
    val expiresAt: Long,
    var used: Boolean = false
)

object OtpRepository {
    const val ACTION_OTP_UPDATED = "com.keyshield.otpkeyboard.ACTION_OTP_UPDATED"
    const val ACTION_MANUAL_INJECT_OTP = "com.keyshield.otpkeyboard.ACTION_MANUAL_INJECT_OTP"
    const val EXTRA_INJECT_CODE = "extra_inject_code"

    private val entries = mutableListOf<OtpEntry>()

    @Synchronized
    fun publish(
        context: Context,
        code: String,
        sourceLabel: String,
        sender: String,
        ttlSeconds: Int
    ) {
        val now = System.currentTimeMillis()
        purgeExpired(now)

        if (entries.any { it.code == code && !it.used && it.expiresAt > now }) {
            return
        }

        val entry = OtpEntry(
            id = "${sourceLabel}-${now}",
            code = code,
            sourceLabel = sourceLabel,
            sender = sender,
            receivedAt = now,
            expiresAt = now + (ttlSeconds.coerceIn(30, 600) * 1000L)
        )
        entries.add(0, entry)

        val intent = Intent(ACTION_OTP_UPDATED).setPackage(context.packageName)
        context.sendBroadcast(intent)
    }

    @Synchronized
    fun latestValidOtp(): OtpEntry? {
        val now = System.currentTimeMillis()
        purgeExpired(now)
        return entries.firstOrNull { !it.used && it.expiresAt > now }
    }

    @Synchronized
    fun markUsed(id: String) {
        entries.firstOrNull { it.id == id }?.used = true
    }

    @Synchronized
    fun dismiss(id: String) {
        entries.removeAll { it.id == id }
    }

    private fun purgeExpired(now: Long) {
        entries.removeAll { it.expiresAt <= now }
    }
}
