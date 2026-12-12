package com.example.alarm

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.Build
import androidx.core.app.NotificationCompat
import com.example.MainActivity
import com.example.R
import com.example.data.local.SubjectAlarmEntity
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.asSharedFlow
import java.util.Calendar

data class ActiveAlarmEvent(
    val alarmId: Long,
    val subjectName: String,
    val topicHint: String,
    val durationMinutes: Int,
    val breakMinutes: Int
)

object AlarmEventBus {
    private val _events = MutableSharedFlow<ActiveAlarmEvent>(extraBufferCapacity = 4)
    val events = _events.asSharedFlow()

    fun emit(event: ActiveAlarmEvent) {
        _events.tryEmit(event)
    }
}

class AlarmReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        val alarmId = intent.getLongExtra(AlarmScheduler.EXTRA_ALARM_ID, -1L)
        val subject = intent.getStringExtra(AlarmScheduler.EXTRA_ALARM_SUBJECT) ?: "Study Time"
        val topic = intent.getStringExtra(AlarmScheduler.EXTRA_ALARM_TOPIC) ?: "Today's Scheduled Topic"
        val duration = intent.getIntExtra(AlarmScheduler.EXTRA_ALARM_DURATION, 50)
        val breakMin = intent.getIntExtra(AlarmScheduler.EXTRA_ALARM_BREAK, 10)
        val isSnooze = intent.getBooleanExtra(AlarmScheduler.EXTRA_IS_SNOOZE, false)

        AlarmEventBus.emit(
            ActiveAlarmEvent(
                alarmId = alarmId,
                subjectName = subject,
                topicHint = topic,
                durationMinutes = duration,
                breakMinutes = breakMin
            )
        )

        showAlarmNotification(context, alarmId, subject, topic, duration, breakMin)

        // Reschedule daily alarm for next day if not a snooze trigger
        if (!isSnooze && alarmId > 0L) {
            val now = Calendar.getInstance()
            AlarmScheduler.scheduleDailyAlarm(
                context,
                SubjectAlarmEntity(
                    id = alarmId,
                    subjectName = subject,
                    topicHint = topic,
                    hour = now.get(Calendar.HOUR_OF_DAY),
                    minute = now.get(Calendar.MINUTE),
                    durationMinutes = duration,
                    breakMinutes = breakMin,
                    isEnabled = true
                )
            )
        }
    }

    companion object {
        const val CHANNEL_ID = "studysathi_alarms"

        fun ensureChannel(context: Context) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
                val existing = manager.getNotificationChannel(CHANNEL_ID)
                if (existing == null) {
                    val channel = NotificationChannel(
                        CHANNEL_ID,
                        context.getString(R.string.alarm_channel_name),
                        NotificationManager.IMPORTANCE_HIGH
                    ).apply {
                        description = context.getString(R.string.alarm_channel_description)
                        enableVibration(true)
                    }
                    manager.createNotificationChannel(channel)
                }
            }
        }

        fun showAlarmNotification(
            context: Context,
            alarmId: Long,
            subject: String,
            topic: String,
            duration: Int,
            breakMin: Int
        ) {
            ensureChannel(context)
            val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager

            val openIntent = Intent(context, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP
                putExtra(AlarmScheduler.EXTRA_ALARM_ID, alarmId)
                putExtra(AlarmScheduler.EXTRA_ALARM_SUBJECT, subject)
                putExtra(AlarmScheduler.EXTRA_ALARM_TOPIC, topic)
                putExtra(AlarmScheduler.EXTRA_ALARM_DURATION, duration)
                putExtra(AlarmScheduler.EXTRA_ALARM_BREAK, breakMin)
            }
            val openPendingIntent = PendingIntent.getActivity(
                context,
                alarmId.toInt(),
                openIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )

            val snoozeIntent = Intent(context, AlarmActionReceiver::class.java).apply {
                action = AlarmActionReceiver.ACTION_SNOOZE
                putExtra(AlarmScheduler.EXTRA_ALARM_ID, alarmId)
                putExtra(AlarmScheduler.EXTRA_ALARM_SUBJECT, subject)
                putExtra(AlarmScheduler.EXTRA_ALARM_TOPIC, topic)
                putExtra(AlarmScheduler.EXTRA_ALARM_DURATION, duration)
                putExtra(AlarmScheduler.EXTRA_ALARM_BREAK, breakMin)
            }
            val snoozePendingIntent = PendingIntent.getBroadcast(
                context,
                (alarmId.toInt() * 17) + 3,
                snoozeIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )

            val startStudyIntent = Intent(context, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP
                putExtra(AlarmScheduler.EXTRA_ALARM_ID, alarmId)
                putExtra(AlarmScheduler.EXTRA_ALARM_SUBJECT, subject)
                putExtra(AlarmScheduler.EXTRA_ALARM_TOPIC, topic)
                putExtra(AlarmScheduler.EXTRA_ALARM_DURATION, duration)
                putExtra(AlarmScheduler.EXTRA_ALARM_BREAK, breakMin)
                putExtra(AlarmScheduler.EXTRA_START_FOCUS, true)
            }
            val startStudyPendingIntent = PendingIntent.getActivity(
                context,
                (alarmId.toInt() * 19) + 5,
                startStudyIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )

            val notification = NotificationCompat.Builder(context, CHANNEL_ID)
                .setSmallIcon(R.drawable.ic_launcher_foreground)
                .setContentTitle("Time for $subject")
                .setContentText("Today's Topic: $topic")
                .setStyle(
                    NotificationCompat.BigTextStyle()
                        .bigText("Today's Topic: $topic\nPlanned: $duration min study + $breakMin min break")
                )
                .setPriority(NotificationCompat.PRIORITY_HIGH)
                .setCategory(NotificationCompat.CATEGORY_ALARM)
                .setAutoCancel(true)
                .setContentIntent(openPendingIntent)
                .addAction(0, "Snooze 10m", snoozePendingIntent)
                .addAction(0, "Start Study", startStudyPendingIntent)
                .build()

            manager.notify(alarmId.toInt().coerceAtLeast(101), notification)
        }
    }
}
