package dev.pulse.app

import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.ExperimentalTextApi
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

internal val PrecisionDarkBackground = Color(0xFF101216)
internal val PrecisionLightBackground = Color(0xFFF4F5F7)
private val DarkAccent = Color(0xFF91A7FF)
private val LightAccent = Color(0xFF3659E3)

@OptIn(ExperimentalTextApi::class)
private fun variableFamily(resource: Int) = FontFamily(
    Font(resource, FontWeight.Normal, variationSettings = FontVariation.Settings(FontVariation.weight(400))),
    Font(resource, FontWeight.Medium, variationSettings = FontVariation.Settings(FontVariation.weight(500))),
    Font(resource, FontWeight.SemiBold, variationSettings = FontVariation.Settings(FontVariation.weight(600))),
    Font(resource, FontWeight.Bold, variationSettings = FontVariation.Settings(FontVariation.weight(700))),
    Font(resource, FontWeight.ExtraBold, variationSettings = FontVariation.Settings(FontVariation.weight(800))),
)

private val Inter = variableFamily(R.font.inter)
private val Manrope = variableFamily(R.font.manrope)
private val JetBrains = FontFamily(Font(R.font.jetbrainsmono))
internal val DashboardHeading = TextStyle(
    fontFamily = Manrope, fontSize = 32.sp, lineHeight = 39.sp, fontWeight = FontWeight.ExtraBold,
    letterSpacing = (-1.25).sp,
)
internal val MetricNumber = TextStyle(
    fontFamily = Inter, fontSize = 36.sp, lineHeight = 44.sp, fontWeight = FontWeight.SemiBold,
    fontFeatureSettings = "tnum", letterSpacing = (-1.3).sp,
)
internal val TechnicalLabel = TextStyle(fontFamily = JetBrains, fontSize = 12.sp, lineHeight = 17.sp)

private val PulseType = Typography(
    headlineLarge = DashboardHeading,
    headlineSmall = MetricNumber,
    titleLarge = TextStyle(fontFamily = Manrope, fontSize = 22.sp, lineHeight = 27.sp, fontWeight = FontWeight.ExtraBold),
    titleMedium = TextStyle(fontFamily = Manrope, fontSize = 18.sp, lineHeight = 24.sp, fontWeight = FontWeight.Bold),
    titleSmall = TextStyle(fontFamily = Inter, fontSize = 14.sp, lineHeight = 20.sp, fontWeight = FontWeight.SemiBold),
    bodyLarge = TextStyle(fontFamily = Inter, fontSize = 16.sp, lineHeight = 24.sp),
    bodyMedium = TextStyle(fontFamily = Inter, fontSize = 14.sp, lineHeight = 20.sp),
    bodySmall = TextStyle(fontFamily = Inter, fontSize = 12.sp, lineHeight = 17.sp),
    labelLarge = TextStyle(fontFamily = Inter, fontSize = 14.sp, lineHeight = 20.sp, fontWeight = FontWeight.SemiBold),
    labelMedium = TextStyle(fontFamily = Inter, fontSize = 12.sp, lineHeight = 17.sp, fontWeight = FontWeight.Medium),
    labelSmall = TextStyle(fontFamily = Inter, fontSize = 11.sp, lineHeight = 15.sp, fontWeight = FontWeight.Medium),
)

@Composable internal fun PrecisionTheme(dark: Boolean, content: @Composable () -> Unit) {
    val colors = if (dark) darkColorScheme(
        background = PrecisionDarkBackground, surface = Color(0xFF191D24), surfaceVariant = Color(0xFF222731),
        onBackground = PrecisionLightBackground, onSurface = PrecisionLightBackground, onSurfaceVariant = Color(0xFF9BA4B2),
        primary = DarkAccent, onPrimary = Color(0xFF121A39), secondary = DarkAccent, secondaryContainer = Color(0xFF293350), onSecondaryContainer = PrecisionLightBackground, outline = Color(0xFF2A303A),
    ) else lightColorScheme(
        background = PrecisionLightBackground, surface = Color.White, surfaceVariant = Color(0xFFEBEDF1),
        onBackground = Color(0xFF171A21), onSurface = Color(0xFF171A21), onSurfaceVariant = Color(0xFF626B78),
        primary = LightAccent, onPrimary = Color.White, secondary = LightAccent, secondaryContainer = Color(0xFFE5EBFE), onSecondaryContainer = Color(0xFF1F347F), outline = Color(0xFFE2E5EA),
    )
    MaterialTheme(colorScheme = colors, typography = PulseType, content = content)
}

@Composable internal fun MetricAccent(metric:Metric):Color {
    val dark=MaterialTheme.colorScheme.background==PrecisionDarkBackground
    return when(metric) {
        Metric.RAM -> if(dark) Color(0xFF71BDC7) else Color(0xFF157285)
        Metric.DISK -> if(dark) Color(0xFF9AAFC4) else Color(0xFF506781)
        Metric.NETWORK -> if(dark) Color(0xFF76C7B1) else Color(0xFF227665)
        Metric.UPTIME -> Muted
        Metric.AVAILABILITY -> Green
        Metric.CPU -> Accent
    }
}

@Composable internal fun PulseMark(modifier: Modifier = Modifier) {
    Icon(painterResource(R.drawable.pulse_mark), null, modifier.size(25.dp), tint = Accent)
}
