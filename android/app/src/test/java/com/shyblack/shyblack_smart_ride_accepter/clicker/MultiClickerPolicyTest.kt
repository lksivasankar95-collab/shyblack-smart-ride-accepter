package com.shyblack.shyblack_smart_ride_accepter.clicker

import com.shyblack.shyblack_smart_ride_accepter.clicker.MultiClickerPolicy.Reason
import com.shyblack.shyblack_smart_ride_accepter.clicker.MultiClickerPolicy.TapPoint
import com.shyblack.shyblack_smart_ride_accepter.platform.RidePlatform
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class MultiClickerPolicyTest {
    private val rapido = RidePlatform.RAPIDO.packageNames.first()
    private val uber = RidePlatform.UBER.packageNames.first()
    private val point = TapPoint(540, 2000, 1080, 2400)

    private fun ready(
        config: MultiClickerPolicy.Config = MultiClickerPolicy.Config(enabled = true, points = listOf(point)),
        target: String? = rapido,
    ) = MultiClickerPolicy.Inputs(
        config = config,
        point = config.points.firstOrNull(),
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
        premium = true,
        offerPlatforms = setOf(RidePlatform.RAPIDO, RidePlatform.UBER, RidePlatform.OLA),
    )

    @Test
    fun `taps when every gate allows it, over an enabled ride app`() {
        val decision = MultiClickerPolicy.decide(ready())
        assertTrue(decision.tap)
        assertEquals(RidePlatform.RAPIDO, decision.platform)
    }

    @Test
    fun `default config is off and has no points`() {
        val config = MultiClickerPolicy.Config()
        assertFalse(config.enabled)
        assertTrue(config.points.isEmpty())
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
            assertFalse(reason.name, reason.pointSpecific)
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
        // These only skip that one point; the others are still tried.
        assertTrue(Reason.NOT_RIDE_APP.pointSpecific)
        assertTrue(Reason.PLATFORM_NOT_ENABLED.pointSpecific)
    }

    @Test
    fun `point saved before a rotation is skipped`() {
        val rotated = ready().copy(displayWidth = 2400, displayHeight = 1080)
        val reason = MultiClickerPolicy.decide(rotated).reason
        assertEquals(Reason.DISPLAY_CHANGED, reason)
        assertTrue(reason.pointSpecific)
    }

    @Test
    fun `no points never taps`() {
        val config = MultiClickerPolicy.Config(enabled = true)
        assertEquals(Reason.NO_POSITION, MultiClickerPolicy.decide(ready(config = config)).reason)
    }

    @Test
    fun `points are tapped in order and wrap around`() {
        val points = listOf(TapPoint(1, 1, 10, 10), TapPoint(2, 2, 10, 10), TapPoint(3, 3, 10, 10))
        var cursor = 0
        val visited = (1..7).map {
            val p = MultiClickerPolicy.pointAt(points, cursor)!!
            cursor = MultiClickerPolicy.nextIndex(cursor, points.size)
            p.x
        }
        assertEquals(listOf(1, 2, 3, 1, 2, 3, 1), visited)
        assertNull(MultiClickerPolicy.pointAt(emptyList(), 0))
        assertEquals(0, MultiClickerPolicy.nextIndex(5, 0))
        // A cursor left past the end after a delete still lands on a real point.
        assertEquals(2, MultiClickerPolicy.pointAt(points.take(2), 3)!!.x)
    }

    @Test
    fun `stored points round-trip and bad entries are dropped`() {
        val points = listOf(TapPoint(610, 465, 1080, 2400), TapPoint(540, 2000, 1080, 2400))
        assertEquals(points, MultiClickerStore.decode(MultiClickerStore.encode(points)))
        assertEquals(emptyList<TapPoint>(), MultiClickerStore.decode(null))
        assertEquals(emptyList<TapPoint>(), MultiClickerStore.decode(""))
        assertEquals(
            listOf(TapPoint(1, 2, 10, 10)),
            MultiClickerStore.decode("1,2,10,10;junk;5,5;20,20,10,10;-1,0,10,10"),
        )
        val eleven = (0 until 11).joinToString(";") { "$it,0,100,100" }
        assertEquals(MultiClickerPolicy.MAX_POINTS, MultiClickerStore.decode(eleven).size)
    }

    @Test
    fun `interval is clamped and positions must be on screen`() {
        assertEquals(0L, MultiClickerPolicy.MIN_INTERVAL_MS)
        assertEquals(MultiClickerPolicy.MIN_INTERVAL_MS, MultiClickerPolicy.clampInterval(-10))
        assertEquals(0L, MultiClickerPolicy.clampInterval(0))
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

    @Test
    fun `green targets show only while the clicker is active`() {
        val base = ready()
        assertTrue(MultiClickerPolicy.showTargets(base))
        // Shown even when no point is over a ride app right now.
        assertTrue(MultiClickerPolicy.showTargets(base.copy(targetPackage = null)))
        listOf(
            base.copy(config = base.config.copy(enabled = false)),
            base.copy(complianceAuthorized = false),
            base.copy(monitoringRunning = false),
            base.copy(positioning = true),
            base.copy(screenInteractive = false),
            base.copy(phoneCallBlocks = true),
            base.copy(secureAppActive = true),
        ).forEach { assertFalse(MultiClickerPolicy.showTargets(it)) }
    }

    @Test
    fun `green targets skip points saved on another display size`() {
        val rotated = TapPoint(100, 100, 2400, 1080)
        val targets = MultiClickerPolicy.visibleTargets(listOf(point, rotated), 1080, 2400)
        assertEquals(listOf(540 to 2000), targets)
    }

    @Test
    fun `a green ring is never treated as a window covering a button`() {
        val rings = listOf(MultiClickerPolicy.MarkerBox(500, 1960, 580, 2040))
        assertTrue(MultiClickerPolicy.isTargetMarker(500, 1960, 580, 2040, rings))
        assertTrue(MultiClickerPolicy.isTargetMarker(510, 1970, 570, 2030, rings))
        // A real window (e.g. a call screen) larger than the ring still counts.
        assertFalse(MultiClickerPolicy.isTargetMarker(0, 0, 1080, 2400, rings))
        assertFalse(MultiClickerPolicy.isTargetMarker(500, 1960, 580, 2040, emptyList()))
        assertFalse(MultiClickerPolicy.isTargetMarker(0, 0, 0, 0, rings))
    }

    @Test
    fun `zero interval never busy-loops while a tap is in flight`() {
        assertEquals(MultiClickerPolicy.IN_FLIGHT_POLL_MS, MultiClickerPolicy.inFlightDelay(0))
        assertEquals(500L, MultiClickerPolicy.inFlightDelay(500))
    }

    @Test
    fun `no offer on screen means no tap`() {
        val none = ready().copy(offerPlatforms = emptySet())
        val decision = MultiClickerPolicy.decide(none)
        assertFalse(decision.tap)
        assertEquals(Reason.NO_OFFER, decision.reason)
        assertTrue(Reason.NO_OFFER.pointSpecific)
        // An Uber offer does not let the clicker tap a point over Rapido.
        assertEquals(Reason.NO_OFFER, MultiClickerPolicy.decide(ready().copy(offerPlatforms = setOf(RidePlatform.UBER))).reason)
        assertTrue(MultiClickerPolicy.decide(ready().copy(offerPlatforms = setOf(RidePlatform.RAPIDO))).tap)
    }

    @Test
    fun `premium members only`() {
        val free = ready().copy(premium = false)
        assertEquals(Reason.NOT_PREMIUM, MultiClickerPolicy.decide(free).reason)
        assertFalse(MultiClickerPolicy.showTargets(free))
    }

    @Test
    fun `hiding the clicker UI never changes the taps`() {
        val shown = ready()
        val hidden = ready(config = shown.config.copy(showUi = false))
        assertEquals(MultiClickerPolicy.decide(shown), MultiClickerPolicy.decide(hidden))
        assertTrue(MultiClickerPolicy.decide(hidden).tap)
        assertTrue(MultiClickerPolicy.showTargets(shown))
        assertFalse(MultiClickerPolicy.showTargets(hidden))
        // Default keeps the old behaviour: shown.
        assertTrue(MultiClickerPolicy.Config().showUi)
    }

    // ---- Per-platform clickers (owner request 2026-12-17) ----
    private val porter = RidePlatform.PORTER.packageNames.first()
    private val ola = RidePlatform.OLA.packageNames.first()

    private fun forPlatform(
        platform: RidePlatform,
        target: String?,
        live: Set<RidePlatform> = setOf(platform),
        settings: MultiClickerPolicy.PlatformSettings = MultiClickerPolicy.PlatformSettings(),
        tapsThisOffer: Int = 0,
    ): MultiClickerPolicy.Inputs {
        val p = point.copy(platform = platform)
        val config = MultiClickerPolicy.Config(enabled = true, points = listOf(p), platforms = mapOf(platform to settings))
        return ready(config = config, target = target).copy(point = p, offerPlatforms = live, tapsThisOffer = tapsThisOffer)
    }

    @Test
    fun `a point only taps over its own platform's window`() {
        val uberOverRapido = forPlatform(RidePlatform.UBER, target = rapido, live = setOf(RidePlatform.UBER, RidePlatform.RAPIDO))
        assertEquals(Reason.WRONG_PLATFORM, MultiClickerPolicy.decide(uberOverRapido).reason)
        val rapidoOverUber = forPlatform(RidePlatform.RAPIDO, target = uber, live = setOf(RidePlatform.UBER, RidePlatform.RAPIDO))
        assertEquals(Reason.WRONG_PLATFORM, MultiClickerPolicy.decide(rapidoOverUber).reason)
        val olaOverOla = forPlatform(RidePlatform.OLA, target = ola)
        assertEquals(Reason.TAP, MultiClickerPolicy.decide(olaOverOla).reason)
        assertEquals(RidePlatform.OLA, MultiClickerPolicy.decide(olaOverOla).platform)
        // Unknown window under an Uber point: never tapped.
        assertEquals(Reason.NOT_RIDE_APP, MultiClickerPolicy.decide(forPlatform(RidePlatform.UBER, target = null)).reason)
    }

    @Test
    fun `a point never taps while only another platform has an offer`() {
        val rapidoNoOffer = forPlatform(RidePlatform.RAPIDO, target = rapido, live = setOf(RidePlatform.UBER))
        assertEquals(Reason.NO_OFFER, MultiClickerPolicy.decide(rapidoNoOffer).reason)
        val uberNoOffer = forPlatform(RidePlatform.UBER, target = uber, live = setOf(RidePlatform.RAPIDO, RidePlatform.OLA))
        assertEquals(Reason.NO_OFFER, MultiClickerPolicy.decide(uberNoOffer).reason)
    }

    @Test
    fun `count mode stops after N taps per offer and unlimited ignores the count`() {
        val three = MultiClickerPolicy.PlatformSettings(unlimited = false, count = 3)
        assertEquals(Reason.TAP, MultiClickerPolicy.decide(forPlatform(RidePlatform.UBER, uber, settings = three, tapsThisOffer = 2)).reason)
        assertEquals(Reason.COUNT_REACHED, MultiClickerPolicy.decide(forPlatform(RidePlatform.UBER, uber, settings = three, tapsThisOffer = 3)).reason)
        // A new offer run starts again from 0.
        assertEquals(Reason.TAP, MultiClickerPolicy.decide(forPlatform(RidePlatform.UBER, uber, settings = three, tapsThisOffer = 0)).reason)
        val unlimited = MultiClickerPolicy.PlatformSettings(unlimited = true, count = 3)
        assertEquals(Reason.TAP, MultiClickerPolicy.decide(forPlatform(RidePlatform.UBER, uber, settings = unlimited, tapsThisOffer = 500)).reason)
        assertEquals(1, MultiClickerPolicy.clampCount(0))
        assertEquals(MultiClickerPolicy.MAX_COUNT, MultiClickerPolicy.clampCount(1_000))
    }

    @Test
    fun `a platform's own clicker can be turned off`() {
        val off = MultiClickerPolicy.PlatformSettings(enabled = false)
        assertEquals(Reason.PLATFORM_CLICKER_OFF, MultiClickerPolicy.decide(forPlatform(RidePlatform.RAPIDO, rapido, settings = off)).reason)
    }

    @Test
    fun `porter is capture only and is never tapped`() {
        assertFalse(RidePlatform.PORTER in MultiClickerPolicy.clickerPlatforms)
        assertEquals(listOf(RidePlatform.RAPIDO, RidePlatform.UBER, RidePlatform.OLA), MultiClickerPolicy.clickerPlatforms)
        // Even a legacy untagged point over Porter, with Porter "live" and enabled.
        val legacy = ready(target = porter).copy(
            enabledPlatforms = RidePlatform.entries.toSet(),
            offerPlatforms = RidePlatform.entries.toSet(),
        )
        assertEquals(Reason.PLATFORM_NOT_SUPPORTED, MultiClickerPolicy.decide(legacy).reason)
    }

    @Test
    fun `rings are labelled and keyed per platform`() {
        val points = listOf(
            point.copy(platform = RidePlatform.UBER),
            point.copy(x = 100, platform = RidePlatform.UBER),
            point.copy(x = 200, platform = RidePlatform.RAPIDO),
            point.copy(x = 300, savedWidth = 720, platform = RidePlatform.RAPIDO),
        )
        val markers = MultiClickerPolicy.visibleMarkers(points, 1080, 2400)
        assertEquals(listOf("U1", "U2", "R1"), markers.map { it.label })
        assertEquals(listOf("uber:0", "uber:1", "rapido:0"), markers.map { it.key })
    }
}
