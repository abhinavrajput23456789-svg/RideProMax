package com.ridepromax.assist

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.GestureDescription
import android.graphics.Path
import android.graphics.Rect
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.util.Log
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import com.ridepromax.data.DemoStore
import com.ridepromax.engine.Decision
import com.ridepromax.engine.OfferGuard
import com.ridepromax.engine.RideRequest
import com.ridepromax.engine.RideTextParser
import com.ridepromax.engine.RuleEngine
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.ArrayDeque
import java.util.Calendar
import java.util.Date
import java.util.Locale

/**
 * In-memory ring buffer of recent service events, shown on the Home screen.
 * Holds only short strings (never AccessibilityNodeInfo), capped at 60 lines.
 * Java calls it as com.ridepromax.assist.LiveLog.add / snapshot / clear / version.
 */
object LiveLog {
    private const val MAX_LINES = 60
    private val lines = ArrayDeque<String>()
    private val timeFormat = SimpleDateFormat("HH:mm:ss", Locale.US)
    private var lastMsg: String? = null
    private var repeat = 0

    @Volatile
    private var ver = 0L

    /** Adds a line; an identical message repeated back to back is collapsed into "(xN)". */
    @JvmStatic
    @Synchronized
    fun add(msg: String?) {
        if (msg == null) return
        val stamp = timeFormat.format(Date())
        if (msg == lastMsg && lines.isNotEmpty()) {
            repeat++
            lines.pollLast()
            lines.addLast("$stamp  $msg  (x${repeat + 1})")
        } else {
            lastMsg = msg
            repeat = 0
            lines.addLast("$stamp  $msg")
            while (lines.size > MAX_LINES) lines.pollFirst()
        }
        ver++
    }

    @JvmStatic
    @Synchronized
    fun clear() {
        lines.clear()
        lastMsg = null
        repeat = 0
        ver++
    }

    @JvmStatic
    fun version(): Long = ver

    /** Newest line first. */
    @JvmStatic
    @Synchronized
    fun snapshot(): String {
        if (lines.isEmpty()) return "No activity yet. Open a ride offer in the driver app."
        val sb = StringBuilder()
        val it = lines.descendingIterator()
        while (it.hasNext()) sb.append(it.next()).append('\n')
        return sb.toString().trim()
    }
}

/**
 * Reads the ride-offer screen of supported driver apps, parses fare/distance with
 * [RideTextParser.parseScreenText] and, when a fare is found, presses the accept control.
 *
 * Design notes
 *  - No resource IDs are used anywhere: buttons are found purely by text / content description.
 *  - No AccessibilityNodeInfo is stored in a field; every node lives only inside one call stack.
 *  - If the window root is missing or stale, a 100 ms handler loop re-reads the tree.
 */
class RideAccessibilityService : AccessibilityService() {

    companion object {
        private const val TAG = "RideAccessibility"

        private const val MAX_TREE_DEPTH = 40
        private const val MAX_PARENT_HOPS = 8
        private const val MAX_LABEL_LENGTH = 40

        private const val RETRY_INTERVAL_MS = 100L
        private const val MAX_RETRIES = 20
        private const val MIN_SCAN_GAP_MS = 150L
        private const val ACTION_COOLDOWN_MS = 2000L

        private const val TAP_DURATION_MS = 50L
        private const val SWIPE_DURATION_MS = 300L

        /** Driver-app packages this service reacts to. Verify against the apps on your device. */
        private val TARGET_PACKAGES = setOf(
            "com.rapido.rider",
            "com.rapido.captain",
            "com.ubercab.driver",
            "com.olacabs.oladriver",
            "com.theporter.android.driverapp"
        )

        /** Accept / confirm triggers (English + Hindi). Matched case-insensitively. */
        val ACCEPT_KEYWORDS: Array<String> = arrayOf(
            "accept ride", "accept", "confirm", "match", "book", "order",
            "شروع करें", "शुरू करें", "स्वीकार करें", "स्वीकार", "कन्फर्म", "हाँ", "हां", "लागू करें"
        )

        /** Controls that need a drag instead of a tap. */
        val SWIPE_KEYWORDS: Array<String> = arrayOf(
            "swipe", "slide to", "स्वाइप", "घिसें", "घिसे"
        )

        /**
         * Labels that must never be pressed. Checked first, because e.g. "अस्वीकार" (reject)
         * contains "स्वीकार" (accept).
         */
        val NEGATIVE_KEYWORDS: Array<String> = arrayOf(
            "reject", "decline", "cancel", "ignore", "skip", "dismiss", "not now", "no thanks",
            "अस्वीकार", "रद्द", "रिजेक्ट", "कैंसल", "मना", "नहीं"
        )

        private val ACCEPT_REGEX = buildRegex(ACCEPT_KEYWORDS)
        private val SWIPE_REGEX = buildRegex(SWIPE_KEYWORDS)
        private val NEGATIVE_REGEX = buildRegex(NEGATIVE_KEYWORDS)

        /** Latin words match on word boundaries ("accepted" is not "accept"); others by substring. */
        private fun buildRegex(words: Array<String>): Regex {
            val parts = words.map { w ->
                val q = Regex.escape(w.lowercase())
                if (w.all { it.code < 128 }) "(?<![a-z])$q(?![a-z])" else q
            }
            return Regex(parts.joinToString("|"), RegexOption.IGNORE_CASE)
        }
    }

    private val handler = Handler(Looper.getMainLooper())
    private val guard = OfferGuard(20_000)

    private var retrying = false
    private var retryCount = 0
    private var lastScanAt = 0L
    private var lastActionAt = 0L
    private var lastDiagAt = 0L
    private var lastSeenPkg: String? = null
    private var engineCheckedAt = 0L
    private var engineOn = false

    private val retryRunnable = object : Runnable {
        override fun run() {
            retryCount++
            val needsRetry = try {
                scanScreen()
            } catch (t: Throwable) {
                Log.e(TAG, "retry scan failed", t)
                true
            }
            if (needsRetry && retryCount < MAX_RETRIES) {
                handler.postDelayed(this, RETRY_INTERVAL_MS)
            } else {
                retrying = false
                retryCount = 0
            }
        }
    }

    /** Writes to Logcat and to the Home-screen live log. */
    private fun log(msg: String) {
        Log.d(TAG, msg)
        LiveLog.add(msg)
    }

    /** True only while the Engine switch is ON. Re-read from the phone at most once a second. */
    private fun engineIsOn(): Boolean {
        val now = SystemClock.uptimeMillis()
        if (now - engineCheckedAt > 1000L) {
            engineCheckedAt = now
            engineOn = try { DemoStore(this).engineRunning() } catch (t: Throwable) { false }
        }
        return engineOn
    }

    // ------------------------------------------------------------------ lifecycle

    override fun onServiceConnected() {
        super.onServiceConnected()
        log("Service connected and watching")
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        if (event == null) return
        try {
            val type = event.eventType
            if (type != AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED &&
                type != AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED &&
                type != AccessibilityEvent.TYPE_WINDOWS_CHANGED
            ) return

            val pkg = event.packageName?.toString()
            // Do nothing (and use no battery / CPU) for other apps, and while the Engine is OFF.
            if (pkg == null || !TARGET_PACKAGES.contains(pkg)) return
            if (!engineIsOn()) return

            val now = SystemClock.uptimeMillis()
            if (now - lastScanAt < MIN_SCAN_GAP_MS) return
            lastScanAt = now

            if (scanScreen()) startRetryLoop()
        } catch (t: Throwable) {
            Log.e(TAG, "onAccessibilityEvent failed", t)
        }
    }

    override fun onInterrupt() {
        handler.removeCallbacks(retryRunnable)
        retrying = false
    }

    override fun onUnbind(intent: android.content.Intent?): Boolean {
        handler.removeCallbacksAndMessages(null)
        retrying = false
        return super.onUnbind(intent)
    }

    override fun onDestroy() {
        handler.removeCallbacksAndMessages(null)
        super.onDestroy()
    }

    // ------------------------------------------------------------------ scanning

    private fun startRetryLoop() {
        if (retrying) return
        retrying = true
        retryCount = 0
        handler.postDelayed(retryRunnable, RETRY_INTERVAL_MS)
    }

    /**
     * Reads every relevant window once.
     * @return true when the tree could not be read (null or stale root) and a retry is wanted.
     */
    private fun scanScreen(): Boolean {
        if (!engineIsOn()) return false
        if (SystemClock.uptimeMillis() - lastActionAt < ACTION_COOLDOWN_MS) return false

        val roots = collectRoots()
        if (roots.isEmpty()) {
            log("Screen not readable yet, retrying")
            return true
        }

        var anyStale = false
        try {
            for (root in roots) {
                // refresh() returns false when the node no longer reflects the live window.
                val rootPkg = root.packageName?.toString()
                if (rootPkg == null || !TARGET_PACKAGES.contains(rootPkg)) continue
                val fresh = try { root.refresh() } catch (t: Throwable) { false }
                if (!fresh) { anyStale = true; log("Stale screen, re-reading"); continue }

                val sb = StringBuilder()
                extractAllText(root, sb)
                if (sb.isEmpty()) continue

                val ride = RideTextParser.parseScreenText(sb.toString())
                // A real ride offer shows a fare AND at least one distance. Screens with only an amount
                // (earnings summary, wallet, "going on duty") are ignored, so they are never rule-checked,
                // never counted and nothing on them is ever pressed.
                if (!ride.hasFare() || !ride.hasDistance()) {
                    // Diagnostics: show what this app exposes when no fare is recognised (max once / 2 s).
                    val nowDiag = SystemClock.uptimeMillis()
                    if (nowDiag - lastDiagAt > 2000L) {
                        lastDiagAt = nowDiag
                        val preview = sb.toString().replace('\n', ' ').trim().take(200)
                        log("Not an offer yet in ${root.packageName}: $preview")
                    }
                    continue
                }
                log("Offer (${root.packageName}): Rs ${ride.fare} (${ride.baseFare}+${ride.tip}) | pickup ${ride.pickupDistance} km | trip ${ride.distance} km")

                // Only accept when the rider's own rules pass. Rejected offers are left alone
                // and simply expire in the ride app.
                if (!rulesAllow(root.packageName?.toString(), sb.toString(), ride)) continue

                if (findAndActionAcceptButton(root)) {
                    lastActionAt = SystemClock.uptimeMillis()
                    log("Accept pressed")
                    return false
                }
                log("Rules passed but no Accept button found")
            }
        } finally {
            for (r in roots) recycleQuietly(r)
        }
        return anyStale
    }

    private fun platformOf(pkg: String?): String? = when {
        pkg == null -> null
        pkg.startsWith("com.rapido") -> "Rapido"
        pkg.startsWith("com.ubercab") -> "Uber"
        pkg.startsWith("com.olacabs") -> "Ola"
        pkg.startsWith("com.theporter") -> "Porter"
        else -> null
    }

    /**
     * Runs the offer through the app's RuleEngine using the rules saved in the app.
     * No active rules => engine returns MATCHED => every ride is accepted.
     * Automation off, or monitoring consent not given => nothing is accepted.
     */
    private fun rulesAllow(pkg: String?, text: String, ride: RideTextParser.ParsedRide): Boolean {
        return try {
            val platform = platformOf(pkg) ?: return false
            val store = DemoStore(this)
            if (!store.consent("monitoring") || !store.engineRunning()) return false

            val extra = RideTextParser.parse(text) // vehicle / service / destination labels
            val pickup = if (!ride.pickupDistance.isNaN()) ride.pickupDistance else extra.pickupKm
            val category = extra.category ?: "Unknown"
            val hour = Calendar.getInstance().get(Calendar.HOUR_OF_DAY)

            val req = RideRequest(
                "L" + System.currentTimeMillis(), platform, category,
                ride.fare, pickup, extra.pickupMin,
                if (ride.hasDistance()) ride.distance else Double.NaN,
                Double.NaN, hour, false
            )
            req.destination = extra.destination
            req.vehicle = extra.vehicle
            req.serviceType = extra.serviceType

            val decision = RuleEngine.evaluate(req, store.rules(), true)
            val matched = decision.outcome == Decision.Outcome.MATCHED

            // Record each distinct offer once in ride history / stats.
            val key = "$pkg|${ride.fare}|$pickup|${ride.distance}|${extra.destination}"
            val now = System.currentTimeMillis()
            if (guard.admit(key, now, now) == OfferGuard.Verdict.OK) {
                if (matched) store.setLastMatch(req)
                try {
                    store.evaluateAndRecord(req, decision, false, JSONObject().put("source", "screen"))
                } catch (t: Throwable) {
                    Log.w(TAG, "history record failed: ${t.message}")
                }
            }
            log("Rules: ${decision.outcome} ${decision.reasonText()}")
            matched
        } catch (t: Throwable) {
            Log.e(TAG, "rule check failed, not accepting", t)
            false
        }
    }

    /** Roots of every supported-app window (overlays included), or the active window as fallback. */
    private fun collectRoots(): List<AccessibilityNodeInfo> {
        val roots = ArrayList<AccessibilityNodeInfo>()
        try {
            val ws = windows
            if (ws != null) {
                for (w in ws) {
                    val r = try { w.root } catch (t: Throwable) { null }
                    if (r != null) {
                        if (TARGET_PACKAGES.contains(r.packageName?.toString())) roots.add(r)
                        else recycleQuietly(r)
                    }
                    @Suppress("DEPRECATION") w.recycle()
                }
            }
        } catch (t: Throwable) {
            Log.w(TAG, "windows unavailable: ${t.message}")
        }
        if (roots.isEmpty()) {
            val r = try { rootInActiveWindow } catch (t: Throwable) { null }
            if (r != null) {
                if (r.packageName?.toString() != packageName) roots.add(r) else recycleQuietly(r)
            }
        }
        return roots
    }

    /** Flattens text and content descriptions of the whole tree into [sb], space separated. */
    fun extractAllText(node: AccessibilityNodeInfo?, sb: StringBuilder) {
        extractAllText(node, sb, 0)
    }

    private fun extractAllText(node: AccessibilityNodeInfo?, sb: StringBuilder, depth: Int) {
        if (node == null || depth > MAX_TREE_DEPTH) return
        try {
            val t = node.text
            if (!t.isNullOrBlank()) sb.append(t).append(' ')
            val d = node.contentDescription
            if (!d.isNullOrBlank() && d.toString() != t?.toString()) sb.append(d).append(' ')

            for (i in 0 until node.childCount) {
                val child = try { node.getChild(i) } catch (t2: Throwable) { null } ?: continue
                try {
                    extractAllText(child, sb, depth + 1)
                } finally {
                    recycleQuietly(child)
                }
            }
        } catch (t: Throwable) {
            Log.w(TAG, "extractAllText: ${t.message}")
        }
    }

    // ------------------------------------------------------------------ actions

    /**
     * Depth-first search for a swipe control or an accept control, then acts on it.
     * @return true when an action was successfully performed or dispatched.
     */
    fun findAndActionAcceptButton(node: AccessibilityNodeInfo?): Boolean {
        return findAndAction(node, 0)
    }

    private fun findAndAction(node: AccessibilityNodeInfo?, depth: Int): Boolean {
        if (node == null || depth > MAX_TREE_DEPTH) return false
        try {
            val label = labelOf(node)
            if (label.isNotEmpty() && label.length <= MAX_LABEL_LENGTH && !NEGATIVE_REGEX.containsMatchIn(label)) {
                if (SWIPE_REGEX.containsMatchIn(label)) {
                    if (performSwipe(node)) return true
                }
                if (ACCEPT_REGEX.containsMatchIn(label) || SWIPE_REGEX.containsMatchIn(label)) {
                    if (performAccept(node)) return true
                }
            }

            for (i in 0 until node.childCount) {
                val child = try { node.getChild(i) } catch (t: Throwable) { null } ?: continue
                try {
                    if (findAndAction(child, depth + 1)) return true
                } finally {
                    recycleQuietly(child)
                }
            }
        } catch (t: Throwable) {
            Log.w(TAG, "findAndAction: ${t.message}")
        }
        return false
    }

    private fun labelOf(node: AccessibilityNodeInfo): String {
        val t = node.text?.toString().orEmpty()
        val d = node.contentDescription?.toString().orEmpty()
        return "$t $d".trim().lowercase()
    }

    /** Layout click -> parent-chain click -> coordinate tap. */
    private fun performAccept(node: AccessibilityNodeInfo): Boolean {
        try {
            if (node.isClickable && node.performAction(AccessibilityNodeInfo.ACTION_CLICK)) {
                log("Clicked node directly")
                return true
            }
        } catch (t: Throwable) {
            Log.w(TAG, "direct click failed: ${t.message}")
        }

        var current: AccessibilityNodeInfo? = try { node.parent } catch (t: Throwable) { null }
        var hops = 0
        while (current != null && hops < MAX_PARENT_HOPS) {
            val next: AccessibilityNodeInfo? = try { current.parent } catch (t: Throwable) { null }
            try {
                if (current.isClickable && current.performAction(AccessibilityNodeInfo.ACTION_CLICK)) {
                    log("Clicked parent container")
                    recycleQuietly(current)
                    recycleQuietly(next)
                    return true
                }
            } catch (t: Throwable) {
                Log.w(TAG, "parent click failed: ${t.message}")
            }
            recycleQuietly(current)
            current = next
            hops++
        }
        recycleQuietly(current)

        val rect = Rect()
        try { node.getBoundsInScreen(rect) } catch (t: Throwable) { return false }
        if (isUsable(rect)) {
            val ok = dispatchTap(rect.centerX().toFloat(), rect.centerY().toFloat())
            if (ok) log("Tapped by coordinates")
            return ok
        }
        return false
    }

    /** Left-to-right drag across the control, kept inside its own bounds. */
    private fun performSwipe(node: AccessibilityNodeInfo): Boolean {
        val rect = Rect()
        try { node.getBoundsInScreen(rect) } catch (t: Throwable) { return false }
        if (!isUsable(rect)) return false

        val startX = rect.left + rect.width() * 0.10f
        val endX = rect.left + rect.width() * 0.90f
        val y = rect.centerY().toFloat()
        return try {
            val path = Path().apply {
                moveTo(startX, y)
                lineTo(endX, y)
            }
            val stroke = GestureDescription.StrokeDescription(path, 0L, SWIPE_DURATION_MS)
            val ok = dispatchGesture(GestureDescription.Builder().addStroke(stroke).build(), null, null)
            if (ok) log("Swipe dispatched")
            ok
        } catch (t: Throwable) {
            Log.w(TAG, "swipe failed: ${t.message}")
            false
        }
    }

    private fun dispatchTap(x: Float, y: Float): Boolean {
        return try {
            val path = Path().apply { moveTo(x, y) }
            val stroke = GestureDescription.StrokeDescription(path, 0L, TAP_DURATION_MS)
            dispatchGesture(GestureDescription.Builder().addStroke(stroke).build(), null, null)
        } catch (t: Throwable) {
            Log.w(TAG, "tap failed: ${t.message}")
            false
        }
    }

    private fun isUsable(rect: Rect): Boolean {
        val dm = resources.displayMetrics
        return !rect.isEmpty &&
            rect.width() > 0 && rect.height() > 0 &&
            rect.centerX() in 1 until dm.widthPixels &&
            rect.centerY() in 1 until dm.heightPixels
    }

    @Suppress("DEPRECATION")
    private fun recycleQuietly(node: AccessibilityNodeInfo?) {
        try { node?.recycle() } catch (_: Throwable) { }
    }
}
