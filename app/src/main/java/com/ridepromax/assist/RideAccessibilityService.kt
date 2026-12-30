package com.ridepromax.assist

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.GestureDescription
import android.graphics.Path
import android.graphics.Rect
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.util.Log
import android.view.WindowManager
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import com.ridepromax.data.DemoStore
import com.ridepromax.data.Fb
import com.ridepromax.data.FreeRides
import com.ridepromax.data.TripMode
import com.ridepromax.engine.Decision
import com.ridepromax.engine.OfferGuard
import com.ridepromax.engine.PlaceMatch
import com.ridepromax.engine.RideRequest
import com.ridepromax.engine.RideRules
import com.ridepromax.engine.RideTextParser
import com.ridepromax.engine.RuleEngine
import com.ridepromax.ui.FloatingBubbleService
import com.ridepromax.ui.RideAnnouncer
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

        private const val RETRY_INTERVAL_MS = 50L
        private const val MAX_RETRIES = 40
        private const val MIN_SCAN_GAP_MS = 20L
        private const val ACTION_COOLDOWN_MS = 2000L

        /** Keep false in the public build: it writes the raw text of ride-app screens (names, addresses) to the live log. */
        private const val DEBUG_SCREEN_TEXT = false
        private const val MAX_TRIES = 400
        private const val TRY_GAP_MS = 80L
        /** A new gesture cancels the running one, so a slide gets time to finish. */
        private const val SWIPE_GAP_MS = 500L
        private const val HEARTBEAT_MS = 250L
        /** "Accept in 2s": a countdown on the card; the real Accept (tap or slide) comes after it. */
        private val COUNTDOWN_REGEX = Regex("accept\\D{0,6}\\d+\\s*(s|sec)\\b", RegexOption.IGNORE_CASE)

        private const val TAP_DURATION_MS = 60L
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
            "accept ride", "accept", "confirm", "match", "book", "order", "एक्सेप्ट", "स्वीकारें",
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
    private var consentOk = false
    private var rulesCache: RideRules? = null
    private var storeRef: DemoStore? = null
    private var lastNotReadyAt = 0L
    private var trailingPending = false
    private var announcer: RideAnnouncer? = null
    private var partialStartAt = 0L
    private var pendingKey: String? = null
    private var pendingRide: RideTextParser.ParsedRide? = null
    private var pendingPlatform = ""
    private var pendingAt = 0L
    private var pendingTries = 0
    private var lastTryAt = 0L
    private var notPressedLogged = false
    private var lastIdleLogAt = 0L
    private var partialLastAt = 0L

    /** Reads the ride-app windows 4 times a second even when the app sends no "screen changed" event. */
    private val heartbeat = object : Runnable {
        override fun run() {
            try {
                if (engineIsOn() && SystemClock.uptimeMillis() - lastScanAt >= HEARTBEAT_MS) {
                    val roots = collectRootsSlow()
                    val rideApp = roots.any { TARGET_PACKAGES.contains(it.packageName?.toString()) }
                    for (r in roots) recycleQuietly(r)
                    if (rideApp) {
                        lastScanAt = SystemClock.uptimeMillis()
                        if (scanScreen(null)) startRetryLoop()
                    }
                }
            } catch (t: Throwable) {
                Log.w(TAG, "heartbeat failed: ${t.message}")
            }
            handler.postDelayed(this, HEARTBEAT_MS)
        }
    }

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

    private fun store(): DemoStore {
        var st = storeRef
        if (st == null) { st = DemoStore(this); storeRef = st }
        return st
    }

    /** Engine switch, monitoring consent and the rider's rules are re-read from the phone at most once a second. */
    private fun refreshCache() {
        val now = SystemClock.uptimeMillis()
        if (now - engineCheckedAt < 1000L) return
        engineCheckedAt = now
        try {
            val st = store()
            val was = engineOn
            engineOn = st.engineRunning()
            consentOk = st.consent("monitoring")
            rulesCache = st.rules()
            if (!was && engineOn) {
                try { FloatingBubbleService.startIfEnabled(this) } catch (t: Throwable) { }
            }
        } catch (t: Throwable) {
            engineOn = false
        }
    }

    /** True only while the Engine switch is ON (and monitoring is allowed). */
    private fun engineIsOn(): Boolean {
        refreshCache()
        return engineOn && consentOk
    }

    private val trailingRunnable = Runnable {
        trailingPending = false
        lastScanAt = SystemClock.uptimeMillis()
        try {
            if (scanScreen(null)) startRetryLoop()
        } catch (t: Throwable) {
            Log.e(TAG, "trailing scan failed", t)
        }
    }

    // ------------------------------------------------------------------ lifecycle

    override fun onServiceConnected() {
        super.onServiceConnected()
        Diag.connectedAt = System.currentTimeMillis()
        announcer = try { RideAnnouncer(this) } catch (t: Throwable) { null }
        log("Service connected and watching")
        handler.removeCallbacks(heartbeat)
        handler.postDelayed(heartbeat, HEARTBEAT_MS)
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
            Diag.event(pkg)
            if (!engineIsOn()) { idleReason(); return }

            val now = SystemClock.uptimeMillis()
            if (now - lastScanAt < MIN_SCAN_GAP_MS) {
                if (!trailingPending) {
                    trailingPending = true
                    handler.postDelayed(trailingRunnable, MIN_SCAN_GAP_MS)
                }
                return
            }
            lastScanAt = now

            if (scanScreen(event)) startRetryLoop()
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
        try { announcer?.release() } catch (t: Throwable) { }
        announcer = null
        retrying = false
        return super.onUnbind(intent)
    }

    override fun onDestroy() {
        handler.removeCallbacksAndMessages(null)
        try { announcer?.release() } catch (t: Throwable) { }
        announcer = null
        super.onDestroy()
    }

    // ------------------------------------------------------------------ scanning

    private var porterOpenedAt = 0L

    /** A large Porter window with no readable text is its popup: open the app so the offer can be read. */
    private fun openPorter(root: AccessibilityNodeInfo, pkg: String) {
        if (!pkg.startsWith("com.theporter")) return
        val box = Rect()
        root.getBoundsInScreen(box)
        if (box.height() <= 700) return   // floating icon
        val now = SystemClock.uptimeMillis()
        if (now - porterOpenedAt < 15000L) return
        if (!com.ridepromax.data.DemoStore(this).rules().porterEnabled) return
        val open = packageManager.getLaunchIntentForPackage(pkg) ?: return
        porterOpenedAt = now
        log("Porter popup has no readable text, opening Porter")
        try { startActivity(open.addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)) }
        catch (e: Exception) { Log.w(TAG, "could not open Porter: ${e.message}") }
    }

    private val againPress: Runnable = Runnable { try { scanScreen() } catch (t: Throwable) { Log.e(TAG, "press scan failed", t) } }

    private fun startRetryLoop() {
        if (retrying) return
        retrying = true
        retryCount = 0
        handler.postDelayed(retryRunnable, RETRY_INTERVAL_MS)
    }

    private class Verdict(val req: RideRequest, val decision: Decision, val matched: Boolean, val destination: String?)

    /**
     * Reads the offer once and, when it matches the rider's rules, presses Accept straight away.
     * History, stats and the live log are written AFTER the press, never before it.
     * @return true when the tree could not be read yet and a quick retry is wanted.
     */
    private fun scanScreen(event: AccessibilityEvent? = null): Boolean {
        if (!engineIsOn()) return false
        if (SystemClock.uptimeMillis() - lastActionAt < ACTION_COOLDOWN_MS) return false

        val t0 = SystemClock.uptimeMillis()
        val roots = collectRoots(event)
        if (roots.isEmpty()) {
            maybeConfirm()
            val now = SystemClock.uptimeMillis()
            if (now - lastNotReadyAt > 2000L) { lastNotReadyAt = now; log("Screen not readable yet, retrying") }
            return true
        }

        var needRetry = false
        var offerSeen = false
        try {
            for (root in roots) {
                val rootPkg = root.packageName?.toString()
                if (rootPkg == null || !TARGET_PACKAGES.contains(rootPkg)) continue

                val sb = StringBuilder(512)
                val hit = arrayOfNulls<AccessibilityNodeInfo>(1)
                val buttons = ArrayList<String>(8)
                try {
                    readTree(root, sb, hit, buttons, 0)              // one pass: all text + the first Accept / swipe control
                    Diag.scan(rootPkg, sb.length)
                    if (sb.isEmpty()) { openPorter(root, rootPkg); needRetry = true; continue }

                    val text = sb.toString()
                    val ride = RideTextParser.parseScreenText(text)
                    // A real offer shows a fare AND at least one distance; other screens are ignored.
                    if (!ride.hasFare() || !ride.hasDistance()) {
                        if (DEBUG_SCREEN_TEXT) {
                            val now = SystemClock.uptimeMillis()
                            if (now - lastDiagAt > 2000L) {
                                lastDiagAt = now
                                log("Not an offer yet in $rootPkg: ${text.replace('\n', ' ').trim().take(200)}")
                            }
                        }
                        continue
                    }
                    offerSeen = true                                  // an offer card is on the screen right now
                    Diag.lastOfferAt = System.currentTimeMillis()

                    // Only one distance on the card: it may still be drawing. Wait up to 0.4 s for the second one
                    // so a half-read card (pickup taken as the trip) is never judged by the rules.
                    if (ride.pickupDistance.isNaN() && platformOf(rootPkg) != "Uber") {
                        val now = SystemClock.uptimeMillis()
                        if (now - partialLastAt > 1000L) partialStartAt = now
                        partialLastAt = now
                        if (now - partialStartAt < 200L) { needRetry = true; continue }
                    }

                    val v = decide(rootPkg, text, ride) ?: continue
                    if (v.matched) {
                        val now = SystemClock.uptimeMillis()
                        val key = "$rootPkg|${ride.fare}|${ride.pickupDistance}|${ride.distance}|${v.destination}"
                        if (pendingKey != key) {
                            pendingKey = key; pendingRide = ride; pendingPlatform = platformOf(rootPkg) ?: ""
                            pendingAt = now; pendingTries = 0; lastTryAt = 0L; notPressedLogged = false
                        }
                        // Press at once, and keep trying every 250 ms while the same card is still there
                        // (Porter / Ola cards count down first and then show a slider).
                        val slider = hit[0]?.let { SWIPE_REGEX.containsMatchIn(labelOf(it)) } == true
                        val gap = if (slider || pendingPlatform == "Porter" || pendingPlatform == "Uber") SWIPE_GAP_MS else TRY_GAP_MS
                        if (pendingTries < MAX_TRIES && now - lastTryAt >= gap) {
                            val pressed = tryAccept(hit[0], root, pendingPlatform, pendingTries)
                            if (pressed) {
                                val first = pendingTries == 0
                                pendingTries++
                                lastTryAt = SystemClock.uptimeMillis()
                                if (pendingPlatform == "Ola" || pendingPlatform == "Rapido") {
                                    handler.removeCallbacks(againPress)
                                    handler.postDelayed(againPress, TRY_GAP_MS)
                                }
                                Diag.lastPressAt = System.currentTimeMillis()
                                Diag.lastPressTarget = hit[0]?.let { labelOf(it) } ?: "(search)"
                                if (first) {
                                    val ms = lastTryAt - t0
                                    val btns = buttons.joinToString(" | ")
                                    handler.post { record(v, rootPkg, ride, true, ms, btns) }
                                }
                            } else if (!notPressedLogged && now - pendingAt > 1500L) {
                                notPressedLogged = true
                                val btns = buttons.joinToString(" | ")
                                handler.post { record(v, rootPkg, ride, false, 0L, btns) }
                            }
                        }
                    } else {
                        handler.post { record(v, rootPkg, ride, false, 0L, "") }
                    }
                } finally {
                    recycleQuietly(hit[0])
                }
            }
        } finally {
            for (r in roots) recycleQuietly(r)
        }

        // The offer card is gone after we pressed: the ride is accepted -> popup, voice, Trip mode.
        if (!offerSeen) maybeConfirm()
        if (pendingKey != null) {
            handler.removeCallbacks(confirmRunnable)
            handler.postDelayed(confirmRunnable, 400L)
        }
        return needRetry
    }

    private val confirmRunnable = Runnable {
        try {
            if (pendingKey != null && scanScreen(null)) startRetryLoop()
        } catch (t: Throwable) {
            Log.w(TAG, "confirm scan failed: ${t.message}")
        }
    }

    private fun clearPending() {
        pendingKey = null; pendingRide = null; pendingTries = 0; lastTryAt = 0L; notPressedLogged = false
        handler.removeCallbacks(confirmRunnable)
    }

    /** After at least one real press, once the offer card has disappeared, treat the ride as accepted. */
    private fun maybeConfirm() {
        if (pendingKey == null) return
        val now = SystemClock.uptimeMillis()
        if (now - pendingAt > 25_000L) { clearPending(); return }
        if (pendingTries >= 1 && now - lastTryAt >= 1500L) {
            val ride = pendingRide
            val plat = pendingPlatform
            clearPending()
            lastActionAt = now
            if (ride != null) handler.post { announcer?.onAccepted(plat, ride) }
            handler.post { startTripIfWanted() }
            // a real accepted ride: counts for the referrer's reward and uses one free ride (riders without a plan)
            handler.post {
                try { Fb.onMatched() } catch (t: Throwable) { }
                try { FreeRides.consume(this) } catch (t: Throwable) { }
            }
        }
    }

    /**
     * One press on the Accept control. Rapido: a tap. Porter / Ola / Uber: the control may be a button or a
     * slider, so the attempts alternate tap and slide. During a "Accept in 2s" countdown nothing is pressed.
     */
    private fun tryAccept(node: AccessibilityNodeInfo?, root: AccessibilityNodeInfo, platform: String, attempt: Int): Boolean {
        if (platform == "Ola") return pressOla(node, attempt)
        if (node == null) {
            val found = findAndActionAcceptButton(root)
            if (!found) Diag.lastRoute = "no Accept control found on the card"
            return found
        }
        val label = labelOf(node)
        if (COUNTDOWN_REGEX.containsMatchIn(label)) return false
        if (platform == "Porter") return performSwipe(node)
        if (SWIPE_REGEX.containsMatchIn(label)) return performSwipe(node)
        if (platform == "Rapido") return performAccept(node)
        if (platform == "Ola") {
            if (attempt % 2 == 0) return performAccept(node)
            val r = Rect()
            node.getBoundsInScreen(r)
            return if (isUsable(r)) dispatchTap(r.exactCenterX(), r.exactCenterY()) else performAccept(node)
        }
        return if (attempt % 2 == 0) performAccept(node) else performSwipe(node)
    }

    /** Why the service is doing nothing although a ride app is open. Logged at most every 15 s. */
    private fun idleReason() {
        val now = SystemClock.uptimeMillis()
        if (now - lastIdleLogAt < 15_000L) return
        lastIdleLogAt = now
        val trip = getSharedPreferences("ridepro_trip", MODE_PRIVATE).getBoolean("on", false)
        val why = when {
            trip -> "Trip mode is ON (tap End trip)"
            !engineOn -> "Engine is OFF"
            else -> "Monitoring permission is OFF"
        }
        log("Ride app is open but RidePro is idle: $why")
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
     * Pure calculation with the cached rules, no disk or UI work, so it is fast.
     * No active rules => the engine returns MATCHED. Engine OFF / no consent => null (nothing is accepted).
     */
    private fun decide(pkg: String?, text: String, ride: RideTextParser.ParsedRide): Verdict? {
        return try {
            val platform = platformOf(pkg) ?: return null
            if (!engineOn || !consentOk) return null
            val rules = rulesCache ?: return null

            val extra = RideTextParser.parse(text) // vehicle / service / destination labels
            val pickup = if (!ride.pickupDistance.isNaN()) ride.pickupDistance else extra.pickupKm
            var category = extra.category ?: "Unknown"
            var vehicle = extra.vehicle
            var service = extra.serviceType
            // Rapido prints the ride type on the card. Porter / Ola / Uber driver apps only offer rides for the
            // driver's own vehicle and print no type, so "not provided" must not reject those rides.
            if (platform != "Rapido") {
                if (vehicle == null && rules.vehicleOn && rules.vehicles.isNotEmpty()) vehicle = rules.vehicles.first()
                if (service == null && rules.serviceOn && rules.services.isNotEmpty()) {
                    service = if (platform == "Porter" && rules.services.contains("Parcel")) "Parcel"
                    else if (platform != "Porter" && rules.services.contains("Ride")) "Ride"
                    else rules.services.first()
                }
                if (category == "Unknown" && rules.categoriesOn && rules.categories.isNotEmpty()) category = rules.categories.first()
            }
            val hour = Calendar.getInstance().get(Calendar.HOUR_OF_DAY)

            val req = RideRequest(
                "L" + System.currentTimeMillis(), platform, category,
                ride.fare, pickup, extra.pickupMin,
                if (ride.hasDistance()) ride.distance else Double.NaN,
                Double.NaN, hour, false
            )
            // drop place: the label parser first, else the text read after the second distance on the card
            req.destination = ride.dropPlace.takeIf { it.isNotEmpty() } ?: extra.destination
            req.vehicle = vehicle
            req.serviceType = service

            // The engine checks everything except the place lists; those are checked below with sound-alike matching,
            // so "Vidhyadhar Nagar" also catches "Vidyadhar Nagar" and a Hindi spelling.
            val avoidWas = rules.avoidOn
            val destWas = rules.destinationOn
            val base = try {
                rules.avoidOn = false
                rules.destinationOn = false
                RuleEngine.evaluate(req, rules, true)
            } finally {
                rules.avoidOn = avoidWas
                rules.destinationOn = destWas
            }
            var decision = base
            if (base.outcome == Decision.Outcome.MATCHED) {
                val dest = req.destination ?: ""
                if (avoidWas && rules.avoidWords.isNotEmpty()) {
                    // if the drop could not be read, look at the whole card for an avoided place
                    val hay = if (dest.isNotEmpty()) dest else text
                    val hit = rules.avoidWords.firstOrNull { it.isNotBlank() && PlaceMatch.matches(hay, it) }
                    if (hit != null) decision = Decision(Decision.Outcome.REJECTED, listOf("Drop is in a place you avoid: $hit"), base.evalNanos)
                }
                if (decision === base && destWas && rules.destinationWords.isNotEmpty()) {
                    if (dest.isEmpty()) {
                        decision = Decision(Decision.Outcome.REJECTED, listOf("Destination not provided"), base.evalNanos)
                    } else if (rules.destinationWords.none { it.isNotBlank() && PlaceMatch.matches(dest, it) }) {
                        decision = Decision(Decision.Outcome.REJECTED, listOf("Drop place is not in your preferred places"), base.evalNanos)
                    }
                }
            }
            Verdict(req, decision, decision.outcome == Decision.Outcome.MATCHED, req.destination)
        } catch (t: Throwable) {
            Log.e(TAG, "rule check failed, not accepting", t)
            null
        }
    }

    /** After a successful Accept: pause the engine (Trip mode) so no second ride is picked mid-trip. */
    private fun startTripIfWanted() {
        try {
            if (!TripMode.autoOn(this)) return
            TripMode.start(this)
            engineOn = false
            engineCheckedAt = SystemClock.uptimeMillis()
            // safety: a trip that is never ended by hand is closed after TripMode.MAX_MS
            handler.postDelayed({ try { TripMode.isActive(this) } catch (t: Throwable) { } }, TripMode.MAX_MS + 2000L)
            log("Trip mode ON, new rides paused")
        } catch (t: Throwable) {
            Log.w(TAG, "trip mode failed: ${t.message}")
        }
    }

    /** History, stats and live log. Runs after the Accept press, once per distinct offer. */
    private fun record(v: Verdict, pkg: String, ride: RideTextParser.ParsedRide, acted: Boolean, ms: Long, buttons: String) {
        try {
            Diag.lastDecision = "${v.decision.outcome} ${v.decision.reasonText()}".trim()
            Diag.lastDecisionAt = System.currentTimeMillis()
            if (v.matched && !acted) Diag.lastButtons = buttons
            val key = "$pkg|${ride.fare}|${ride.pickupDistance}|${ride.distance}|${v.destination}"
            val now = System.currentTimeMillis()
            if (guard.admit(key, now, now) != OfferGuard.Verdict.OK) return
            log("Offer ($pkg): Rs ${ride.fare} (${ride.baseFare}+${ride.tip}) | pickup ${ride.pickupDistance} km | trip ${ride.distance} km")
            log("Rules: ${v.decision.outcome} ${v.decision.reasonText()}")
            if (v.matched) {
                log(if (acted) "Accept pressed ($ms ms after reading)" else "Rules passed but no Accept button found. Buttons seen: $buttons")
                store().setLastMatch(v.req)
            }
            try {
                store().evaluateAndRecord(v.req, v.decision, false, JSONObject().put("source", "screen").put("pickup", ride.pickupPlace).put("drop", ride.dropPlace).put("pressed", acted))
            } catch (t: Throwable) {
                Log.w(TAG, "history record failed: ${t.message}")
            }
        } catch (t: Throwable) {
            Log.w(TAG, "record failed: ${t.message}")
        }
    }

    /** Swipe control first, otherwise a normal press (node, parent chain, coordinates). */
    private fun actOn(node: AccessibilityNodeInfo): Boolean {
        val label = labelOf(node)
        if (SWIPE_REGEX.containsMatchIn(label) && performSwipe(node)) return true
        return performAccept(node)
    }

    /** One walk of the tree: appends all text and keeps a copy of the first Accept / swipe control it meets. */
    @Suppress("DEPRECATION")
    private fun readTree(node: AccessibilityNodeInfo?, sb: StringBuilder, hit: Array<AccessibilityNodeInfo?>, buttons: ArrayList<String>, depth: Int) {
        if (node == null || depth > MAX_TREE_DEPTH) return
        try {
            val ts = node.text?.toString()
            val ds = node.contentDescription?.toString()
            if (!ts.isNullOrBlank()) sb.append(ts).append(' ')
            if (!ds.isNullOrBlank() && ds != ts) sb.append(ds).append(' ')

            if (buttons.size < 8 && (node.isClickable || node.isLongClickable || node.className?.toString()?.contains("Seek", true) == true)) {
                val bl = (if (!ts.isNullOrBlank()) ts else ds)?.trim()
                val cls = node.className?.toString()?.substringAfterLast('.') ?: ""
                if (!bl.isNullOrEmpty() && bl.length <= 30) buttons.add("$bl [$cls]")
                else if (cls.contains("Seek", true) || cls.contains("Slid", true)) buttons.add("[$cls]")
            }

            val slideHere = SWIPE_REGEX.containsMatchIn("${ts ?: ""} ${ds ?: ""}")
            if ((hit[0] == null || (slideHere && !SWIPE_REGEX.containsMatchIn(labelOf(hit[0]!!)))) && (!ts.isNullOrBlank() || !ds.isNullOrBlank())) {
                val label = ((ts ?: "") + " " + (ds ?: "")).trim().lowercase()
                if (label.isNotEmpty() && label.length <= MAX_LABEL_LENGTH &&
                    !NEGATIVE_REGEX.containsMatchIn(label) &&
                    (SWIPE_REGEX.containsMatchIn(label) || ACCEPT_REGEX.containsMatchIn(label))
                ) {
                    hit[0] = AccessibilityNodeInfo(node)
                }
            }

            if (hit[0] == null && node.isClickable) {
                val vid = node.viewIdResourceName?.lowercase()
                if (vid != null && vid.contains("accept") && !NEGATIVE_REGEX.containsMatchIn(vid)) {
                    hit[0] = AccessibilityNodeInfo(node)
                }
            }

            for (i in 0 until node.childCount) {
                val child = try { node.getChild(i) } catch (t: Throwable) { null } ?: continue
                try {
                    readTree(child, sb, hit, buttons, depth + 1)
                } finally {
                    recycleQuietly(child)
                }
            }
        } catch (t: Throwable) {
            Log.w(TAG, "readTree: ${t.message}")
        }
    }

    /** Fast path: the window that just changed. Falls back to scanning all supported-app windows. */
    private fun collectRoots(event: AccessibilityEvent?): List<AccessibilityNodeInfo> {
        val roots = ArrayList<AccessibilityNodeInfo>(2)
        try {
            val src = event?.source
            if (src != null) {
                val w = try { src.window } catch (t: Throwable) { null }
                val r = try { w?.root } catch (t: Throwable) { null }
                if (r != null) {
                    if (TARGET_PACKAGES.contains(r.packageName?.toString())) roots.add(r) else recycleQuietly(r)
                }
                @Suppress("DEPRECATION") w?.recycle()
                recycleQuietly(src)
            }
        } catch (t: Throwable) {
            Log.w(TAG, "fast root failed: ${t.message}")
        }
        return if (roots.isNotEmpty()) roots else collectRootsSlow()
    }

    /** Roots of every supported-app window (overlays included), or the active window as fallback. */
    private fun collectRootsSlow(): List<AccessibilityNodeInfo> {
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
                Diag.lastRoute = "node click"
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
                    Diag.lastRoute = "parent click"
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

        Diag.lastRoute = "no clickable control on the node or its parents"
        val rect = Rect()
        try { node.getBoundsInScreen(rect) } catch (t: Throwable) { Diag.lastRoute = "bounds unreadable"; return false }
        if (isUsable(rect)) {
            val ok = dispatchTap(rect.centerX().toFloat(), rect.centerY().toFloat())
            Diag.lastRoute = if (ok) "tap by coordinates" else "tap refused by Android (gesture not allowed)"
            if (ok) log("Tapped by coordinates")
            return ok
        }
        return false
    }

    /** Left-to-right drag across the control, kept inside its own bounds. */
    private val olaAgain: Runnable = Runnable { try { scanScreen() } catch (t: Throwable) { Log.e(TAG, "ola scan failed", t) } }

    private var olaUntil = 0L
    private var olaSeenAt = 0L
    private var olaTaps = 0
    private var olaOrder = ""
    private val olaButton = Rect()
    private val olaSpots = floatArrayOf(0.5f, 0.25f, 0.75f)

    /** Taps all over Ola's Accept button for as long as the same order stays on screen. */
    private val olaTap: Runnable = object : Runnable {
        override fun run() {
            val now = SystemClock.uptimeMillis()
            var there = false
            var timer = false
            try {
                for (w in windows) {
                    val root = w.root ?: continue
                    if (root.packageName?.toString()?.startsWith("com.olacabs") != true) continue
                    if (olaOrder.isEmpty()) olaOrder = root.findAccessibilityNodeInfosByText("\u20b9").firstOrNull()?.text?.toString() ?: ""
                    val hit = root.findAccessibilityNodeInfosByText("accept").firstOrNull { it.isVisibleToUser }
                    if (hit != null) {
                        if (labelOf(hit).contains(" in ", ignoreCase = true)) timer = true
                        else { olaBounds(hit); there = isUsable(olaButton) }
                    } else if (olaOrder.isNotEmpty() && root.findAccessibilityNodeInfosByText(olaOrder).any { it.isVisibleToUser }) {
                        there = isUsable(olaButton)   // same order, button text not readable for a moment
                    }
                    if (there || timer) break
                }
            } catch (t: Throwable) { Log.w(TAG, "ola tap: " + t.message) }
            if (there || timer) { olaSeenAt = now; lastTryAt = now }
            if (there) {
                val x = olaButton.left + olaButton.width() * olaSpots[olaTaps % olaSpots.size]
                dispatchTap(x, olaButton.exactCenterY())
                olaTaps++
            }
            if (engineOn && now < olaUntil && now - olaSeenAt < 1200L) handler.postDelayed(this, 90L)
            else { olaUntil = 0L; log("Ola: Accept tapped " + olaTaps + " times, order " + (if (there) "still there" else "gone")) }
        }
    }

    /** The whole button, not just its word: the clickable box around the text, never the whole card. */
    private fun olaBounds(node: AccessibilityNodeInfo) {
        node.getBoundsInScreen(olaButton)
        var up = node.parent
        var level = 0
        while (up != null && level < 3) {
            val box = Rect()
            up.getBoundsInScreen(box)
            if (box.height() > 300 || box.width() > screenSize()[0] * 0.75f) break
            if (up.isClickable) { olaButton.set(box); break }
            up = up.parent
            level++
        }
    }

    private fun pressOla(node: AccessibilityNodeInfo?, attempt: Int): Boolean {
        handler.removeCallbacks(olaAgain)
        handler.postDelayed(olaAgain, 80L)
        if (node == null || Regex("accept\\s*in\\s*\\d+", RegexOption.IGNORE_CASE).containsMatchIn(labelOf(node))) return false
        if (olaUntil == 0L) {
            olaUntil = SystemClock.uptimeMillis() + 30000L
            olaOrder = ""
            olaButton.setEmpty()
            olaSeenAt = SystemClock.uptimeMillis()
            olaTaps = 0
            Diag.lastRoute = "repeated tap"
            handler.post(olaTap)
        }
        return true
    }

    private fun performSwipe(node: AccessibilityNodeInfo): Boolean {
        val rect = Rect()
        try { node.getBoundsInScreen(rect) } catch (t: Throwable) { return false }
        if (!isUsable(rect)) return false

        val screenW = screenSize()[0]
        val startX = screenW * 0.14f
        val endX = screenW * 0.95f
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

    /** Real screen size: the larger of the display metrics and the window metrics (they can differ on some phones). */
    private fun screenSize(): IntArray {
        val dm = resources.displayMetrics
        var w = dm.widthPixels
        var h = dm.heightPixels
        try {
            val b = getSystemService(WindowManager::class.java).maximumWindowMetrics.bounds
            w = maxOf(w, b.width())
            h = maxOf(h, b.height())
        } catch (t: Throwable) { }
        return intArrayOf(w, h)
    }

    private fun isUsable(rect: Rect): Boolean {
        val sz = screenSize()
        val ok = !rect.isEmpty && rect.width() > 0 && rect.height() > 0 &&
            rect.centerX() in 0 until sz[0] && rect.centerY() in 0 until sz[1]
        if (!ok) Diag.lastRoute = "bounds unusable rect=${rect.toShortString()} screen=${sz[0]}x${sz[1]}"
        return ok
    }

    @Suppress("DEPRECATION")
    private fun recycleQuietly(node: AccessibilityNodeInfo?) {
        try { node?.recycle() } catch (_: Throwable) { }
    }
}
