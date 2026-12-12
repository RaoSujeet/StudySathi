package com.example.alarm

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import com.example.data.local.SubjectAlarmEntity
import java.util.Calendar

object AlarmScheduler {

    const val EXTRA_ALARM_ID = "extra_alarm_id"
    const val EXTRA_ALARM_SUBJECT = "extra_alarm_subject"
    const val EXTRA_ALARM_TOPIC = "extra_alarm_topic"
    const val EXTRA_ALARM_DURATION = "extra_alarm_duration"
    const val EXTRA_ALARM_BREAK = "extra_alarm_break"
    const val EXTRA_IS_SNOOZE = "extra_is_snooze"
    const val EXTRA_START_FOCUS = "extra_start_focus"

    fun scheduleDailyAlarm(context: Context, alarm: SubjectAlarmEntity) {
        if (!alarm.isEnabled || alarm.id <= 0L) return

        val alarmManager = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        val triggerAtMillis = nextTriggerMillis(alarm.hour, alarm.minute)

        val intent = Intent(context, AlarmReceiver::class.java).apply {
            putExtra(EXTRA_ALARM_ID, alarm.id)
            putExtra(EXTRA_ALARM_SUBJECT, alarm.subjectName)
            putExtra(EXTRA_ALARM_TOPIC, alarm.topicHint)
            putExtra(EXTRA_ALARM_DURATION, alarm.durationMinutes)
            putExtra(EXTRA_ALARM_BREAK, alarm.breakMinutes)
            putExtra(EXTRA_IS_SNOOZE, false)
        }

        val pendingIntent = PendingIntent.getBroadcast(
            context,
            alarm.id.toInt(),
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        scheduleAt(alarmManager, triggerAtMillis, pendingIntent)
    }

    fun scheduleSnooze(
        context: Context,
        alarmId: Long,
        subjectName: String,
        topicHint: String,
        durationMinutes: Int,
        breakMinutes: Int
    ) {
        val alarmManager = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        val triggerAtMillis = System.currentTimeMillis() + 10 * 60 * 1000L

        val intent = Intent(context, AlarmReceiver::class.java).apply {
            putExtra(EXTRA_ALARM_ID, alarmId)
            putExtra(EXTRA_ALARM_SUBJECT, subjectName)
            putExtra(EXTRA_ALARM_TOPIC, topicHint)
            putExtra(EXTRA_ALARM_DURATION, durationMinutes)
            putExtra(EXTRA_ALARM_BREAK, breakMinutes)
            putExtra(EXTRA_IS_SNOOZE, true)
        }

        val requestCode = (alarmId.toInt() * 31) + 999
        val pendingIntent = PendingIntent.getBroadcast(
            context,
            requestCode,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        scheduleAt(alarmManager, triggerAtMillis, pendingIntent)
    }

    fun cancelAlarm(context: Context, alarmId: Long) {
        val alarmManager = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        val intent = Intent(context, AlarmReceiver::class.java)
        val pendingIntent = PendingIntent.getBroadcast(
            context,
            alarmId.toInt(),
            intent,
            PendingIntent.FLAG_NO_CREATE or PendingIntent.FLAG_IMMUTABLE
        )
        if (pendingIntent != null) {
            alarmManager.cancel(pendingIntent)
            pendingIntent.cancel()
        }
    }

    private fun scheduleAt(
        alarmManager: AlarmManager,
        triggerAtMillis: Long,
        pendingIntent: PendingIntent
    ) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            if (alarmManager.canScheduleExactAlarms()) {
                alarmManager.setExactAndAllowWhileIdle(
                    AlarmManager.RTC_WAKEUP,
                    triggerAtMillis,
                    pendingIntent
                )
            } else {
                alarmManager.setAndAllowWhileIdle(
                    AlarmManager.RTC_WAKEUP,
                    triggerAtMillis,
                    pendingIntent
                )
            }
        } else {
            alarmManager.setExactAndAllowWhileIdle(
                AlarmManager.RTC_WAKEUP,
                triggerAtMillis,
                pendingIntent
            )
        }
    }

    private fun nextTriggerMillis(hour: Int, minute: Int): Long {
        val now = Calendar.getInstance()
        val target = Calendar.getInstance().apply {
            set(Calendar.HOUR_OF_DAY, hour)
            set(Calendar.MINUTE, minute)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }
        if (target.timeInMillis <= now.timeInMillis + 1000L) {
            target.add(Calendar.DAY_OF_YEAR, 1)
        }
        return target.timeInMillis
    }
}
