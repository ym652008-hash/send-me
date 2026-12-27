package com.lifeme.sendme.net

import android.graphics.Bitmap
import android.graphics.Color
import com.google.zxing.BarcodeFormat
import com.google.zxing.BinaryBitmap
import com.google.zxing.DecodeHintType
import com.google.zxing.EncodeHintType
import com.google.zxing.MultiFormatReader
import com.google.zxing.PlanarYUVLuminanceSource
import com.google.zxing.common.HybridBinarizer
import com.google.zxing.qrcode.QRCodeWriter
import com.google.zxing.qrcode.decoder.ErrorCorrectionLevel

object Qr {
    fun encode(text: String, sizePx: Int): Bitmap {
        val hints = mapOf(
            EncodeHintType.MARGIN to 1,
            EncodeHintType.ERROR_CORRECTION to ErrorCorrectionLevel.M,
            EncodeHintType.CHARACTER_SET to "UTF-8"
        )
        val matrix = QRCodeWriter().encode(text, BarcodeFormat.QR_CODE, sizePx, sizePx, hints)
        val bmp = Bitmap.createBitmap(matrix.width, matrix.height, Bitmap.Config.ARGB_8888)
        val px = IntArray(matrix.width * matrix.height)
        for (y in 0 until matrix.height) {
            val off = y * matrix.width
            for (x in 0 until matrix.width) {
                px[off + x] = if (matrix[x, y]) Color.BLACK else Color.WHITE
            }
        }
        bmp.setPixels(px, 0, matrix.width, 0, 0, matrix.width, matrix.height)
        return bmp
    }

    fun decode(data: ByteArray, dataWidth: Int, dataHeight: Int, cropWidth: Int, cropHeight: Int): String? {
        return try {
            val source = PlanarYUVLuminanceSource(data, dataWidth, dataHeight, 0, 0, cropWidth, cropHeight, false)
            val bitmap = BinaryBitmap(HybridBinarizer(source))
            val hints = mapOf(
                DecodeHintType.POSSIBLE_FORMATS to listOf(BarcodeFormat.QR_CODE),
                DecodeHintType.TRY_HARDER to true
            )
            MultiFormatReader().apply { setHints(hints) }.decode(bitmap).text
        } catch (e: Throwable) {
            null
        }
    }

    data class Target(val ip: String, val port: Int, val mac: String?, val lan: String?, val explicitPort: Boolean = true)

    fun buildPayload(ip: String, port: Int, mac: String?, lan: String?): String {
        val sb = StringBuilder("sendme://").append(ip).append(':').append(port)
        val q = ArrayList<String>()
        if (!mac.isNullOrBlank()) q.add("mac=" + mac.lowercase())
        if (!lan.isNullOrBlank()) q.add("lan=" + lan)
        if (q.isNotEmpty()) sb.append('?').append(q.joinToString("&"))
        return sb.toString()
    }

    fun parse(text: String): Target? {
        val raw = text.trim()
        val m = Regex("(?i)sendme://([0-9]{1,3}(?:\\.[0-9]{1,3}){3}):(\\d{1,5})(\\?[^\\s]*)?").find(raw) ?: return null
        val ip = m.groupValues[1]
        val port = m.groupValues[2].toIntOrNull() ?: return null
        val query = m.groupValues.getOrNull(3) ?: ""
        var mac: String? = null
        var lan: String? = null
        query.removePrefix("?").split("&").forEach { kv ->
            val parts = kv.split("=", limit = 2)
            if (parts.size == 2) {
                when (parts[0]) {
                    "mac" -> mac = parts[1]
                    "lan" -> lan = parts[1]
                }
            }
        }
        return Target(ip, port, mac, lan, true)
    }

    fun parseManual(input: String): Target? {
        val t = input.trim().removePrefix("http://").removePrefix("https://").trimEnd('/')
        val m = Regex("^([0-9]{1,3}(?:\\.[0-9]{1,3}){3})(?::(\\d{1,5}))?$").find(t) ?: return null
        val ip = m.groupValues[1]
        val explicit = m.groupValues[2].isNotEmpty()
        val port = m.groupValues[2].toIntOrNull() ?: 8080
        return Target(ip, port, null, null, explicit)
    }
}
