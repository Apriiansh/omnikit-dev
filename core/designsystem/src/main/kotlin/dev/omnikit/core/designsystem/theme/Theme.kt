package dev.omnikit.core.designsystem.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider

private val LightColors =
    lightColorScheme(
        primary = IndigoPrimaryLight,
        onPrimary = OnIndigoPrimaryLight,
        primaryContainer = IndigoContainerLight,
        onPrimaryContainer = OnIndigoContainerLight,
        secondary = TealSecondaryLight,
        onSecondary = OnTealSecondaryLight,
        secondaryContainer = TealContainerLight,
        onSecondaryContainer = OnTealContainerLight,
        background = SurfaceLight,
        onBackground = OnSurfaceLight,
        surface = SurfaceLight,
        onSurface = OnSurfaceLight,
        surfaceVariant = SurfaceContainerLight,
        onSurfaceVariant = OnSurfaceVariantLight,
        outline = OutlineLight,
    )

private val DarkColors =
    darkColorScheme(
        primary = IndigoPrimaryDark,
        onPrimary = OnIndigoPrimaryDark,
        primaryContainer = IndigoContainerDark,
        onPrimaryContainer = OnIndigoContainerDark,
        secondary = TealSecondaryDark,
        onSecondary = OnTealSecondaryDark,
        secondaryContainer = TealContainerDark,
        onSecondaryContainer = OnTealContainerDark,
        background = SurfaceDark,
        onBackground = OnSurfaceDark,
        surface = SurfaceDark,
        onSurface = OnSurfaceDark,
        surfaceVariant = SurfaceContainerDark,
        onSurfaceVariant = OnSurfaceVariantDark,
        outline = OutlineDark,
    )

@Composable
fun OmniKitTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    content: @Composable () -> Unit,
) {
    val colorScheme = if (darkTheme) DarkColors else LightColors

    CompositionLocalProvider(LocalOmniSpacing provides OmniSpacing()) {
        MaterialTheme(
            colorScheme = colorScheme,
            typography = OmniTypography,
            content = content,
        )
    }
}
