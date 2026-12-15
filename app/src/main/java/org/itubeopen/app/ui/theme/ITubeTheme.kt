package org.itubeopen.app.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp

object ITubeColors {
    val AppBlue = Color(0xFF007AFF)
    val AppBlueNotCachedActive = Color(0xFF0063CE)
    val EqualizerBlue = Color(0xFF294DCA)
    val HdProgressRed = Color(0xFFF72400)
    val CachedRed = Color(0xFFFF0000)

    val LightBackground = Color(0xFFFFFFFF)
    val LightBottomBar = Color(0xFFF5F5F5)
    val LightRowPressed = Color(0xFFF4F4F4)
    val LightDivider = Color(0xFFE0E0E0)
    val PrimaryText = Color(0xFF212121)
    val SecondaryText = Color(0xFF838383)
    val MetaText = Color(0xFF6D6D6D)
    val InactiveTabIcon = Color(0xFF757575)

    val PlayerBlack = Color(0xFF000000)
    val PlayerControlRowBg = Color(0xFF424242)
    val PlayerListBg = Color(0xFF1E1E1E)
    val PlayerActiveRowBg = Color(0xFF2A2A2A)
    val PlayerCachedText = Color(0xFFFFFFFF)
    val PlayerUncachedText = Color(0xFFCECECE)
    val PlayerDivider = Color(0xFF2D2D2D)

    val SeekbarBg = Color(0xFF272727)
    val SeekbarBuffered = Color(0xFFFB7537)

    val StoryRingStart = Color(0xFFC537EE)
    val StoryRingEnd = Color(0xFFFF9A20)
}

private val ITubeLightScheme = lightColorScheme(
    primary = ITubeColors.AppBlue,
    onPrimary = Color.White,
    background = ITubeColors.LightBackground,
    surface = ITubeColors.LightBackground,
    onBackground = ITubeColors.PrimaryText,
    onSurface = ITubeColors.PrimaryText
)

private val ITubeTypography = Typography(
    titleLarge = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Light,
        fontSize = 18.sp
    ),
    titleMedium = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Bold,
        fontSize = 16.sp
    ),
    bodyMedium = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Light,
        fontSize = 14.sp
    ),
    bodySmall = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Light,
        fontSize = 12.sp
    )
)

@Composable
fun ITubeTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = ITubeLightScheme,
        typography = ITubeTypography,
        content = content
    )
}
