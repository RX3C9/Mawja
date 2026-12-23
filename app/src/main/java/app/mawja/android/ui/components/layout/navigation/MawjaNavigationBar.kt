package app.mawja.android.ui.components.layout.navigation

import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.MoreHoriz
import androidx.compose.material3.DropdownMenuGroup
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.DropdownMenuPopup
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MenuDefaults
import androidx.compose.material3.NavigationItemIconPosition
import androidx.compose.material3.ShortNavigationBar
import androidx.compose.material3.ShortNavigationBarArrangement
import androidx.compose.material3.ShortNavigationBarDefaults
import androidx.compose.material3.ShortNavigationBarItem
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.dp
import androidx.compose.ui.res.stringResource
import app.mawja.android.R
import app.mawja.android.ui.theme.EffectLevel
import app.mawja.android.ui.theme.LocalEffectLevel
import app.mawja.android.ui.theme.LocalGlassBackdrop
import app.mawja.android.ui.theme.LocalMawjaDepth
import app.mawja.android.ui.theme.glassBackdrop
import app.mawja.android.ui.utils.LocalWindowSizeClass
import app.mawja.android.ui.utils.isMediumWidth
import app.mawja.android.sound.UiSound
import app.mawja.android.sound.rememberUiSounds

private const val MAX_BAR_TABS = 5

/**
 * The bottom navigation bar. Material allows at most five destinations in a bar, so a sixth and
 * seventh enabled tab move behind a "More" item; the rail has room for all of them.
 */
@Composable
internal fun MawjaNavigationBar(
    tabs: List<MawjaTab>,
    selectedTab: MawjaTab?,
    onTabSelected: (MawjaTab) -> Unit,
    modifier: Modifier = Modifier,
) {
    val horizontalItems = LocalWindowSizeClass.current.isMediumWidth
    val iconPosition = if (horizontalItems) NavigationItemIconPosition.Start else NavigationItemIconPosition.Top
    val barTabs = if (tabs.size <= MAX_BAR_TABS) tabs else tabs.take(MAX_BAR_TABS - 1)
    val overflowTabs = tabs.drop(barTabs.size)
    val sounds = rememberUiSounds()
    val view = LocalView.current

    // Mawja look: a floating capsule over the content, with a soft tinted shadow and a hairline edge.
    val shape = RoundedCornerShape(percent = 50)
    val colors = MaterialTheme.colorScheme
    // "Nile Glass" (AGENTS.md depth exception): premium themes at full budget get a translucent capsule
    // with a light glass edge; every other case keeps the solid capsule exactly as before.
    val effectLevel = LocalEffectLevel.current
    val depth = LocalMawjaDepth.current
    val glass = effectLevel == EffectLevel.FULL
    // A real blur of the page behind the capsule (Haze, Android 12+ at full budget); null otherwise.
    val backdrop = LocalGlassBackdrop.current.takeIf { glass }
    val containerColor =
        if (glass) {
            depth.glassColor(colors.surfaceContainerHigh, effectLevel, backdrop = backdrop != null)
        } else {
            colors.surfaceContainerHigh
        }
    val edgeColor = if (glass) depth.edgeColor(colors.onSurface) else colors.outlineVariant.copy(alpha = 0.45f)
    val elevation = if (glass) depth.level3 else CapsuleElevation
    Box(
        modifier =
            modifier
                .fillMaxWidth()
                .windowInsetsPadding(
                    ShortNavigationBarDefaults.windowInsets.only(WindowInsetsSides.Bottom + WindowInsetsSides.Horizontal),
                ).padding(start = CapsuleSideMargin, end = CapsuleSideMargin, bottom = CapsuleBottomMargin),
        contentAlignment = Alignment.BottomCenter,
    ) {
    ShortNavigationBar(
        modifier =
            Modifier
                .widthIn(max = CapsuleMaxWidth)
                .shadow(
                    elevation = elevation,
                    shape = shape,
                    ambientColor = colors.primary.copy(alpha = 0.22f),
                    spotColor = colors.primary.copy(alpha = 0.32f),
                ).clip(shape)
                .glassBackdrop(backdrop, shape)
                .border(1.dp, edgeColor, shape),
        containerColor = containerColor,
        windowInsets = WindowInsets(0, 0, 0, 0),
        arrangement =
            if (horizontalItems) ShortNavigationBarArrangement.Centered else ShortNavigationBarArrangement.EqualWeight,
    ) {
        barTabs.forEach { tab ->
            val selected = tab == selectedTab
            ShortNavigationBarItem(
                selected = selected,
                onClick = {
                    sounds?.play(UiSound.TAP, view)
                    onTabSelected(tab)
                },
                icon = { Icon(imageVector = tab.icon(selected), contentDescription = null) },
                label = { Text(text = stringResource(tab.labelRes)) },
                iconPosition = iconPosition,
            )
        }
        if (overflowTabs.isNotEmpty()) {
            OverflowItem(
                tabs = overflowTabs,
                selectedTab = selectedTab,
                onTabSelected = onTabSelected,
                iconPosition = iconPosition,
            )
        }
    }
    }
}

private val CapsuleSideMargin = 16.dp
private val CapsuleBottomMargin = 10.dp
private val CapsuleMaxWidth = 560.dp
private val CapsuleElevation = 14.dp

@Composable
private fun OverflowItem(
    tabs: List<MawjaTab>,
    selectedTab: MawjaTab?,
    onTabSelected: (MawjaTab) -> Unit,
    iconPosition: NavigationItemIconPosition,
) {
    var expanded by remember { mutableStateOf(false) }
    // One Box per bar slot: the bar measures every direct child as an item, and the menu's
    // popup anchor would otherwise count as one.
    Box(propagateMinConstraints = true) {
        ShortNavigationBarItem(
            selected = selectedTab in tabs,
            onClick = { expanded = true },
            icon = { Icon(imageVector = Icons.Filled.MoreHoriz, contentDescription = null) },
            label = { Text(text = stringResource(R.string.nav_more)) },
            iconPosition = iconPosition,
        )
        DropdownMenuPopup(expanded = expanded, onDismissRequest = { expanded = false }) {
            DropdownMenuGroup(shapes = MenuDefaults.groupShape(index = 0, count = 1)) {
                tabs.forEachIndexed { index, tab ->
                    DropdownMenuItem(
                        selected = tab == selectedTab,
                        onClick = {
                            expanded = false
                            onTabSelected(tab)
                        },
                        text = { Text(text = stringResource(tab.labelRes)) },
                        shapes = MenuDefaults.itemShape(index = index, count = tabs.size),
                        leadingIcon = {
                            Icon(
                                imageVector = tab.icon(selected = false),
                                contentDescription = null,
                                modifier = Modifier.size(MenuDefaults.LeadingIconSize),
                            )
                        },
                        selectedLeadingIcon = {
                            Icon(
                                imageVector = tab.icon(selected = true),
                                contentDescription = null,
                                modifier = Modifier.size(MenuDefaults.LeadingIconSize),
                            )
                        },
                    )
                }
            }
        }
    }
}
