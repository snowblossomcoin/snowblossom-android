package org.snowblossom.android.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

// IceLeaf-inspired icy blue / periwinkle palette
private val IcePrimaryLight = Color(0xFF3A4FA8)
private val IceOnPrimaryLight = Color(0xFFFFFFFF)
private val IcePrimaryContainerLight = Color(0xFFDBE1FF)
private val IceOnPrimaryContainerLight = Color(0xFF00164E)
private val IceSecondaryLight = Color(0xFF565E71)
private val IceSecondaryContainerLight = Color(0xFFDAE2F9)
private val IceBackgroundLight = Color(0xFFF6F7FC)
private val IceSurfaceLight = Color(0xFFFFFFFF)
private val IceSurfaceVariantLight = Color(0xFFE6E9F5)

private val IcePrimaryDark = Color(0xFFB5C4FF)
private val IceOnPrimaryDark = Color(0xFF062578)
private val IcePrimaryContainerDark = Color(0xFF21378F)
private val IceOnPrimaryContainerDark = Color(0xFFDBE1FF)
private val IceSecondaryDark = Color(0xFFBEC6DC)
private val IceSecondaryContainerDark = Color(0xFF3E4759)
private val IceBackgroundDark = Color(0xFF11131C)
private val IceSurfaceDark = Color(0xFF181B26)
private val IceSurfaceVariantDark = Color(0xFF252A3B)

private val LightColors = lightColorScheme(
    primary = IcePrimaryLight,
    onPrimary = IceOnPrimaryLight,
    primaryContainer = IcePrimaryContainerLight,
    onPrimaryContainer = IceOnPrimaryContainerLight,
    secondary = IceSecondaryLight,
    secondaryContainer = IceSecondaryContainerLight,
    background = IceBackgroundLight,
    surface = IceSurfaceLight,
    surfaceVariant = IceSurfaceVariantLight,
)

private val DarkColors = darkColorScheme(
    primary = IcePrimaryDark,
    onPrimary = IceOnPrimaryDark,
    primaryContainer = IcePrimaryContainerDark,
    onPrimaryContainer = IceOnPrimaryContainerDark,
    secondary = IceSecondaryDark,
    secondaryContainer = IceSecondaryContainerDark,
    background = IceBackgroundDark,
    surface = IceSurfaceDark,
    surfaceVariant = IceSurfaceVariantDark,
)

@Composable
fun SnowBlossomTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    content: @Composable () -> Unit,
) {
    MaterialTheme(
        colorScheme = if (darkTheme) DarkColors else LightColors,
        content = content,
    )
}
