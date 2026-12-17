package app.nova

import android.Manifest
import android.app.ActivityManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.res.Configuration
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Environment
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Density
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.unit.dp
import androidx.compose.ui.graphics.Color
import app.nova.core.design.rgb
import app.nova.core.common.ColorMath
import app.nova.core.common.ThemeSpec
import app.nova.core.design.NovaTheme
import app.nova.core.design.novaTokens
import java.util.Locale

class MainActivity : ComponentActivity() {
    private var granted by mutableStateOf(false)
    private var resumeCount by mutableIntStateOf(0)
    private var themeMode by mutableIntStateOf(0)
    private var asked by mutableStateOf(false)
    private var incoming by mutableStateOf<Intent?>(null)

    private val legacyRequest =
        registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { granted = hasAccess() }

    override fun attachBaseContext(base: Context) {
        val language = base.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString("language", null)
        if (language == null) {
            super.attachBaseContext(base)
            return
        }
        val config = Configuration(base.resources.configuration)
        val locale = Locale.forLanguageTag(language)
        config.setLocale(locale)
        config.setLayoutDirection(locale)
        super.attachBaseContext(base.createConfigurationContext(config))
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        // Ask for the highest refresh rate the screen offers (120 Hz where supported) at the current resolution.
        runCatching {
            val display = if (android.os.Build.VERSION.SDK_INT >= 30) display else @Suppress("DEPRECATION") windowManager.defaultDisplay
            val current = display?.mode
            val best = display?.supportedModes
                ?.filter { current != null && it.physicalWidth == current.physicalWidth && it.physicalHeight == current.physicalHeight }
                ?.maxByOrNull { it.refreshRate }
            if (best != null) window.attributes = window.attributes.apply { preferredDisplayModeId = best.modeId }
        }
        val external = intent.action in setOf(Intent.ACTION_VIEW, Intent.ACTION_SEND, Intent.ACTION_SEND_MULTIPLE)
        if (external && savedInstanceState == null) incoming = intent
        // Weak devices skip the decorative animations.
        val lowRam = getSystemService(ActivityManager::class.java).isLowRamDevice
        val prefs = getSharedPreferences(PREFS, MODE_PRIVATE)
        themeMode = prefs.getInt("theme", 1)
        var accent by mutableStateOf(prefs.getInt("accent", DEFAULT_ACCENT))
        var background by mutableStateOf(prefs.getInt("background", DEFAULT_BACKGROUND))
        var editingColors by mutableStateOf(false)
        var animations by mutableStateOf(prefs.getBoolean("animations", true))
        var depth by mutableStateOf(prefs.getInt("depth", 6))
        var corner by mutableStateOf(prefs.getInt("corner", 24))
        var style by mutableStateOf(prefs.getInt("style", 11).coerceIn(0, ThemeSpec.MAX_STYLE))
        var secondary by mutableStateOf(prefs.getInt("secondary", -1))
        var shadow by mutableStateOf(prefs.getInt("shadow", 100))
        var highlight by mutableStateOf(prefs.getInt("highlight", 100))
        var gradient by mutableStateOf(prefs.getInt("gradient", -1))
        var hapticsOn by mutableStateOf(prefs.getBoolean("haptics", true))
        var fontScale by mutableStateOf(prefs.getFloat("font_scale", 1f).coerceIn(0.8f, 1.4f))
        fun applyTheme(theme: ThemeSpec) {
            accent = theme.accent
            background = theme.background
            depth = theme.depth
            corner = theme.corner
            style = theme.style
            secondary = theme.secondary
            shadow = theme.shadow
            highlight = theme.highlight
            gradient = theme.gradient
            prefs.edit()
                .putInt("secondary", theme.secondary)
                .putInt("shadow", theme.shadow)
                .putInt("highlight", theme.highlight)
                .putInt("gradient", theme.gradient)
                .putInt("style", theme.style)
                .putInt("accent", theme.accent)
                .putInt("background", theme.background)
                .putInt("depth", theme.depth)
                .putInt("corner", theme.corner)
                .apply()
        }
        // Respects the system "remove animations" setting.
        val systemAnimations = Settings.Global.getFloat(contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f) != 0f && !lowRam
        setContent {
            val systemDark = when (themeMode) {
                1 -> true
                2 -> false
                else -> isSystemInDarkTheme()
            }
            // A custom background decides for itself whether the dark palette applies.
            val dark = if (background < 0) systemDark else ColorMath.onColor(background) == 0xFFFFFF
            val hi = highlight / 100f
            val sh = shadow / 100f
            val base = if (background < 0) {
                novaTokens(dark, accent, shadowIntensity = sh, highlightIntensity = hi)
            } else {
                novaTokens(dark, accent, background, shadowIntensity = sh, highlightIntensity = hi)
            }
            val tokens = base.copy(
                depth = depth.dp, corner = corner.dp, style = style, highlight = hi,
                secondary = if (secondary < 0) Color.Unspecified else rgb(secondary),
                gradient = if (gradient < 0) Color.Unspecified else rgb(gradient),
            )
            val density = LocalDensity.current
            CompositionLocalProvider(
                LocalDensity provides Density(density.density, density.fontScale * fontScale),
                app.nova.core.design.LocalNovaHaptics provides hapticsOn,
            ) {
            NovaTheme(tokens, dark, animations && systemAnimations) {
                if (!granted) {
                    PermissionScreen(asked, ::requestAccess)
                } else if (intent.action == Intent.ACTION_GET_CONTENT) {
                    PickerScreen(intent)
                } else {
                    AppScreen(
                        incoming = incoming,
                        onIncomingDone = { incoming = null },
                        resumeCount = resumeCount,
                        settings = AppSettings(themeMode, animations && systemAnimations, accent, style, fontScale, ThemeSpec(accent, background, depth, corner, style, secondary, shadow, highlight, gradient)),
                        onRequestAccess = ::requestAccess,
                        onThemeMode = {
                            themeMode = it
                            // Following light or dark again means dropping any fixed background.
                            background = -1
                            prefs.edit().putInt("theme", it).putInt("background", -1).apply()
                        },
                        onAccent = {
                            accent = it
                            prefs.edit().putInt("accent", it).apply()
                        },
                        onPreset = { applyTheme(it) },
                        onStyle = {
                            style = it
                            prefs.edit().putInt("style", it).apply()
                        },
                        haptics = hapticsOn,
                        onHaptics = {
                            hapticsOn = it
                            prefs.edit().putBoolean("haptics", it).apply()
                        },
                        onFontScale = {
                            fontScale = it
                            prefs.edit().putFloat("font_scale", it).apply()
                        },
                        onColors = { editingColors = true },
                        onAnimations = {
                            animations = it
                            prefs.edit().putBoolean("animations", it).apply()
                        },
                        onSwitchLanguage = {
                            val current = resources.configuration.locales[0].language
                            prefs.edit().putString("language", if (current == "fa") "en" else "fa").apply()
                            recreate()
                        },
                    )
                }
                if (editingColors) {
                    ColorDialog(ThemeSpec(accent, background, depth, corner, style, secondary, shadow, highlight, gradient), { editingColors = false }) { theme ->
                        applyTheme(theme)
                        editingColors = false
                    }
                }
            }
            }
        }
    }

    override fun onResume() {
        super.onResume()
        granted = hasAccess()
        resumeCount++
    }

    private fun hasAccess(): Boolean =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            Environment.isExternalStorageManager()
        } else {
            checkSelfPermission(Manifest.permission.WRITE_EXTERNAL_STORAGE) == PackageManager.PERMISSION_GRANTED
        }

    private fun requestAccess() {
        asked = true
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            val specific = Intent(
                Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION,
                Uri.parse("package:$packageName"),
            )
            runCatching { startActivity(specific) }.onFailure {
                runCatching { startActivity(Intent(Settings.ACTION_MANAGE_ALL_FILES_ACCESS_PERMISSION)) }
            }
        } else {
            legacyRequest.launch(
                arrayOf(Manifest.permission.READ_EXTERNAL_STORAGE, Manifest.permission.WRITE_EXTERNAL_STORAGE),
            )
        }
    }

    private companion object {
        const val PREFS = "settings"
        const val DEFAULT_ACCENT = 0xFFB300
        const val DEFAULT_BACKGROUND = 0x0C0C10
    }
}
