package com.abrogani.cloudstream.settings.theme

import android.content.res.AssetManager
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import com.flixclusive.core.util.log.warnLog

internal object CloudStreamColors {
    val Primary = Color(0xFF3D50FA)
    val Background = Color(0xFF111111)
    val Surface = Color(0xFF1C1C20)
    val Bar = Color(0xFF2B2C30)
    val Field = Color(0xFF303135)
    val Text = Color(0xFFE9EAEE)
    val Muted = Color(0xFF9BA0A4)
    val Alert = Color(0xFFFF6F63)
    val Warning = Color(0xFFFF9800)
    val Good = Color(0xFF48E484)
    val Tint = Color(0xFFBEC8FF)
}

internal object CloudStreamFonts {
    @Volatile
    var family: FontFamily = FontFamily.Default
        private set

    fun load(assets: AssetManager?) {
        if (assets == null || family != FontFamily.Default) return

        val weights = mapOf(
            "fonts/productsans_regular.ttf" to FontWeight.Normal,
            "fonts/productsans_medium.ttf" to FontWeight.Medium,
            "fonts/productsans_bold.ttf" to FontWeight.Bold,
        )
        runCatching {
            weights.keys.forEach { assets.open(it).close() }
            family = FontFamily(weights.map { (path, weight) -> Font(path, assets, weight) })
        }.onFailure { warnLog("[CloudStream] Could not load the font: $it") }
    }
}

@Composable
internal fun CloudStreamTheme(content: @Composable () -> Unit) {
    MaterialTheme(colorScheme = colors, typography = typography(CloudStreamFonts.family)) {
        CompositionLocalProvider(
            LocalContentColor provides CloudStreamColors.Text,
            LocalResources provides LocalContext.current.resources,
            content = content,
        )
    }
}

private val colors = darkColorScheme(
    primary = CloudStreamColors.Primary,
    onPrimary = Color.White,
    secondary = CloudStreamColors.Primary,
    background = CloudStreamColors.Background,
    onBackground = CloudStreamColors.Text,
    surface = CloudStreamColors.Surface,
    onSurface = CloudStreamColors.Text,
    onSurfaceVariant = CloudStreamColors.Muted,
    surfaceContainerLow = CloudStreamColors.Surface,
    surfaceContainerHigh = CloudStreamColors.Bar,
    error = CloudStreamColors.Alert,
)

private fun typography(family: FontFamily): Typography {
    fun TextStyle.themed() = copy(fontFamily = family)
    val base = Typography()

    return Typography(
        headlineSmall = base.headlineSmall.themed(),
        titleLarge = base.titleLarge.themed(),
        titleMedium = base.titleMedium.themed(),
        titleSmall = base.titleSmall.themed(),
        bodyLarge = base.bodyLarge.themed(),
        bodyMedium = base.bodyMedium.themed(),
        bodySmall = base.bodySmall.themed(),
        labelLarge = base.labelLarge.themed(),
        labelMedium = base.labelMedium.themed(),
        labelSmall = base.labelSmall.themed(),
    )
}
