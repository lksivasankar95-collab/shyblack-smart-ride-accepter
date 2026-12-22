package com.shyblack.shyblack_smart_ride_accepter.fasttap

import android.os.SystemClock
import android.view.InputDevice
import android.view.InputEvent
import android.view.MotionEvent
import java.io.BufferedReader
import java.io.File
import java.lang.reflect.Method
import java.net.InetAddress
import java.net.ServerSocket
import java.net.Socket
import java.security.MessageDigest
import kotlin.system.exitProcess

/**
 * Built-in tap helper. Runs outside the app, as the shell user, started over
 * the phone's own Wireless debugging (see [FastTapProtocol.startCommand]).
 *
 * It listens on 127.0.0.1 only, serves only a client that knows this start's
 * random token, and can do exactly one thing: one short touch. It runs no
 * command, reads no screen and changes no setting. It stops when told to, or
 * when the app it was started from is updated or removed.
 */
object TapHelperServer {
    private const val AUTH_TIMEOUT_MS = 2_000
    private const val STEP_MS = 10L
    private const val INJECT_ASYNC = 0
    private const val APK_CHECK_MS = 30_000L

    @JvmStatic
    fun main(args: Array<String>) {
        val token = System.getenv(FastTapProtocol.TOKEN_ENV).orEmpty()
        val injector = findInjector()
        if (token.length < 32 || args.isEmpty() || injector == null) exitProcess(1)
        val apk = File(args[0])
        val server = ServerSocket(0, 2, InetAddress.getByName("127.0.0.1"))
        println("${FastTapProtocol.READY_PREFIX}${server.localPort}")
        System.out.flush()
        Thread {
            while (apk.exists()) Thread.sleep(APK_CHECK_MS)
            exitProcess(0)
        }.apply { isDaemon = true }.start()
        while (true) {
            val client = try { server.accept() } catch (_: Exception) { exitProcess(1) }
            Thread { serve(client, token, injector) }.start()
        }
    }

    private fun serve(client: Socket, token: String, injector: Injector) {
        try {
            client.use {
                it.soTimeout = AUTH_TIMEOUT_MS
                it.tcpNoDelay = true
                val reader = it.getInputStream().bufferedReader()
                val output = it.getOutputStream()
                fun reply(ok: Boolean) {
                    output.write("${if (ok) FastTapProtocol.OK else FastTapProtocol.FAILED}\n".toByteArray())
                    output.flush()
                }
                val offered = readShortLine(reader) ?: return
                if (!MessageDigest.isEqual(offered.toByteArray(), token.toByteArray())) return
                reply(true)
                it.soTimeout = 0
                while (true) {
                    val line = readShortLine(reader) ?: return
                    when (line) {
                        FastTapProtocol.PING -> reply(true)
                        FastTapProtocol.QUIT -> {
                            reply(true)
                            exitProcess(0)
                        }
                        else -> {
                            val touch = FastTapProtocol.parse(line)
                            reply(touch != null && perform(injector, touch))
                        }
                    }
                }
            }
        } catch (_: Exception) {
            // Client gone; it reconnects when it needs the helper again.
        }
    }

    /** Bounded, so a stranger cannot make the helper buffer without limit. */
    private fun readShortLine(reader: BufferedReader): String? {
        val line = StringBuilder()
        while (line.length <= 128) {
            val c = reader.read()
            if (c < 0) return null
            if (c == '\n'.code) return line.toString()
            line.append(c.toChar())
        }
        return null
    }

    @Synchronized
    private fun perform(injector: Injector, touch: FastTapProtocol.Touch): Boolean = try {
        val downTime = SystemClock.uptimeMillis()
        val moves = touch.x1 != touch.x2 || touch.y1 != touch.y2
        if (!injector.send(downTime, MotionEvent.ACTION_DOWN, touch.x1, touch.y1)) {
            false
        } else {
            while (true) {
                val elapsed = SystemClock.uptimeMillis() - downTime
                if (elapsed >= touch.durationMs) break
                if (moves) {
                    val f = elapsed.toFloat() / touch.durationMs
                    injector.send(
                        downTime,
                        MotionEvent.ACTION_MOVE,
                        (touch.x1 + (touch.x2 - touch.x1) * f).toInt(),
                        (touch.y1 + (touch.y2 - touch.y1) * f).toInt(),
                    )
                }
                SystemClock.sleep(minOf(STEP_MS, touch.durationMs - elapsed))
            }
            if (moves) injector.send(downTime, MotionEvent.ACTION_MOVE, touch.x2, touch.y2)
            injector.send(downTime, MotionEvent.ACTION_UP, touch.x2, touch.y2)
        }
    } catch (_: Exception) {
        false
    }

    private class Injector(private val manager: Any, private val method: Method) {
        fun send(downTime: Long, action: Int, x: Int, y: Int): Boolean {
            val event = MotionEvent.obtain(downTime, SystemClock.uptimeMillis(), action, x.toFloat(), y.toFloat(), 0)
            event.source = InputDevice.SOURCE_TOUCHSCREEN
            return try {
                method.invoke(manager, event, INJECT_ASYNC) as? Boolean ?: false
            } finally {
                event.recycle()
            }
        }
    }

    /** Android 14 moved the method to InputManagerGlobal. */
    private fun findInjector(): Injector? =
        listOf("android.hardware.input.InputManagerGlobal", "android.hardware.input.InputManager")
            .firstNotNullOfOrNull { name ->
                try {
                    val type = Class.forName(name)
                    val method = type.getMethod(
                        "injectInputEvent", InputEvent::class.java, Int::class.javaPrimitiveType,
                    )
                    type.getMethod("getInstance").invoke(null)?.let { Injector(it, method) }
                } catch (_: Exception) {
                    null
                } catch (_: LinkageError) {
                    null
                }
            }
}
