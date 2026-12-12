package com.example

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Alarm
import androidx.compose.material.icons.filled.CalendarToday
import androidx.compose.material.icons.filled.DarkMode
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Insights
import androidx.compose.material.icons.filled.LightMode
import androidx.compose.material.icons.outlined.Alarm
import androidx.compose.material.icons.outlined.CalendarToday
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.Insights
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.example.ai.configureAppCheck
import com.example.alarm.ActiveAlarmEvent
import com.example.alarm.AlarmReceiver
import com.example.alarm.AlarmScheduler
import com.example.data.local.AppLanguage
import com.example.data.studyCopyFor
import com.example.ui.StudyViewModel
import com.example.ui.screens.AlarmRingingOverlay
import com.example.ui.screens.AlarmScreen
import com.example.ui.screens.HomeScreen
import com.example.ui.screens.PlanScreen
import com.example.ui.screens.ProgressScreen
import com.example.ui.theme.StudySathiTheme

const val ROUTE_HOME = "home"
const val ROUTE_PLAN = "plan"
const val ROUTE_ALARM = "alarm"
const val ROUTE_PROGRESS = "progress"

class MainActivity : ComponentActivity() {

    private val viewModel: StudyViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        // STEP 1: Configure App Check with launch intent before any UI, ViewModel, or Firebase calls
        configureAppCheck(this, intent)
        AlarmReceiver.ensureChannel(this)

        enableEdgeToEdge()
        handleAlarmIntent(intent)

        setContent {
            val preferences by viewModel.preferences.collectAsStateWithLifecycle()
            StudySathiTheme(darkTheme = preferences.isDarkMode) {
                StudySathiApp(viewModel = viewModel)
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleAlarmIntent(intent)
    }

    private fun handleAlarmIntent(intent: Intent?) {
        val subject = intent?.getStringExtra(AlarmScheduler.EXTRA_ALARM_SUBJECT) ?: return
        val alarmId = intent.getLongExtra(AlarmScheduler.EXTRA_ALARM_ID, -1L)
        val topic = intent.getStringExtra(AlarmScheduler.EXTRA_ALARM_TOPIC) ?: "Today's Scheduled Topic"
        val duration = intent.getIntExtra(AlarmScheduler.EXTRA_ALARM_DURATION, 50)
        val breakMin = intent.getIntExtra(AlarmScheduler.EXTRA_ALARM_BREAK, 10)
        val startFocus = intent.getBooleanExtra(AlarmScheduler.EXTRA_START_FOCUS, false)

        viewModel.handleIncomingAlarmEvent(
            ActiveAlarmEvent(
                alarmId = alarmId,
                subjectName = subject,
                topicHint = topic,
                durationMinutes = duration,
                breakMinutes = breakMin
            ),
            startFocusDirectly = startFocus
        )
    }
}

private data class NavTab(
    val route: String,
    val label: String,
    val selectedIcon: ImageVector,
    val unselectedIcon: ImageVector,
    val testTag: String
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun StudySathiApp(viewModel: StudyViewModel) {
    val context = LocalContext.current
    val navController = rememberNavController()
    val snackbarHostState = remember { SnackbarHostState() }

    val preferences by viewModel.preferences.collectAsStateWithLifecycle()
    val summary by viewModel.summary.collectAsStateWithLifecycle()
    val subjects by viewModel.subjects.collectAsStateWithLifecycle()
    val tasks by viewModel.tasks.collectAsStateWithLifecycle()
    val alarms by viewModel.alarms.collectAsStateWithLifecycle()
    val syllabusText by viewModel.syllabusText.collectAsStateWithLifecycle()
    val attachment by viewModel.selectedAttachment.collectAsStateWithLifecycle()
    val analysisState by viewModel.analysisState.collectAsStateWithLifecycle()
    val planState by viewModel.planState.collectAsStateWithLifecycle()
    val selectedDay by viewModel.selectedDay.collectAsStateWithLifecycle()
    val activeAlarm by viewModel.activeRingingAlarm.collectAsStateWithLifecycle()
    val focusSession by viewModel.focusSession.collectAsStateWithLifecycle()
    val toastMessage by viewModel.toastMessage.collectAsStateWithLifecycle()

    val copy = remember(preferences.language) { studyCopyFor(preferences.language) }

    LaunchedEffect(toastMessage) {
        toastMessage?.let { msg ->
            snackbarHostState.showSnackbar(msg)
            viewModel.clearToast()
        }
    }

    val navTabs = listOf(
        NavTab(ROUTE_HOME, copy.navHome, Icons.Filled.Home, Icons.Outlined.Home, "nav_home"),
        NavTab(ROUTE_PLAN, copy.navPlan, Icons.Filled.CalendarToday, Icons.Outlined.CalendarToday, "nav_plan"),
        NavTab(ROUTE_ALARM, copy.navAlarm, Icons.Filled.Alarm, Icons.Outlined.Alarm, "nav_alarm"),
        NavTab(ROUTE_PROGRESS, copy.navProgress, Icons.Filled.Insights, Icons.Outlined.Insights, "nav_progress")
    )

    val backStackEntry by navController.currentBackStackEntryAsState()
    val currentRoute = backStackEntry?.destination?.route ?: ROUTE_HOME

    fun navigateToTab(route: String) {
        navController.navigate(route) {
            popUpTo(navController.graph.findStartDestination().id) {
                saveState = true
            }
            launchSingleTop = true
            restoreState = true
        }
    }

    Box(modifier = Modifier.fillMaxSize()) {
        Scaffold(
            containerColor = MaterialTheme.colorScheme.background,
            contentWindowInsets = WindowInsets.statusBars,
            snackbarHost = { SnackbarHost(snackbarHostState) },
            topBar = {
                TopAppBar(
                    colors = TopAppBarDefaults.topAppBarColors(
                        containerColor = MaterialTheme.colorScheme.background,
                        titleContentColor = MaterialTheme.colorScheme.onBackground
                    ),
                    title = {
                        Text(
                            text = copy.appTitle,
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.primary
                        )
                    },
                    actions = {
                        IconButton(
                            onClick = { viewModel.toggleDarkMode() },
                            modifier = Modifier.testTag("dark_mode_toggle")
                        ) {
                            Icon(
                                imageVector = if (preferences.isDarkMode) Icons.Filled.LightMode else Icons.Filled.DarkMode,
                                contentDescription = if (preferences.isDarkMode) "Switch to Light Mode" else "Switch to Dark Mode",
                                tint = MaterialTheme.colorScheme.primary
                            )
                        }
                        LanguageToggleBar(
                            selected = preferences.language,
                            onSelect = { viewModel.setLanguage(it) }
                        )
                        Spacer(Modifier.width(10.dp))
                    }
                )
            },
            bottomBar = {
                NavigationBar(
                    containerColor = MaterialTheme.colorScheme.surface,
                    tonalElevation = 3.dp,
                    windowInsets = WindowInsets.navigationBars
                ) {
                    navTabs.forEach { tab ->
                        val selected = currentRoute == tab.route
                        NavigationBarItem(
                            selected = selected,
                            onClick = { navigateToTab(tab.route) },
                            icon = {
                                Icon(
                                    imageVector = if (selected) tab.selectedIcon else tab.unselectedIcon,
                                    contentDescription = tab.label
                                )
                            },
                            label = {
                                Text(
                                    text = tab.label,
                                    style = MaterialTheme.typography.labelSmall,
                                    maxLines = 1
                                )
                            },
                            colors = NavigationBarItemDefaults.colors(
                                selectedIconColor = MaterialTheme.colorScheme.primary,
                                selectedTextColor = MaterialTheme.colorScheme.primary,
                                indicatorColor = MaterialTheme.colorScheme.primaryContainer,
                                unselectedIconColor = MaterialTheme.colorScheme.onSurfaceVariant,
                                unselectedTextColor = MaterialTheme.colorScheme.onSurfaceVariant
                            ),
                            modifier = Modifier.testTag(tab.testTag)
                        )
                    }
                }
            }
        ) { innerPadding ->
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
            ) {
                if (focusSession != null && currentRoute != ROUTE_PROGRESS) {
                    val session = focusSession!!
                    val mins = session.remainingSeconds / 60
                    val secs = session.remainingSeconds % 60
                    Surface(
                        color = MaterialTheme.colorScheme.tertiaryContainer,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { navigateToTab(ROUTE_PROGRESS) }
                            .padding(horizontal = 16.dp, vertical = 8.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "${copy.focusTimerTitle}: ${session.subjectName}",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onTertiaryContainer
                            )
                            Text(
                                text = String.format("%02d:%02d", mins, secs),
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.primary
                            )
                        }
                    }
                }

                NavHost(
                    navController = navController,
                    startDestination = ROUTE_HOME,
                    modifier = Modifier.weight(1f)
                ) {
                    composable(ROUTE_HOME) {
                        HomeScreen(
                            copy = copy,
                            syllabusText = syllabusText,
                            attachment = attachment,
                            analysisState = analysisState,
                            summary = summary,
                            subjects = subjects,
                            onSyllabusTextChange = { viewModel.updateSyllabusText(it) },
                            onAttachImage = { viewModel.attachImage(it) },
                            onAttachDocument = { viewModel.attachDocument(context, it) },
                            onClearAttachment = { viewModel.clearAttachment() },
                            onAnalyseClick = { viewModel.analyseSyllabus(context) },
                            onNavigateToPlan = { navigateToTab(ROUTE_PLAN) }
                        )
                    }

                    composable(ROUTE_PLAN) {
                        PlanScreen(
                            copy = copy,
                            language = preferences.language,
                            preferences = preferences,
                            hasSubjects = subjects.isNotEmpty(),
                            tasks = tasks,
                            selectedDay = selectedDay,
                            planState = planState,
                            onSelectDay = { viewModel.selectDay(it) },
                            onGeneratePlan = { date, hours, time ->
                                viewModel.generateStudyPlan(date, hours, time)
                            },
                            onToggleTask = { viewModel.toggleTaskDone(it) },
                            onStartFocus = { task ->
                                viewModel.startFocusTimer(
                                    subject = task.subjectName,
                                    topic = task.topicTitle,
                                    durationMinutes = task.durationMinutes
                                )
                                navigateToTab(ROUTE_PROGRESS)
                            }
                        )
                    }

                    composable(ROUTE_ALARM) {
                        AlarmScreen(
                            copy = copy,
                            alarms = alarms,
                            subjects = subjects,
                            onAutoSuggest = { viewModel.autoSuggestAlarms(context) },
                            onAddCustomAlarm = { sub, topic, h, m, dur, brk ->
                                viewModel.addCustomAlarm(context, sub, topic, h, m, dur, brk)
                            },
                            onToggleAlarm = { alarm, enabled ->
                                viewModel.toggleAlarm(context, alarm, enabled)
                            },
                            onDeleteAlarm = { viewModel.deleteAlarm(context, it) },
                            onTestRing = { viewModel.triggerTestAlarm(it) }
                        )
                    }

                    composable(ROUTE_PROGRESS) {
                        ProgressScreen(
                            copy = copy,
                            subjects = subjects,
                            tasks = tasks,
                            focusSession = focusSession,
                            onTogglePauseFocus = { viewModel.toggleFocusPause() },
                            onFinishFocus = { viewModel.finishFocusSession() }
                        )
                    }
                }
            }
        }

        // Full-Screen Peaceful Alarm Ringing Overlay
        activeAlarm?.let { event ->
            BackHandler { viewModel.dismissActiveAlarm() }
            AlarmRingingOverlay(
                event = event,
                copy = copy,
                onSnooze = { viewModel.snoozeActiveAlarm(context) },
                onStartStudy = {
                    viewModel.startStudyFromActiveAlarm()
                    navigateToTab(ROUTE_PROGRESS)
                },
                onDismiss = { viewModel.dismissActiveAlarm() }
            )
        }
    }
}

@Composable
private fun LanguageToggleBar(
    selected: AppLanguage,
    onSelect: (AppLanguage) -> Unit
) {
    Row(
        modifier = Modifier
            .clip(RoundedCornerShape(20.dp))
            .background(MaterialTheme.colorScheme.surfaceVariant)
            .border(1.dp, MaterialTheme.colorScheme.outline, RoundedCornerShape(20.dp))
            .padding(3.dp),
        horizontalArrangement = Arrangement.spacedBy(2.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        AppLanguage.entries.forEach { lang ->
            val isSelected = lang == selected
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(16.dp))
                    .background(
                        if (isSelected) MaterialTheme.colorScheme.primary
                        else MaterialTheme.colorScheme.surfaceVariant
                    )
                    .clickable { onSelect(lang) }
                    .padding(horizontal = 9.dp, vertical = 6.dp)
                    .testTag("lang_toggle_${lang.name.lowercase()}"),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = lang.shortLabel,
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Medium,
                    color = if (isSelected) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface
                )
            }
        }
    }
}
