package com.shyblack.shyblack_smart_ride_accepter.fasttap

import java.io.BufferedReader
import java.net.InetSocketAddress
import java.net.Socket

/** One authenticated 127.0.0.1 connection to [TapHelperServer]. Sends touches only. */
class TapHelperClient private constructor(private val socket: Socket, private val reader: BufferedReader) {
    @Synchronized
    fun send(line: String): Boolean {
        socket.getOutputStream().apply {
            write("$line\n".toByteArray())
            flush()
        }
        val reply = reader.readLine() ?: throw java.io.IOException("helper closed")
        return reply == FastTapProtocol.OK
    }

    fun close() {
        runCatching { socket.close() }
    }

    companion object {
        private const val TIMEOUT_MS = 2_000

        /** Null when no helper with this token is listening there. */
        fun connect(port: Int, token: String): TapHelperClient? {
            val socket = Socket()
            return try {
                socket.connect(InetSocketAddress("127.0.0.1", port), TIMEOUT_MS)
                socket.soTimeout = TIMEOUT_MS
                socket.tcpNoDelay = true
                val client = TapHelperClient(socket, socket.getInputStream().bufferedReader())
                if (client.send(token)) client else null.also { client.close() }
            } catch (_: Exception) {
                runCatching { socket.close() }
                null
            }
        }
    }
}
