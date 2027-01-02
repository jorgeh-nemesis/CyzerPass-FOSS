package com.cyzer.cyzerpass

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Text
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp

// Cyzer identity v3.0: Inter (see Fonts.kt) is the primary face for titles, body copy, buttons and
// labels. JetBrains Mono is reserved for sensitive credentials, hashes, counters and the
// "Cyzer Pass" wordmark - use MonoCredentialStyle (or this FontFamily directly) when
// rendering/editing passwords, verifiers or the wordmark, never for body text.
val JetBrainsMono = JetBrainsMonoFontFamily

private val AppSansSerif = InterFontFamily

// Apply to password/PIN fields, hashes, and other raw credential text.
val MonoCredentialStyle = TextStyle(fontFamily = JetBrainsMono)

/** Central palette so screens stop hardcoding hex literals. */
object CyzerColors {
    val Background = Color(0xFF111111)
    val Surface = Color(0xFF1A1A1A)
    val SurfaceElevated = Color(0xFF222222)
    val SurfaceHighlight = Color(0xFF2A2A2A)
    val Outline = Color(0xFF333333)
    // Cyzer brand palette (Identidade Visual v3): Signal is the accent,
    // Growth is the slightly deeper companion used for secondary text.
    val Accent = Color(0xFF00CF6A)
    val AccentSoft = Color(0x1500CF6A)
    val AccentBorder = Color(0x5000CF6A)
    val AccentTrack = Color(0x3000CF6A)
    val Growth = Color(0xFF06B051)
    val TextPrimary = Color(0xFFFFFFFF)
    val TextSecondary = Color(0xFFB0B0B0)
    val TextMuted = Color(0xFF8A8A8A)
    val Warning = Color(0xFFFFC857)
    val WarningSoft = Color(0x1AFFC857)
    val Danger = Color(0xFFFF6B6B)

    // Dark glass tokens, mirroring the Cyzer site's --cz-glass variables.
    val GlassCardFill = Color(0xD00E110F)
    val GlassBarFill = Color(0xC80F1210)
    val GlassSheetFill = Color(0xD80D100E)
    // More translucent fills used when real backdrop blur is live (API 31+), kept a
    // touch darker so the glass reads as sober and premium over the blurred content.
    val GlassCardFillBlurred = Color(0x990A0D0B)
    val GlassSheetFillBlurred = Color(0xA8080B09)
    val GlassHighlight = Color(0x33FFFFFF)
    // Secondary translucent layers for controls nested inside a glass surface.
    val GlassLayerFill = Color(0x12FFFFFF)
    val GlassLayerBorder = Color(0x1FFFFFFF)
    // Quiet frosted panels for vault/health/settings cards: translucent obsidian fill
    // with a nearly invisible sheen and hairline border so the green ambient blooms
    // show through softly instead of the card reading as an opaque slab.
    val GlassPanelFill = Color(0xA60B100D)
    val GlassPanelFillStrong = Color(0xBF0B100D)
    val GlassPanelSheenTop = Color(0x0DFFFFFF)
    val GlassPanelSheenMid = Color(0x03FFFFFF)
    val GlassPanelSheenBottom = Color(0x1A000000)
    val GlassPanelBorderTop = Color(0x26FFFFFF)
    val GlassPanelBorderMid = Color(0x12FFFFFF)
    val GlassPanelBorderBottom = Color(0x0AFFFFFF)
    val GlassPanelTopEdge = Color(0x1FFFFFFF)
    val AmbientGlow = Color(0x1700CF6A)
    val AmbientGlowSoft = Color(0x0F00CF6A)
    val PanelBloomPrimary = Color(0x2400CF6A)
    val PanelBloomPrimarySoft = Color(0x1200CF6A)
    val PanelBloomSecondary = Color(0x1A06B051)
    val PanelBloomSecondarySoft = Color(0x0D06B051)
    // Lock-screen blooms: slightly denser than the ambient glows so the Haze blur on
    // the unlock card has a visible frosted edge to diffuse.
    val LockBloomPrimary = Color(0x3800CF6A)
    val LockBloomPrimarySoft = Color(0x1A00CF6A)
    val LockBloomSecondary = Color(0x2E06B051)
    val LockBloomSecondarySoft = Color(0x1406B051)
}

// Standard surface tone used across cards, dialogs, and settings rows for
// consistent contrast against the near-black scaffold background.
val SurfaceTone = CyzerColors.SurfaceElevated

val CyzerShapes = Shapes(
    small = RoundedCornerShape(10.dp),
    medium = RoundedCornerShape(14.dp),
    large = RoundedCornerShape(20.dp)
)

val AppTypography = Typography(
    displayLarge = TextStyle(fontFamily = AppSansSerif),
    displayMedium = TextStyle(fontFamily = AppSansSerif),
    displaySmall = TextStyle(fontFamily = AppSansSerif),
    headlineLarge = TextStyle(fontFamily = AppSansSerif),
    headlineMedium = TextStyle(fontFamily = AppSansSerif),
    headlineSmall = TextStyle(fontFamily = AppSansSerif),
    titleLarge = TextStyle(fontFamily = AppSansSerif),
    titleMedium = TextStyle(fontFamily = AppSansSerif),
    titleSmall = TextStyle(fontFamily = AppSansSerif),
    bodyLarge = TextStyle(fontFamily = AppSansSerif),
    bodyMedium = TextStyle(fontFamily = AppSansSerif),
    bodySmall = TextStyle(fontFamily = AppSansSerif),
    labelLarge = TextStyle(fontFamily = AppSansSerif),
    labelMedium = TextStyle(fontFamily = AppSansSerif),
    labelSmall = TextStyle(fontFamily = AppSansSerif)
)

private val DarkColorScheme = darkColorScheme(
    primary = CyzerColors.Accent,
    onPrimary = Color.Black,
    primaryContainer = CyzerColors.Background,
    onPrimaryContainer = Color.White,
    secondary = CyzerColors.Growth,
    background = CyzerColors.Background,
    onBackground = CyzerColors.TextPrimary,
    surface = CyzerColors.SurfaceElevated,
    onSurface = CyzerColors.TextPrimary,
    surfaceVariant = CyzerColors.SurfaceHighlight,
    onSurfaceVariant = CyzerColors.TextSecondary,
    outline = CyzerColors.Outline,
    tertiary = CyzerColors.Warning,
    error = CyzerColors.Danger,
    onError = Color.Black
)

@Composable
fun CyzerPassTheme(
    content: @Composable () -> Unit
) {
    MaterialTheme(
        colorScheme = DarkColorScheme,
        typography = AppTypography,
        shapes = CyzerShapes,
        content = content
    )
}

/**
 * Four-segment strength bar. This is a visual hint only; Cyzer Pass does not
 * generate passwords.
 */
@Composable
fun PasswordStrengthIndicator(password: String, modifier: Modifier = Modifier) {
    val strength = PasswordStrengthMeter.evaluate(password)
    val activeSegments = when (strength) {
        PasswordStrength.WEAK -> 1
        PasswordStrength.FAIR -> 2
        PasswordStrength.GOOD -> 3
        PasswordStrength.STRONG -> 4
    }
    val targetColor = when (strength) {
        PasswordStrength.WEAK -> CyzerColors.Danger
        PasswordStrength.FAIR -> CyzerColors.Warning
        PasswordStrength.GOOD -> CyzerColors.Accent
        PasswordStrength.STRONG -> CyzerColors.Accent
    }
    val color by animateColorAsState(targetValue = targetColor, animationSpec = tween(220), label = "strengthColor")
    val labelRes = when (strength) {
        PasswordStrength.WEAK -> R.string.strength_weak
        PasswordStrength.FAIR -> R.string.strength_fair
        PasswordStrength.GOOD -> R.string.strength_good
        PasswordStrength.STRONG -> R.string.strength_strong
    }

    Column(modifier = modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            repeat(4) { index ->
                val filled = index < activeSegments
                val segmentColor = if (filled) color else CyzerColors.Outline
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .height(4.dp)
                        .clip(RoundedCornerShape(2.dp))
                        .background(segmentColor)
                )
            }
        }
        Spacer(modifier = Modifier.height(4.dp))
        Text(
            text = stringResource(R.string.strength_label, stringResource(labelRes)),
            color = color,
            style = MaterialTheme.typography.bodySmall
        )
    }
}
