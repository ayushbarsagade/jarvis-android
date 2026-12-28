package com.jarvis.assistant.tools

import android.os.SystemClock
import com.google.gson.JsonObject
import com.jarvis.assistant.service.JarvisAccessibilityService
import kotlinx.coroutines.delay

class ScreenInspector {
    @Volatile
    private var lastSnapshot: ScreenSnapshot? = null

    suspend fun inspectScreen(previousSignature: String? = null): JsonObject {
        val service = JarvisAccessibilityService.instance
            ?: return errorJson("accessibility_off", "Turn on phone control in Jarvis settings first.")

        val snap = service.runOnInspectorThread { ScreenSnapshotBuilder.capture(it) }
            ?: return errorJson("no_window", "No active app window is visible.")

        if (BlockedApps.isBlockedApp(snap.pkg, snap.appName)) {
            return errorJson("blocked_app", "Protected banking, payment, wallet, authenticator, or password app.")
        }

        lastSnapshot = snap
        val changed = previousSignature != null && previousSignature != snap.signature
        return ScreenSnapshotBuilder.toJson(
            ok = true,
            screenChanged = changed,
            loading = snap.hasProgressBar,
            snap = snap
        )
    }

    suspend fun tap(
        number: Int,
        label: String,
        mode: String?,
        userConfirmed: Boolean
    ): JsonObject {
        val service = JarvisAccessibilityService.instance
            ?: return errorJson("accessibility_off", "Turn on phone control in Jarvis settings first.")

        val prior = lastSnapshot
            ?: return inspectWithError("stale_screen", "Look at the screen first with inspect_screen.")

        val liveSnap = service.runOnInspectorThread { ScreenSnapshotBuilder.capture(it) }
            ?: return errorJson("no_window", "No active app window is visible.")

        if (BlockedApps.isBlockedApp(liveSnap.pkg, liveSnap.appName)) {
            return errorJson("blocked_app", "Protected app cannot be automated.")
        }
        if (liveSnap.signature != prior.signature) {
            lastSnapshot = liveSnap
            return ScreenSnapshotBuilder.toJson(
                ok = false,
                screenChanged = true,
                loading = liveSnap.hasProgressBar,
                snap = liveSnap,
                error = "stale_screen",
                hint = "Screen changed; read the updated list."
            )
        }

        val target = prior.elements.firstOrNull { it.number == number }
        if (target == null || !labelsMatch(target.label, label)) {
            lastSnapshot = liveSnap
            return ScreenSnapshotBuilder.toJson(
                ok = false,
                screenChanged = false,
                loading = liveSnap.hasProgressBar,
                snap = liveSnap,
                error = "label_mismatch",
                hint = "Element number and label did not match; read the updated list."
            )
        }

        if (BlockedApps.isRiskyTapLabel(target.label) && !userConfirmed) {
            return errorJson(
                "needs_confirmation",
                "Ask the user to confirm '${target.label}' before tapping with user_confirmed=true."
            )
        }

        val longPress = mode?.lowercase()?.contains("long") == true
        val acted = service.runOnInspectorThread { svc ->
            ScreenNodeActions.performTapOnNode(svc, number, target.bounds, longPress)
        }
        if (!acted) {
            return errorJson("tap_failed", "Element could not be tapped.")
        }

        return settleAndBuildResponse(service, prior.signature)
    }

    suspend fun typeText(
        number: Int,
        label: String,
        text: String,
        submit: Boolean,
        clearFirst: Boolean
    ): JsonObject {
        val service = JarvisAccessibilityService.instance
            ?: return errorJson("accessibility_off", "Turn on phone control in Jarvis settings first.")

        val prior = lastSnapshot
            ?: return inspectWithError("stale_screen", "Look at the screen first with inspect_screen.")

        val liveSnap = service.runOnInspectorThread { ScreenSnapshotBuilder.capture(it) }
            ?: return errorJson("no_window", "No active app window is visible.")

        if (BlockedApps.isBlockedApp(liveSnap.pkg, liveSnap.appName)) {
            return errorJson("blocked_app", "Protected app cannot be automated.")
        }
        if (liveSnap.signature != prior.signature) {
            lastSnapshot = liveSnap
            return ScreenSnapshotBuilder.toJson(
                ok = false,
                screenChanged = true,
                loading = liveSnap.hasProgressBar,
                snap = liveSnap,
                error = "stale_screen",
                hint = "Screen changed; read the updated list."
            )
        }

        val target = prior.elements.firstOrNull { it.number == number }
        if (target == null || !labelsMatch(target.label, label)) {
            lastSnapshot = liveSnap
            return ScreenSnapshotBuilder.toJson(
                ok = false,
                screenChanged = false,
                loading = liveSnap.hasProgressBar,
                snap = liveSnap,
                error = "label_mismatch",
                hint = "Element number and label did not match; read the updated list."
            )
        }

        if (BlockedApps.isBlockedTextInput(target.isPassword, target.label, label, target.viewId, text)) {
            return errorJson("blocked_text", "Typing passwords, PINs, CVVs, or card numbers is blocked.")
        }

        val typed = service.runOnInspectorThread { svc ->
            ScreenNodeActions.performTypeOnNode(svc, number, text, submit, clearFirst)
        }
        if (!typed) {
            return errorJson("type_failed", "Could not type into that element.")
        }

        return settleAndBuildResponse(service, prior.signature)
    }

    suspend fun scroll(direction: String, amount: String?): JsonObject {
        val service = JarvisAccessibilityService.instance
            ?: return errorJson("accessibility_off", "Turn on phone control in Jarvis settings first.")

        val before = service.runOnInspectorThread { ScreenSnapshotBuilder.capture(it) }
            ?: return errorJson("no_window", "No active app window is visible.")

        if (BlockedApps.isBlockedApp(before.pkg, before.appName)) {
            return errorJson("blocked_app", "Protected app cannot be automated.")
        }

        val dir = direction.trim().lowercase()
        val steps = if (amount?.trim()?.lowercase() == "large") 2 else 1
        val scrolled = service.runOnInspectorThread { svc ->
            var anyOk = false
            repeat(steps) {
                if (ScreenNodeActions.performScroll(svc, dir)) anyOk = true
            }
            anyOk
        }
        if (!scrolled) {
            return ScreenSnapshotBuilder.toJson(
                ok = false,
                screenChanged = false,
                loading = before.hasProgressBar,
                snap = before,
                error = "scroll_failed",
                hint = "No scrollable container responded."
            )
        }

        return settleAndBuildResponse(service, before.signature)
    }

    suspend fun pressKey(key: String): JsonObject {
        val service = JarvisAccessibilityService.instance
            ?: return errorJson("accessibility_off", "Turn on phone control in Jarvis settings first.")

        val before = service.runOnInspectorThread { ScreenSnapshotBuilder.capture(it) }
        if (before != null && BlockedApps.isBlockedApp(before.pkg, before.appName)) {
            return errorJson("blocked_app", "Protected app cannot be automated.")
        }

        val ok = service.runOnInspectorThread { svc ->
            ScreenNodeActions.performGlobalKey(svc, key)
        }
        if (!ok) {
            return errorJson("unsupported_key", "Supported keys: back, home, recents, notifications, enter.")
        }

        return settleAndBuildResponse(service, before?.signature)
    }

    suspend fun waitAndInspect(ms: Int): JsonObject {
        val clamped = ms.coerceIn(100, 4_500).toLong()
        val priorSig = lastSnapshot?.signature
        delay(clamped)
        return inspectScreen(priorSig)
    }

    private suspend fun settleAndBuildResponse(
        service: JarvisAccessibilityService,
        previousSignature: String?
    ): JsonObject {
        delay(300)
        val start = SystemClock.elapsedRealtime()
        var stableSince = start
        var prevSig = ""
        var latestSnap: ScreenSnapshot? = null
        var settled = false

        while (SystemClock.elapsedRealtime() - start < 1_500L) {
            val snap = service.runOnInspectorThread { ScreenSnapshotBuilder.capture(it) }
            if (snap != null) {
                latestSnap = snap
                if (snap.signature == prevSig) {
                    if (SystemClock.elapsedRealtime() - stableSince >= 250L && !snap.hasProgressBar) {
                        settled = true
                        break
                    }
                } else {
                    prevSig = snap.signature
                    stableSince = SystemClock.elapsedRealtime()
                }
            }
            delay(100)
        }

        val finalSnap = latestSnap ?: service.runOnInspectorThread { ScreenSnapshotBuilder.capture(it) }
            ?: return errorJson("no_window", "No active window after action.")

        if (BlockedApps.isBlockedApp(finalSnap.pkg, finalSnap.appName)) {
            return errorJson("blocked_app", "Protected app cannot be automated.")
        }

        lastSnapshot = finalSnap
        val loading = finalSnap.hasProgressBar || !settled
        val changed = previousSignature != null && previousSignature != finalSnap.signature
        return ScreenSnapshotBuilder.toJson(
            ok = true,
            screenChanged = changed,
            loading = loading,
            snap = finalSnap
        )
    }

    private suspend fun inspectWithError(error: String, hint: String): JsonObject {
        val service = JarvisAccessibilityService.instance ?: return errorJson(error, hint)
        val snap = service.runOnInspectorThread { ScreenSnapshotBuilder.capture(it) }
            ?: return errorJson(error, hint)
        lastSnapshot = snap
        return ScreenSnapshotBuilder.toJson(
            ok = false,
            screenChanged = false,
            loading = snap.hasProgressBar,
            snap = snap,
            error = error,
            hint = hint
        )
    }

    private fun labelsMatch(actual: String, expected: String): Boolean {
        val a = actual.replace(Regex("\\s+"), " ").trim()
        val b = expected.replace(Regex("\\s+"), " ").trim()
        return a.equals(b, ignoreCase = true)
    }

    private fun errorJson(error: String, hint: String): JsonObject {
        return JsonObject().apply {
            addProperty("ok", false)
            addProperty("error", error)
            addProperty("hint", hint)
        }
    }
}
