package dev.omnikit.core.designsystem.theme

import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color

// Graphite neutral ramp (light)
val NeutralBgLight = Color(0xFFF7F7F8)
val NeutralSurfaceLight = Color(0xFFFFFFFF)
val NeutralSurfaceRaisedLight = Color(0xFFF0F1F4)
val NeutralTextPrimaryLight = Color(0xFF141519)
val NeutralTextSecondaryLight = Color(0xFF4B4E57)
val NeutralTextMutedLight = Color(0xFF717582)
val NeutralHairlineLight = Color(0x14141519)

// Graphite neutral ramp (dark)
val NeutralBgDark = Color(0xFF101114)
val NeutralSurfaceDark = Color(0xFF17181D)
val NeutralSurfaceRaisedDark = Color(0xFF20222A)
val NeutralTextPrimaryDark = Color(0xFFF2F3F6)
val NeutralTextSecondaryDark = Color(0xFFA7AAB4)
val NeutralTextMutedDark = Color(0xFF727684)
val NeutralHairlineDark = Color(0x1AF2F3F6)

// Single cobalt-slate accent
val AccentLight = Color(0xFF1D4ED8)
val OnAccentLight = Color(0xFFFFFFFF)
val AccentContainerLight = Color(0xFFE8EEFF)
val OnAccentContainerLight = Color(0xFF102A7A)

val AccentDark = Color(0xFFF2F3F6)
val OnAccentDark = Color(0xFF101114)
val AccentContainerDark = Color(0xFF1F2B4D)
val OnAccentContainerDark = Color(0xFF93B4FF)

// Semantic colors (toned down to fit the neutral ramp)
val SemanticSuccessLight = Color(0xFF157347)
val SemanticWarningLight = Color(0xFFB45309)
val SemanticErrorLight = Color(0xFFB91C1C)

val SemanticSuccessDark = Color(0xFF4ADE80)
val SemanticWarningDark = Color(0xFFFBBF24)
val SemanticErrorDark = Color(0xFFF87171)

@Immutable
data class OmniExtendedColors(
    val textMuted: Color,
    val hairline: Color,
    val surfaceRaised: Color,
    val accentHighlight: Color,
    val success: Color,
    val warning: Color,
    val error: Color,
)

val LightExtendedColors =
    OmniExtendedColors(
        textMuted = NeutralTextMutedLight,
        hairline = NeutralHairlineLight,
        surfaceRaised = NeutralSurfaceRaisedLight,
        accentHighlight = AccentLight,
        success = SemanticSuccessLight,
        warning = SemanticWarningLight,
        error = SemanticErrorLight,
    )

val DarkExtendedColors =
    OmniExtendedColors(
        textMuted = NeutralTextMutedDark,
        hairline = NeutralHairlineDark,
        surfaceRaised = NeutralSurfaceRaisedDark,
        accentHighlight = Color(0xFF60A5FA),
        success = SemanticSuccessDark,
        warning = SemanticWarningDark,
        error = SemanticErrorDark,
    )

val LocalOmniColors = staticCompositionLocalOf { LightExtendedColors }
