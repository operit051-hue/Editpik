package com.bolpik.studio.baselineprofile

import androidx.benchmark.macro.BaselineProfileMode
import androidx.benchmark.macro.CompilationMode
import androidx.benchmark.macro.FrameTimingMetric
import androidx.benchmark.macro.StartupMode
import androidx.benchmark.macro.StartupTimingMetric
import androidx.benchmark.macro.junit4.MacrobenchmarkRule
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
 * Verifies cold startup (TTID/TTFD) and Compose UI frame timing improvements
 * comparing CompilationMode.None() against CompilationMode.Partial(BaselineProfileMode.Require).
 */
@RunWith(AndroidJUnit4::class)
@LargeTest
class StartupBenchmarks {

    @get:Rule
    val rule = MacrobenchmarkRule()

    private val targetPackage: String
        get() = InstrumentationRegistry.getArguments().getString("targetAppId") ?: "com.bolpik.studio"

    @Test
    fun startupCompilationNone() = startup(CompilationMode.None())

    @Test
    fun startupCompilationBaselineProfiles() = startup(
        CompilationMode.Partial(baselineProfileMode = BaselineProfileMode.Require)
    )

    @Test
    fun scrollAndNavigationFrameTimingBaselineProfiles() {
        rule.measureRepeated(
            packageName = targetPackage,
            metrics = listOf(FrameTimingMetric()),
            compilationMode = CompilationMode.Partial(baselineProfileMode = BaselineProfileMode.Require),
            startupMode = StartupMode.WARM,
            iterations = 5,
            setupBlock = {
                pressHome()
                startActivityAndWait()
            }
        ) {
            device.wait(Until.hasObject(By.res("home_open_gallery_button")), 5_000)
            device.findObject(By.scrollable(true))?.fling(Direction.DOWN)
            device.findObject(By.res("nav_presets"))?.click()
            device.wait(Until.hasObject(By.res("presets_apply_button")), 5_000)
            device.findObject(By.res("nav_collage"))?.click()
            device.wait(Until.hasObject(By.res("collage_edit_studio_button")), 5_000)
        }
    }

    private fun startup(compilationMode: CompilationMode) {
        rule.measureRepeated(
            packageName = targetPackage,
            metrics = listOf(StartupTimingMetric()),
            compilationMode = compilationMode,
            startupMode = StartupMode.COLD,
            iterations = 10,
            setupBlock = {
                pressHome()
            }
        ) {
            startActivityAndWait()
            device.wait(Until.hasObject(By.res("home_open_gallery_button")), 5_000)
        }
    }
}
