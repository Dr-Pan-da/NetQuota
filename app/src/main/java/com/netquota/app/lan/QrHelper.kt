package com.netquota.app.lan

import android.graphics.Bitmap
import android.graphics.Color
import com.google.zxing.BarcodeFormat
import com.google.zxing.EncodeHintType
import com.google.zxing.qrcode.QRCodeWriter
import com.google.zxing.qrcode.decoder.ErrorCorrectionLevel
import com.netquota.app.data.NetworkInvite
import org.json.JSONObject

object QrHelper {

    private const val COMPACT_PREFIX = "NQ|"
    private const val LEGACY_PREFIX = "NETQUOTA:"

    /**
     * Compact ASCII-only QR payload (~38 chars) so the QR code has large, crisp blocks
     * that scan instantly on any phone camera.
     */
    fun encodeInvite(invite: NetworkInvite): String {
        val code = invite.joinCode.replace("|", "").trim().uppercase()
        val ip = invite.hostIp.replace("|", "").trim()
        val token = invite.token.replace("|", "").trim()
        return "$COMPACT_PREFIX$ip|${invite.port}|$code|$token"
    }

    fun decodeInvite(raw: String): NetworkInvite? {
        val cleaned = raw.trim()
        // 1. New compact format: NQ|<ip>|<port>|<joinCode>|<token>
        if (cleaned.startsWith(COMPACT_PREFIX)) {
            val parts = cleaned.removePrefix(COMPACT_PREFIX).split("|")
            if (parts.size >= 4) {
                val ip = parts[0].trim()
                val port = parts[1].trim().toIntOrNull() ?: return null
                val code = parts[2].trim()
                val token = parts[3].trim()
                if (ip.isBlank() || port <= 0 || token.isBlank()) return null
                return NetworkInvite(
                    roomName = "شبكة المنزل",
                    joinCode = code.ifBlank { "NQ" },
                    hostIp = ip,
                    port = port,
                    token = token
                )
            }
        }

        // 2. Legacy JSON format fallback
        val jsonText = if (cleaned.startsWith(LEGACY_PREFIX)) {
            cleaned.removePrefix(LEGACY_PREFIX)
        } else {
            cleaned
        }
        return runCatching {
            val obj = JSONObject(jsonText)
            val ip = obj.getString("hostIp")
            val port = obj.getInt("port")
            val token = obj.getString("token")
            if (ip.isBlank() || token.isBlank() || port <= 0) return null
            NetworkInvite(
                roomName = obj.optString("roomName", "شبكة المنزل"),
                joinCode = obj.optString("joinCode", "NQ"),
                hostIp = ip,
                port = port,
                token = token
            )
        }.getOrNull()
    }

    fun generateQrBitmap(content: String, sizePx: Int = 900): Bitmap? {
        return runCatching {
            val hints = mapOf(
                EncodeHintType.CHARACTER_SET to "ISO-8859-1",
                EncodeHintType.ERROR_CORRECTION to ErrorCorrectionLevel.M,
                EncodeHintType.MARGIN to 3
            )
            val matrix = QRCodeWriter().encode(content, BarcodeFormat.QR_CODE, sizePx, sizePx, hints)
            val bmp = Bitmap.createBitmap(sizePx, sizePx, Bitmap.Config.RGB_565)
            for (x in 0 until sizePx) {
                for (y in 0 until sizePx) {
                    bmp.setPixel(x, y, if (matrix[x, y]) Color.BLACK else Color.WHITE)
                }
            }
            bmp
        }.getOrNull()
    }
}
