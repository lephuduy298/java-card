package vn.transport.mobile.ui

import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp

val Navy = Color(0xFF102F41)
val Teal = Color(0xFF007E79)
val Mint = Color(0xFFA6E0D4)
val Background = Color(0xFFF5F8F9)
val Muted = Color(0xFF647B88)
val Line = Color(0xFFE0E9ED)
val Warm = Color(0xFFFFF2D8)

@Composable fun TransitTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = lightColorScheme(primary = Teal, onPrimary = Color.White, primaryContainer = Color(0xFFE4F3EF), onPrimaryContainer = Teal,
            secondary = Navy, secondaryContainer = Color(0xFFE2F1EC), onSecondaryContainer = Teal, surfaceTint = Teal,
            background = Background, surface = Color.White, onSurface = Navy, onBackground = Navy, onSurfaceVariant = Muted,
            surfaceVariant = Color(0xFFF0F5F6), outlineVariant = Line, outline = Color(0xFFB0C3CB), error = Color(0xFFA13636)),
        typography = Typography(
            headlineLarge = TextStyle(fontFamily = FontFamily.SansSerif, fontWeight = FontWeight.Bold, fontSize = 30.sp, lineHeight = 38.sp),
            headlineMedium = TextStyle(fontWeight = FontWeight.Bold, fontSize = 25.sp, lineHeight = 32.sp),
            titleLarge = TextStyle(fontWeight = FontWeight.SemiBold, fontSize = 20.sp, lineHeight = 28.sp),
            titleMedium = TextStyle(fontWeight = FontWeight.SemiBold, fontSize = 16.sp, lineHeight = 24.sp),
            bodyLarge = TextStyle(fontSize = 15.sp, lineHeight = 24.sp), bodyMedium = TextStyle(fontSize = 14.sp, lineHeight = 22.sp),
            bodySmall = TextStyle(fontSize = 12.sp, lineHeight = 18.sp), labelLarge = TextStyle(fontWeight = FontWeight.SemiBold, fontSize = 14.sp, lineHeight = 20.sp)
        ), content = content
    )
}
