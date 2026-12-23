package app.mawja.android.ui.screens.home

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.combinedClickable
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.PathParser

// SVG path data — a single unbreakable token, so the line-length rule cannot be satisfied by wrapping.
@Suppress("ktlint:standard:max-line-length")
private const val MAWJA_LOGO_BG_PATH = "M21.58 7.16C21.33 6.22 20.59 5.48 19.65 5.23C17.96 4.77 12 4.77 12 4.77C12 4.77 6.04 4.77 4.35 5.23C3.41 5.48 2.67 6.22 2.42 7.16C1.96 8.85 1.96 12.38 1.96 12.38C1.96 12.38 1.96 15.91 2.42 17.6C2.67 18.54 3.41 19.28 4.35 19.53C6.04 19.99 12 19.99 12 19.99C12 19.99 17.96 19.99 19.65 19.53C20.59 19.28 21.33 18.54 21.58 17.6C22.04 15.91 22.04 12.38 22.04 12.38C22.04 12.38 22.04 8.85 21.58 7.16Z"
/** The wave-M glyph (24x24 viewport), shared with the cinematic intro so both draw the same mark. */
@Suppress("ktlint:standard:max-line-length")
internal const val MAWJA_WAVE_GLYPH_PATH = "M5.94 14.52 L5.70 14.64 L5.55 14.77 L5.42 14.93 L5.32 15.11 L5.27 15.31 L5.25 15.52 L5.27 15.72 L5.34 15.92 L5.44 16.10 L5.57 16.25 L5.73 16.38 L5.91 16.48 L6.11 16.53 L6.32 16.55 L6.52 16.53 L6.85 16.44 L7.02 16.35 L7.16 16.26 L7.36 16.09 L7.49 15.95 L7.72 15.63 L7.93 15.23 L8.08 14.91 L8.33 14.22 L9.16 11.61 L9.40 10.99 L9.58 10.63 L9.67 10.89 L9.82 11.38 L10.18 12.84 L10.34 13.43 L10.54 14.01 L10.63 14.19 L10.78 14.45 L10.99 14.71 L11.20 14.89 L11.49 15.05 L11.79 15.13 L12.00 15.15 L12.21 15.13 L12.51 15.05 L12.80 14.89 L13.01 14.71 L13.22 14.45 L13.37 14.19 L13.46 14.01 L13.67 13.40 L14.18 11.38 L14.33 10.89 L14.42 10.63 L14.60 10.99 L14.84 11.61 L15.67 14.22 L15.92 14.91 L16.07 15.23 L16.22 15.53 L16.41 15.82 L16.51 15.95 L16.64 16.09 L16.84 16.26 L17.15 16.44 L17.48 16.53 L17.68 16.55 L17.89 16.53 L18.09 16.48 L18.27 16.38 L18.43 16.25 L18.56 16.10 L18.66 15.92 L18.73 15.72 L18.75 15.52 L18.73 15.31 L18.68 15.11 L18.58 14.93 L18.45 14.77 L18.30 14.64 L18.06 14.52 L17.87 14.13 L17.55 13.22 L17.08 11.69 L16.82 10.90 L16.52 10.13 L16.37 9.83 L16.20 9.49 L15.92 9.08 L15.75 8.88 L15.45 8.61 L15.24 8.48 L14.91 8.33 L14.76 8.29 L14.41 8.25 L14.08 8.28 L13.81 8.36 L13.64 8.43 L13.43 8.55 L13.28 8.67 L13.13 8.80 L12.90 9.06 L12.72 9.34 L12.61 9.55 L12.44 9.92 L12.24 10.53 L12.00 11.42 L11.75 10.50 L11.56 9.92 L11.43 9.63 L11.28 9.34 L11.10 9.06 L10.87 8.80 L10.72 8.67 L10.57 8.55 L10.36 8.43 L10.19 8.36 L9.92 8.28 L9.59 8.25 L9.24 8.29 L9.09 8.33 L8.76 8.48 L8.55 8.61 L8.25 8.88 L8.01 9.18 L7.80 9.49 L7.63 9.83 L7.48 10.13 L7.32 10.54 L7.05 11.29 L6.45 13.22 L6.23 13.86 L6.03 14.34Z"

@Suppress("ktlint:standard:max-line-length")
private const val MAWJA_INCOGNITO_GLYPH_PATH = "M17.06 13C15.2 13 13.64 14.33 13.24 16.1C12.29 15.69 11.42 15.8 10.76 16.09C10.35 14.31 8.79 13 6.94 13C4.77 13 3 14.79 3 17C3 19.21 4.77 21 6.94 21C9 21 10.68 19.38 10.84 17.32C11.18 17.08 12.07 16.63 13.16 17.34C13.34 19.39 15 21 17.06 21C19.23 21 21 19.21 21 17C21 14.79 19.23 13 17.06 13M6.94 19.86C5.38 19.86 4.13 18.58 4.13 17S5.39 14.14 6.94 14.14C8.5 14.14 9.75 15.42 9.75 17S8.5 19.86 6.94 19.86M17.06 19.86C15.5 19.86 14.25 18.58 14.25 17S15.5 14.14 17.06 14.14C18.62 14.14 19.88 15.42 19.88 17S18.61 19.86 17.06 19.86M22 10.5H2V12H22V10.5M15.53 2.63C15.31 2.14 14.75 1.88 14.22 2.05L12 2.79L9.77 2.05L9.72 2.04C9.19 1.89 8.63 2.17 8.43 2.68L6 9H18L15.56 2.68L15.53 2.63Z"

/** Long-press on the Home logo or on the wordmark beside it switches Deep Flow. */
@OptIn(ExperimentalFoundationApi::class)
internal fun Modifier.deepMawjaLongPress(
    label: String,
    onLongPress: () -> Unit,
): Modifier = combinedClickable(onLongClickLabel = label, onClick = {}, onLongClick = onLongPress)

@Composable
internal fun MawjaHeaderLogoIcon(
    isDeepMawjaActive: Boolean,
    modifier: Modifier = Modifier,
) {
    val primaryColor = MaterialTheme.colorScheme.primary
    val onPrimaryColor = MaterialTheme.colorScheme.onPrimary

    val bgPath =
        remember {
            PathParser().parsePathString(MAWJA_LOGO_BG_PATH).toPath()
        }
    val glyphPath =
        remember {
            PathParser().parsePathString(MAWJA_WAVE_GLYPH_PATH).toPath()
        }
    val incognitoPath =
        remember {
            PathParser().parsePathString(MAWJA_INCOGNITO_GLYPH_PATH).toPath()
        }

    val glyphAlpha by animateFloatAsState(
        targetValue = if (isDeepMawjaActive) 0f else 1f,
        animationSpec = tween(durationMillis = 250),
        label = "deepMawjaGlyphAlpha",
    )
    val incognitoAlpha by animateFloatAsState(
        targetValue = if (isDeepMawjaActive) 1f else 0f,
        animationSpec = tween(durationMillis = 250),
        label = "deepMawjaIncognitoAlpha",
    )

    Canvas(modifier = modifier) {
        val sx = size.width / 24f
        val sy = size.height / 24f
        drawContext.canvas.save()
        drawContext.canvas.scale(sx, sy)
        drawPath(path = bgPath, color = primaryColor)

        if (glyphAlpha > 0f) {
            drawPath(path = glyphPath, color = onPrimaryColor.copy(alpha = glyphAlpha))
        }
        if (incognitoAlpha > 0f) {
            val incognitoScale = 0.65f
            val incognitoOffset = 12f * (1f - incognitoScale)
            drawContext.canvas.save()
            drawContext.canvas.translate(incognitoOffset, incognitoOffset)
            drawContext.canvas.scale(incognitoScale, incognitoScale)
            drawPath(path = incognitoPath, color = onPrimaryColor.copy(alpha = incognitoAlpha))
            drawContext.canvas.restore()
        }

        drawContext.canvas.restore()
    }
}
