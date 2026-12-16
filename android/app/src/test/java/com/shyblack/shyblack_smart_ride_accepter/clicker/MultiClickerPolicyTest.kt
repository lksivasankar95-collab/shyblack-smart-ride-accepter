package com.shyblack.shyblack_smart_ride_accepter.clicker

import com.shyblack.shyblack_smart_ride_accepter.clicker.MultiClickerPolicy.Reason
import com.shyblack.shyblack_smart_ride_accepter.platform.RidePlatform
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class MultiClickerPolicyTest {
    private val rapido = RidePlatform.RAPIDO.packageNames.first()
    private val uber = RidePlatform.UBER.packageNames.first()

    private fun ready(
        config: MultiClickerPolicy.Config = MultiClickerPolicy.Config(
            enabled = true, x = 540, y = 2000, savedWidth = 1080, savedHeight = 2400,
        ),
        target: String? = rapido,
    ) = MultiClickerPolicy.Inputs(
        config = config,
        complianceAuthorized = true,
        monitoringRunning = true,
        positioning = false,
        displayWidth = 1080,
        displayHeight = 2400,
        screenInteractive = true,
        phoneCallBlocks = false,
        secureAppActive = false,
        shyBlackActing = false,
        previousTapInFlight = false,
        targetPackage = target,
        enabledPlatforms = setOf(RidePlatform.RAPIDO, RidePlatform.UBER, RidePlatform.OLA),
    )

    @Test
    fun `taps when every gate allows it, over an enabled ride app`() {
        val decision = MultiClickerPolicy.decide(ready())
        assertTrue(decision.tap)
        assertEquals(RidePlatform.RAPIDO, decision.platform)
    }

    @Test
    fun `default config is off and has no position`() {
        val config = MultiClickerPolicy.Config()
        assertFalse(config.enabled)
        assertFalse(config.hasPosition)
        assertEquals(Reason.OFF, MultiClickerPolicy.decide(ready(config = config)).reason)
    }

    @Test
    fun `each safety gate blocks the tap`() {
        val base = ready()
        val cases = mapOf(
            Reason.COMPLIANCE_BLOCKED to base.copy(complianceAuthorized = false),
            Reason.MONITORING_NOT_RUNNING to base.copy(monitoringRunning = false),
            Reason.POSITIONING to base.copy(positioning = true),
            Reason.SCREEN_OFF to base.copy(screenInteractive = false),
            Reason.PHONE_CALL to base.copy(phoneCallBlocks = true),
            Reason.SECURE_APP to base.copy(secureAppActive = true),
            Reason.SHYBLACK_ACTING to base.copy(shyBlackActing = true),
            Reason.TAP_IN_FLIGHT to base.copy(previousTapInFlight = true),
        )
        for ((reason, input) in cases) {
            val decision = MultiClickerPolicy.decide(input)
            assertEquals(reason, decision.reason)
            assertFalse(reason.name, decision.tap)
        }
    }

    @Test
    fun `never taps outside an enabled ride app`() {
        for (pkg in listOf(null, "com.android.systemui", "com.shyblack.shyblack_smart_ride_accepter",
            "com.google.android.apps.nbu.paisa.user", "com.phonepe.app", "org.videolan.vlc")) {
            assertEquals(pkg.toString(), Reason.NOT_RIDE_APP, MultiClickerPolicy.decide(ready(target = pkg)).reason)
        }
        val onlyRapido = ready(target = uber).copy(enabledPlatforms = setOf(RidePlatform.RAPIDO))
        assertEquals(Reason.PLATFORM_NOT_ENABLED, MultiClickerPolicy.decide(onlyRapido).reason)
    }

    @Test
    fun `rotation or resolution change pauses until position is set again`() {
        val rotated = ready().copy(displayWidth = 2400, displayHeight = 1080)
        assertEquals(Reason.DISPLAY_CHANGED, MultiClickerPolicy.decide(rotated).reason)
    }

    @Test
    fun `missing position never taps`() {
        val config = MultiClickerPolicy.Config(enabled = true)
        assertEquals(Reason.NO_POSITION, MultiClickerPolicy.decide(ready(config = config)).reason)
    }

    @Test
    fun `interval is clamped and manual positions must be on screen`() {
        assertEquals(MultiClickerPolicy.MIN_INTERVAL_MS, MultiClickerPolicy.clampInterval(10))
        assertEquals(MultiClickerPolicy.MAX_INTERVAL_MS, MultiClickerPolicy.clampInterval(99_999))
        assertEquals(1_500L, MultiClickerPolicy.clampInterval(1_500))
        assertTrue(MultiClickerPolicy.validPosition(0, 0, 1080, 2400))
        assertTrue(MultiClickerPolicy.validPosition(1079, 2399, 1080, 2400))
        assertFalse(MultiClickerPolicy.validPosition(1080, 100, 1080, 2400))
        assertFalse(MultiClickerPolicy.validPosition(-1, 100, 1080, 2400))
        assertFalse(MultiClickerPolicy.validPosition(10, 10, 0, 0))
    }

    @Test
    fun `uber uses the longer press, others a normal tap`() {
        assertEquals(MultiClickerPolicy.UBER_TAP_DURATION_MS, MultiClickerPolicy.tapDurationMs(RidePlatform.UBER))
        assertEquals(MultiClickerPolicy.TAP_DURATION_MS, MultiClickerPolicy.tapDurationMs(RidePlatform.RAPIDO))
    }
}
