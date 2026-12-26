package com.lifeme.sendme.net

import android.content.Context
import android.os.SystemClock
import com.lifeme.sendme.AppState
import com.lifeme.sendme.TxFile
import com.lifeme.sendme.data.Part
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.IOException
import java.io.InputStream
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

class Job(val part: Part, val file: TxFile)

object Uploader {
    private fun open(ctx: Context, part: Part): InputStream? {
        return try {
            if (part.uri != null) ctx.contentResolver.openInputStream(android.net.Uri.parse(part.uri))
            else part.path?.let { java.io.FileInputStream(it) }
        } catch (e: Exception) {
            null
        }
    }

    private fun enc(s: String): String = URLEncoder.encode(s, "UTF-8")

    fun totalBytes(jobs: List<Job>): Long = jobs.sumOf { it.part.size }

    suspend fun upload(ctx: Context, host: String, port: Int, jobs: List<Job>, st: AppState): Boolean =
        withContext(Dispatchers.IO) {
            val total = totalBytes(jobs).coerceAtLeast(1)
            var sentTotal = 0L
            var lastTime = SystemClock.elapsedRealtime()
            var lastBytes = 0L
            var failedCount = 0
            var connectionDead = false

            for (job in jobs) {
                if (connectionDead) {
                    job.file.failed = true
                    failedCount++
                    continue
                }
                val p = job.part
                val input = open(ctx, p)
                if (input == null) {
                    job.file.failed = true
                    failedCount++
                    st.ui { job.file.failed = true }
                    continue
                }
                var conn: HttpURLConnection? = null
                try {
                    val url = URL(
                        "http://$host:$port/upload?name=${enc(p.name)}&size=${p.size}" +
                            "&group=${enc(job.file.group)}&mime=${enc(p.mime)}"
                    )
                    conn = (url.openConnection() as HttpURLConnection).apply {
                        requestMethod = "POST"
                        doOutput = true
                        useCaches = false
                        connectTimeout = 15000
                        readTimeout = 180000
                        setRequestProperty("Content-Type", "application/octet-stream")
                        setRequestProperty("Connection", "close")
                        if (p.size > 0) setFixedLengthStreamingMode(p.size)
                    }
                    conn.connect()
                    val out = conn.outputStream
                    val buf = ByteArray(256 * 1024)
                    var fileSent = 0L
                    while (true) {
                        val n = input.read(buf)
                        if (n < 0) break
                        out.write(buf, 0, n)
                        fileSent += n
                        sentTotal += n
                        val now = SystemClock.elapsedRealtime()
                        if (now - lastTime >= 250) {
                            val bps = ((sentTotal - lastBytes) * 1000L) / (now - lastTime).coerceAtLeast(1)
                            lastTime = now
                            lastBytes = sentTotal
                            val fraction = (sentTotal.toFloat() / total).coerceIn(0f, 1f)
                            st.ui {
                                job.file.done = fileSent
                                st.txOverall = fraction
                                st.txSpeed = bps
                            }
                            Notify.progress(ctx, fraction)
                        }
                    }
                    out.flush()
                    out.close()
                    val code = conn.responseCode
                    if (code !in 200..299) throw IOException("HTTP $code")
                    st.ui {
                        job.file.done = if (p.size > 0) p.size else fileSent
                    }
                } catch (e: Exception) {
                    job.file.failed = true
                    failedCount++
                    st.ui { job.file.failed = true }
                    if (e is IOException) connectionDead = true
                } finally {
                    try {
                        input.close()
                    } catch (e: Exception) {
                    }
                    try {
                        conn?.disconnect()
                    } catch (e: Exception) {
                    }
                }
            }
            val finalFraction = (sentTotal.toFloat() / total).coerceIn(0f, 1f)
            st.ui {
                st.txOverall = finalFraction
                st.txSpeed = 0
            }
            Notify.done(ctx, finalFraction)
            failedCount == 0
        }
}
