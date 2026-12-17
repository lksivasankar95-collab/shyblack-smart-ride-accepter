package com.shyblack.shyblack_smart_ride_accepter.accessibility

import com.shyblack.shyblack_smart_ride_accepter.platform.RidePlatform

/**
 * Node-tree capture for capture-only platforms (OfferAdapter.captureOnly).
 *
 * The offer layout of a new platform is unknown, so "once per offer" means
 * once per distinct screen: a dump is written when the window's content
 * fingerprint (texts, descriptions, view ids, clickable bounds) changes. It is
 * throttled per platform ([MIN_GAP_MS]) and capped per minute
 * ([MAX_PER_MINUTE]) so an animating screen cannot flood logcat.
 *
 * Logcat only (tag ShyBlackCapture), on the phone; captures contain rider
 * text and are never committed to the public repo.
 */
class CaptureDumpPolicy {
    private val lastFingerprint = mutableMapOf<RidePlatform, Int>()
    private val lastDumpAt = mutableMapOf<RidePlatform, Long>()
    private val recent = mutableMapOf<RidePlatform, ArrayDeque<Long>>()

    fun shouldDump(platform: RidePlatform, nodes: List<NodeSnapshot>, nowMs: Long): Boolean {
        if (nodes.isEmpty()) return false
        val fingerprint = fingerprint(nodes)
        if (lastFingerprint[platform] == fingerprint) return false
        val last = lastDumpAt[platform]
        if (last != null && nowMs - last < MIN_GAP_MS) return false
        val window = recent.getOrPut(platform) { ArrayDeque() }
        while (window.isNotEmpty() && nowMs - window.first() >= 60_000L) window.removeFirst()
        if (window.size >= MAX_PER_MINUTE) return false
        window.addLast(nowMs)
        lastFingerprint[platform] = fingerprint
        lastDumpAt[platform] = nowMs
        return true
    }

    companion object {
        const val TAG = "ShyBlackCapture"
        const val MIN_GAP_MS = 1_000L
        const val MAX_PER_MINUTE = 20
        const val MAX_NODES = 300
        const val MAX_FIELD = 160

        fun fingerprint(nodes: List<NodeSnapshot>): Int = nodes.joinToString("|") { n ->
            listOf(
                n.viewId.orEmpty(),
                n.text.orEmpty(),
                n.description.orEmpty(),
                if (n.clickable) n.boundsKey else "",
                if (n.enabled) "e" else "d",
            ).joinToString("^")
        }.hashCode()

        /** One logcat line per node, in the ShyBlackOlaDump field order. */
        fun line(dumpId: String, index: Int, node: NodeSnapshot): String =
            "dump=$dumpId i=$index d=${node.depth} cls=${node.className?.substringAfterLast('.') ?: "-"} " +
                "id=${node.viewId?.substringAfter(":id/") ?: "-"} " +
                "text=${quote(node.text)} desc=${quote(node.description)} " +
                "b=${node.boundsKey} click=${node.clickable} en=${node.enabled} vis=${node.visible}"

        fun header(dumpId: String, platform: RidePlatform, packageName: String?, windowId: Int, nodes: List<NodeSnapshot>): String =
            "capture-begin dump=$dumpId platform=${platform.wireName} pkg=${packageName ?: "-"} window=$windowId " +
                "nodes=${nodes.size} clickable=${nodes.count { it.clickable }} " +
                "rupee=${nodes.any { (it.text.orEmpty() + it.description.orEmpty()).contains('₹') }}"

        private fun quote(value: String?): String {
            if (value.isNullOrEmpty()) return "-"
            val flat = value.replace('\n', ' ').replace('"', '\'')
            return "\"" + (if (flat.length > MAX_FIELD) flat.take(MAX_FIELD) + "…" else flat) + "\""
        }
    }
}
