package com.example.ui

import android.app.Application
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.provider.OpenableColumns
import android.util.Log
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.ai.StudyAiService
import com.example.ai.SyllabusInput
import com.example.alarm.ActiveAlarmEvent
import com.example.alarm.AlarmEventBus
import com.example.alarm.AlarmReceiver
import com.example.alarm.AlarmScheduler
import com.example.alarm.AlarmSoundPlayer
import com.example.data.StudyRepository
import com.example.data.local.AppDatabase
import com.example.data.local.AppLanguage
import com.example.data.local.PreferencesManager
import com.example.data.local.PreferredStudyTime
import com.example.data.local.StudyTaskEntity
import com.example.data.local.SubjectAlarmEntity
import com.example.data.local.SubjectEntity
import com.example.data.local.SyllabusSummaryEntity
import com.example.data.local.UserStudyPreferences
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.Calendar

private const val TAG = "StudyViewModel"
private const val MAX_IMAGE_DIM = 1280
private const val MAX_PDF_BYTES = 15 * 1024 * 1024

sealed interface AiOpState {
    data object Idle : AiOpState
    data object Loading : AiOpState
    data object Success : AiOpState
    data class Error(val message: String) : AiOpState
}

sealed interface SelectedAttachment {
    data object None : SelectedAttachment
    data class Image(val uri: Uri, val label: String) : SelectedAttachment
    data class Document(val uri: Uri, val fileName: String, val isPdf: Boolean) : SelectedAttachment
}

data class FocusSessionState(
    val subjectName: String,
    val topicName: String,
    val totalSeconds: Int,
    val remainingSeconds: Int,
    val breakMinutes: Int,
    val isRunning: Boolean
)

class StudyViewModel(application: Application) : AndroidViewModel(application) {

    private val repository = StudyRepository(
        dao = AppDatabase.getInstance(application).studyDao(),
        aiService = StudyAiService(),
        prefs = PreferencesManager(application)
    )

    val summary: StateFlow<SyllabusSummaryEntity?> = repository.summaryFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), null)

    val subjects: StateFlow<List<SubjectEntity>> = repository.subjectsFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val tasks: StateFlow<List<StudyTaskEntity>> = repository.studyTasksFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val alarms: StateFlow<List<SubjectAlarmEntity>> = repository.alarmsFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val preferences: StateFlow<UserStudyPreferences> = repository.preferencesFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), UserStudyPreferences())

    private val _syllabusText = MutableStateFlow("")
    val syllabusText: StateFlow<String> = _syllabusText.asStateFlow()

    private val _selectedAttachment = MutableStateFlow<SelectedAttachment>(SelectedAttachment.None)
    val selectedAttachment: StateFlow<SelectedAttachment> = _selectedAttachment.asStateFlow()

    private val _analysisState = MutableStateFlow<AiOpState>(AiOpState.Idle)
    val analysisState: StateFlow<AiOpState> = _analysisState.asStateFlow()

    private val _planState = MutableStateFlow<AiOpState>(AiOpState.Idle)
    val planState: StateFlow<AiOpState> = _planState.asStateFlow()

    private val _selectedDay = MutableStateFlow(1)
    val selectedDay: StateFlow<Int> = _selectedDay.asStateFlow()

    private val _activeRingingAlarm = MutableStateFlow<ActiveAlarmEvent?>(null)
    val activeRingingAlarm: StateFlow<ActiveAlarmEvent?> = _activeRingingAlarm.asStateFlow()

    private val _focusSession = MutableStateFlow<FocusSessionState?>(null)
    val focusSession: StateFlow<FocusSessionState?> = _focusSession.asStateFlow()

    private val _toastMessage = MutableStateFlow<String?>(null)
    val toastMessage: StateFlow<String?> = _toastMessage.asStateFlow()

    private var timerJob: Job? = null
    private var lastMinuteChecked: String = ""

    init {
        viewModelScope.launch {
            AlarmEventBus.events.collect { event ->
                presentRingingAlarm(event)
            }
        }
        startForegroundAlarmTicker()
    }

    private fun startForegroundAlarmTicker() {
        viewModelScope.launch {
            while (isActive) {
                val cal = Calendar.getInstance()
                val h = cal.get(Calendar.HOUR_OF_DAY)
                val m = cal.get(Calendar.MINUTE)
                val minuteKey = "$h:$m"
                if (minuteKey != lastMinuteChecked) {
                    lastMinuteChecked = minuteKey
                    val matching = alarms.value.firstOrNull { it.isEnabled && it.hour == h && it.minute == m }
                    if (matching != null && _activeRingingAlarm.value == null) {
                        val event = ActiveAlarmEvent(
                            alarmId = matching.id,
                            subjectName = matching.subjectName,
                            topicHint = matching.topicHint,
                            durationMinutes = matching.durationMinutes,
                            breakMinutes = matching.breakMinutes
                        )
                        AlarmReceiver.showAlarmNotification(
                            getApplication(),
                            matching.id,
                            matching.subjectName,
                            matching.topicHint,
                            matching.durationMinutes,
                            matching.breakMinutes
                        )
                        presentRingingAlarm(event)
                    }
                }
                delay(15_000L)
            }
        }
    }

    fun handleIncomingAlarmEvent(event: ActiveAlarmEvent, startFocusDirectly: Boolean) {
        if (startFocusDirectly) {
            AlarmSoundPlayer.stop()
            _activeRingingAlarm.value = null
            startFocusTimer(
                subject = event.subjectName,
                topic = event.topicHint,
                durationMinutes = event.durationMinutes,
                breakMinutes = event.breakMinutes
            )
        } else {
            presentRingingAlarm(event)
        }
    }

    private fun presentRingingAlarm(event: ActiveAlarmEvent) {
        _activeRingingAlarm.value = event
        AlarmSoundPlayer.startChimeLoop()
    }

    fun setLanguage(language: AppLanguage) {
        viewModelScope.launch { repository.setLanguage(language) }
    }

    fun toggleDarkMode() {
        val next = !preferences.value.isDarkMode
        viewModelScope.launch { repository.setDarkMode(next) }
    }

    fun updateSyllabusText(text: String) {
        _syllabusText.value = text
    }

    fun attachImage(uri: Uri) {
        _selectedAttachment.value = SelectedAttachment.Image(uri, "Syllabus Photo")
    }

    fun attachDocument(context: Context, uri: Uri) {
        val name = queryFileName(context, uri) ?: "syllabus_document"
        val mime = context.contentResolver.getType(uri).orEmpty()
        val isPdf = mime.contains("pdf", ignoreCase = true) || name.endsWith(".pdf", ignoreCase = true)
        _selectedAttachment.value = SelectedAttachment.Document(uri, name, isPdf)
    }

    fun clearAttachment() {
        _selectedAttachment.value = SelectedAttachment.None
    }

    fun clearToast() {
        _toastMessage.value = null
    }

    fun selectDay(dayNumber: Int) {
        _selectedDay.value = dayNumber
    }

    fun analyseSyllabus(context: Context) {
        val text = _syllabusText.value.trim()
        val attachment = _selectedAttachment.value

        if (text.isEmpty() && attachment is SelectedAttachment.None) {
            _analysisState.value = AiOpState.Error("Please paste syllabus text or attach an image/PDF first.")
            return
        }

        viewModelScope.launch {
            _analysisState.value = AiOpState.Loading
            try {
                val input: SyllabusInput = withContext(Dispatchers.IO) {
                    when (attachment) {
                        is SelectedAttachment.None -> SyllabusInput.TextOnly(text)
                        is SelectedAttachment.Image -> {
                            val bmp = decodeScaledBitmap(context, attachment.uri)
                                ?: throw IllegalArgumentException("Could not read selected image.")
                            SyllabusInput.ImageInput(bmp, text)
                        }
                        is SelectedAttachment.Document -> {
                            if (attachment.isPdf) {
                                val bytes = readBytesLimited(context, attachment.uri)
                                SyllabusInput.PdfInput(bytes, attachment.fileName, text)
                            } else {
                                val fileText = readTextFromUri(context, attachment.uri)
                                val combined = listOf(fileText, text).filter { it.isNotBlank() }.joinToString("\n\n")
                                SyllabusInput.TextOnly(combined)
                            }
                        }
                    }
                }

                val result = repository.analyseAndSaveSyllabus(input, preferences.value.language)
                if (result.summary.examDate.isNotBlank() && preferences.value.examDate.isBlank()) {
                    repository.savePlanInputs(
                        dailyHours = preferences.value.dailyHours,
                        preferredTime = preferences.value.preferredTime,
                        examDate = result.summary.examDate
                    )
                }
                _analysisState.value = AiOpState.Success
            } catch (e: TimeoutCancellationException) {
                Log.e(TAG, "Syllabus analysis timed out", e)
                _analysisState.value = AiOpState.Error("AI request timed out. Please try again.")
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Syllabus analysis failed", e)
                _analysisState.value = AiOpState.Error(e.localizedMessage ?: "Failed to analyse syllabus.")
            }
        }
    }

    fun generateStudyPlan(
        examDate: String,
        dailyHours: Int,
        preferredTime: PreferredStudyTime
    ) {
        val currentSubjects = subjects.value
        if (currentSubjects.isEmpty()) {
            _planState.value = AiOpState.Error("Please analyse a syllabus on the Home tab first.")
            return
        }

        viewModelScope.launch {
            _planState.value = AiOpState.Loading
            try {
                val generated = repository.generateAndSaveStudyPlan(
                    subjects = currentSubjects,
                    examDate = examDate,
                    dailyHours = dailyHours,
                    preferredTime = preferredTime,
                    language = preferences.value.language
                )
                if (generated.isNotEmpty()) {
                    _selectedDay.value = generated.minOf { it.dayNumber }
                }
                _planState.value = AiOpState.Success
            } catch (e: TimeoutCancellationException) {
                Log.e(TAG, "Study plan generation timed out", e)
                _planState.value = AiOpState.Error("Plan generation timed out. Please try again.")
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Study plan generation failed", e)
                _planState.value = AiOpState.Error(e.localizedMessage ?: "Failed to generate study plan.")
            }
        }
    }

    fun toggleTaskDone(task: StudyTaskEntity) {
        viewModelScope.launch {
            repository.toggleTaskDone(task.id, !task.isDone)
        }
    }

    fun autoSuggestAlarms(context: Context) {
        viewModelScope.launch {
            val subjectList = subjects.value
            val startHour = when (preferences.value.preferredTime) {
                PreferredStudyTime.MORNING -> 7
                PreferredStudyTime.AFTERNOON -> 14
                PreferredStudyTime.EVENING -> 17
                PreferredStudyTime.NIGHT -> 21
            }

            val baseItems = if (subjectList.isNotEmpty()) {
                subjectList.take(5).map { sub ->
                    sub.name to (sub.topicList().firstOrNull() ?: "Core Revision")
                }
            } else {
                listOf(
                    "Polity" to "Fundamental Rights & Directive Principles",
                    "History" to "Modern Indian National Movement",
                    "Mathematics" to "Practice Problem Set & Formulas"
                )
            }

            alarms.value.forEach { AlarmScheduler.cancelAlarm(context, it.id) }

            val suggested = baseItems.mapIndexed { idx, (subName, topic) ->
                val hour = (startHour + idx * 2) % 24
                SubjectAlarmEntity(
                    subjectName = subName,
                    topicHint = topic,
                    hour = hour,
                    minute = 0,
                    durationMinutes = 50,
                    breakMinutes = 10,
                    isEnabled = true
                )
            }

            val saved = repository.replaceSuggestedAlarms(suggested)
            saved.forEach { AlarmScheduler.scheduleDailyAlarm(context, it) }
            _toastMessage.value = "Scheduled ${saved.size} subject alarms (50m study + 10m break)"
        }
    }

    fun addCustomAlarm(
        context: Context,
        subjectName: String,
        topicHint: String,
        hour: Int,
        minute: Int,
        durationMinutes: Int,
        breakMinutes: Int
    ) {
        viewModelScope.launch {
            val entity = SubjectAlarmEntity(
                subjectName = subjectName.trim().ifBlank { "Study Session" },
                topicHint = topicHint.trim().ifBlank { "Daily Scheduled Topic" },
                hour = hour,
                minute = minute,
                durationMinutes = durationMinutes,
                breakMinutes = breakMinutes,
                isEnabled = true
            )
            val newId = repository.addOrUpdateAlarm(entity)
            AlarmScheduler.scheduleDailyAlarm(context, entity.copy(id = newId))
            _toastMessage.value = "Alarm set for ${formatAlarmTime(hour, minute)}"
        }
    }

    fun toggleAlarm(context: Context, alarm: SubjectAlarmEntity, enabled: Boolean) {
        viewModelScope.launch {
            repository.setAlarmEnabled(alarm.id, enabled)
            if (enabled) {
                AlarmScheduler.scheduleDailyAlarm(context, alarm.copy(isEnabled = true))
            } else {
                AlarmScheduler.cancelAlarm(context, alarm.id)
            }
        }
    }

    fun deleteAlarm(context: Context, alarm: SubjectAlarmEntity) {
        viewModelScope.launch {
            AlarmScheduler.cancelAlarm(context, alarm.id)
            repository.deleteAlarm(alarm.id)
        }
    }

    fun triggerTestAlarm(alarm: SubjectAlarmEntity) {
        val event = ActiveAlarmEvent(
            alarmId = alarm.id,
            subjectName = alarm.subjectName,
            topicHint = alarm.topicHint,
            durationMinutes = alarm.durationMinutes,
            breakMinutes = alarm.breakMinutes
        )
        AlarmReceiver.showAlarmNotification(
            getApplication(),
            alarm.id,
            alarm.subjectName,
            alarm.topicHint,
            alarm.durationMinutes,
            alarm.breakMinutes
        )
        presentRingingAlarm(event)
    }

    fun snoozeActiveAlarm(context: Context) {
        val active = _activeRingingAlarm.value ?: return
        AlarmSoundPlayer.stop()
        AlarmScheduler.scheduleSnooze(
            context = context,
            alarmId = active.alarmId,
            subjectName = active.subjectName,
            topicHint = active.topicHint,
            durationMinutes = active.durationMinutes,
            breakMinutes = active.breakMinutes
        )
        _activeRingingAlarm.value = null
        _toastMessage.value = "Snoozed for 10 minutes"
    }

    fun startStudyFromActiveAlarm() {
        val active = _activeRingingAlarm.value ?: return
        AlarmSoundPlayer.stop()
        _activeRingingAlarm.value = null
        startFocusTimer(
            subject = active.subjectName,
            topic = active.topicHint,
            durationMinutes = active.durationMinutes,
            breakMinutes = active.breakMinutes
        )
    }

    fun dismissActiveAlarm() {
        AlarmSoundPlayer.stop()
        _activeRingingAlarm.value = null
    }

    fun startFocusTimer(subject: String, topic: String, durationMinutes: Int, breakMinutes: Int = 10) {
        timerJob?.cancel()
        val totalSec = durationMinutes.coerceAtLeast(1) * 60
        _focusSession.value = FocusSessionState(
            subjectName = subject,
            topicName = topic,
            totalSeconds = totalSec,
            remainingSeconds = totalSec,
            breakMinutes = breakMinutes,
            isRunning = true
        )
        runTimerLoop()
    }

    fun toggleFocusPause() {
        val current = _focusSession.value ?: return
        val nextRunning = !current.isRunning
        _focusSession.value = current.copy(isRunning = nextRunning)
        if (nextRunning) {
            runTimerLoop()
        } else {
            timerJob?.cancel()
        }
    }

    fun finishFocusSession() {
        timerJob?.cancel()
        _focusSession.value = null
        _toastMessage.value = "Great study session completed!"
    }

    private fun runTimerLoop() {
        timerJob?.cancel()
        timerJob = viewModelScope.launch {
            while (isActive) {
                delay(1000L)
                val current = _focusSession.value ?: break
                if (!current.isRunning) break
                if (current.remainingSeconds <= 1) {
                    _focusSession.value = null
                    _toastMessage.value = "Session complete! Enjoy your ${current.breakMinutes}m break."
                    break
                } else {
                    _focusSession.value = current.copy(remainingSeconds = current.remainingSeconds - 1)
                }
            }
        }
    }

    override fun onCleared() {
        super.onCleared()
        AlarmSoundPlayer.stop()
    }

    private fun decodeScaledBitmap(context: Context, uri: Uri): Bitmap? {
        val boundsOpts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        context.contentResolver.openInputStream(uri)?.use { stream ->
            BitmapFactory.decodeStream(stream, null, boundsOpts)
        }
        val maxSide = maxOf(boundsOpts.outWidth, boundsOpts.outHeight).coerceAtLeast(1)
        var sampleSize = 1
        while (maxSide / sampleSize > MAX_IMAGE_DIM) {
            sampleSize *= 2
        }
        val decodeOpts = BitmapFactory.Options().apply { inSampleSize = sampleSize }
        return context.contentResolver.openInputStream(uri)?.use { stream ->
            BitmapFactory.decodeStream(stream, null, decodeOpts)
        }
    }

    private fun readBytesLimited(context: Context, uri: Uri): ByteArray {
        val bytes = context.contentResolver.openInputStream(uri)?.use { it.readBytes() }
            ?: throw IllegalArgumentException("Could not open selected PDF.")
        if (bytes.size > MAX_PDF_BYTES) {
            throw IllegalArgumentException("PDF is larger than 15 MB. Please upload a smaller syllabus file.")
        }
        return bytes
    }

    private fun readTextFromUri(context: Context, uri: Uri): String {
        return context.contentResolver.openInputStream(uri)?.bufferedReader()?.use { it.readText() }
            .orEmpty()
    }

    private fun queryFileName(context: Context, uri: Uri): String? {
        return context.contentResolver.query(uri, null, null, null, null)?.use { cursor ->
            val idx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
            if (idx >= 0 && cursor.moveToFirst()) cursor.getString(idx) else null
        }
    }
}

fun formatAlarmTime(hour: Int, minute: Int): String {
    val amPm = if (hour < 12) "AM" else "PM"
    val h12 = when {
        hour == 0 -> 12
        hour > 12 -> hour - 12
        else -> hour
    }
    return String.format("%d:%02d %s", h12, minute, amPm)
}
