package com.example.data

import com.example.ai.StudyAiService
import com.example.ai.SyllabusAnalysisResult
import com.example.ai.SyllabusInput
import com.example.data.local.AppLanguage
import com.example.data.local.PreferencesManager
import com.example.data.local.PreferredStudyTime
import com.example.data.local.StudyDao
import com.example.data.local.StudyTaskEntity
import com.example.data.local.SubjectAlarmEntity
import com.example.data.local.SubjectEntity
import com.example.data.local.SyllabusSummaryEntity
import com.example.data.local.UserStudyPreferences
import kotlinx.coroutines.flow.Flow

class StudyRepository(
    private val dao: StudyDao,
    private val aiService: StudyAiService,
    private val prefs: PreferencesManager
) {
    val summaryFlow: Flow<SyllabusSummaryEntity?> = dao.observeSummary()
    val subjectsFlow: Flow<List<SubjectEntity>> = dao.observeSubjects()
    val studyTasksFlow: Flow<List<StudyTaskEntity>> = dao.observeStudyTasks()
    val alarmsFlow: Flow<List<SubjectAlarmEntity>> = dao.observeAlarms()
    val preferencesFlow: Flow<UserStudyPreferences> = prefs.preferencesFlow

    suspend fun setLanguage(language: AppLanguage) {
        prefs.setLanguage(language)
    }

    suspend fun setDarkMode(enabled: Boolean) {
        prefs.setDarkMode(enabled)
    }

    suspend fun savePlanInputs(
        dailyHours: Int,
        preferredTime: PreferredStudyTime,
        examDate: String
    ) {
        prefs.updatePlanInputs(dailyHours, preferredTime, examDate)
    }

    suspend fun analyseAndSaveSyllabus(
        input: SyllabusInput,
        language: AppLanguage
    ): SyllabusAnalysisResult {
        val result = aiService.analyseSyllabus(input, language)
        dao.replaceSyllabusAnalysis(result.summary, result.subjects)
        if (result.summary.examDate.isNotBlank()) {
            val currentPrefs = prefs
            // Exam date suggestion will also appear in plan generator if user hasn't set one
        }
        return result
    }

    suspend fun generateAndSaveStudyPlan(
        subjects: List<SubjectEntity>,
        examDate: String,
        dailyHours: Int,
        preferredTime: PreferredStudyTime,
        language: AppLanguage
    ): List<StudyTaskEntity> {
        prefs.updatePlanInputs(dailyHours, preferredTime, examDate)
        val tasks = aiService.generateStudyPlan(
            subjects = subjects,
            examDate = examDate,
            dailyHours = dailyHours,
            preferredTime = preferredTime,
            language = language
        )
        dao.replaceStudyPlan(tasks)
        return tasks
    }

    suspend fun toggleTaskDone(taskId: Long, isDone: Boolean) {
        dao.setTaskDone(taskId, isDone)
    }

    suspend fun addOrUpdateAlarm(alarm: SubjectAlarmEntity): Long {
        return dao.insertAlarm(alarm)
    }

    suspend fun replaceSuggestedAlarms(alarms: List<SubjectAlarmEntity>): List<SubjectAlarmEntity> {
        dao.clearAlarms()
        val ids = dao.insertAlarms(alarms)
        return alarms.mapIndexed { index, alarm ->
            alarm.copy(id = ids.getOrElse(index) { 0L })
        }
    }

    suspend fun setAlarmEnabled(alarmId: Long, enabled: Boolean) {
        dao.setAlarmEnabled(alarmId, enabled)
    }

    suspend fun deleteAlarm(alarmId: Long) {
        dao.deleteAlarmById(alarmId)
    }
}
