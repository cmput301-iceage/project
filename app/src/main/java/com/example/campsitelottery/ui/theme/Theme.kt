package com.example.campsitelottery.ui.theme

import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp

private val LightColorScheme = lightColorScheme(
    primary = Purple40,
    onPrimary = Color.White,
    primaryContainer = Color(0xFFDCEBCF),
    onPrimaryContainer = Color(0xFF182811),
    inversePrimary = Purple80,

    secondary = PurpleGrey40,
    onSecondary = Color.White,
    secondaryContainer = Color(0xFFD5EAF0),
    onSecondaryContainer = Color(0xFF102D33),

    tertiary = Pink40,
    onTertiary = Color.White,
    tertiaryContainer = Color(0xFFFFDFC4),
    onTertiaryContainer = Color(0xFF361B08),

    background = Color(0xFFFAF9F3),
    onBackground = Color(0xFF20231D),
    surface = Color(0xFFFAF9F3),
    onSurface = Color(0xFF20231D),
    surfaceVariant = Color(0xFFE1E4D9),
    onSurfaceVariant = Color(0xFF474C41),
    surfaceTint = Purple40,
    surfaceBright = Color(0xFFFDFCF7),
    surfaceDim = Color(0xFFDEDED3),
    surfaceContainerLowest = Color.White,
    surfaceContainerLow = Color(0xFFF5F4EC),
    surfaceContainer = Color(0xFFF0EFE6),
    surfaceContainerHigh = Color(0xFFEAE9DF),
    surfaceContainerHighest = Color(0xFFE4E3D9),
    inverseSurface = Color(0xFF30342C),
    inverseOnSurface = Color(0xFFF2F3E9),

    outline = Color(0xFF6E7567),
    outlineVariant = Color(0xFFC5C9BC),
    scrim = Color.Black,

    error = Color(0xFFA33532),
    onError = Color.White,
    errorContainer = Color(0xFFFFDAD6),
    onErrorContainer = Color(0xFF420C0B),

    primaryFixed = Color(0xFFDCEBCF),
    primaryFixedDim = Purple80,
    onPrimaryFixed = Color(0xFF182811),
    onPrimaryFixedVariant = Color(0xFF32472A),
    secondaryFixed = Color(0xFFD5EAF0),
    secondaryFixedDim = PurpleGrey80,
    onSecondaryFixed = Color(0xFF102D33),
    onSecondaryFixedVariant = Color(0xFF284850),
    tertiaryFixed = Color(0xFFFFDFC4),
    tertiaryFixedDim = Pink80,
    onTertiaryFixed = Color(0xFF361B08),
    onTertiaryFixedVariant = Color(0xFF643714),
)

private val DarkColorScheme = darkColorScheme(
    primary = Purple80,
    onPrimary = Color(0xFF1A2D11),
    primaryContainer = Color(0xFF32472A),
    onPrimaryContainer = Color(0xFFDCEBCF),
    inversePrimary = Purple40,

    secondary = PurpleGrey80,
    onSecondary = Color(0xFF102F35),
    secondaryContainer = Color(0xFF284850),
    onSecondaryContainer = Color(0xFFD5EAF0),

    tertiary = Pink80,
    onTertiary = Color(0xFF412006),
    tertiaryContainer = Color(0xFF643714),
    onTertiaryContainer = Color(0xFFFFDFC4),

    background = Color(0xFF171A15),
    onBackground = Color(0xFFE4E6DA),
    surface = Color(0xFF171A15),
    onSurface = Color(0xFFE4E6DA),
    surfaceVariant = Color(0xFF383D33),
    onSurfaceVariant = Color(0xFFC4C9BB),
    surfaceTint = Purple80,
    surfaceBright = Color(0xFF383D33),
    surfaceDim = Color(0xFF141711),
    surfaceContainerLowest = Color(0xFF10130E),
    surfaceContainerLow = Color(0xFF1D211A),
    surfaceContainer = Color(0xFF22261F),
    surfaceContainerHigh = Color(0xFF2B3028),
    surfaceContainerHighest = Color(0xFF343930),
    inverseSurface = Color(0xFFE4E6DA),
    inverseOnSurface = Color(0xFF292D25),

    outline = Color(0xFF929A89),
    outlineVariant = Color(0xFF454C40),
    scrim = Color.Black,

    error = Color(0xFFFFB4AB),
    onError = Color(0xFF541111),
    errorContainer = Color(0xFF782221),
    onErrorContainer = Color(0xFFFFDAD6),

    primaryFixed = LightColorScheme.primaryFixed,
    primaryFixedDim = LightColorScheme.primaryFixedDim,
    onPrimaryFixed = LightColorScheme.onPrimaryFixed,
    onPrimaryFixedVariant = LightColorScheme.onPrimaryFixedVariant,
    secondaryFixed = LightColorScheme.secondaryFixed,
    secondaryFixedDim = LightColorScheme.secondaryFixedDim,
    onSecondaryFixed = LightColorScheme.onSecondaryFixed,
    onSecondaryFixedVariant = LightColorScheme.onSecondaryFixedVariant,
    tertiaryFixed = LightColorScheme.tertiaryFixed,
    tertiaryFixedDim = LightColorScheme.tertiaryFixedDim,
    onTertiaryFixed = LightColorScheme.onTertiaryFixed,
    onTertiaryFixedVariant = LightColorScheme.onTertiaryFixedVariant,
)

@Composable
fun CampsiteLotteryTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    dynamicColor: Boolean = false,
    content: @Composable () -> Unit,
) {
    val colorScheme = when {
        dynamicColor && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S -> {
            val context = LocalContext.current
            if (darkTheme) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
        }
        darkTheme -> DarkColorScheme
        else -> LightColorScheme
    }

    val shapes = remember {
        Shapes(
            extraSmall = RoundedCornerShape(4.dp),
            small = RoundedCornerShape(8.dp),
            medium = RoundedCornerShape(12.dp),
            large = RoundedCornerShape(16.dp),
            extraLarge = RoundedCornerShape(24.dp),
        )
    }

    MaterialTheme(
        colorScheme = colorScheme,
        typography = Typography,
        shapes = shapes,
        content = content,
    )
}
