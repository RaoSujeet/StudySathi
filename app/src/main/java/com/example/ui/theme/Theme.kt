package com.example.ui.theme

import android.app.Activity
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.dp
import androidx.core.view.WindowCompat

@Immutable
data class StudyExtraColors(
    val priorityHighBg: Color,
    val priorityHighText: Color,
    val priorityMediumBg: Color,
    val priorityMediumText: Color,
    val priorityLowBg: Color,
    val priorityLowText: Color,
    val mockTestBg: Color,
    val mockTestText: Color,
    val revisionBg: Color,
    val revisionText: Color
)

private val LightExtraColors = StudyExtraColors(
    priorityHighBg = PriorityHighBg,
    priorityHighText = PriorityHighText,
    priorityMediumBg = PriorityMediumBg,
    priorityMediumText = PriorityMediumText,
    priorityLowBg = PriorityLowBg,
    priorityLowText = PriorityLowText,
    mockTestBg = MockTestBg,
    mockTestText = MockTestText,
    revisionBg = RevisionBg,
    revisionText = RevisionText
)

private val DarkExtraColors = StudyExtraColors(
    priorityHighBg = NightPriorityHighBg,
    priorityHighText = NightPriorityHighText,
    priorityMediumBg = NightPriorityMediumBg,
    priorityMediumText = NightPriorityMediumText,
    priorityLowBg = NightPriorityLowBg,
    priorityLowText = NightPriorityLowText,
    mockTestBg = NightMockTestBg,
    mockTestText = NightMockTestText,
    revisionBg = NightRevisionBg,
    revisionText = NightRevisionText
)

val LocalStudyColors = staticCompositionLocalOf { LightExtraColors }

private val PeacefulLightColorScheme = lightColorScheme(
    primary = DeepSageGreen,
    onPrimary = Color.White,
    primaryContainer = SageTintContainer,
    onPrimaryContainer = DeepSageGreen,
    secondary = CalmSageGreen,
    onSecondary = Color.White,
    secondaryContainer = SoftPeach,
    onSecondaryContainer = WarmPeachDeep,
    tertiary = SoftPeach,
    onTertiary = WarmPeachDeep,
    tertiaryContainer = SoftPeachLight,
    onTertiaryContainer = WarmPeachDeep,
    background = SoftOffWhite,
    onBackground = DarkSlate,
    surface = WarmCreamCard,
    onSurface = DarkSlate,
    surfaceVariant = SoftSandSurface,
    onSurfaceVariant = MutedSlate,
    outline = SubtleOutline,
    outlineVariant = SubtleOutline,
    error = PriorityHighText,
    onError = Color.White,
    errorContainer = PriorityHighBg,
    onErrorContainer = PriorityHighText
)

private val PeacefulDarkColorScheme = darkColorScheme(
    primary = NightSagePrimary,
    onPrimary = NightOnSagePrimary,
    primaryContainer = NightSageContainer,
    onPrimaryContainer = NightOnSageContainer,
    secondary = CalmSageGreen,
    onSecondary = NightOnSagePrimary,
    secondaryContainer = NightPeach,
    onSecondaryContainer = NightOnSagePrimary,
    tertiary = NightPeach,
    onTertiary = NightOnSagePrimary,
    tertiaryContainer = NightPeachContainer,
    onTertiaryContainer = NightOnPeachContainer,
    background = NightForestBg,
    onBackground = NightTextPrimary,
    surface = NightCardSurface,
    onSurface = NightTextPrimary,
    surfaceVariant = NightSandSurface,
    onSurfaceVariant = NightTextMuted,
    outline = NightOutline,
    outlineVariant = NightOutline,
    error = NightPriorityHighText,
    onError = NightOnSagePrimary,
    errorContainer = NightPriorityHighBg,
    onErrorContainer = NightPriorityHighText
)

val StudySathiShapes = Shapes(
    small = RoundedCornerShape(10.dp),
    medium = RoundedCornerShape(16.dp),
    large = RoundedCornerShape(20.dp),
    extraLarge = RoundedCornerShape(24.dp)
)

@Composable
fun StudySathiTheme(
    darkTheme: Boolean = false,
    content: @Composable () -> Unit
) {
    val colorScheme = if (darkTheme) PeacefulDarkColorScheme else PeacefulLightColorScheme
    val extraColors = if (darkTheme) DarkExtraColors else LightExtraColors

    val view = LocalView.current
    if (!view.isInEditMode) {
        SideEffect {
            val window = (view.context as? Activity)?.window
            if (window != null) {
                val controller = WindowCompat.getInsetsController(window, view)
                controller.isAppearanceLightStatusBars = !darkTheme
                controller.isAppearanceLightNavigationBars = !darkTheme
            }
        }
    }

    CompositionLocalProvider(LocalStudyColors provides extraColors) {
        MaterialTheme(
            colorScheme = colorScheme,
            typography = StudySathiTypography,
            shapes = StudySathiShapes,
            content = content
        )
    }
}
