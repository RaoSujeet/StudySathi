package com.example.ai

import android.graphics.Bitmap
import android.util.Log
import com.example.data.local.AppLanguage
import com.example.data.local.PreferredStudyTime
import com.example.data.local.StudyTaskEntity
import com.example.data.local.SubjectEntity
import com.example.data.local.SyllabusSummaryEntity
import com.google.firebase.Firebase
import com.google.firebase.ai.GenerativeModel
import com.google.firebase.ai.ai
import com.google.firebase.ai.type.Content
import com.google.firebase.ai.type.QuotaExceededException
import com.google.firebase.ai.type.RequestTimeoutException
import com.google.firebase.ai.type.Schema
import com.google.firebase.ai.type.ServerException
import com.google.firebase.ai.type.ThinkingLevel
import com.google.firebase.ai.type.content
import com.google.firebase.ai.type.generationConfig
import com.google.firebase.ai.type.thinkingConfig
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withTimeout
import org.json.JSONObject

private const val TAG = "StudyAiService"
private const val PRIMARY_TIMEOUT_MS = 25_000L
private const val FALLBACK_TIMEOUT_MS = 35_000L

private val TRANSIENT_HTTP_STATUS_REGEX = Regex("\\b(?:429|503|504)\\b")
private val NON_TRANSIENT_HTTP_STATUS_REGEX = Regex("\\b(?:400|401|403)\\b")
private val TRANSIENT_SERVER_ERROR_PHRASES = listOf(
    "unavailable",
    "overloaded",
    "high demand",
    "resource exhausted",
    "resource_exhausted",
    "quota",
    "rate limit",
    "too many requests",
    "deadline exceeded",
)

data class SyllabusAnalysisResult(
    val summary: SyllabusSummaryEntity,
    val subjects: List<SubjectEntity>
)

sealed interface SyllabusInput {
    data class TextOnly(val text: String) : SyllabusInput
    data class ImageInput(val bitmap: Bitmap, val extraNotes: String) : SyllabusInput
    data class PdfInput(val pdfBytes: ByteArray, val fileName: String, val extraNotes: String) : SyllabusInput
}

class StudyAiService {

    private val analysisSchema = Schema.obj(
        properties = mapOf(
            "subjects" to Schema.array(
                items = Schema.obj(
                    properties = mapOf(
                        "name" to Schema.string(description = "Subject name"),
                        "topics" to Schema.array(
                            items = Schema.string(),
                            description = "Concise list of key chapters or topics in this subject"
                        ),
                        "priority" to Schema.enumeration(
                            values = listOf("High", "Medium", "Low"),
                            description = "Exam weightage / difficulty priority"
                        ),
                        "estimated_hours" to Schema.integer(description = "Estimated study hours needed for this subject")
                    )
                ),
                description = "Subjects extracted from the syllabus"
            ),
            "total_days_needed" to Schema.integer(description = "Recommended realistic days to complete the syllabus with revision"),
            "exam_date" to Schema.string(description = "Detected exam date if present in syllabus, else empty string"),
            "difficulty_level" to Schema.enumeration(
                values = listOf("Easy", "Moderate", "Challenging", "Intensive"),
                description = "Overall syllabus difficulty level"
            ),
            "difficulty_score" to Schema.integer(description = "Difficulty score from 1 to 100")
        ),
        optionalProperties = listOf("exam_date")
    )

    private val planSchema = Schema.obj(
        properties = mapOf(
            "days" to Schema.array(
                items = Schema.obj(
                    properties = mapOf(
                        "day_number" to Schema.integer(description = "1-based day index"),
                        "date_label" to Schema.string(description = "Readable label like 'Day 1 • Mon' or date"),
                        "day_type" to Schema.enumeration(
                            values = listOf("STUDY", "REVISION", "MOCK_TEST"),
                            description = "Whether this day focuses on new study, revision, or mock tests"
                        ),
                        "tasks" to Schema.array(
                            items = Schema.obj(
                                properties = mapOf(
                                    "subject" to Schema.string(description = "Subject name"),
                                    "topic" to Schema.string(description = "Specific topic or revision/mock test focus"),
                                    "duration_minutes" to Schema.integer(description = "Study block duration in minutes"),
                                    "time_slot" to Schema.string(description = "Suggested time slot, e.g., 6:30 AM - 8:00 AM")
                                )
                            )
                        )
                    )
                ),
                description = "Day-wise study schedule including Study, Revision, and Mock Test days"
            )
        )
    )

    private fun analysisConfig(level: ThinkingLevel) = generationConfig {
        responseMimeType = "application/json"
        responseSchema = analysisSchema
        maxOutputTokens = 4096
        thinkingConfig = thinkingConfig {
            thinkingLevel = level
        }
    }

    private fun planConfig(level: ThinkingLevel) = generationConfig {
        responseMimeType = "application/json"
        responseSchema = planSchema
        maxOutputTokens = 8192
        thinkingConfig = thinkingConfig {
            thinkingLevel = level
        }
    }

    private val primaryAnalysisModel by lazy {
        Firebase.ai.generativeModel(
            modelName = "gemini-4-hydrogen",
            generationConfig = analysisConfig(ThinkingLevel.LOW)
        )
    }

    private val fallbackAnalysisModel by lazy {
        Firebase.ai.generativeModel(
            modelName = "gemini-3.5-flash-lite",
            generationConfig = analysisConfig(ThinkingLevel.MINIMAL)
        )
    }

    private val primaryPlanModel by lazy {
        Firebase.ai.generativeModel(
            modelName = "gemini-4-hydrogen",
            generationConfig = planConfig(ThinkingLevel.LOW)
        )
    }

    private val fallbackPlanModel by lazy {
        Firebase.ai.generativeModel(
            modelName = "gemini-3.5-flash-lite",
            generationConfig = planConfig(ThinkingLevel.MINIMAL)
        )
    }

    private fun isTransientAiFailure(e: Exception): Boolean {
        if (e is RequestTimeoutException || e is QuotaExceededException) {
            return true
        }
        if (e is ServerException) {
            val message = e.message.orEmpty().lowercase()
            if ("app check" in message || NON_TRANSIENT_HTTP_STATUS_REGEX.containsMatchIn(message)) {
                return false
            }
            return TRANSIENT_HTTP_STATUS_REGEX.containsMatchIn(message) ||
                TRANSIENT_SERVER_ERROR_PHRASES.any { phrase -> phrase in message }
        }
        return false
    }

    private suspend fun <T> runWithFallback(
        primary: GenerativeModel,
        fallback: GenerativeModel,
        block: suspend (GenerativeModel) -> T
    ): T {
        try {
            return withTimeout(PRIMARY_TIMEOUT_MS) { block(primary) }
        } catch (e: TimeoutCancellationException) {
            currentCoroutineContext().ensureActive()
            Log.w(TAG, "Primary model timed out after ${PRIMARY_TIMEOUT_MS}ms; falling back", e)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            if (!isTransientAiFailure(e)) {
                throw e
            }
            Log.w(TAG, "Primary model hit transient error; falling back", e)
        }
        return withTimeout(FALLBACK_TIMEOUT_MS) { block(fallback) }
    }

    suspend fun analyseSyllabus(
        input: SyllabusInput,
        language: AppLanguage
    ): SyllabusAnalysisResult {
        val langHint = when (language) {
            AppLanguage.ENGLISH -> "English"
            AppLanguage.HINGLISH -> "clear English / Indian academic terminology"
            AppLanguage.HINDI -> "Hindi or standard Indian exam terms"
        }

        val instruction = """
            You are StudySathi, an expert academic mentor for Indian students (CBSE, ICSE, JEE, NEET, UPSC, SSC, University exams).
            Analyse the provided syllabus carefully and break it into clear subjects, topics, realistic priority (High/Medium/Low), estimated study hours, total days needed, and difficulty level (1-100 score).
            Keep topic titles crisp and actionable. Use $langHint for labels where appropriate.
        """.trimIndent()

        val promptContent: Content = when (input) {
            is SyllabusInput.TextOnly -> content {
                text("$instruction\n\nSYLLABUS:\n${input.text}")
            }
            is SyllabusInput.ImageInput -> content {
                text("$instruction\n\nRead the syllabus from this image. Additional student notes: ${input.extraNotes}")
                image(input.bitmap)
            }
            is SyllabusInput.PdfInput -> content {
                text("$instruction\n\nRead the syllabus from the attached PDF (${input.fileName}). Additional student notes: ${input.extraNotes}")
                inlineData(input.pdfBytes, "application/pdf")
            }
        }

        val jsonString = runWithFallback(
            primary = primaryAnalysisModel,
            fallback = fallbackAnalysisModel
        ) { model ->
            val buffer = StringBuilder()
            model.generateContentStream(promptContent).collect { chunk ->
                val delta = chunk.text
                if (!delta.isNullOrEmpty()) {
                    buffer.append(delta)
                }
            }
            buffer.toString()
        }

        if (jsonString.isBlank()) {
            throw IllegalStateException("AI returned an empty syllabus analysis.")
        }

        val json = JSONObject(jsonString)
        val subjectsArr = json.getJSONArray("subjects")
        val subjects = (0 until subjectsArr.length()).map { idx ->
            val item = subjectsArr.getJSONObject(idx)
            val topicsArr = item.getJSONArray("topics")
            val topics = (0 until topicsArr.length())
                .map { tIdx -> topicsArr.getString(tIdx).trim() }
                .filter { it.isNotBlank() }

            SubjectEntity(
                name = item.getString("name").trim(),
                priority = item.optString("priority", "Medium"),
                estimatedHours = item.optInt("estimated_hours", 8).coerceAtLeast(1),
                topicsJson = SubjectEntity.encodeTopics(topics)
            )
        }

        val totalDaysNeeded = json.optInt("total_days_needed", 14).coerceAtLeast(1)
        val examDate = json.optString("exam_date", "").trim()
        val difficultyLevel = json.optString("difficulty_level", "Moderate")
        val difficultyScore = json.optInt("difficulty_score", 60).coerceIn(10, 100)

        val summary = SyllabusSummaryEntity(
            id = 1,
            examDate = examDate,
            totalDaysNeeded = totalDaysNeeded,
            difficultyLevel = difficultyLevel,
            difficultyScore = difficultyScore
        )

        return SyllabusAnalysisResult(summary = summary, subjects = subjects)
    }

    suspend fun generateStudyPlan(
        subjects: List<SubjectEntity>,
        examDate: String,
        dailyHours: Int,
        preferredTime: PreferredStudyTime,
        language: AppLanguage
    ): List<StudyTaskEntity> {
        val subjectsSummary = subjects.joinToString("\n") { sub ->
            "- ${sub.name} (Priority: ${sub.priority}, Est: ${sub.estimatedHours}h): ${sub.topicList().joinToString(", ")}"
        }

        val totalEstHours = subjects.sumOf { it.estimatedHours }.coerceAtLeast(dailyHours)
        val suggestedSpanDays = ((totalEstHours.toFloat() / dailyHours.coerceAtLeast(1)).toInt() + 4)
            .coerceIn(7, 21)

        val langStyle = when (language) {
            AppLanguage.ENGLISH -> "English"
            AppLanguage.HINGLISH -> "friendly Hinglish / clear Indian student terms"
            AppLanguage.HINDI -> "simple Hindi (Devanagari)"
        }

        val promptText = """
            Create a realistic, balanced $suggestedSpanDays-day study plan for an Indian student.
            Student constraints:
            - Daily study budget: $dailyHours hours (${dailyHours * 60} minutes) per day
            - Preferred study window: ${preferredTime.apiValue}
            - Target Exam Date: ${examDate.ifBlank { "Not specified" }}
            - Language style for topic/slot descriptions: $langStyle

            Requirements:
            1. Cover every subject and its key topics, prioritizing High priority subjects first.
            2. Include dedicated REVISION days (day_type = "REVISION", e.g., every 4th or 5th day) and MOCK_TEST days (day_type = "MOCK_TEST", at least 2 days including near the end).
            3. Keep each study block 45 to 90 minutes with clear time_slot labels matching ${preferredTime.apiValue}.
            4. Daily tasks total duration should stay close to ${dailyHours * 60} minutes.

            Subjects & Topics:
            $subjectsSummary
        """.trimIndent()

        val jsonString = runWithFallback(
            primary = primaryPlanModel,
            fallback = fallbackPlanModel
        ) { model ->
            val buffer = StringBuilder()
            model.generateContentStream(promptText).collect { chunk ->
                val delta = chunk.text
                if (!delta.isNullOrEmpty()) {
                    buffer.append(delta)
                }
            }
            buffer.toString()
        }

        if (jsonString.isBlank()) {
            throw IllegalStateException("AI returned an empty study plan.")
        }

        val json = JSONObject(jsonString)
        val daysArr = json.getJSONArray("days")
        val tasks = mutableListOf<StudyTaskEntity>()

        for (d in 0 until daysArr.length()) {
            val dayObj = daysArr.getJSONObject(d)
            val dayNumber = dayObj.optInt("day_number", d + 1)
            val dateLabel = dayObj.optString("date_label", "Day $dayNumber")
            val dayType = dayObj.optString("day_type", "STUDY")
            val dayTasks = dayObj.getJSONArray("tasks")

            for (t in 0 until dayTasks.length()) {
                val taskObj = dayTasks.getJSONObject(t)
                tasks.add(
                    StudyTaskEntity(
                        dayNumber = dayNumber,
                        dateLabel = dateLabel,
                        dayType = dayType,
                        subjectName = taskObj.optString("subject", "General").trim(),
                        topicTitle = taskObj.optString("topic", "Focused Study").trim(),
                        durationMinutes = taskObj.optInt("duration_minutes", 60).coerceIn(15, 240),
                        timeSlotLabel = taskObj.optString("time_slot", preferredTime.apiValue),
                        isDone = false
                    )
                )
            }
        }

        return tasks
    }
}
