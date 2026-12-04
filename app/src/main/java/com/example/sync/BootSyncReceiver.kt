package com.example.sync

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.example.PingzaApplication

class BootSyncReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action == Intent.ACTION_BOOT_COMPLETED) {
            val app = context.applicationContext as? PingzaApplication ?: return
            app.chatRepository.ensurePeriodicSyncScheduled()
            app.chatRepository.enqueueImmediateSync(expedited = true)
        }
    }
}
