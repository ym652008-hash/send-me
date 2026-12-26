package com.lifeme.sendme.net

import android.content.Context
import com.lifeme.sendme.Notifications

object Notify {
    private var last = 0L

    fun progress(ctx: Context, fraction: Float) {
        val now = System.currentTimeMillis()
        if (now - last < 1000) return
        last = now
        Notifications.progress(ctx, "Send me", "Transferring… ${(fraction * 100).toInt()}%", (fraction * 100).toInt())
    }

    fun done(ctx: Context, fraction: Float) {
        last = 0
        if (fraction >= 1f) Notifications.done(ctx, "Send me", "Transfer complete") else Notifications.clear(ctx)
    }
}
