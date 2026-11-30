package io.github.lumiagg.gestureevo.utils

import androidx.appcompat.app.AppCompatDelegate
import android.app.Activity
import android.app.Application
import android.content.Context
import android.content.res.ColorStateList
import android.content.res.Configuration
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.util.Log
import android.widget.FrameLayout
import androidx.annotation.ColorInt
import androidx.annotation.StyleRes
import androidx.appcompat.view.ContextThemeWrapper
import androidx.core.content.ContextCompat
import androidx.core.view.ViewCompat
import com.google.android.material.color.DynamicColors
import com.google.android.material.color.DynamicColorsOptions
import com.google.android.material.color.MaterialColors
import com.google.android.material.shape.MaterialShapeDrawable
import io.github.lumiagg.gestureevo.R
import io.github.lumiagg.gestureevo.settings.AppearanceSettingsActivity.Companion.KEY_DYNAMIC_COLOR_CUSTOM_SCHEMES
import io.github.lumiagg.gestureevo.settings.AppearanceSettingsActivity.Companion.KEY_DYNAMIC_COLOR_CUSTOM_SEED
import io.github.lumiagg.gestureevo.settings.AppearanceSettingsActivity.Companion.KEY_DYNAMIC_COLOR_SCHEME
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.UUID
import java.util.WeakHashMap
import com.google.android.material.R as MaterialR

object DynamicColorUtils {
    private const val TAG = "DynamicColorUtils"
    private const val OPAQUE_MASK = -0x1000000
    private const val CUSTOM_SCHEME_PREFIX = "custom:"
    private val DEFAULT_CUSTOM_SEED = 0xFF1D6EA8.toInt()

    private data class Palette(
        @ColorInt val primary: Int,
        @ColorInt val onPrimary: Int,
        @ColorInt val primaryContainer: Int,
        @ColorInt val onPrimaryContainer: Int,
        @ColorInt val primaryInverse: Int,
        @ColorInt val secondaryContainer: Int,
        @ColorInt val onSecondaryContainer: Int,
        @ColorInt val surface: Int,
        @ColorInt val onSurface: Int,
        @ColorInt val surfaceVariant: Int,
        @ColorInt val onSurfaceVariant: Int,
        @ColorInt val outline: Int,
        @ColorInt val inverseSurface: Int,
        @ColorInt val inverseOnSurface: Int,
        @ColorInt val surfaceContainer: Int,
        @ColorInt val surfaceContainerHigh: Int,
        @ColorInt val surfaceContainerHighest: Int
    )

    private enum class Scheme(val key: String, @StyleRes val overlay: Int) {
        SYSTEM("system", R.style.ThemeOverlay_GestureEVO_Dynamic_System),
        SYSTEM_ACCENT("system_accent", R.style.ThemeOverlay_GestureEVO_System_Default),
        SYSTEM_DEFAULT("system_default", R.style.ThemeOverlay_GestureEVO_System_Default),
        FOREST("forest", R.style.ThemeOverlay_GestureEVO_Dynamic_Forest),
        CORAL("coral", R.style.ThemeOverlay_GestureEVO_Dynamic_Coral),
        OCEAN("ocean", R.style.ThemeOverlay_GestureEVO_Dynamic_Ocean),
        SUNSET("sunset", R.style.ThemeOverlay_GestureEVO_Dynamic_Sunset),
        MIDNIGHT("midnight", R.style.ThemeOverlay_GestureEVO_Dynamic_Midnight),
        PINK("pink", R.style.ThemeOverlay_GestureEVO_Dynamic_Pink),
        MAGICOS_11("magicos_11", R.style.ThemeOverlay_GestureEVO_Dynamic_MagicOS11),
        MAGICOS_11_2("magicos_11_2", R.style.ThemeOverlay_GestureEVO_Dynamic_MagicOS11_2),
        MAGICOS_11_3("magicos_11_3", R.style.ThemeOverlay_GestureEVO_Dynamic_MagicOS11_3),
        MAGICOS_11_4("magicos_11_4", R.style.ThemeOverlay_GestureEVO_Dynamic_MagicOS11_4),
        CUSTOM("custom", R.style.ThemeOverlay_GestureEVO_System_Default);

        companion object {
            fun fromKey(key: String) = entries.firstOrNull { it.key == key } ?: SYSTEM
        }
    }

    private data class PublishedColors(
        val primary: Int = 0,
        val inversePrimary: Int = 0,
        val primaryFixed: Int = 0,
        val onPrimaryContainer: Int = 0,
        val secondaryContainer: Int = 0,
        val onSecondaryContainer: Int = 0,
        val inverseOnSurface: Int = 0,
        val surfaceContainer: Int = 0,
        val surfaceContainerHigh: Int = 0,
        val surfaceContainerHighest: Int = 0,
        val onSurface: Int = 0,
        val onSurfaceVariant: Int = 0,
        val outline: Int = 0,
    )

    @Volatile
    private var selectedScheme: Scheme = Scheme.SYSTEM

    /** Opaque seed used by [Scheme.CUSTOM]. */
    @Volatile
    private var customSeedColor: Int = DEFAULT_CUSTOM_SEED

    /** Last seed edited in the unsaved "Custom" entry. */
    @Volatile
    private var plainCustomSeedColor: Int = DEFAULT_CUSTOM_SEED

    @Volatile
    private var savedCustomSchemes: List<SavedCustomColorScheme> = emptyList()

    @Volatile
    private var activeCustomSchemeId: String? = null

    val defaultCustomSeed: Int get() = DEFAULT_CUSTOM_SEED

    val customSchemes: List<SavedCustomColorScheme> get() = savedCustomSchemes

    val activeCustomScheme: String? get() = activeCustomSchemeId

    fun customSchemeKey(id: String): String = "$CUSTOM_SCHEME_PREFIX$id"

    fun isCustomSchemeKey(key: String): Boolean =
        key == Scheme.CUSTOM.key || key.startsWith(CUSTOM_SCHEME_PREFIX)

    /** Keeps a user-selected seed opaque before it is persisted or used as a dynamic color source. */
    fun normalizeCustomSeed(color: Int): Int = color or OPAQUE_MASK

    private var overlayInstalled = false
    private val revision = MutableStateFlow(0L)
    val themeRevision = revision.asStateFlow()
    private val activityRevisions = WeakHashMap<Activity, Long>()
    private val resumedActivities = WeakHashMap<Activity, Boolean>()
    private val pendingRecreations = WeakHashMap<Activity, Boolean>()
    private val mainHandler = Handler(Looper.getMainLooper())

    @Volatile
    private var published = PublishedColors()

    val inverseOnSurfaceColor: Int get() = published.inverseOnSurface
    val secondaryContainerColor: Int get() = published.secondaryContainer
    val onSecondaryContainerColor: Int get() = published.onSecondaryContainer
    val surfaceContainerHighestColor: Int get() = published.surfaceContainerHighest
    val onPrimaryContainerColor: Int get() = published.onPrimaryContainer
    val primaryFixedColor: Int get() = published.primaryFixed
    val primaryColor: Int get() = published.primary
    val inversePrimaryColor: Int get() = published.inversePrimary
    val surfaceContainerColor: Int get() = published.surfaceContainer
    val surfaceContainerHighColor: Int get() = published.surfaceContainerHigh
    val onSurfaceColor: Int get() = published.onSurface
    val onSurfaceVariantColor: Int get() = published.onSurfaceVariant
    val outlineColor: Int get() = published.outline

    suspend fun loadSavedScheme(context: Context, preferences: androidx.datastore.preferences.core.Preferences? = null) {
        val key = preferences?.readKey(KEY_DYNAMIC_COLOR_SCHEME, Scheme.SYSTEM.key)
            ?: context.settingsStore.readKey(KEY_DYNAMIC_COLOR_SCHEME, Scheme.SYSTEM.key)
        plainCustomSeedColor = (
            preferences?.readKey(KEY_DYNAMIC_COLOR_CUSTOM_SEED, DEFAULT_CUSTOM_SEED)
                ?: context.settingsStore.readKey(KEY_DYNAMIC_COLOR_CUSTOM_SEED, DEFAULT_CUSTOM_SEED)
            ).let(::normalizeCustomSeed)
        customSeedColor = plainCustomSeedColor
        loadSavedCustomSchemes(context, preferences)
        val saved = savedSchemeForKey(key)
        activeCustomSchemeId = saved?.id
        if (saved != null) {
            customSeedColor = normalizeCustomSeed(saved.seedColor)
        }
        selectedScheme = schemeForKey(key)
    }

    suspend fun loadSavedCustomSchemes(
        context: Context,
        preferences: androidx.datastore.preferences.core.Preferences? = null,
    ) {
        val json = preferences?.readKey(KEY_DYNAMIC_COLOR_CUSTOM_SCHEMES, "")
            ?: context.settingsStore.readKey(KEY_DYNAMIC_COLOR_CUSTOM_SCHEMES, "")
        savedCustomSchemes = if (json.isBlank()) {
            emptyList()
        } else {
            runCatching {
                MoshiUtils.toModel<List<SavedCustomColorScheme>>(json, format = true)
            }.getOrNull().orEmpty()
        }
    }

    fun findCustomSchemeByName(name: String): SavedCustomColorScheme? =
        savedCustomSchemes.firstOrNull { it.name.equals(name.trim(), ignoreCase = true) }

    suspend fun saveCustomColorScheme(
        context: Context,
        name: String,
        seedColor: Int,
    ): SaveCustomColorSchemeResult {
        val trimmedName = name.trim()
        val existing = findCustomSchemeByName(trimmedName)
        val scheme = if (existing != null) {
            existing.copy(
                name = trimmedName,
                seedColor = normalizeCustomSeed(seedColor),
            )
        } else {
            SavedCustomColorScheme(
                id = UUID.randomUUID().toString(),
                name = trimmedName,
                seedColor = normalizeCustomSeed(seedColor),
            )
        }
        savedCustomSchemes = if (existing != null) {
            savedCustomSchemes.map { if (it.id == existing.id) scheme else it }
        } else {
            savedCustomSchemes + scheme
        }
        persistCustomSchemes(context)
        return SaveCustomColorSchemeResult(scheme, existing != null)
    }

    suspend fun renameCustomColorScheme(
        context: Context,
        id: String,
        name: String,
    ): Boolean {
        val trimmedName = name.trim()
        if (trimmedName.isEmpty()) return false
        if (savedCustomSchemes.any { it.id != id && it.name.equals(trimmedName, ignoreCase = true) }) {
            return false
        }
        val existing = savedCustomSchemes.firstOrNull { it.id == id } ?: return false
        savedCustomSchemes = savedCustomSchemes.map {
            if (it.id == id) existing.copy(name = trimmedName) else it
        }
        persistCustomSchemes(context)
        return true
    }

    suspend fun deleteCustomColorScheme(
        context: Context,
        id: String,
    ): SavedCustomColorScheme? {
        val existing = savedCustomSchemes.firstOrNull { it.id == id } ?: return null
        savedCustomSchemes = savedCustomSchemes.filterNot { it.id == id }
        if (activeCustomSchemeId == id) {
            activeCustomSchemeId = null
        }
        persistCustomSchemes(context)
        return existing
    }

    private suspend fun persistCustomSchemes(context: Context) {
        context.settingsStore.saveKey(
            KEY_DYNAMIC_COLOR_CUSTOM_SCHEMES,
            MoshiUtils.toJson(savedCustomSchemes, format = true),
        )
    }

    private fun schemeForKey(key: String): Scheme =
        if (key.startsWith(CUSTOM_SCHEME_PREFIX)) Scheme.CUSTOM else Scheme.fromKey(key)

    private fun savedSchemeForKey(key: String): SavedCustomColorScheme? {
        if (!key.startsWith(CUSTOM_SCHEME_PREFIX)) return null
        val id = key.removePrefix(CUSTOM_SCHEME_PREFIX)
        return savedCustomSchemes.firstOrNull { it.id == id }
    }

    fun updateDynamicColorScheme(context: Context, key: String) {
        check(Looper.myLooper() == Looper.getMainLooper())
        val scheme = schemeForKey(key)
        val saved = savedSchemeForKey(key)
        val targetSeed = when {
            saved != null -> normalizeCustomSeed(saved.seedColor)
            scheme == Scheme.CUSTOM -> plainCustomSeedColor
            else -> customSeedColor
        }
        activeCustomSchemeId = saved?.id
        if (selectedScheme == scheme &&
            (scheme != Scheme.CUSTOM || customSeedColor == targetSeed)
        ) return
        selectedScheme = scheme
        if (scheme == Scheme.CUSTOM) {
            customSeedColor = targetSeed
        }
        // Publish the palette before notifying any views or services.
        publishThemeChange(context)
    }

    fun updateCustomColorSeed(context: Context, color: Int) {
        check(Looper.myLooper() == Looper.getMainLooper())
        val opaque = normalizeCustomSeed(color)
        plainCustomSeedColor = opaque
        if (selectedScheme == Scheme.CUSTOM && activeCustomSchemeId == null) {
            if (customSeedColor == opaque) return
            customSeedColor = opaque
            publishThemeChange(context)
        }
    }

    private fun publishThemeChange(context: Context) {
        refreshSurfaceColors(context.applicationContext)
        revision.value += 1
        resumedActivities.keys.toList().forEach(::recreateIfThemeChanged)
    }

    private fun contentBasedOptions(source: Int): DynamicColorsOptions =
        DynamicColorsOptions.Builder()
            .setContentBasedSource(source)
            .build()

    private fun recreateIfThemeChanged(activity: Activity) {
        if (activityRevisions[activity] == revision.value ||
            activity.isFinishing || activity.isDestroyed || pendingRecreations[activity] == true
        ) return
        pendingRecreations[activity] = true
        mainHandler.post {
            if (resumedActivities.containsKey(activity) && !activity.isFinishing && !activity.isDestroyed) {
                activity.recreate()
            } else {
                pendingRecreations.remove(activity)
            }
        }
    }

    private fun applyActivityColors(activity: Activity) {
        val scheme = resolvedScheme()
        // Keep the manifest theme (including transparent/floating window attributes).
        // Every new Activity starts with a fresh theme; only its color overlay changes.
        if (scheme == Scheme.CUSTOM && canUseCustomDynamicColors()) {
            DynamicColors.applyToActivityIfAvailable(
                activity, contentBasedOptions(customSeedColor)
            )
        } else if (scheme == Scheme.SYSTEM) {
            DynamicColors.applyToActivityIfAvailable(
                activity, DynamicColorsOptions.Builder().setThemeOverlay(scheme.overlay).build()
            )
        } else if (scheme == Scheme.SYSTEM_ACCENT &&
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
            DynamicColors.isDynamicColorAvailable()
        ) {
            DynamicColors.applyToActivityIfAvailable(
                activity, contentBasedOptions(resolveSystemAccent(activity))
            )
        } else {
            activity.theme.applyStyle(scheme.overlay, true)
        }
        ensureTransparentActivitiesStayClear(activity)
        activityRevisions[activity] = revision.value
    }

    private fun resolvedScheme(): Scheme =
        if (selectedScheme == Scheme.SYSTEM && Build.VERSION.SDK_INT < Build.VERSION_CODES.S) Scheme.FOREST
        else selectedScheme

    fun applyAppWideColors(application: Application) {
        if (!overlayInstalled) {
            overlayInstalled = true
            application.registerActivityLifecycleCallbacks(object :
                Application.ActivityLifecycleCallbacks {
                override fun onActivityPreCreated(activity: Activity, savedInstanceState: Bundle?) {
                    applyActivityColors(activity)
                }

                override fun onActivityCreated(activity: Activity, savedInstanceState: Bundle?) {
                    // Before Android 10, this runs inside super.onCreate, before view inflation.
                    if (!activityRevisions.containsKey(activity)) applyActivityColors(activity)
                }
                override fun onActivityStarted(activity: Activity) {}
                override fun onActivityResumed(activity: Activity) {
                    resumedActivities[activity] = true
                    recreateIfThemeChanged(activity)
                }
                override fun onActivityPaused(activity: Activity) {
                    resumedActivities.remove(activity)
                }
                override fun onActivityStopped(activity: Activity) {}
                override fun onActivitySaveInstanceState(activity: Activity, outState: Bundle) {}
                override fun onActivityDestroyed(activity: Activity) {
                    activityRevisions.remove(activity)
                    resumedActivities.remove(activity)
                    pendingRecreations.remove(activity)
                }
            })
        }
    }

    /** Best-effort OEM accent: resolve the platform DeviceDefault theme, which OEMs overlay. */
    private fun resolveSystemAccent(context: Context): Int {
        val fallback = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            context.getColor(android.R.color.system_accent1_500)
        } else {
            0xFF00B1FF.toInt()
        }
        val themeRes = if (context.isNightMode()) {
            android.R.style.Theme_DeviceDefault
        } else {
            android.R.style.Theme_DeviceDefault_Light
        }
        val themed = ContextThemeWrapper(context, themeRes)
        val accent = MaterialColors.getColor(themed, android.R.attr.colorAccent, fallback)
        val primary = MaterialColors.getColor(themed, android.R.attr.colorPrimary, accent)
        return if (android.graphics.Color.alpha(accent) != 0) accent else primary
    }

    fun dynamicThemedContext(base: Context): Context {
        val themed = ContextThemeWrapper(base, R.style.Theme_GestureEVO)
        val nightMode = if (base.isNightMode()) Configuration.UI_MODE_NIGHT_YES else Configuration.UI_MODE_NIGHT_NO
        if ((base.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) != nightMode) {
            themed.applyOverrideConfiguration(Configuration().apply { uiMode = nightMode })
        }
        val scheme = resolvedScheme()
        if (scheme == Scheme.SYSTEM && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            val overlay =
                if (themed.isNightMode())
                    MaterialR.style.ThemeOverlay_Material3_DynamicColors_Dark
                else
                    MaterialR.style.ThemeOverlay_Material3_DynamicColors_Light
            themed.theme.applyStyle(overlay, true)
        }
        if (scheme == Scheme.CUSTOM && canUseCustomDynamicColors()) {
            return DynamicColors.wrapContextIfAvailable(
                themed, contentBasedOptions(customSeedColor)
            )
        }
        if (scheme == Scheme.SYSTEM_ACCENT &&
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
            DynamicColors.isDynamicColorAvailable()
        ) {
            return DynamicColors.wrapContextIfAvailable(
                themed, contentBasedOptions(resolveSystemAccent(base))
            )
        }
        themed.theme.applyStyle(scheme.overlay, true)
        return themed
    }

    fun captureColor(context: Context, coroutineScope: CoroutineScope) =
        coroutineScope.launch(Dispatchers.Main.immediate) {
            refreshSurfaceColors(context)
        }

    fun captureSystemColorsWithThemedContext(base: Context) {
        captureSystemColors(dynamicThemedContext(base))
    }

    fun captureSystemColors(context: Context) {
        try {
            val fallback = paletteFor(context)
            published = PublishedColors(
                primary = MaterialColors.getColor(
                    context,
                    android.R.attr.colorPrimary,
                    fallback.primary
                ),
                inversePrimary = MaterialColors.getColor(
                    context,
                    MaterialR.attr.colorPrimaryInverse,
                    fallback.primaryInverse
                ),
                primaryFixed = MaterialColors.getColor(
                    context,
                    android.R.attr.colorPrimary,
                    fallback.primaryInverse
                ),
                onPrimaryContainer = MaterialColors.getColor(
                    context,
                    MaterialR.attr.colorOnPrimaryContainer,
                    fallback.onPrimaryContainer
                ),
                secondaryContainer = MaterialColors.getColor(
                    context,
                    MaterialR.attr.colorSecondaryContainer,
                    fallback.secondaryContainer
                ),
                onSecondaryContainer = MaterialColors.getColor(
                    context,
                    MaterialR.attr.colorOnSecondaryContainer,
                    fallback.onSecondaryContainer
                ),
                inverseOnSurface = MaterialColors.getColor(
                    context,
                    MaterialR.attr.colorOnSurfaceInverse,
                    fallback.inverseOnSurface
                ),
                surfaceContainer = MaterialColors.getColor(
                    context,
                    MaterialR.attr.colorSurfaceContainer,
                    fallback.surfaceContainer
                ),
                surfaceContainerHigh = MaterialColors.getColor(
                    context,
                    MaterialR.attr.colorSurfaceContainerHigh,
                    fallback.surfaceContainerHigh
                ),
                surfaceContainerHighest = MaterialColors.getColor(
                    context,
                    MaterialR.attr.colorSurfaceContainerHighest,
                    fallback.surfaceContainerHighest
                ),
                onSurface = MaterialColors.getColor(
                    context,
                    MaterialR.attr.colorOnSurface,
                    fallback.onSurface
                ),
                onSurfaceVariant = MaterialColors.getColor(
                    context,
                    MaterialR.attr.colorOnSurfaceVariant,
                    fallback.onSurfaceVariant
                ),
                outline = MaterialColors.getColor(
                    context,
                    MaterialR.attr.colorOutline,
                    fallback.outline
                ),
            )
            logDynamicColors()
        } catch (e: Exception) {
            Log.e(TAG, "Error saving colors: ${e.message}")
        }
    }

    fun useCustomColor(context: Context) {
        val palette = paletteFor(context)
        published = PublishedColors(
            primary = palette.primary,
            inversePrimary = palette.primaryInverse,
            primaryFixed = palette.primaryInverse,
            onPrimaryContainer = palette.onPrimaryContainer,
            secondaryContainer = palette.secondaryContainer,
            onSecondaryContainer = palette.onSecondaryContainer,
            inverseOnSurface = palette.inverseOnSurface,
            surfaceContainer = palette.surfaceContainer,
            surfaceContainerHigh = palette.surfaceContainerHigh,
            surfaceContainerHighest = palette.surfaceContainerHighest,
            onSurface = palette.onSurface,
            onSurfaceVariant = palette.onSurfaceVariant,
            outline = palette.outline,
        )
    }

    private fun paletteFor(context: Context): Palette {
        val scheme = resolvedScheme()
        val isDark = context.isNightMode()
        return when (scheme) {
            Scheme.FOREST -> loadPalette(context, "forest", isDark)
            Scheme.CORAL -> loadPalette(context, "coral", isDark)
            Scheme.OCEAN -> loadPalette(context, "ocean", isDark)
            Scheme.SUNSET -> loadPalette(context, "sunset", isDark)
            Scheme.MIDNIGHT -> loadPalette(context, "midnight", isDark)
            Scheme.PINK -> loadPalette(context, "pink", isDark)
            Scheme.SYSTEM_DEFAULT -> loadPalette(context, "system_default", isDark)
            Scheme.SYSTEM_ACCENT -> loadPalette(context, "system_default", isDark) // pre-S fallback
            Scheme.MAGICOS_11 -> loadPalette(context, "magicos_11", isDark)
            Scheme.MAGICOS_11_2 -> loadPalette(context, "magicos_11_2", isDark)
            Scheme.MAGICOS_11_3 -> loadPalette(context, "magicos_11_3", isDark)
            Scheme.MAGICOS_11_4 -> loadPalette(context, "magicos_11_4", isDark)
            Scheme.CUSTOM -> loadPalette(context, "system_default", isDark) // fallback when content-based dynamic colors are unavailable
            Scheme.SYSTEM -> loadPalette(context, "forest", isDark) // fallback for pre-S
        }
    }

    private val paletteResources = mapOf(
        "system_default" to mapOf(
            "primary" to R.color.system_default_primary,
            "onPrimary" to R.color.system_default_onPrimary,
            "primaryContainer" to R.color.system_default_primaryContainer,
            "onPrimaryContainer" to R.color.system_default_onPrimaryContainer,
            "primaryInverse" to R.color.system_default_primaryInverse,
            "secondaryContainer" to R.color.system_default_secondaryContainer,
            "onSecondaryContainer" to R.color.system_default_onSecondaryContainer,
            "surface" to R.color.system_default_surface,
            "onSurface" to R.color.system_default_onSurface,
            "surfaceVariant" to R.color.system_default_surfaceVariant,
            "onSurfaceVariant" to R.color.system_default_onSurfaceVariant,
            "outline" to R.color.system_default_outline,
            "inverseSurface" to R.color.system_default_inverseSurface,
            "inverseOnSurface" to R.color.system_default_inverseOnSurface,
            "surfaceContainer" to R.color.system_default_surfaceContainer,
            "surfaceContainerHigh" to R.color.system_default_surfaceContainerHigh,
            "surfaceContainerHighest" to R.color.system_default_surfaceContainerHighest,
        ),
        "magicos_11" to mapOf(
            "primary" to R.color.magicos_11_primary,
            "onPrimary" to R.color.magicos_11_onPrimary,
            "primaryContainer" to R.color.magicos_11_primaryContainer,
            "onPrimaryContainer" to R.color.magicos_11_onPrimaryContainer,
            "primaryInverse" to R.color.magicos_11_primaryInverse,
            "secondaryContainer" to R.color.magicos_11_secondaryContainer,
            "onSecondaryContainer" to R.color.magicos_11_onSecondaryContainer,
            "surface" to R.color.magicos_11_surface,
            "onSurface" to R.color.magicos_11_onSurface,
            "surfaceVariant" to R.color.magicos_11_surfaceVariant,
            "onSurfaceVariant" to R.color.magicos_11_onSurfaceVariant,
            "outline" to R.color.magicos_11_outline,
            "inverseSurface" to R.color.magicos_11_inverseSurface,
            "inverseOnSurface" to R.color.magicos_11_inverseOnSurface,
            "surfaceContainer" to R.color.magicos_11_surfaceContainer,
            "surfaceContainerHigh" to R.color.magicos_11_surfaceContainerHigh,
            "surfaceContainerHighest" to R.color.magicos_11_surfaceContainerHighest,
        ),
        "magicos_11_2" to mapOf(
            "primary" to R.color.magicos_11_2_primary,
            "onPrimary" to R.color.magicos_11_2_onPrimary,
            "primaryContainer" to R.color.magicos_11_2_primaryContainer,
            "onPrimaryContainer" to R.color.magicos_11_2_onPrimaryContainer,
            "primaryInverse" to R.color.magicos_11_2_primaryInverse,
            "secondaryContainer" to R.color.magicos_11_2_secondaryContainer,
            "onSecondaryContainer" to R.color.magicos_11_2_onSecondaryContainer,
            "surface" to R.color.magicos_11_2_surface,
            "onSurface" to R.color.magicos_11_2_onSurface,
            "surfaceVariant" to R.color.magicos_11_2_surfaceVariant,
            "onSurfaceVariant" to R.color.magicos_11_2_onSurfaceVariant,
            "outline" to R.color.magicos_11_2_outline,
            "inverseSurface" to R.color.magicos_11_2_inverseSurface,
            "inverseOnSurface" to R.color.magicos_11_2_inverseOnSurface,
            "surfaceContainer" to R.color.magicos_11_2_surfaceContainer,
            "surfaceContainerHigh" to R.color.magicos_11_2_surfaceContainerHigh,
            "surfaceContainerHighest" to R.color.magicos_11_2_surfaceContainerHighest,
        ),
        "magicos_11_3" to mapOf(
            "primary" to R.color.magicos_11_3_primary,
            "onPrimary" to R.color.magicos_11_3_onPrimary,
            "primaryContainer" to R.color.magicos_11_3_primaryContainer,
            "onPrimaryContainer" to R.color.magicos_11_3_onPrimaryContainer,
            "primaryInverse" to R.color.magicos_11_3_primaryInverse,
            "secondaryContainer" to R.color.magicos_11_3_secondaryContainer,
            "onSecondaryContainer" to R.color.magicos_11_3_onSecondaryContainer,
            "surface" to R.color.magicos_11_3_surface,
            "onSurface" to R.color.magicos_11_3_onSurface,
            "surfaceVariant" to R.color.magicos_11_3_surfaceVariant,
            "onSurfaceVariant" to R.color.magicos_11_3_onSurfaceVariant,
            "outline" to R.color.magicos_11_3_outline,
            "inverseSurface" to R.color.magicos_11_3_inverseSurface,
            "inverseOnSurface" to R.color.magicos_11_3_inverseOnSurface,
            "surfaceContainer" to R.color.magicos_11_3_surfaceContainer,
            "surfaceContainerHigh" to R.color.magicos_11_3_surfaceContainerHigh,
            "surfaceContainerHighest" to R.color.magicos_11_3_surfaceContainerHighest,
        ),
        "magicos_11_4" to mapOf(
            "primary" to R.color.magicos_11_4_primary,
            "onPrimary" to R.color.magicos_11_4_onPrimary,
            "primaryContainer" to R.color.magicos_11_4_primaryContainer,
            "onPrimaryContainer" to R.color.magicos_11_4_onPrimaryContainer,
            "primaryInverse" to R.color.magicos_11_4_primaryInverse,
            "secondaryContainer" to R.color.magicos_11_4_secondaryContainer,
            "onSecondaryContainer" to R.color.magicos_11_4_onSecondaryContainer,
            "surface" to R.color.magicos_11_4_surface,
            "onSurface" to R.color.magicos_11_4_onSurface,
            "surfaceVariant" to R.color.magicos_11_4_surfaceVariant,
            "onSurfaceVariant" to R.color.magicos_11_4_onSurfaceVariant,
            "outline" to R.color.magicos_11_4_outline,
            "inverseSurface" to R.color.magicos_11_4_inverseSurface,
            "inverseOnSurface" to R.color.magicos_11_4_inverseOnSurface,
            "surfaceContainer" to R.color.magicos_11_4_surfaceContainer,
            "surfaceContainerHigh" to R.color.magicos_11_4_surfaceContainerHigh,
            "surfaceContainerHighest" to R.color.magicos_11_4_surfaceContainerHighest,
        ),
        "forest" to mapOf(
            "primary" to R.color.forest_primary,
            "onPrimary" to R.color.forest_onPrimary,
            "primaryContainer" to R.color.forest_primaryContainer,
            "onPrimaryContainer" to R.color.forest_onPrimaryContainer,
            "primaryInverse" to R.color.forest_primaryInverse,
            "secondaryContainer" to R.color.forest_secondaryContainer,
            "onSecondaryContainer" to R.color.forest_onSecondaryContainer,
            "surface" to R.color.forest_surface,
            "onSurface" to R.color.forest_onSurface,
            "surfaceVariant" to R.color.forest_surfaceVariant,
            "onSurfaceVariant" to R.color.forest_onSurfaceVariant,
            "outline" to R.color.forest_outline,
            "inverseSurface" to R.color.forest_inverseSurface,
            "inverseOnSurface" to R.color.forest_inverseOnSurface,
            "surfaceContainer" to R.color.forest_surfaceContainer,
            "surfaceContainerHigh" to R.color.forest_surfaceContainerHigh,
            "surfaceContainerHighest" to R.color.forest_surfaceContainerHighest,
        ),
        "coral" to mapOf(
            "primary" to R.color.coral_primary,
            "onPrimary" to R.color.coral_onPrimary,
            "primaryContainer" to R.color.coral_primaryContainer,
            "onPrimaryContainer" to R.color.coral_onPrimaryContainer,
            "primaryInverse" to R.color.coral_primaryInverse,
            "secondaryContainer" to R.color.coral_secondaryContainer,
            "onSecondaryContainer" to R.color.coral_onSecondaryContainer,
            "surface" to R.color.coral_surface,
            "onSurface" to R.color.coral_onSurface,
            "surfaceVariant" to R.color.coral_surfaceVariant,
            "onSurfaceVariant" to R.color.coral_onSurfaceVariant,
            "outline" to R.color.coral_outline,
            "inverseSurface" to R.color.coral_inverseSurface,
            "inverseOnSurface" to R.color.coral_inverseOnSurface,
            "surfaceContainer" to R.color.coral_surfaceContainer,
            "surfaceContainerHigh" to R.color.coral_surfaceContainerHigh,
            "surfaceContainerHighest" to R.color.coral_surfaceContainerHighest,
        ),
        "ocean" to mapOf(
            "primary" to R.color.ocean_primary,
            "onPrimary" to R.color.ocean_onPrimary,
            "primaryContainer" to R.color.ocean_primaryContainer,
            "onPrimaryContainer" to R.color.ocean_onPrimaryContainer,
            "primaryInverse" to R.color.ocean_primaryInverse,
            "secondaryContainer" to R.color.ocean_secondaryContainer,
            "onSecondaryContainer" to R.color.ocean_onSecondaryContainer,
            "surface" to R.color.ocean_surface,
            "onSurface" to R.color.ocean_onSurface,
            "surfaceVariant" to R.color.ocean_surfaceVariant,
            "onSurfaceVariant" to R.color.ocean_onSurfaceVariant,
            "outline" to R.color.ocean_outline,
            "inverseSurface" to R.color.ocean_inverseSurface,
            "inverseOnSurface" to R.color.ocean_inverseOnSurface,
            "surfaceContainer" to R.color.ocean_surfaceContainer,
            "surfaceContainerHigh" to R.color.ocean_surfaceContainerHigh,
            "surfaceContainerHighest" to R.color.ocean_surfaceContainerHighest,
        ),
        "sunset" to mapOf(
            "primary" to R.color.sunset_primary,
            "onPrimary" to R.color.sunset_onPrimary,
            "primaryContainer" to R.color.sunset_primaryContainer,
            "onPrimaryContainer" to R.color.sunset_onPrimaryContainer,
            "primaryInverse" to R.color.sunset_primaryInverse,
            "secondaryContainer" to R.color.sunset_secondaryContainer,
            "onSecondaryContainer" to R.color.sunset_onSecondaryContainer,
            "surface" to R.color.sunset_surface,
            "onSurface" to R.color.sunset_onSurface,
            "surfaceVariant" to R.color.sunset_surfaceVariant,
            "onSurfaceVariant" to R.color.sunset_onSurfaceVariant,
            "outline" to R.color.sunset_outline,
            "inverseSurface" to R.color.sunset_inverseSurface,
            "inverseOnSurface" to R.color.sunset_inverseOnSurface,
            "surfaceContainer" to R.color.sunset_surfaceContainer,
            "surfaceContainerHigh" to R.color.sunset_surfaceContainerHigh,
            "surfaceContainerHighest" to R.color.sunset_surfaceContainerHighest,
        ),
        "midnight" to mapOf(
            "primary" to R.color.midnight_primary,
            "onPrimary" to R.color.midnight_onPrimary,
            "primaryContainer" to R.color.midnight_primaryContainer,
            "onPrimaryContainer" to R.color.midnight_onPrimaryContainer,
            "primaryInverse" to R.color.midnight_primaryInverse,
            "secondaryContainer" to R.color.midnight_secondaryContainer,
            "onSecondaryContainer" to R.color.midnight_onSecondaryContainer,
            "surface" to R.color.midnight_surface,
            "onSurface" to R.color.midnight_onSurface,
            "surfaceVariant" to R.color.midnight_surfaceVariant,
            "onSurfaceVariant" to R.color.midnight_onSurfaceVariant,
            "outline" to R.color.midnight_outline,
            "inverseSurface" to R.color.midnight_inverseSurface,
            "inverseOnSurface" to R.color.midnight_inverseOnSurface,
            "surfaceContainer" to R.color.midnight_surfaceContainer,
            "surfaceContainerHigh" to R.color.midnight_surfaceContainerHigh,
            "surfaceContainerHighest" to R.color.midnight_surfaceContainerHighest,
        ),
        "pink" to mapOf(
            "primary" to R.color.pink_primary,
            "onPrimary" to R.color.pink_onPrimary,
            "primaryContainer" to R.color.pink_primaryContainer,
            "onPrimaryContainer" to R.color.pink_onPrimaryContainer,
            "primaryInverse" to R.color.pink_primaryInverse,
            "secondaryContainer" to R.color.pink_secondaryContainer,
            "onSecondaryContainer" to R.color.pink_onSecondaryContainer,
            "surface" to R.color.pink_surface,
            "onSurface" to R.color.pink_onSurface,
            "surfaceVariant" to R.color.pink_surfaceVariant,
            "onSurfaceVariant" to R.color.pink_onSurfaceVariant,
            "outline" to R.color.pink_outline,
            "inverseSurface" to R.color.pink_inverseSurface,
            "inverseOnSurface" to R.color.pink_inverseOnSurface,
            "surfaceContainer" to R.color.pink_surfaceContainer,
            "surfaceContainerHigh" to R.color.pink_surfaceContainerHigh,
            "surfaceContainerHighest" to R.color.pink_surfaceContainerHighest,
        ),
    )

    private fun loadPalette(context: Context, prefix: String, isDark: Boolean): Palette {
        fun c(name: String) =
            ContextCompat.getColor(
                context,
                paletteResources.getValue(prefix).getValue(name)
            )
        return Palette(
            primary = c("primary"),
            onPrimary = c("onPrimary"),
            primaryContainer = c("primaryContainer"),
            onPrimaryContainer = c("onPrimaryContainer"),
            primaryInverse = c("primaryInverse"),
            secondaryContainer = c("secondaryContainer"),
            onSecondaryContainer = c("onSecondaryContainer"),
            surface = c("surface"),
            onSurface = c("onSurface"),
            surfaceVariant = c("surfaceVariant"),
            onSurfaceVariant = c("onSurfaceVariant"),
            outline = c("outline"),
            inverseSurface = c("inverseSurface"),
            inverseOnSurface = c("inverseOnSurface"),
            surfaceContainer = c("surfaceContainer"),
            surfaceContainerHigh = c("surfaceContainerHigh"),
            surfaceContainerHighest = c("surfaceContainerHighest")
        )
    }

    // Checks whether the context is in night mode.
    fun Context.isNightMode(): Boolean {
        return when (AppCompatDelegate.getDefaultNightMode()) {
            AppCompatDelegate.MODE_NIGHT_YES -> true
            AppCompatDelegate.MODE_NIGHT_NO -> false
            else -> (resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) ==
                Configuration.UI_MODE_NIGHT_YES
        }
    }

    private fun logDynamicColors() {
        Log.d(
            TAG,
            "colors => " +
                    "primary=${primaryColor.toHex()}, " +
                    "inversePrimary=${inversePrimaryColor.toHex()}, " +
                    "inverseOnSurface=${inverseOnSurfaceColor.toHex()}, " +
                    "secondaryContainer=${secondaryContainerColor.toHex()}, " +
                    "surfaceContainerHighest=${surfaceContainerHighestColor.toHex()}, " +
                    "onPrimaryContainer=${onPrimaryContainerColor.toHex()}, " +
                    "primaryFixed=${primaryFixedColor.toHex()}, " +
                    "surfaceContainerColor=${surfaceContainerColor.toHex()}, " +
                    "surfaceContainerHighColor=${surfaceContainerHighColor.toHex()}, " +
                    "onSurfaceColor=${onSurfaceColor.toHex()}, " +
                    "onSurfaceVariantColor=${onSurfaceVariantColor.toHex()}, " +
                    "outlineColor=${outlineColor.toHex()}"
        )
    }

    // Extension function: converts color integer to hexadecimal representation.
    private fun Int.toHex() = String.format("#%08X", this)

    private fun ensureTransparentActivitiesStayClear(activity: Activity) {
        val attrs = intArrayOf(android.R.attr.windowIsTranslucent)
        val array = activity.theme.obtainStyledAttributes(attrs)
        val isTranslucent = array.getBoolean(0, false)
        array.recycle()
        if (isTranslucent) {
            activity.window.setBackgroundDrawableResource(android.R.color.transparent)
        }
    }

    fun isWallpaperScheme(): Boolean =
        selectedScheme == Scheme.SYSTEM && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S

    private fun usesSystemGeneratedColors(): Boolean =
        selectedScheme == Scheme.SYSTEM ||
            (selectedScheme == Scheme.SYSTEM_ACCENT && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S)

    private fun canUseCustomDynamicColors(): Boolean =
        Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && DynamicColors.isDynamicColorAvailable()

    fun refreshSurfaceColors(context: Context) {
        if ((selectedScheme == Scheme.CUSTOM && canUseCustomDynamicColors()) ||
            usesSystemGeneratedColors()
        ) {
            captureSystemColorsWithThemedContext(context)
        } else {
            useCustomColor(context)
        }
    }

    /** Refreshes the published palette after a system-initiated day/night flip and
     *  bumps [themeRevision], so overlays whose themes were baked at construction
     *  (e.g. the external drop panel) get rebuilt against the new uiMode. */
    fun notifySystemThemeChanged(context: Context) {
        refreshSurfaceColors(context)
        revision.value += 1
    }

    fun applyBottomSheetSurface(dialog: com.google.android.material.bottomsheet.BottomSheetDialog) {
        val sheet =
            dialog.findViewById<FrameLayout>(com.google.android.material.R.id.design_bottom_sheet)
                ?: return
        val ctx = sheet.context
        val surface = surfaceContainerColor.takeIf { it != 0 }
            ?: MaterialColors.getColor(
                ctx,
                com.google.android.material.R.attr.colorSurface,
                0
            )
        val shape = sheet.background as? MaterialShapeDrawable
        if (shape != null) {
            shape.fillColor = ColorStateList.valueOf(surface)
            shape.tintList = ColorStateList.valueOf(surface)
        } else {
            ViewCompat.setBackgroundTintList(sheet, ColorStateList.valueOf(surface))
        }
    }
}
