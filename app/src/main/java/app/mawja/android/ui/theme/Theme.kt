package app.mawja.android.ui.theme

import android.app.ActivityManager
import android.content.Context
import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.MaterialExpressiveTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MotionScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Density
import app.mawja.android.accessibility.AccessibilityPolicy
import app.mawja.android.accessibility.MawjaAccessibility
import app.mawja.android.battery.BatterySaver
import androidx.compose.ui.text.font.FontFamily
import kotlinx.coroutines.delay

/**
 * What the theme preference points at: a built-in palette, Material You, the active custom theme,
 * or [SYSTEM] to follow the device's light and dark setting.
 *
 * Stored by name, so a name is never reused or renamed; retired palettes are mapped in [fromStored].
 * [LIGHT] and [OLED] are older spellings of Flow Default's light and AMOLED styles.
 */
enum class ThemeMode {
    SYSTEM,
    DARK,
    MONOCHROME,
    CATPPUCCIN,
    GREEN_APPLE,
    LAVENDER_MIST,
    NORDIC_HORIZON,
    TAKO,
    YIN_YANG,
    STRAWBERRY_DAIQUIRI,
    KANAGAWA,
    TOKYO_NIGHT,
    ROSE_PINE,
    EVERFOREST,
    GRUVBOX,
    DRACULA,
    SOLARIZED,
    TIDE,
    SAGE,
    CAFFEINE,
    CLAUDE,
    OCEAN_BLUE,
    GUNMETAL,
    COSMIC_VOID,
    CYBERPUNK,
    ROYAL_GOLD,
    CREAM_LIGHT,

    /** Mawja's own optional palette (teal, coral, sand on night blue). Flow Default stays the default. */
    NILE,

    /** Mawja premium palettes (Plus), appended after Nile; names are stored, never rename. */
    SAHARA,
    ANDALUS,
    MIDNIGHT_OUD,
    DELTA,
    RED_SEA_REEF,
    CAIRO_NIGHTS,
    SIWA_OASIS,
    ASWAN_SUNSET,
    LOTUS,
    ALEXANDRIA,
    MATERIAL_YOU,
    CUSTOM,
    LIGHT,
    OLED,

    /**
     * Mawja 3.0 "Nile Glass" royal palettes (Plus), appended at the end so no stored name moves.
     * [MIDNIGHT_OLED] opens on its true-black style; [TIME_OF_DAY] changes with the hour (dawn,
     * noon, sunset, night) through [TimeOfDayTheme].
     */
    PHARAOH_GOLD,
    EMERALD,
    RUBY,
    MIDNIGHT_OLED,
    TIME_OF_DAY,
    ;

    companion object {
        /**
         * Palettes retired when the catalogue moved to Flow Desktop's, and the palette and style each
         * one lands on. Stored preferences and old backups still carry these names.
         */
        private val retired: Map<String, Pair<ThemeMode, ThemeVariant>> =
            mapOf(
                "FOREST_GREEN" to (EVERFOREST to ThemeVariant.DARK),
                "SUNSET_ORANGE" to (CLAUDE to ThemeVariant.DARK),
                "PURPLE_NEBULA" to (COSMIC_VOID to ThemeVariant.DARK),
                "MIDNIGHT_BLACK" to (TIDE to ThemeVariant.AMOLED),
                "ROSE_GOLD" to (STRAWBERRY_DAIQUIRI to ThemeVariant.DARK),
                "ARCTIC_ICE" to (TIDE to ThemeVariant.DARK),
                "CRIMSON_RED" to (DARK to ThemeVariant.DARK),
                "MINTY_FRESH" to (TIDE to ThemeVariant.DARK),
                "SOLAR_FLARE" to (GRUVBOX to ThemeVariant.DARK),
                "ESPRESSO" to (CAFFEINE to ThemeVariant.DARK),
                "MINT_LIGHT" to (TIDE to ThemeVariant.LIGHT),
                "ROSE_LIGHT" to (STRAWBERRY_DAIQUIRI to ThemeVariant.LIGHT),
                "SKY_LIGHT" to (NORDIC_HORIZON to ThemeVariant.LIGHT),
            )

        /** Every retired name, for tests and for the backup reader. */
        val retiredNames: Set<String> get() = retired.keys

        /** The mode a stored name means today, or null for a name that never existed. */
        fun fromStored(raw: String?): ThemeMode? {
            if (raw.isNullOrBlank()) return null
            retired[raw]?.let { return it.first }
            return entries.firstOrNull { it.name == raw }
        }

        /** The style a stored name implies, used only when no style was stored alongside it. */
        fun storedDefaultVariant(raw: String?): ThemeVariant? = retired[raw]?.second ?: fromStored(raw)?.defaultVariant()
    }
}

fun ThemeMode.defaultVariant(): ThemeVariant =
    when (this) {
        ThemeMode.LIGHT, ThemeMode.CREAM_LIGHT -> ThemeVariant.LIGHT
        ThemeMode.OLED, ThemeMode.MIDNIGHT_OLED -> ThemeVariant.AMOLED
        else -> ThemeVariant.DARK
    }

fun ThemeMode.canonicalFamily(): ThemeMode =
    when (this) {
        ThemeMode.LIGHT, ThemeMode.OLED -> ThemeMode.DARK
        else -> this
    }

fun ThemeMode.resolveSystemDefault(
    isSystemDark: Boolean,
    systemLightThemeMode: ThemeMode = ThemeMode.DARK,
    systemDarkThemeMode: ThemeMode = ThemeMode.DARK,
): ThemeMode {
    if (this != ThemeMode.SYSTEM) return canonicalFamily()

    val selectedMode = if (isSystemDark) systemDarkThemeMode else systemLightThemeMode
    return if (selectedMode == ThemeMode.SYSTEM) ThemeMode.DARK else selectedMode.canonicalFamily()
}

fun ThemeMode.isEffectivelyDark(
    isSystemDark: Boolean,
    systemLightThemeMode: ThemeMode = ThemeMode.DARK,
    systemDarkThemeMode: ThemeMode = ThemeMode.DARK,
    themeVariant: ThemeVariant? = null,
): Boolean {
    if (this == ThemeMode.SYSTEM) return isSystemDark
    themeVariant?.let { return it != ThemeVariant.LIGHT }
    return when (resolveSystemDefault(isSystemDark, systemLightThemeMode, systemDarkThemeMode)) {
        ThemeMode.LIGHT, ThemeMode.CREAM_LIGHT -> false
        ThemeMode.SYSTEM, ThemeMode.MATERIAL_YOU -> isSystemDark
        else -> true
    }
}

data class ExtendedColors(
    val textSecondary: Color,
    val border: Color,
    val success: Color,
    val shortsAccent: Color,
)

val LocalExtendedColors =
    staticCompositionLocalOf {
        ExtendedColors(
            textSecondary = Color.Unspecified,
            border = Color.Unspecified,
            success = Color.Unspecified,
            shortsAccent = Color.Unspecified,
        )
    }

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun MawjaTheme(
    themeMode: ThemeMode = ThemeMode.SYSTEM,
    themeVariant: ThemeVariant = ThemeVariant.DARK,
    customTheme: CustomTheme? = null,
    systemLightThemeMode: ThemeMode = ThemeMode.DARK,
    systemDarkThemeMode: ThemeMode = ThemeMode.DARK,
    systemDarkThemeVariant: ThemeVariant = ThemeVariant.DARK,
    fontFamily: FontFamily = MawjaSansFontFamily,
    content: @Composable () -> Unit,
) {
    // Mawja time-of-day theme: the clock is only watched while that palette can be on screen.
    val followsClock =
        themeMode == ThemeMode.TIME_OF_DAY ||
            (themeMode == ThemeMode.SYSTEM && (systemLightThemeMode == ThemeMode.TIME_OF_DAY || systemDarkThemeMode == ThemeMode.TIME_OF_DAY))
    val themeMinute by produceState(TimeOfDayTheme.quantize(TimeOfDayTheme.nowMinute()), followsClock) {
        if (!followsClock) return@produceState
        while (true) {
            val now = TimeOfDayTheme.nowMinute()
            value = TimeOfDayTheme.quantize(now)
            delay(TimeOfDayTheme.minutesToNextStep(now) * 60_000L)
        }
    }
    val context = LocalContext.current
    val isSystemDark = isSystemInDarkTheme()
    val baseColorScheme =
        resolveMawjaColorScheme(
            context = context,
            isSystemDark = isSystemDark,
            themeMode = themeMode,
            themeVariant = themeVariant,
            customTheme = customTheme,
            systemLightThemeMode = systemLightThemeMode,
            systemDarkThemeMode = systemDarkThemeMode,
            systemDarkThemeVariant = systemDarkThemeVariant,
            minuteOfDay = themeMinute,
        )

    // Accessibility (#161-#163): high contrast and colour vision reshape the scheme, the text size
    // boost multiplies the system font scale, and reduce motion swaps in a motion scheme that snaps.
    val accessibility by MawjaAccessibility.settings.collectAsState()
    val reduceMotion by MawjaAccessibility.reduceMotion.collectAsState()
    val isDark = baseColorScheme.surface.luminance() < 0.5f
    val accessibleScheme =
        remember(baseColorScheme, accessibility.highContrast, accessibility.colorVision, isDark) {
            baseColorScheme
                .withColorVision(accessibility.colorVision, isDark)
                .let { if (accessibility.highContrast) it.withHighContrast() else it }
        }

    // Mawja "Nile Glass" depth budget (AGENTS.md, depth and glass exception): premium themes only,
    // stepped down for small devices, the battery saver, reduce motion and high contrast.
    val batterySaverActive by BatterySaver.active.collectAsState()
    val lowRamDevice =
        remember(context) {
            (context.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager)?.isLowRamDevice == true
        }
    val effectiveMode =
        resolveMawjaThemeSlot(isSystemDark, themeMode, themeVariant, systemLightThemeMode, systemDarkThemeMode, systemDarkThemeVariant).mode
    val effectLevel =
        EffectBudget.level(
            premiumTheme = PremiumThemes.isPremium(effectiveMode),
            lowRamDevice = lowRamDevice,
            batterySaverActive = batterySaverActive,
            reduceMotion = reduceMotion,
            highContrast = accessibility.highContrast,
        )
    // Real backdrop blur (Haze) for the glass chrome: non-null only at full budget on Android 12+.
    val glassBackdrop = rememberGlassBackdrop(effectLevel)

    val extendedColors =
        ExtendedColors(
            textSecondary = accessibleScheme.onSurfaceVariant,
            border = accessibleScheme.outlineVariant,
            success = accessibleSuccess(accessibleScheme.tertiary, accessibility.colorVision, isDark),
            // Brand mark, not a scheme role: the Shorts glyph is red in every theme.
            shortsAccent = YouTubeRed,
        )

    // A MawjaTheme nested inside another must not boost text a second time.
    val density = LocalDensity.current
    val boosted = LocalTextBoostApplied.current
    val fontScale = if (boosted) density.fontScale else AccessibilityPolicy.effectiveFontScale(density.fontScale, accessibility.textSize)
    val scaledDensity =
        remember(density, fontScale) {
            if (fontScale == density.fontScale) density else Density(density = density.density, fontScale = fontScale)
        }

    CompositionLocalProvider(
        LocalExtendedColors provides extendedColors,
        LocalReduceMotion provides reduceMotion,
        LocalEffectLevel provides effectLevel,
        LocalGlassBackdrop provides glassBackdrop,
        LocalDensity provides scaledDensity,
        LocalTextBoostApplied provides true,
    ) {
        MaterialExpressiveTheme(
            colorScheme = accessibleScheme,
            motionScheme = if (reduceMotion) ReducedMotionScheme else MotionScheme.expressive(),
            typography = remember(fontFamily) { mawjaTypography(fontFamily) },
            content = content,
        )
    }
}

/**
 * True while non-essential motion is off (#163): the in-app switch, Android's animations-off setting,
 * or the battery saver's reduce-motion extra. Looping and decorative animations read it and rest.
 */
val LocalReduceMotion = staticCompositionLocalOf { false }

private val LocalTextBoostApplied = staticCompositionLocalOf { false }

/**
 * Non-composable resolution of the app's active color scheme. Single source of truth
 * shared by [MawjaTheme] and the home-screen widgets, so widgets always render in the
 * exact palette the user selected in-app (including custom and Material You themes).
 */
fun resolveMawjaColorScheme(
    context: Context,
    isSystemDark: Boolean,
    themeMode: ThemeMode,
    themeVariant: ThemeVariant,
    customTheme: CustomTheme?,
    systemLightThemeMode: ThemeMode,
    systemDarkThemeMode: ThemeMode,
    systemDarkThemeVariant: ThemeVariant,
    minuteOfDay: Int = TimeOfDayTheme.quantize(TimeOfDayTheme.nowMinute()),
): ColorScheme {
    val (effectiveThemeMode, effectiveVariant) =
        resolveMawjaThemeSlot(isSystemDark, themeMode, themeVariant, systemLightThemeMode, systemDarkThemeMode, systemDarkThemeVariant)
    return when {
        effectiveThemeMode == ThemeMode.MATERIAL_YOU && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S -> {
            when (effectiveVariant) {
                ThemeVariant.LIGHT -> dynamicLightColorScheme(context)
                ThemeVariant.DARK -> dynamicDarkColorScheme(context)
                ThemeVariant.AMOLED -> dynamicDarkColorScheme(context).withBlackSurfaces()
            }
        }

        effectiveThemeMode == ThemeMode.CUSTOM && customTheme != null -> {
            customTheme.colorsFor(effectiveVariant).toColorScheme(effectiveVariant)
        }

        effectiveThemeMode == ThemeMode.TIME_OF_DAY -> {
            TimeOfDayTheme.pairAt(minuteOfDay).colorsFor(effectiveVariant).toColorScheme(effectiveVariant)
        }

        else -> {
            MawjaPalettes.forMode(effectiveThemeMode).colorsFor(effectiveVariant).toColorScheme(effectiveVariant)
        }
    }
}

/** The palette and variant the app shows while the system is in one night mode. */
data class MawjaThemeSlot(
    val mode: ThemeMode,
    val variant: ThemeVariant,
)

fun resolveMawjaThemeSlot(
    isSystemDark: Boolean,
    themeMode: ThemeMode,
    themeVariant: ThemeVariant,
    systemLightThemeMode: ThemeMode,
    systemDarkThemeMode: ThemeMode,
    systemDarkThemeVariant: ThemeVariant,
): MawjaThemeSlot =
    MawjaThemeSlot(
        mode = themeMode.resolveSystemDefault(isSystemDark, systemLightThemeMode, systemDarkThemeMode),
        variant =
            if (themeMode == ThemeMode.SYSTEM) {
                if (isSystemDark) systemDarkThemeVariant else ThemeVariant.LIGHT
            } else {
                themeVariant
            },
    )

/**
 * The system's dynamic scheme is already a complete, tuned Material 3 scheme, so it is used as the
 * system delivers it (#798). Only the AMOLED variant changes it, taking the background and surface
 * ladder to the same near-black steps every palette's AMOLED style uses, while keeping the dynamic
 * accents and containers.
 */
private fun ColorScheme.withBlackSurfaces(): ColorScheme =
    copy(
        background = AmoledBackground,
        surface = AmoledSurface,
        surfaceDim = AmoledBackground,
        surfaceContainerLowest = AmoledBackground,
        surfaceContainerLow = AmoledSurfaceContainerLow,
        surfaceContainer = AmoledSurfaceContainer,
        surfaceContainerHigh = AmoledSurfaceContainerHigh,
        surfaceContainerHighest = AmoledSurfaceContainerHighest,
    )

val MaterialTheme.extendedColors: ExtendedColors
    @Composable
    get() = LocalExtendedColors.current
