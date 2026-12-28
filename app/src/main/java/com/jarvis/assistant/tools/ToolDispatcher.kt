package com.jarvis.assistant.tools

import android.content.Context
import com.google.gson.JsonObject
import com.jarvis.assistant.data.JarvisConstants
import com.jarvis.assistant.data.JarvisPreferences
import kotlinx.coroutines.withTimeoutOrNull
import java.util.ArrayDeque
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger

class ToolDispatcher(
    context: Context,
    private val preferences: JarvisPreferences
) {
    data class AuditEntry(
        val timestampMs: Long,
        val tool: String,
        val ok: Boolean
    )

    private val screenInspector = ScreenInspector()
    private val directTools = DirectTools(context, preferences)

    private val cancelFlag = AtomicBoolean(false)
    private val stepCount = AtomicInteger(0)
    private val auditLock = Any()
    private val auditLog = ArrayDeque<AuditEntry>(MAX_AUDIT_ENTRIES)

    private var lastSignatureKey: String? = null
    private var repeatCount: Int = 0
    private var lastNoProgress: Boolean = false

    fun resetTaskState() {
        cancelFlag.set(false)
        stepCount.set(0)
        lastSignatureKey = null
        repeatCount = 0
        lastNoProgress = false
    }

    fun requestCancel() {
        cancelFlag.set(true)
    }

    fun getAuditSnapshot(): List<AuditEntry> = synchronized(auditLock) {
        auditLog.toList()
    }

    suspend fun dispatch(name: String, args: JsonObject): JsonObject {
        if (cancelFlag.get() && name != "task_done") {
            return recordAndReturn(name, errorJson("cancelled", "Task stopped by user."))
        }

        if (name != "task_done" && name != "set_voice") {
            val steps = stepCount.incrementAndGet()
            if (steps > MAX_STEPS) {
                return recordAndReturn(
                    name,
                    errorJson("step_limit", "Reached the 25-step task budget. Tell the user where you stopped.")
                )
            }
        }

        val callSignature = "$name:${canonicalArgsKey(name, args)}"
        if (callSignature == lastSignatureKey && lastNoProgress) {
            repeatCount++
            if (repeatCount >= 3) {
                return recordAndReturn(
                    name,
                    errorJson("stuck", "Same action repeated 3 times without progress. Try another approach or stop.")
                )
            }
        } else {
            lastSignatureKey = callSignature
            repeatCount = 1
        }

        val result = withTimeoutOrNull(TOOL_TIMEOUT_MS) {
            executeInternal(name, args)
        } ?: errorJson("timeout", "Tool timed out after 5 seconds.")

        val ok = result.get("ok")?.asBoolean == true
        val screenChanged = result.get("screen_changed")?.asBoolean
        lastNoProgress = !ok || (screenChanged == false)

        return recordAndReturn(name, result)
    }

    private suspend fun executeInternal(name: String, args: JsonObject): JsonObject {
        return when (name) {
            "inspect_screen" -> screenInspector.inspectScreen()
            "tap" -> screenInspector.tap(
                number = args.intArg("number") ?: return errorJson("invalid_arg", "number is required."),
                label = args.strArg("label") ?: return errorJson("invalid_arg", "label is required."),
                mode = args.strArg("mode"),
                userConfirmed = args.boolArg("user_confirmed") ?: false
            )
            "type_text" -> screenInspector.typeText(
                number = args.intArg("number") ?: return errorJson("invalid_arg", "number is required."),
                label = args.strArg("label") ?: return errorJson("invalid_arg", "label is required."),
                text = args.strArg("text") ?: return errorJson("invalid_arg", "text is required."),
                submit = args.boolArg("submit") ?: false,
                clearFirst = args.boolArg("clear_first") ?: true
            )
            "scroll" -> screenInspector.scroll(
                direction = args.strArg("direction") ?: "down",
                amount = args.strArg("amount")
            )
            "press_key" -> screenInspector.pressKey(
                key = args.strArg("key") ?: return errorJson("invalid_arg", "key is required.")
            )
            "wait" -> screenInspector.waitAndInspect(
                ms = args.intArg("ms") ?: 1000
            )
            "open_app" -> directTools.openApp(
                appName = args.strArg("app_name") ?: return errorJson("invalid_arg", "app_name is required.")
            )
            "open_url" -> directTools.openUrl(
                rawUrl = args.strArg("url") ?: return errorJson("invalid_arg", "url is required.")
            )
            "media_control" -> directTools.mediaControl(
                action = args.strArg("action") ?: return errorJson("invalid_arg", "action is required.")
            )
            "set_volume" -> directTools.setVolume(
                percent = args.intArg("percent"),
                direction = args.strArg("direction")
            )
            "set_flashlight" -> directTools.setFlashlight(
                on = args.boolArg("on") ?: return errorJson("invalid_arg", "on is required.")
            )
            "set_alarm" -> directTools.setAlarm(
                hour = args.intArg("hour") ?: return errorJson("invalid_arg", "hour is required."),
                minute = args.intArg("minute") ?: return errorJson("invalid_arg", "minute is required."),
                label = args.strArg("label")
            )
            "set_timer" -> directTools.setTimer(
                seconds = args.intArg("seconds") ?: return errorJson("invalid_arg", "seconds is required."),
                label = args.strArg("label")
            )
            "call_contact" -> directTools.callContact(
                nameOrNumber = args.strArg("name") ?: return errorJson("invalid_arg", "name is required."),
                userConfirmed = args.boolArg("user_confirmed") ?: false
            )
            "set_voice" -> handleSetVoice(args.strArg("name").orEmpty())
            "task_done" -> {
                val summary = args.strArg("summary").orEmpty()
                resetTaskState()
                JsonObject().apply {
                    addProperty("ok", true)
                    addProperty("summary", summary)
                }
            }
            else -> errorJson("unknown_tool", "Tool $name is not supported.")
        }
    }

    private fun handleSetVoice(rawName: String): JsonObject {
        val canonical = preferences.setVoice(rawName)
            ?: return errorJson(
                "invalid_voice",
                "Available voices: ${JarvisConstants.ALL_VOICES.joinToString(", ")}."
            )
        return JsonObject().apply {
            addProperty("ok", true)
            addProperty("voice", canonical)
        }
    }

    private fun canonicalArgsKey(name: String, args: JsonObject): String {
        // Never include typed text in audit/stuck keys
        val copy = args.deepCopy()
        if (name == "type_text" && copy.has("text")) {
            copy.addProperty("text", "<redacted>")
        }
        return copy.toString()
    }

    private fun recordAndReturn(tool: String, result: JsonObject): JsonObject {
        val ok = result.get("ok")?.asBoolean == true
        synchronized(auditLock) {
            if (auditLog.size >= MAX_AUDIT_ENTRIES) {
                auditLog.removeFirst()
            }
            auditLog.addLast(AuditEntry(System.currentTimeMillis(), tool, ok))
        }
        return result
    }

    private fun errorJson(error: String, hint: String): JsonObject {
        return JsonObject().apply {
            addProperty("ok", false)
            addProperty("error", error)
            addProperty("hint", hint)
        }
    }

    private fun JsonObject.strArg(key: String): String? {
        val el = get(key) ?: return null
        return if (el.isJsonNull) null else runCatching { el.asString }.getOrNull()
    }

    private fun JsonObject.intArg(key: String): Int? {
        val el = get(key) ?: return null
        return if (el.isJsonNull) null else runCatching { el.asInt }.getOrNull()
    }

    private fun JsonObject.boolArg(key: String): Boolean? {
        val el = get(key) ?: return null
        return if (el.isJsonNull) null else runCatching { el.asBoolean }.getOrNull()
    }

    companion object {
        private const val MAX_STEPS = 25
        private const val TOOL_TIMEOUT_MS = 5_000L
        private const val MAX_AUDIT_ENTRIES = 50
    }
}
