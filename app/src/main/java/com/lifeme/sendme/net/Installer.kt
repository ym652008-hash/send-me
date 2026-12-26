package com.lifeme.sendme.net

import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.core.content.FileProvider
import java.io.File
import java.io.FileInputStream
import java.io.InputStream

class InstallReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context?, intent: Intent?) {
    }
}

object Installer {
    fun canInstall(ctx: Context): Boolean {
        return if (Build.VERSION.SDK_INT >= 26) ctx.packageManager.canRequestPackageInstalls() else true
    }

    fun openInstallSettings(ctx: Context) {
        try {
            val i = Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:" + ctx.packageName))
            i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            ctx.startActivity(i)
        } catch (e: Exception) {
        }
    }

    private fun open(ctx: Context, f: RecvFile): InputStream? = try {
        if (f.uri != null) ctx.contentResolver.openInputStream(Uri.parse(f.uri))
        else f.path?.let { FileInputStream(File(it)) }
    } catch (e: Exception) {
        null
    }

    fun install(ctx: Context, files: List<RecvFile>): Boolean {
        if (files.isEmpty()) return false
        val installer = ctx.packageManager.packageInstaller
        return try {
            val params = android.content.pm.PackageInstaller.SessionParams(
                android.content.pm.PackageInstaller.SessionParams.MODE_FULL_INSTALL
            )
            if (Build.VERSION.SDK_INT >= 31) params.setRequireUserAction(android.content.pm.PackageInstaller.SessionParams.USER_ACTION_REQUIRED)
            val id = installer.createSession(params)
            val session = installer.openSession(id)
            try {
                files.forEachIndexed { idx, f ->
                    val name = "${idx}_${f.name}"
                    val out = session.openWrite(name, 0, f.size)
                    val input = open(ctx, f) ?: throw IllegalStateException("no input")
                    try {
                        input.copyTo(out, 256 * 1024)
                        session.fsync(out)
                    } finally {
                        input.close()
                        out.close()
                    }
                }
                val intent = Intent(ctx, InstallReceiver::class.java)
                var flags = PendingIntent.FLAG_UPDATE_CURRENT
                if (Build.VERSION.SDK_INT >= 31) flags = flags or PendingIntent.FLAG_MUTABLE
                val pending = PendingIntent.getBroadcast(ctx, id, intent, flags)
                session.commit(pending.intentSender)
                true
            } catch (e: Exception) {
                session.abandon()
                false
            }
        } catch (e: Exception) {
            false
        }
    }

    fun openFile(ctx: Context, f: RecvFile) {
        try {
            val uri = if (f.uri != null) Uri.parse(f.uri)
            else FileProvider.getUriForFile(
                ctx, ctx.packageName + ".files", File(f.path ?: return)
            )
            val mime = if (f.isApk) "application/vnd.android.package-archive" else guessMime(f.name)
            val i = Intent(Intent.ACTION_VIEW).apply {
                setDataAndType(uri, mime)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            ctx.startActivity(i)
        } catch (e: Exception) {
        }
    }

    private fun guessMime(name: String): String {
        return when (name.substringAfterLast('.', "").lowercase()) {
            "jpg", "jpeg" -> "image/jpeg"
            "png" -> "image/png"
            "gif" -> "image/gif"
            "webp" -> "image/webp"
            "mp4" -> "video/mp4"
            "mkv" -> "video/x-matroska"
            "mp3" -> "audio/mpeg"
            "pdf" -> "application/pdf"
            "zip" -> "application/zip"
            "txt" -> "text/plain"
            "doc", "docx" -> "application/msword"
            "xls", "xlsx" -> "application/vnd.ms-excel"
            "ppt", "pptx" -> "application/vnd.ms-powerpoint"
            else -> "*/*"
        }
    }
}
