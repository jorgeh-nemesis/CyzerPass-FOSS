package com.cyzer.cyzerpass

import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import com.cyzer.cyzerpass.R

/**
 * Cyzer identity v3.0 typography, bundled with the app so every build
 * renders the same on every device:
 *
 * - [InterFontFamily] — primary face for titles, body copy, captions and
 *   buttons. Weights 400 / 500 / 600 / 700.
 * - [JetBrainsMonoFontFamily] — secondary face reserved for the wordmark,
 *   counters, credential-like metadata and Markdown code. Weights
 *   400 / 500 / 600 / 700.
 *
 * Both families are licensed under the SIL Open Font License 1.1; the
 * license texts ship in `assets/fonts/`.
 */
val InterFontFamily = FontFamily(
    Font(R.font.inter_regular, FontWeight.Normal),
    Font(R.font.inter_medium, FontWeight.Medium),
    Font(R.font.inter_semibold, FontWeight.SemiBold),
    Font(R.font.inter_bold, FontWeight.Bold)
)

val JetBrainsMonoFontFamily = FontFamily(
    Font(R.font.jetbrains_mono_regular, FontWeight.Normal),
    Font(R.font.jetbrains_mono_medium, FontWeight.Medium),
    Font(R.font.jetbrains_mono_semibold, FontWeight.SemiBold),
    Font(R.font.jetbrains_mono_bold, FontWeight.Bold)
)
