package com.shyblack.shyblack_smart_ride_accepter.fasttap

import android.content.Context
import android.os.Build
import io.github.muntashirakon.adb.AbsAdbConnectionManager
import io.github.muntashirakon.adb.android.AdbMdns
import java.io.ByteArrayInputStream
import java.io.File
import java.math.BigInteger
import java.security.KeyFactory
import java.security.KeyPairGenerator
import java.security.PrivateKey
import java.security.SecureRandom
import java.security.cert.Certificate
import java.security.cert.CertificateFactory
import java.security.spec.PKCS8EncodedKeySpec
import java.util.Date
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import org.bouncycastle.asn1.x500.X500Name
import org.bouncycastle.cert.jcajce.JcaX509v3CertificateBuilder
import org.bouncycastle.operator.jcajce.JcaContentSignerBuilder

/**
 * This phone's own Wireless debugging, always over 127.0.0.1 (LibADB Android,
 * Apache-2.0). Blocking: worker threads only.
 */
class LocalAdb private constructor(
    private val key: PrivateKey,
    private val certificate: Certificate,
) : AbsAdbConnectionManager() {
    init {
        setApi(Build.VERSION.SDK_INT)
        setHostAddress(HOST)
        setTimeout(CONNECT_TIMEOUT_S, TimeUnit.SECONDS)
        // Without this a phone that forgot us would wait for the whole timeout.
        setThrowOnUnauthorised(true)
    }

    override fun getPrivateKey(): PrivateKey = key
    override fun getCertificate(): Certificate = certificate
    override fun getDeviceName(): String = "ShyBlack"

    fun pairWithCode(context: Context, code: String): Boolean {
        val port = discover(context, AdbMdns.SERVICE_TYPE_TLS_PAIRING) ?: return false
        return pair(HOST, port, code)
    }

    fun connectLocal(context: Context): Boolean {
        if (isConnected) return true
        val port = discover(context, AdbMdns.SERVICE_TYPE_TLS_CONNECT) ?: return false
        connect(HOST, port)
        return isConnected
    }

    /** Runs the direct touch; true only when the phone's `input` tool reported success. */
    fun touch(touch: FastTapProtocol.Touch): Boolean =
        openStream(FastTapProtocol.directCommand(touch)).use { stream ->
            stream.openInputStream().bufferedReader().readLine()?.trim() == "0"
        }

    /** Starts the helper and returns its port. */
    fun startHelper(apkPath: String, token: String): Int? {
        val command = FastTapProtocol.startCommand(apkPath) ?: return null
        return openStream(command).use { stream ->
            stream.openOutputStream().apply {
                write("$token\n".toByteArray())
                flush()
            }
            FastTapProtocol.parseReady(stream.openInputStream().bufferedReader().readLine())
        }
    }

    companion object {
        private const val HOST = "127.0.0.1"
        private const val CONNECT_TIMEOUT_S = 8L
        private const val DISCOVERY_TIMEOUT_S = 6L
        private const val DIRECTORY = "fasttap"
        private const val VALID_MS = 20L * 365 * 24 * 60 * 60 * 1000

        /** The key stays in app-private storage that is never backed up. */
        fun open(context: Context): LocalAdb {
            val dir = File(context.noBackupFilesDir, DIRECTORY).apply { mkdirs() }
            val keyFile = File(dir, "adb.key")
            val certFile = File(dir, "adb.crt")
            if (keyFile.exists() && certFile.exists()) {
                runCatching {
                    return LocalAdb(
                        KeyFactory.getInstance("RSA").generatePrivate(PKCS8EncodedKeySpec(keyFile.readBytes())),
                        CertificateFactory.getInstance("X.509")
                            .generateCertificate(ByteArrayInputStream(certFile.readBytes())),
                    )
                }
            }
            val pair = KeyPairGenerator.getInstance("RSA").apply { initialize(2048, SecureRandom()) }.generateKeyPair()
            val name = X500Name("CN=ShyBlack")
            val now = System.currentTimeMillis()
            val encoded = JcaX509v3CertificateBuilder(
                name,
                BigInteger(63, SecureRandom()).add(BigInteger.ONE),
                Date(now - 24L * 60 * 60 * 1000),
                Date(now + VALID_MS),
                name,
                pair.public,
            ).build(JcaContentSignerBuilder("SHA256withRSA").build(pair.private)).encoded
            keyFile.writeBytes(pair.private.encoded)
            certFile.writeBytes(encoded)
            return LocalAdb(
                pair.private,
                CertificateFactory.getInstance("X.509").generateCertificate(ByteArrayInputStream(encoded)),
            )
        }

        private fun discover(context: Context, type: String): Int? {
            val port = AtomicInteger(-1)
            val found = CountDownLatch(1)
            val mdns = AdbMdns(context, type) { _, value ->
                if (value > 0) {
                    port.set(value)
                    found.countDown()
                }
            }
            mdns.start()
            return try {
                if (found.await(DISCOVERY_TIMEOUT_S, TimeUnit.SECONDS)) port.get() else null
            } finally {
                runCatching { mdns.stop() }
            }
        }
    }
}
