package app.parabol.ui

import androidx.compose.material3.Typography
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import app.parabol.R

/** Instrument Sans (SIL Open Font License, see docs/licenses). Other scripts fall back to the system font. */
private val InstrumentSans = FontFamily(
    Font(R.font.instrument_sans_regular, FontWeight.Normal),
    Font(R.font.instrument_sans_medium, FontWeight.Medium),
    Font(R.font.instrument_sans_semibold, FontWeight.SemiBold),
    Font(R.font.instrument_sans_bold, FontWeight.Bold)
)

private fun TextStyle.branded() = copy(fontFamily = InstrumentSans, letterSpacing = 0.sp)

internal val ParabolTypography = Typography().run {
    copy(
        displayLarge = displayLarge.branded(), displayMedium = displayMedium.branded(), displaySmall = displaySmall.branded(),
        headlineLarge = headlineLarge.branded(), headlineMedium = headlineMedium.branded(), headlineSmall = headlineSmall.branded(),
        titleLarge = titleLarge.branded(), titleMedium = titleMedium.branded(), titleSmall = titleSmall.branded(),
        bodyLarge = bodyLarge.branded(), bodyMedium = bodyMedium.branded(), bodySmall = bodySmall.branded(),
        labelLarge = labelLarge.branded(), labelMedium = labelMedium.branded(), labelSmall = labelSmall.branded()
    )
}
