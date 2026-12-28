package com.jarvis.assistant.service

import android.accessibilityservice.AccessibilityService
import android.content.ComponentName
import android.content.Context
import android.os.Handler
import android.os.HandlerThread
import android.provider.Settings
import android.view.accessibility.AccessibilityEvent
import kotlinx.coroutines.CompletableDeferred

class JarvisAccessibilityService : AccessibilityService() {
    private var inspectorThread: HandlerThread? = null
    private var inspectorHandler: Handler? = null

    override fun onServiceConnected() {
        super.onServiceConnected()
        val thread = HandlerThread("JarvisScreenInspector").apply { start() }
        inspectorThread = thread
        inspectorHandler = Handler(thread.looper)
        instance = this
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        // Screen inspection happens on demand via ScreenInspector
    }

    override fun onInterrupt() {
        // No continuous feedback stream to interrupt
    }

    override fun onDestroy() {
        if (instance === this) {
            instance = null
        }
        inspectorThread?.quitSafely()
        inspectorThread = null
        inspectorHandler = null
        super.onDestroy()
    }

    suspend fun <T> runOnInspectorThread(block: (JarvisAccessibilityService) -> T): T {
        val handler = inspectorHandler ?: return block(this)
        if (handler.looper.thread === Thread.currentThread()) {
            return block(this)
        }
        val deferred = CompletableDeferred<T>()
        handler.post {
            try {
                deferred.complete(block(this))
            } catch (t: Throwable) {
                deferred.completeExceptionally(t)
            }
        }
        return deferred.await()
    }

    companion object {
        @Volatile
        var instance: JarvisAccessibilityService? = null
            private set

        fun isEnabled(context: Context): Boolean {
            if (instance != null) return true
            val expected = ComponentName(context, JarvisAccessibilityService::class.java)
                .flattenToString()
            val enabledServices = Settings.Secure.getString(
                context.contentResolver,
                Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES
            ) ?: return false
            return enabledServices.split(':')
                .any { it.equals(expected, ignoreCase = true) }
        }
    }
}
