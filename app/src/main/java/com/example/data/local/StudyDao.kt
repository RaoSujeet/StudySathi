package com.example.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

@Dao
interface StudyDao {
    @Query("SELECT * FROM syllabus_summary WHERE id = 1")
    fun observeSummary(): Flow<SyllabusSummaryEntity?>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertSummary(summary: SyllabusSummaryEntity)

    @Query("SELECT * FROM subjects ORDER BY CASE priority WHEN 'High' THEN 1 WHEN 'Medium' THEN 2 ELSE 3 END, id ASC")
    fun observeSubjects(): Flow<List<SubjectEntity>>

    @Query("DELETE FROM subjects")
    suspend fun clearSubjects()

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertSubjects(subjects: List<SubjectEntity>)

    @Transaction
    suspend fun replaceSyllabusAnalysis(
        summary: SyllabusSummaryEntity,
        subjects: List<SubjectEntity>
    ) {
        upsertSummary(summary)
        clearSubjects()
        insertSubjects(subjects)
    }

    @Query("SELECT * FROM study_tasks ORDER BY dayNumber ASC, id ASC")
    fun observeStudyTasks(): Flow<List<StudyTaskEntity>>

    @Query("DELETE FROM study_tasks")
    suspend fun clearStudyTasks()

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertStudyTasks(tasks: List<StudyTaskEntity>)

    @Transaction
    suspend fun replaceStudyPlan(tasks: List<StudyTaskEntity>) {
        clearStudyTasks()
        insertStudyTasks(tasks)
    }

    @Query("UPDATE study_tasks SET isDone = :isDone WHERE id = :taskId")
    suspend fun setTaskDone(taskId: Long, isDone: Boolean)

    @Query("SELECT * FROM subject_alarms ORDER BY hour ASC, minute ASC")
    fun observeAlarms(): Flow<List<SubjectAlarmEntity>>

    @Query("SELECT * FROM subject_alarms WHERE isEnabled = 1")
    suspend fun getEnabledAlarmsOnce(): List<SubjectAlarmEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAlarm(alarm: SubjectAlarmEntity): Long

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAlarms(alarms: List<SubjectAlarmEntity>): List<Long>

    @Update
    suspend fun updateAlarm(alarm: SubjectAlarmEntity)

    @Query("UPDATE subject_alarms SET isEnabled = :enabled WHERE id = :alarmId")
    suspend fun setAlarmEnabled(alarmId: Long, enabled: Boolean)

    @Query("DELETE FROM subject_alarms WHERE id = :alarmId")
    suspend fun deleteAlarmById(alarmId: Long)

    @Query("DELETE FROM subject_alarms")
    suspend fun clearAlarms()
}
