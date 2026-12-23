package app.mawja.android.ui.components.shared

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import app.mawja.android.R

private const val LOGO_ASPECT = 48f / 36f

/** The app's badge, drawn in theme colours so it follows every palette. Size it by width. */
@Composable
fun MawjaLogo(modifier: Modifier = Modifier) {
    Box(modifier.aspectRatio(LOGO_ASPECT)) {
        Icon(
            painter = painterResource(R.drawable.ic_mawja_badge_shape),
            contentDescription = null,
            tint = MaterialTheme.colorScheme.primary,
            modifier = Modifier.fillMaxSize(),
        )
        Icon(
            painter = painterResource(R.drawable.ic_mawja_badge_glyph),
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onPrimary,
            modifier = Modifier.fillMaxSize(),
        )
    }
}
