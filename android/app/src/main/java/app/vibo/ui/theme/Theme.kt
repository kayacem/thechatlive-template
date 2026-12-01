package app.vibo.ui.theme

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.vibo.BuildConfig
import app.vibo.R

val ViboBg = Color(BuildConfig.COLOR_BACKGROUND)
val ViboCard = Color(BuildConfig.COLOR_CARD)
val ViboCardAlt = Color(BuildConfig.COLOR_CARD_ALT)
val ViboStroke = Color.White.copy(alpha = 0.08f)
val ViboViolet = Color(BuildConfig.COLOR_PRIMARY)
val ViboCoral = Color(BuildConfig.COLOR_ACCENT)
val ViboText = Color(0xFFF4F6FB)
val ViboMuted = Color(0xFF9AA3B8)
val ViboDim = Color(0xFF6E7890)
val ViboGreen = Color(0xFF3DDC97)
val ViboGold = Color(0xFFF6C453)
val ViboBlue = Color(0xFF60A5FA)

val ViboFont = FontFamily(
    Font(R.font.inter_regular, FontWeight.Normal),
    Font(R.font.inter_medium, FontWeight.Medium),
    Font(R.font.inter_semibold, FontWeight.SemiBold),
    Font(R.font.inter_bold, FontWeight.Bold),
)

val ViboGradient = Brush.horizontalGradient(
    listOf(ViboViolet, Color(BuildConfig.COLOR_GRADIENT_MID), ViboCoral),
)

val ViboGradientVertical = Brush.linearGradient(
    colors = listOf(ViboViolet, Color(BuildConfig.COLOR_GRADIENT_MID_ALT), ViboCoral),
    start = Offset(0f, 0f),
    end = Offset(900f, 600f),
)

fun Modifier.glass(radius: Int = 24): Modifier {
    val shape = RoundedCornerShape(radius.dp)
    return this
        .clip(shape)
        .background(ViboCard.copy(alpha = 0.94f))
        .border(1.dp, ViboStroke, shape)
}

@Composable
fun ViboTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = darkColorScheme(
            background = ViboBg,
            surface = ViboCard,
            primary = ViboViolet,
            secondary = ViboCoral,
            onBackground = ViboText,
            onSurface = ViboText,
        ),
        typography = Typography(
            bodyLarge = TextStyle(fontFamily = ViboFont, fontSize = 16.sp, color = ViboText),
            bodyMedium = TextStyle(fontFamily = ViboFont, fontSize = 14.sp, color = ViboText),
            titleLarge = TextStyle(fontFamily = ViboFont, fontSize = 22.sp, fontWeight = FontWeight.SemiBold),
            labelLarge = TextStyle(fontFamily = ViboFont, fontSize = 14.sp, fontWeight = FontWeight.Medium),
        ),
        content = content,
    )
}

@Composable
fun ViboBackdrop(host: Boolean = false, content: @Composable () -> Unit) {
    Box(Modifier.fillMaxSize().background(if (host) Color(0xFF140E0A) else ViboBg)) {
        Box(
            Modifier
                .fillMaxWidth()
                .height(if (host) 420.dp else 320.dp)
                .background(
                    Brush.radialGradient(
                        colors = if (host) {
                            listOf(Color(0xFFF6C453).copy(alpha = 0.40f), ViboCoral.copy(alpha = 0.16f), Color.Transparent)
                        } else {
                            listOf(Color(0xFF3B1570).copy(alpha = 0.55f), Color.Transparent)
                        },
                        center = Offset(180f, 0f),
                        radius = if (host) 1100f else 900f,
                    ),
                ),
        )
        if (host) {
            Box(
                Modifier
                    .align(Alignment.BottomEnd)
                    .fillMaxWidth()
                    .height(280.dp)
                    .background(
                        Brush.radialGradient(
                            colors = listOf(ViboViolet.copy(alpha = 0.28f), Color.Transparent),
                            center = Offset(920f, 280f),
                            radius = 820f,
                        ),
                    ),
            )
        }
        content()
    }
}
