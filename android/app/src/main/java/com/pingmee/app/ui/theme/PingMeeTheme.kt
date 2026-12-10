package com.pingmee.app.ui.theme

import android.os.Build
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext

private val Light=lightColorScheme(primary=Color(0xFF305CA9),secondary=Color(0xFF516478),surface=Color(0xFFF8F9FD),background=Color(0xFFF5F7FC))
private val Dark=darkColorScheme(primary=Color(0xFFAAC7FF),secondary=Color(0xFFB5C9E1),background=Color(0xFF141A25),surface=Color(0xFF1C2534))

@Composable fun PingMeeTheme(dark:Boolean,content:@Composable ()->Unit){
    val context=LocalContext.current
    val colors=if(Build.VERSION.SDK_INT>=31){if(dark)dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)}
        else if(dark)Dark else Light
    MaterialTheme(colorScheme=colors,content=content)
}
