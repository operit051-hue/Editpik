package com.bolpik.studio.baselineprofile

import androidx.benchmark.macro.junit4.BaselineProfileRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.filters.LargeTest
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.By
import androidx.test.uiautomator.Direction
import androidx.test.uiautomator.Until
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Generates Startup & Baseline Profiles for Bolpik Studio (`com.bolpik.studio`).
 *
 * Run via:
 *   ./gradlew :app:generateBaselineProfile
 * or with a Gradle Managed Device:
 *   ./gradlew :app:generateBaselineProfile -Pandroid.testInstrumentationRunnerArguments.androidx.benchmark.enabledRules=BaselineProfile
 */
@RunWith(AndroidJUnit4::class)
@LargeTest
class BaselineProfileGenerator {

    @get:Rule
    val rule = BaselineProfileRule()

    private val targetPackage: String
        get() = InstrumentationRegistry.getArguments().getString("targetAppId") ?: "com.bolpik.studio"

    @Test
    fun generateStartupProfile() {
        rule.collect(
            packageName = targetPackage,
            includeInStartupProfile = true,
            maxIterations = 5
        ) {
            pressHome()
            startActivityAndWait()
            device.wait(Until.hasObject(By.res("home_open_gallery_button")), 5_000)
        }
    }

    @Test
    fun generateCriticalUserJourneys() {
        rule.collect(
            packageName = targetPackage,
            includeInStartupProfile = false,
            maxIterations = 5
        ) {
            pressHome()
            startActivityAndWait()

            // 1. Home hub scroll & Bento inspection
            device.wait(Until.hasObject(By.res("home_open_gallery_button")), 5_000)
            device.findObject(By.scrollable(true))?.let { scrollable ->
                scrollable.fling(Direction.DOWN)
                device.waitForIdle()
                scrollable.fling(Direction.UP)
            }

            // 2. Navigate to Projects screen
            device.findObject(By.res("nav_projects"))?.click()
            device.waitForIdle()

            // 3. Navigate to Presets screen, scroll pager & open sample in Editor
            device.findObject(By.res("nav_presets"))?.click()
            device.wait(Until.hasObject(By.res("presets_apply_button")), 5_000)
            device.findObject(By.res("presets_apply_button"))?.click()

            // 4. Exercise Editor canvas, Adjustments, Filters, Crop, Compare & Export Studio
            device.wait(Until.hasObject(By.res("editor_export_button")), 5_000)
            device.findObject(By.res("editor_tab_filters"))?.click()
            device.waitForIdle()
            device.findObject(By.res("filter_item_bolpik_cine"))?.click()
            device.waitForIdle()

            device.findObject(By.res("editor_tab_crop"))?.click()
            device.waitForIdle()
            device.findObject(By.res("editor_compare_button"))?.click()
            device.waitForIdle()
            device.findObject(By.res("editor_compare_button"))?.click()

            device.findObject(By.res("editor_export_button"))?.click()
            device.wait(Until.hasObject(By.res("export_save_button")), 5_000)
            device.pressBack()
            device.waitForIdle()
            device.pressBack()
            device.waitForIdle()

            // 5. Navigate to Collage Studio and switch templates
            device.findObject(By.res("nav_collage"))?.click()
            device.wait(Until.hasObject(By.res("collage_edit_studio_button")), 5_000)
            device.findObject(By.res("collage_template_four_bento"))?.click()
            device.waitForIdle()
        }
    }
}
