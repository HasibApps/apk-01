package com.example.ui.theme

import androidx.compose.material3.Typography
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import com.example.R

/** অ্যাপের সব লেখার ফন্ট: Kalpurush (res/font/kalpurush.ttf) */
val KalpurushFont = FontFamily(Font(R.font.kalpurush))

private val base = Typography()

val Typography = Typography(
    displayLarge = base.displayLarge.copy(fontFamily = KalpurushFont),
    displayMedium = base.displayMedium.copy(fontFamily = KalpurushFont),
    displaySmall = base.displaySmall.copy(fontFamily = KalpurushFont),
    headlineLarge = base.headlineLarge.copy(fontFamily = KalpurushFont),
    headlineMedium = base.headlineMedium.copy(fontFamily = KalpurushFont),
    headlineSmall = base.headlineSmall.copy(fontFamily = KalpurushFont),
    titleLarge = base.titleLarge.copy(fontFamily = KalpurushFont),
    titleMedium = base.titleMedium.copy(fontFamily = KalpurushFont),
    titleSmall = base.titleSmall.copy(fontFamily = KalpurushFont),
    bodyLarge = base.bodyLarge.copy(fontFamily = KalpurushFont),
    bodyMedium = base.bodyMedium.copy(fontFamily = KalpurushFont),
    bodySmall = base.bodySmall.copy(fontFamily = KalpurushFont),
    labelLarge = base.labelLarge.copy(fontFamily = KalpurushFont),
    labelMedium = base.labelMedium.copy(fontFamily = KalpurushFont),
    labelSmall = base.labelSmall.copy(fontFamily = KalpurushFont)
)
