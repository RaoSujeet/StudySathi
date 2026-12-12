package com.example.alarm

import android.app.NotificationManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent

class AlarmActionReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action == ACTION_SNOOZE) {
            val alarmId = intent.getLongExtra(AlarmScheduler.EXTRA_ALARM_ID, -1L)
            val subject = intent.getStringExtra(AlarmScheduler.EXTRA_ALARM_SUBJECT) ?: "Study Time"
            val topic = intent.getStringExtra(AlarmScheduler.EXTRA_ALARM_TOPIC) ?: "Focused Revision"
            val duration = intent.getIntExtra(AlarmScheduler.EXTRA_ALARM_DURATION, 50)
            val breakMin = intent.getIntExtra(AlarmScheduler.EXTRA_ALARM_BREAK, 10)

            AlarmSoundPlayer.stop()
            val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            manager.cancel(alarmId.toInt().coerceAtLeast(101))

            AlarmScheduler.scheduleSnooze(
                context = context,
                alarmId = alarmId,
                subjectName = subject,
                topicHint = topic,
                durationMinutes = duration,
                breakMinutes = breakMin
            )
        }
    }

    companion object {
        const val ACTION_SNOOZE = "com.example.studysathi.ACTION_SNOOZE"
    }
}
