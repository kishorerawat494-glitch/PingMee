package com.pingmee.app.ui.theme

import android.os.Build
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import com.pingmee.app.R

private val Light=lightColorScheme(primary=Color(0xFF305CA9),secondary=Color(0xFF516478),surface=Color(0xFFF8F9FD),background=Color(0xFFF5F7FC))
private val Dark=darkColorScheme(primary=Color(0xFFAAC7FF),secondary=Color(0xFFB5C9E1),background=Color(0xFF141A25),surface=Color(0xFF1C2534))

// Bundled Fraunces matches the alarm screen headings. Android supplies fallback
// glyphs for scripts not in the font, while existing sp sizes stay scalable.
internal val PingMeeDisplayFont = FontFamily(Font(R.font.pingmee_fraunces_title, FontWeight.Bold))

private fun TextStyle.editorialHeading() = copy(
    fontFamily = PingMeeDisplayFont,
    fontWeight = FontWeight.Bold
)

private val PingMeeTypography = Typography().let { defaults ->
    defaults.copy(
        displayLarge = defaults.displayLarge.editorialHeading(),
        displayMedium = defaults.displayMedium.editorialHeading(),
        displaySmall = defaults.displaySmall.editorialHeading(),
        headlineLarge = defaults.headlineLarge.editorialHeading(),
        headlineMedium = defaults.headlineMedium.editorialHeading(),
        headlineSmall = defaults.headlineSmall.editorialHeading(),
        titleLarge = defaults.titleLarge.editorialHeading()
    )
}

@Composable fun PingMeeTheme(dark:Boolean,content:@Composable ()->Unit){
    val context=LocalContext.current
    val colors=if(Build.VERSION.SDK_INT>=31){if(dark)dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)}
        else if(dark)Dark else Light
    MaterialTheme(colorScheme=colors,typography=PingMeeTypography,content=content)
}
