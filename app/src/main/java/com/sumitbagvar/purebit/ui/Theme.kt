package com.sumitbagvar.purebit.ui

import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import com.sumitbagvar.purebit.R

object Tone {
    val Ground = Color(0xFF0D1A1F)
    val Raised = Color(0xFF15262C)
    val Lifted = Color(0xFF1E343B)
    val Line = Color(0xFF2B454D)
    val Cream = Color(0xFFF3ECDD)
    val Mist = Color(0xFFA3B6B8)
    val Brass = Color(0xFFEAB65C)
    val Teal = Color(0xFF74C5CB)
    val Coral = Color(0xFFF09A80)
    val Ink = Color(0xFF1C1508)
}

private val Anek = FontFamily(
    Font(R.font.anek_regular, FontWeight.Normal),
    Font(R.font.anek_medium, FontWeight.Medium),
    Font(R.font.anek_bold, FontWeight.Bold)
)

object Type {
    val Hero = TextStyle(fontFamily = Anek, fontWeight = FontWeight.Bold, fontSize = 30.sp, lineHeight = 38.sp)
    val Title = TextStyle(fontFamily = Anek, fontWeight = FontWeight.Bold, fontSize = 21.sp, lineHeight = 28.sp)
    val Item = TextStyle(fontFamily = Anek, fontWeight = FontWeight.Medium, fontSize = 17.sp, lineHeight = 24.sp)
    val Body = TextStyle(fontFamily = Anek, fontSize = 16.sp, lineHeight = 24.sp)
    val Small = TextStyle(fontFamily = Anek, fontSize = 14.sp, lineHeight = 20.sp)
    val Digits = TextStyle(fontFamily = Anek, fontWeight = FontWeight.Medium, fontSize = 14.sp, fontFeatureSettings = "tnum")
}

@Composable
fun PureBitTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = darkColorScheme(
            primary = Tone.Brass, onPrimary = Tone.Ink, secondary = Tone.Teal,
            background = Tone.Ground, onBackground = Tone.Cream,
            surface = Tone.Raised, onSurface = Tone.Cream, onSurfaceVariant = Tone.Mist,
            surfaceContainer = Tone.Raised, surfaceContainerHigh = Tone.Raised, surfaceContainerLow = Tone.Raised,
            outline = Tone.Line, outlineVariant = Tone.Line, error = Tone.Coral
        ),
        typography = Typography(
            bodyLarge = Type.Body, bodyMedium = Type.Body, bodySmall = Type.Small,
            labelLarge = Type.Item, titleMedium = Type.Item, titleLarge = Type.Title, headlineSmall = Type.Title
        )
    ) {
        CompositionLocalProvider(LocalTextStyle provides Type.Body, LocalContentColor provides Tone.Cream, content = content)
    }
}
