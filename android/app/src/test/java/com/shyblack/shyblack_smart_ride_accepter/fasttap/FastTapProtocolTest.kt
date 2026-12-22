package com.shyblack.shyblack_smart_ride_accepter.fasttap

import com.shyblack.shyblack_smart_ride_accepter.fasttap.FastTapProtocol.Touch
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** UNIT: fast tap touch limits, helper protocol, ADB commands and source limits. */
class FastTapProtocolTest {
    private val tap = Touch(540, 1800, 540, 1800, 100L)
    private val apk = "/data/app/~~Ab_c-1==/com.shyblack.shyblack_smart_ride_accepter-Xy==/base.apk"

    @Test fun touchMustBeOnScreenAndShorterThanALongPress() {
        assertTrue(FastTapProtocol.valid(tap))
        assertFalse(FastTapProtocol.valid(tap.copy(x1 = -1)))
        assertFalse(FastTapProtocol.valid(tap.copy(durationMs = 0L)))
        assertFalse(FastTapProtocol.valid(tap.copy(durationMs = 400L)))
    }

    @Test fun lineRoundTripsAndRejectsEverythingElse() {
        assertEquals(tap, FastTapProtocol.parse(FastTapProtocol.encode(tap)))
        for (bad in listOf("", "T", "T 1 2 3 4", "T 1 2 3 4 100 6", "X 1 2 3 4 100", "T 1 2 3 4 x",
            "T 1 2 3 4 100;id", "T -1 2 3 4 100", "T 99999999999 2 3 4 100", "T 1 2 3 4 9999")) {
            assertNull(bad, FastTapProtocol.parse(bad))
        }
    }

    @Test fun startCommandTakesOnlyAPlainApkPathAndHidesTheToken() {
        val command = FastTapProtocol.startCommand(apk)
        assertNotNull(command)
        assertTrue(command!!.contains("CLASSPATH=$apk "))
        assertTrue(command.contains("read -r ${FastTapProtocol.TOKEN_ENV}"))
        for (bad in listOf("/data/x.apk; id", "/data/$(id).apk", "/data/a b.apk", "relative.apk", "")) {
            assertNull(bad, FastTapProtocol.startCommand(bad))
        }
    }

    @Test fun readyLineAndPairingCodeAreStrict() {
        assertEquals(40123, FastTapProtocol.parseReady("SHY_READY 40123"))
        for (bad in listOf(null, "", "40123", "SHY_READY x", "SHY_READY 0", "SHY_READY 70000")) {
            assertNull(FastTapProtocol.parseReady(bad))
        }
        assertEquals("123456", FastTapProtocol.pairingCode(" 123 456 "))
        for (bad in listOf(null, "12345", "1234567", "12345a")) assertNull(FastTapProtocol.pairingCode(bad))
    }

    @Test fun helperClassNameMatchesTheClass() {
        assertEquals(TapHelperServer::class.java.name, FastTapProtocol.HELPER_CLASS)
    }

    /** Only these routes exist: no other shell command, settings write or permission grant. */
    @Test fun packageHasNoOtherPrivilegedRoute() {
        val path = "src/main/kotlin/com/shyblack/shyblack_smart_ride_accepter/fasttap"
        val dir = listOf(File(path), File("app/$path")).first { it.isDirectory }
        val files = dir.listFiles()!!.filter { it.extension == "kt" }
        assertTrue(files.size >= 6)
        for (file in files) {
            val text = file.readText()
            for (word in listOf("Runtime.getRuntime", "ProcessBuilder", "Settings.Secure.put", "Settings.Global.put",
                "pm grant", "appops", "settings put", "0.0.0.0", "screencap", "logcat")) {
                assertFalse("${file.name} uses $word", text.contains(word))
            }
            if (file.name != "FastTapProtocol.kt") assertFalse(file.name, text.contains("\"exec:") || text.contains("\"shell:"))
            if (file.name != "TapHelperServer.kt") assertFalse(file.name, text.contains("injectInputEvent"))
        }
    }
}
