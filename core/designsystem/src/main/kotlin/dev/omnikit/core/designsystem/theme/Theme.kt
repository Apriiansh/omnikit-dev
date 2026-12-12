package dev.omnikit.core.designsystem.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider

private val LightColors =
    lightColorScheme(
        primary = AccentLight,
        onPrimary = OnAccentLight,
        primaryContainer = AccentContainerLight,
        onPrimaryContainer = OnAccentContainerLight,
        secondary = NeutralTextSecondaryLight,
        onSecondary = NeutralSurfaceLight,
        secondaryContainer = NeutralSurfaceRaisedLight,
        onSecondaryContainer = NeutralTextPrimaryLight,
        background = NeutralBgLight,
        onBackground = NeutralTextPrimaryLight,
        surface = NeutralSurfaceLight,
        onSurface = NeutralTextPrimaryLight,
        surfaceVariant = NeutralSurfaceRaisedLight,
        onSurfaceVariant = NeutralTextSecondaryLight,
        outline = NeutralHairlineLight,
        error = SemanticErrorLight,
    )

private val DarkColors =
    darkColorScheme(
        primary = AccentDark,
        onPrimary = OnAccentDark,
        primaryContainer = AccentContainerDark,
        onPrimaryContainer = OnAccentContainerDark,
        secondary = NeutralTextSecondaryDark,
        onSecondary = NeutralBgDark,
        secondaryContainer = NeutralSurfaceRaisedDark,
        onSecondaryContainer = NeutralTextPrimaryDark,
        background = NeutralBgDark,
        onBackground = NeutralTextPrimaryDark,
        surface = NeutralSurfaceDark,
        onSurface = NeutralTextPrimaryDark,
        surfaceVariant = NeutralSurfaceRaisedDark,
        onSurfaceVariant = NeutralTextSecondaryDark,
        outline = NeutralHairlineDark,
        error = SemanticErrorDark,
    )

@Composable
fun OmniKitTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    content: @Composable () -> Unit,
) {
    val colorScheme = if (darkTheme) DarkColors else LightColors
    val extendedColors = if (darkTheme) DarkExtendedColors else LightExtendedColors

    CompositionLocalProvider(
        LocalOmniSpacing provides OmniSpacing(),
        LocalOmniColors provides extendedColors,
    ) {
        MaterialTheme(
            colorScheme = colorScheme,
            typography = OmniTypography,
            content = content,
        )
    }
}
