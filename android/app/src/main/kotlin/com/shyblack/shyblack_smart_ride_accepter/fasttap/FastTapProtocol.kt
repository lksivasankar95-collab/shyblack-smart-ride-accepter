package com.shyblack.shyblack_smart_ride_accepter.fasttap

/**
 * Pure rules of the two fast tap methods (owner request 2026-12-23): what a
 * touch may be, the helper's line protocol and the ADB shell commands.
 */
object FastTapProtocol {
    const val HELPER_CLASS = "com.shyblack.shyblack_smart_ride_accepter.fasttap.TapHelperServer"
    const val TOKEN_ENV = "SHY_TAP_TOKEN"
    const val READY_PREFIX = "SHY_READY "
    const val PING = "P"
    const val QUIT = "Q"
    const val OK = "1"
    const val FAILED = "0"

    /** Under the 400 ms long-press timeout. */
    const val MAX_DURATION_MS = 390L
    private const val MAX_COORDINATE = 20_000

    data class Touch(val x1: Int, val y1: Int, val x2: Int, val y2: Int, val durationMs: Long)

    fun valid(t: Touch): Boolean =
        listOf(t.x1, t.y1, t.x2, t.y2).all { it in 0..MAX_COORDINATE } && t.durationMs in 1..MAX_DURATION_MS

    fun encode(t: Touch): String = "T ${t.x1} ${t.y1} ${t.x2} ${t.y2} ${t.durationMs}"

    /** Null for anything that is not exactly one valid touch. */
    fun parse(line: String): Touch? {
        val parts = line.split(' ')
        if (parts.size != 6 || parts[0] != "T") return null
        val n = parts.drop(1).map { it.toLongOrNull() ?: return null }
        if (n.take(4).any { it !in 0..MAX_COORDINATE }) return null
        return Touch(n[0].toInt(), n[1].toInt(), n[2].toInt(), n[3].toInt(), n[4]).takeIf(::valid)
    }

    /** Direct method: numbers only, so nothing can be added to the command. */
    fun directCommand(t: Touch): String =
        "exec:input touchscreen swipe ${t.x1} ${t.y1} ${t.x2} ${t.y2} ${t.durationMs} >/dev/null 2>&1; echo $?"

    /**
     * Starts the helper detached from the ADB session. The token arrives on
     * stdin, not in the command line. Null when the path is not a plain APK path.
     */
    fun startCommand(apkPath: String): String? {
        if (!apkPath.matches(Regex("/[A-Za-z0-9_./=~+-]+\\.apk"))) return null
        return "exec:IFS= read -r $TOKEN_ENV; export $TOKEN_ENV; " +
            "for g in /acct /dev/cg2_bpf /sys/fs/cgroup; do echo \$\$ > \$g/cgroup.procs; done 2>/dev/null; " +
            "CLASSPATH=$apkPath setsid app_process /system/bin --nice-name=shyblack_tap " +
            "$HELPER_CLASS $apkPath </dev/null 2>/dev/null &"
    }

    fun parseReady(line: String?): Int? =
        line?.trim()?.takeIf { it.startsWith(READY_PREFIX) }
            ?.removePrefix(READY_PREFIX)?.toIntOrNull()?.takeIf { it in 1..65_535 }

    /** The six digits Android shows; null for anything else. */
    fun pairingCode(raw: CharSequence?): String? =
        raw?.filterNot { it.isWhitespace() || it == '-' }?.toString()?.takeIf { it.matches(Regex("[0-9]{6}")) }
}
