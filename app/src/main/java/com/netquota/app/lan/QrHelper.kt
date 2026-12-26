package com.netquota.app.lan

import android.graphics.Bitmap
import android.graphics.Color
import com.google.zxing.BarcodeFormat
import com.google.zxing.EncodeHintType
import com.google.zxing.qrcode.QRCodeWriter
import com.netquota.app.data.NetworkInvite
import org.json.JSONObject

object QrHelper {

    private const val PREFIX = "NETQUOTA:"

    fun encodeInvite(invite: NetworkInvite): String {
        val obj = JSONObject().apply {
            put("v", 1)
            put("roomName", invite.roomName)
            put("joinCode", invite.joinCode)
            put("hostIp", invite.hostIp)
            put("port", invite.port)
            put("token", invite.token)
        }
        return PREFIX + obj.toString()
    }

    fun decodeInvite(raw: String): NetworkInvite? {
        val cleaned = raw.trim()
        val jsonText = if (cleaned.startsWith(PREFIX)) {
            cleaned.removePrefix(PREFIX)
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

    fun generateQrBitmap(content: String, sizePx: Int = 640): Bitmap? {
        return runCatching {
            val hints = mapOf(
                EncodeHintType.CHARACTER_SET to "UTF-8",
                EncodeHintType.MARGIN to 1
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
