package com.deniscerri.ytdl.util

import android.app.Activity
import android.app.UiModeManager
import android.content.ComponentName
import android.content.Context
import android.content.pm.PackageManager
import android.content.res.Configuration
import android.content.res.Resources
import android.os.ParcelFileDescriptor
import android.os.SystemClock
import android.graphics.Color
import android.util.TypedValue
import androidx.appcompat.app.AppCompatDelegate
import androidx.preference.PreferenceManager
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.filters.SdkSuppress
import androidx.test.platform.app.InstrumentationRegistry
import com.google.android.material.R as MaterialR
import com.google.common.truth.Truth.assertThat
import org.junit.After
import org.junit.Before
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class ThemeUtilInstrumentedTest {
    private val context
        get() = InstrumentationRegistry.getInstrumentation().targetContext

    private val themeKeys = setOf(
        "use_theme_presets", "theme_preset_auto_mode", "theme_preset_light_id",
        "theme_preset_dark_id", "theme_preset_concrete_id", "ytdlnis_theme"
    )
    private var savedPreferences: Map<String, *> = emptyMap<String, Any>()
    private var savedIconStates = emptyMap<ComponentName, Int>()
    private var savedNightMode = AppCompatDelegate.MODE_NIGHT_FOLLOW_SYSTEM

    @Before
    fun setUp() {
        val prefs = PreferenceManager.getDefaultSharedPreferences(context)
        savedPreferences = prefs.all.filterKeys { it in themeKeys }
        savedNightMode = AppCompatDelegate.getDefaultNightMode()
        savedIconStates = ThemeUtil.availableIcons.associate { icon ->
            val component = ComponentName(context.packageName, "com.deniscerri.ytdl." + icon.activityAlias)
            component to context.packageManager.getComponentEnabledSetting(component)
        }
        val editor = prefs.edit()
        themeKeys.forEach { editor.remove(it) }
        check(editor.commit())
        setAppNightMode(AppCompatDelegate.MODE_NIGHT_FOLLOW_SYSTEM)
    }

    @After
    fun tearDown() {
        val editor = PreferenceManager.getDefaultSharedPreferences(context).edit()
        themeKeys.forEach { editor.remove(it) }
        savedPreferences.forEach { (key, value) ->
            when (value) {
                is Boolean -> editor.putBoolean(key, value)
                is String -> editor.putString(key, value)
                is Int -> editor.putInt(key, value)
                is Long -> editor.putLong(key, value)
                is Float -> editor.putFloat(key, value)
                is Set<*> -> editor.putStringSet(key, value.filterIsInstance<String>().toSet())
            }
        }
        try {
            check(editor.commit())
        } finally {
            try {
                savedIconStates.forEach { (component, state) ->
                    context.packageManager.setComponentEnabledSetting(component, state, PackageManager.DONT_KILL_APP)
                }
            } finally {
                setAppNightMode(savedNightMode)
            }
        }
    }

    private fun setAppNightMode(mode: Int) {
        InstrumentationRegistry.getInstrumentation().runOnMainSync {
            AppCompatDelegate.setDefaultNightMode(mode)
        }
    }

    @Test
    fun updateTheme_automaticPresetResetsLegacyDarkModeAndUsesLightPreset() {
        PreferenceManager.getDefaultSharedPreferences(context).edit()
            .putBoolean("use_theme_presets", true)
            .putBoolean("theme_preset_auto_mode", true)
            .putString("theme_preset_light_id", ThemeUtil.ThemePreset.Classic.value)
            .putString("theme_preset_dark_id", ThemeUtil.ThemePreset.Dark.value)
            .putString("ytdlnis_theme", "Dark")
            .commit()
        setAppNightMode(AppCompatDelegate.MODE_NIGHT_YES)

        ActivityScenario.launch(ThemeUtilTestActivity::class.java).use { scenario ->
            scenario.onActivity { activity ->
                ThemeUtil.updateTheme(activity)

                assertThat(AppCompatDelegate.getDefaultNightMode())
                    .isEqualTo(AppCompatDelegate.MODE_NIGHT_FOLLOW_SYSTEM)
                assertThat(activity.themeColor(MaterialR.attr.colorPrimary))
                    .isEqualTo(Color.parseColor("#639eff"))
            }
        }
    }

    @Test
    fun updateTheme_automaticPresetUsesDarkPresetInNightMode() {
        PreferenceManager.getDefaultSharedPreferences(context).edit()
            .putBoolean("use_theme_presets", true)
            .putBoolean("theme_preset_auto_mode", true)
            .putString("theme_preset_light_id", ThemeUtil.ThemePreset.Classic.value)
            .putString("theme_preset_dark_id", ThemeUtil.ThemePreset.Dark.value)
            .commit()

        ActivityScenario.launch(ThemeUtilDarkTestActivity::class.java).use { scenario ->
            scenario.onActivity { activity ->
                ThemeUtil.updateTheme(activity)

                assertThat(AppCompatDelegate.getDefaultNightMode())
                    .isEqualTo(AppCompatDelegate.MODE_NIGHT_FOLLOW_SYSTEM)
                assertThat(activity.themeColor(MaterialR.attr.colorSurface))
                    .isEqualTo(Color.parseColor("#131313"))
            }
        }
    }

    @Test
    @SdkSuppress(minSdkVersion = 29)
    fun updateTheme_appCompatAutomaticLightPresetAfterRecreation() {
        assertAppCompatAutomaticPreset(false)
    }

    @Test
    @SdkSuppress(minSdkVersion = 29)
    fun updateTheme_appCompatAutomaticDarkPresetAfterRecreation() {
        assertAppCompatAutomaticPreset(true)
    }

    private fun assertAppCompatAutomaticPreset(dark: Boolean) {
        val uiModeManager = context.getSystemService(Context.UI_MODE_SERVICE) as UiModeManager
        val previous = when (uiModeManager.nightMode) {
            UiModeManager.MODE_NIGHT_NO -> "no"
            UiModeManager.MODE_NIGHT_YES -> "yes"
            UiModeManager.MODE_NIGHT_AUTO -> "auto"
            else -> null
        }
        // Do not change a custom schedule that cannot be restored exactly.
        assumeTrue("System night mode must be restorable", previous != null)
        val expectedMode = if (dark) Configuration.UI_MODE_NIGHT_YES else Configuration.UI_MODE_NIGHT_NO
        try {
            shellNightMode(if (dark) "yes" else "no")
            val deadline = SystemClock.uptimeMillis() + 10000
            while ((Resources.getSystem().configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) != expectedMode &&
                SystemClock.uptimeMillis() < deadline) {
                SystemClock.sleep(100)
            }
            assertThat(Resources.getSystem().configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK)
                .isEqualTo(expectedMode)
            check(PreferenceManager.getDefaultSharedPreferences(context).edit()
                .putBoolean("use_theme_presets", true)
                .putBoolean("theme_preset_auto_mode", true)
                .putString("theme_preset_light_id", ThemeUtil.ThemePreset.Classic.value)
                .putString("theme_preset_dark_id", ThemeUtil.ThemePreset.Dark.value)
                .commit())
            ActivityScenario.launch(ThemeUtilAppCompatTestActivity::class.java).use { scenario ->
                fun assertPreset() {
                    scenario.onActivity { activity ->
                        assertThat(AppCompatDelegate.getDefaultNightMode())
                            .isEqualTo(AppCompatDelegate.MODE_NIGHT_FOLLOW_SYSTEM)
                        val expectedColor = if (dark) "#131313" else "#ffffff"
                        assertThat(activity.themeColor(MaterialR.attr.colorSurface))
                            .isEqualTo(Color.parseColor(expectedColor))
                    }
                }
                assertPreset()
                scenario.recreate()
                assertPreset()
            }
        } finally {
            shellNightMode(checkNotNull(previous))
        }
    }

    private fun shellNightMode(mode: String) {
        val automation = InstrumentationRegistry.getInstrumentation().uiAutomation
        ParcelFileDescriptor.AutoCloseInputStream(
            automation.executeShellCommand("cmd uimode night $mode")
        ).bufferedReader().use { it.readText() }
    }

    @Test
    fun updateTheme_darkConcretePresetEnablesNightModeAndAppliesPreset() {
        PreferenceManager.getDefaultSharedPreferences(context).edit()
            .putBoolean("use_theme_presets", true)
            .putBoolean("theme_preset_auto_mode", false)
            .putString("theme_preset_concrete_id", ThemeUtil.ThemePreset.Dark.value)
            .commit()
        setAppNightMode(AppCompatDelegate.MODE_NIGHT_NO)

        ActivityScenario.launch(ThemeUtilTestActivity::class.java).use { scenario ->
            scenario.onActivity { activity ->
                ThemeUtil.updateTheme(activity)

                assertThat(AppCompatDelegate.getDefaultNightMode())
                    .isEqualTo(AppCompatDelegate.MODE_NIGHT_YES)
                assertThat(activity.themeColor(MaterialR.attr.colorSurface))
                    .isEqualTo(Color.parseColor("#131313"))
            }
        }
    }
}

private fun Activity.themeColor(attribute: Int): Int {
    val value = TypedValue()
    theme.resolveAttribute(attribute, value, true)
    return value.data
}
