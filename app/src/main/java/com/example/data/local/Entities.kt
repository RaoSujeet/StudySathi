package com.example.data.local

import androidx.room.Entity
import androidx.room.PrimaryKey
import org.json.JSONArray

@Entity(tableName = "syllabus_summary")
data class SyllabusSummaryEntity(
    @PrimaryKey val id: Int = 1,
    val examDate: String,
    val totalDaysNeeded: Int,
    val difficultyLevel: String,
    val difficultyScore: Int,
    val updatedAtMillis: Long = System.currentTimeMillis()
)

@Entity(tableName = "subjects")
data class SubjectEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val priority: String,
    val estimatedHours: Int,
    val topicsJson: String
) {
    fun topicList(): List<String> {
        return try {
            val arr = JSONArray(topicsJson)
            (0 until arr.length()).map { arr.optString(it) }.filter { it.isNotBlank() }
        } catch (_: Exception) {
            emptyList()
        }
    }

    companion object {
        fun encodeTopics(topics: List<String>): String {
            val arr = JSONArray()
            topics.forEach { arr.put(it) }
            return arr.toString()
        }
    }
}

@Entity(tableName = "study_tasks")
data class StudyTaskEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val dayNumber: Int,
    val dateLabel: String,
    val dayType: String, // STUDY, REVISION, MOCK_TEST
    val subjectName: String,
    val topicTitle: String,
    val durationMinutes: Int,
    val timeSlotLabel: String,
    val isDone: Boolean = false
)

@Entity(tableName = "subject_alarms")
data class SubjectAlarmEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val subjectName: String,
    val topicHint: String,
    val hour: Int,
    val minute: Int,
    val durationMinutes: Int,
    val breakMinutes: Int,
    val isEnabled: Boolean = true
)
