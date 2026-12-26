package com.lifeme.sendme

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.os.Build
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import java.io.File
import java.io.FileOutputStream

object Profile {
    private const val KEY = "profile_name"

    fun defaultName(): String {
        val m = Build.MANUFACTURER ?: "Android"
        val model = Build.MODEL ?: ""
        val s = "$m $model".trim()
        return if (s.isBlank()) "Android" else s.replaceFirstChar { if (it.isLowerCase()) it.titlecase() else it.toString() }
    }

    fun name(ctx: Context): String {
        val n = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(KEY, null)
        return if (n.isNullOrBlank()) defaultName() else n
    }

    fun setName(ctx: Context, value: String) {
        ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putString(KEY, value.trim()).apply()
    }

    fun avatarFile(ctx: Context): File = File(ctx.filesDir, "avatar.jpg")

    fun avatarId(ctx: Context): Int =
        ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getInt("avatar_id", 0)

    fun setPreset(ctx: Context, id: Int) {
        ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putInt("avatar_id", id).apply()
        avatarFile(ctx).delete()
    }

    fun hasCustomPhoto(ctx: Context): Boolean = avatarFile(ctx).exists()

    fun avatar(ctx: Context): ImageBitmap? {
        val f = avatarFile(ctx)
        if (!f.exists()) {
            return try {
                AvatarArt.render(avatarId(ctx), 256).asImageBitmap()
            } catch (e: Throwable) {
                null
            }
        }
        return try {
            val opts = BitmapFactory.Options().apply { inSampleSize = 2 }
            BitmapFactory.decodeFile(f.absolutePath, opts)?.asImageBitmap()
        } catch (e: Throwable) {
            null
        }
    }

    fun saveAvatar(ctx: Context, uri: Uri): Boolean {
        return try {
            val input = ctx.contentResolver.openInputStream(uri) ?: return false
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            val bytes = input.readBytes()
            input.close()
            BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
            var sample = 1
            while (bounds.outWidth / sample > 1200) sample *= 2
            val opts = BitmapFactory.Options().apply { inSampleSize = sample }
            val src = BitmapFactory.decodeByteArray(bytes, 0, bytes.size, opts) ?: return false
            val side = minOf(src.width, src.height)
            val x = (src.width - side) / 2
            val y = (src.height - side) / 2
            val cropped = Bitmap.createBitmap(src, x, y, side, side)
            val scaled = Bitmap.createScaledBitmap(cropped, 512, 512, true)
            FileOutputStream(avatarFile(ctx)).use { out ->
                scaled.compress(Bitmap.CompressFormat.JPEG, 92, out)
            }
            true
        } catch (e: Throwable) {
            false
        }
    }

    fun avatarBytes(ctx: Context): ByteArray? {
        val f = avatarFile(ctx)
        if (f.exists()) {
            return try {
                f.readBytes()
            } catch (e: Throwable) {
                null
            }
        }
        return try {
            val bmp = AvatarArt.render(avatarId(ctx), 512)
            val out = java.io.ByteArrayOutputStream()
            bmp.compress(Bitmap.CompressFormat.JPEG, 92, out)
            out.toByteArray()
        } catch (e: Throwable) {
            null
        }
    }

    fun bitmapFrom(bytes: ByteArray?): ImageBitmap? {
        if (bytes == null || bytes.isEmpty()) return null
        return try {
            BitmapFactory.decodeByteArray(bytes, 0, bytes.size)?.asImageBitmap()
        } catch (e: Throwable) {
            null
        }
    }
}
