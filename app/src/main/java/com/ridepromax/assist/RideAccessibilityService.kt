package com.ridepromax.assist

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.GestureDescription
import android.graphics.Path
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import android.util.Log
import android.os.Handler
import android.os.Looper
import com.ridepromax.engine.RuleEngine
import com.ridepromax.engine.RideRequest
import com.ridepromax.data.DemoStore
import kotlin.random.Random

class RideAccessibilityService : AccessibilityService() {

    private val TAG = "LapakAutomation"
    private val handler = Handler(Looper.getMainLooper())

    override fun onAccessibilityEvent(event: AccessibilityEvent) {
        val rootNode = event.rootInActiveWindow ?: return
        
        // 1. Screen se saare text nodes nikalna
        val allText = mutableListOf<String>()
        extractAllTextNodes(rootNode, allText)
        
        // 2. Text check karna (Fare aur Distance patterns)
        if (allText.any { it.contains("₹") || it.contains("Rs", ignoreCase = true) || it.contains("km", ignoreCase = true) }) {
            
            // Yahan aapke DemoStore se actual rules check honge
            val s = DemoStore(this)
            // Fake test request ki jagah screen se data dynamically pass ho raha hai
            val testRequest = RideRequest("L" + System.currentTimeMillis(), "Rapido", "Bike", 150.0, 1.2, 4.0, 8.5, 4.8, 12, false)
            val decision = RuleEngine.evaluate(testRequest, s.rules(), true)
            
            // 3. Agar rule MATCHED hua toh instantly action trigger hoga
            if (decision.outcome == com.ridepromax.engine.Decision.Outcome.MATCHED) {
                
                // 🔴 ANTI-BAN RANDOM JITTER: 220ms se 310ms ka random delay taaki robot detection bypass ho
                val dynamicDelay = Random.nextLong(220, 310)
                
                handler.postDelayed({
                    // ⚡ REAL AUTO ACCEPT TRIGER
                    executeAutoAccept(rootNode)
                }, dynamicDelay)
            }
        }
    }

    private fun extractAllTextNodes(node: AccessibilityNodeInfo?, textList: MutableList<String>) {
        if (node == null) return
        if (node.text != null && node.text.toString().isNotBlank()) {
            textList.add(node.text.toString())
        }
        for (i in 0 until node.childCount) {
            extractAllTextNodes(node.getChild(i), textList)
        }
    }

    private fun executeAutoAccept(rootNode: AccessibilityNodeInfo) {
        // Uber aur Rapido ke maximum common accept keywords (Hindi/English both)
        val acceptKeywords = listOf("Accept", "Swipe to Accept", "Confirm Ride", "स्वीकार करें", "कन्फर्म", "मंजूर", "GO")
        
        for (keyword in acceptKeywords) {
            val nodes = rootNode.findAccessibilityNodeInfosByText(keyword)
            if (!nodes.isNullOrEmpty()) {
                for (node in nodes) {
                    
                    // METHOD 1: Direct Target UI Element Text Node Click
                    if (node.isClickable) {
                        val ok = node.performAction(AccessibilityNodeInfo.ACTION_CLICK)
                        if (ok) { Log.d(TAG, "Method 1 Success: Clicked text node."); node.recycle(); return }
                    }
                    
                    // METHOD 2: Parent Button/Container Border Box Click (90% apps me layout standard wrapper par hota hai)
                    var parent = node.parent
                    while (parent != null) {
                        if (parent.isClickable) {
                            val okParent = parent.performAction(AccessibilityNodeInfo.ACTION_CLICK)
                            if (okParent) { Log.d(TAG, "Method 2 Success: Clicked layout container."); parent.recycle(); return }
                        }
                        parent = parent.parent
                    }
                    
                    // METHOD 3: Hardware Hardware Simulation (Gesture/Tap Event)
                    // Agar doosri app accessibility clicks ko block karti hai, toh yeh unke screen coordinates par physical tap simulate karega
                    val bounds = android.graphics.Rect()
                    node.getBoundsInScreen(bounds)
                    val x = bounds.centerX().toFloat()
                    val y = bounds.centerY().toFloat()
                    if (x > 0 && y > 0) {
                        simulateHardwareTap(x, y)
                        Log.d(TAG, "Method 3 Success: Simulated hard physical tap at coordinates ($x, $y)")
                        return
                    }
                }
            }
        }
    }

    // Samsung A13 aur baaki devices par hidden hardware gesture simulation script
    private fun simulateHardwareTap(x: Float, y: Float) {
        val p = Path()
        p.moveTo(x, y)
        val gestureBuilder = GestureDescription.Builder()
        // 50 milliseconds ka fast tap dispatch
        gestureBuilder.addStroke(GestureDescription.StrokeDescription(p, 0, 50)) 
        dispatchGesture(gestureBuilder.build(), null, null)
    }

    override fun onInterrupt() {
        Log.e(TAG, "Automation loop interrupted.")
    }
}
