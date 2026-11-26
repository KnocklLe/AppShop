package fr.monbudgetcourses.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import fr.monbudgetcourses.data.settings.ThemeMode
import fr.monbudgetcourses.domain.budget.BudgetLevel

// Palette de marque : vert foncé, vert clair, blanc.
val Green950 = Color(0xFF052E16)
val Green900 = Color(0xFF0F3D22)
val Green800 = Color(0xFF14532D)
val Green700 = Color(0xFF166534)
val Green600 = Color(0xFF16A34A)
val Green500 = Color(0xFF22C55E)
val Green400 = Color(0xFF4ADE80)
val Green300 = Color(0xFF86EFAC)
val Green200 = Color(0xFFBBF7D0)
val Green100 = Color(0xFFDCFCE7)
val Green50 = Color(0xFFF0FDF4)

private val LightColors = lightColorScheme(
    primary = Green800,
    onPrimary = Color.White,
    primaryContainer = Green100,
    onPrimaryContainer = Green950,
    inversePrimary = Green400,
    secondary = Green600,
    onSecondary = Color.White,
    secondaryContainer = Color(0xFFD3F3DE),
    onSecondaryContainer = Color(0xFF0B3B1E),
    tertiary = Color(0xFF0F766E),
    onTertiary = Color.White,
    tertiaryContainer = Color(0xFFCCF5EE),
    onTertiaryContainer = Color(0xFF053B36),
    background = Color(0xFFF5F9F6),
    onBackground = Color(0xFF111A14),
    surface = Color(0xFFF5F9F6),
    onSurface = Color(0xFF111A14),
    surfaceVariant = Color(0xFFE2EAE4),
    onSurfaceVariant = Color(0xFF46544B),
    surfaceTint = Green800,
    surfaceContainerLowest = Color.White,
    surfaceContainerLow = Color(0xFFFBFDFB),
    surfaceContainer = Color(0xFFEEF4F0),
    surfaceContainerHigh = Color(0xFFE8EFEA),
    surfaceContainerHighest = Color(0xFFE1E9E3),
    surfaceBright = Color.White,
    surfaceDim = Color(0xFFDCE4DE),
    outline = Color(0xFF76847B),
    outlineVariant = Color(0xFFCAD5CD),
    error = Color(0xFFDC2626),
    onError = Color.White,
    errorContainer = Color(0xFFFEE2E2),
    onErrorContainer = Color(0xFF7F1D1D),
    inverseSurface = Color(0xFF223028),
    inverseOnSurface = Color(0xFFEAF2EC),
    scrim = Color.Black,
)

private val DarkColors = darkColorScheme(
    primary = Green400,
    onPrimary = Color(0xFF00391C),
    primaryContainer = Color(0xFF17532F),
    onPrimaryContainer = Green100,
    inversePrimary = Green800,
    secondary = Green300,
    onSecondary = Color(0xFF003919),
    secondaryContainer = Color(0xFF1E3B2A),
    onSecondaryContainer = Color(0xFFCDEFD8),
    tertiary = Color(0xFF5EEAD4),
    onTertiary = Color(0xFF003731),
    tertiaryContainer = Color(0xFF134E48),
    onTertiaryContainer = Color(0xFFCCFBF1),
    background = Color(0xFF0A110D),
    onBackground = Color(0xFFE1EAE4),
    surface = Color(0xFF0A110D),
    onSurface = Color(0xFFE1EAE4),
    surfaceVariant = Color(0xFF26322B),
    onSurfaceVariant = Color(0xFFA9B9AF),
    surfaceTint = Green400,
    surfaceContainerLowest = Color(0xFF060B08),
    surfaceContainerLow = Color(0xFF111A15),
    surfaceContainer = Color(0xFF141E18),
    surfaceContainerHigh = Color(0xFF1A251F),
    surfaceContainerHighest = Color(0xFF212D26),
    surfaceBright = Color(0xFF2A3730),
    surfaceDim = Color(0xFF0A110D),
    outline = Color(0xFF7D8C83),
    outlineVariant = Color(0xFF34423A),
    error = Color(0xFFF87171),
    onError = Color(0xFF450A0A),
    errorContainer = Color(0xFF7F1D1D),
    onErrorContainer = Color(0xFFFEE2E2),
    inverseSurface = Color(0xFFE1EAE4),
    inverseOnSurface = Color(0xFF1B241F),
    scrim = Color.Black,
)

/** Couleurs des états de budget : vert maîtrisé, orange 80 %, rouge dépassé. */
@Immutable
data class StatusColors(
    val ok: Color,
    val okContainer: Color,
    val warning: Color,
    val warningContainer: Color,
    val exceeded: Color,
    val exceededContainer: Color,
    val neutral: Color,
    /** Fond des cartes principales. */
    val card: Color,
    val heroStart: Color,
    val heroEnd: Color,
) {
    fun forLevel(level: BudgetLevel): Color = when (level) {
        BudgetLevel.OK -> ok
        BudgetLevel.WARNING -> warning
        BudgetLevel.EXCEEDED -> exceeded
        BudgetLevel.NONE -> neutral
    }

    fun containerFor(level: BudgetLevel): Color = when (level) {
        BudgetLevel.OK -> okContainer
        BudgetLevel.WARNING -> warningContainer
        BudgetLevel.EXCEEDED -> exceededContainer
        BudgetLevel.NONE -> okContainer
    }
}

private val LightStatus = StatusColors(
    ok = Color(0xFF16A34A), okContainer = Color(0xFFDCFCE7),
    warning = Color(0xFFEA8A00), warningContainer = Color(0xFFFFEDD5),
    exceeded = Color(0xFFDC2626), exceededContainer = Color(0xFFFEE2E2),
    neutral = Color(0xFF94A39A), card = Color.White,
    heroStart = Color(0xFF14532D), heroEnd = Color(0xFF1F7A45),
)

private val DarkStatus = StatusColors(
    ok = Color(0xFF4ADE80), okContainer = Color(0xFF173A26),
    warning = Color(0xFFFBBF24), warningContainer = Color(0xFF3D2C0A),
    exceeded = Color(0xFFF87171), exceededContainer = Color(0xFF451A1A),
    neutral = Color(0xFF6B7B71), card = Color(0xFF141E18),
    heroStart = Color(0xFF123F25), heroEnd = Color(0xFF1B5E37),
)

val LocalStatusColors = staticCompositionLocalOf { LightStatus }

private val AppShapes = Shapes(
    extraSmall = RoundedCornerShape(8.dp),
    small = RoundedCornerShape(12.dp),
    medium = RoundedCornerShape(18.dp),
    large = RoundedCornerShape(24.dp),
    extraLarge = RoundedCornerShape(32.dp),
)

private fun appTypography(): Typography {
    val base = Typography()
    val tnum = "tnum"
    return base.copy(
        displayLarge = base.displayLarge.copy(fontWeight = FontWeight.Bold, fontFeatureSettings = tnum),
        displayMedium = base.displayMedium.copy(fontWeight = FontWeight.Bold, fontFeatureSettings = tnum, letterSpacing = (-0.5).sp),
        displaySmall = base.displaySmall.copy(fontWeight = FontWeight.Bold, fontFeatureSettings = tnum, letterSpacing = (-0.5).sp),
        headlineLarge = base.headlineLarge.copy(fontWeight = FontWeight.Bold),
        headlineMedium = base.headlineMedium.copy(fontWeight = FontWeight.Bold, fontFeatureSettings = tnum),
        headlineSmall = base.headlineSmall.copy(fontWeight = FontWeight.SemiBold, fontFeatureSettings = tnum),
        titleLarge = base.titleLarge.copy(fontWeight = FontWeight.SemiBold),
        titleMedium = base.titleMedium.copy(fontWeight = FontWeight.SemiBold, fontFeatureSettings = tnum),
        titleSmall = base.titleSmall.copy(fontWeight = FontWeight.SemiBold),
        labelLarge = base.labelLarge.copy(fontWeight = FontWeight.SemiBold),
        bodyLarge = base.bodyLarge.copy(fontFeatureSettings = tnum),
        bodyMedium = base.bodyMedium.copy(fontFeatureSettings = tnum),
    )
}

private val AppTypography = appTypography()

val MoneyStyle: TextStyle @Composable get() = MaterialTheme.typography.titleMedium.copy(fontFeatureSettings = "tnum")

@Composable
fun isAppInDarkTheme(mode: ThemeMode): Boolean = when (mode) {
    ThemeMode.SYSTEM -> isSystemInDarkTheme()
    ThemeMode.LIGHT -> false
    ThemeMode.DARK -> true
}

@Composable
fun MonBudgetTheme(dark: Boolean, content: @Composable () -> Unit) {
    val colors: ColorScheme = if (dark) DarkColors else LightColors
    CompositionLocalProvider(LocalStatusColors provides if (dark) DarkStatus else LightStatus) {
        MaterialTheme(colorScheme = colors, typography = AppTypography, shapes = AppShapes, content = content)
    }
}
