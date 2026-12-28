package com.jarvis.assistant.tools

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraManager
import android.media.AudioManager
import android.net.Uri
import android.provider.AlarmClock
import android.provider.ContactsContract
import android.view.KeyEvent
import com.google.gson.JsonObject
import com.jarvis.assistant.data.JarvisPreferences
import kotlinx.coroutines.delay

class DirectTools(
    private val context: Context,
    private val preferences: JarvisPreferences
) {
    private val appContext = context.applicationContext

    suspend fun openApp(appName: String): JsonObject {
        val query = appName.trim()
        if (query.isEmpty()) return err("invalid_arg", "Provide an app_name.")
        if (BlockedApps.isBlockedApp(null, query)) {
            return err("blocked_app", "Banking, payment, wallet, authenticator, and password apps are blocked.")
        }

        val pm = appContext.packageManager
        val mainIntent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        val activities = pm.queryIntentActivities(mainIntent, 0)

        val candidates = activities.mapNotNull { info ->
            val pkg = info.activityInfo?.packageName ?: return@mapNotNull null
            val label = info.loadLabel(pm)?.toString().orEmpty()
            Triple(pkg, label, info.activityInfo.name)
        }

        val lower = query.lowercase()
        val match = candidates.firstOrNull { it.second.equals(query, ignoreCase = true) }
            ?: candidates.firstOrNull { it.second.lowercase().startsWith(lower) }
            ?: candidates.firstOrNull { it.second.lowercase().contains(lower) }
            ?: candidates.firstOrNull { it.first.lowercase().contains(lower.replace(" ", "")) }
            ?: return err("app_not_found", "Could not find an installed app named $query.")

        if (BlockedApps.isBlockedApp(match.first, match.second)) {
            return err("blocked_app", "Banking, payment, wallet, authenticator, and password apps are blocked.")
        }

        val launch = pm.getLaunchIntentForPackage(match.first)?.apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        } ?: return err("launch_failed", "Could not launch ${match.second}.")

        appContext.startActivity(launch)
        delay(650)
        return JsonObject().apply {
            addProperty("ok", true)
            addProperty("app", match.second)
            addProperty("package", match.first)
        }
    }

    fun openUrl(rawUrl: String): JsonObject {
        val trimmed = rawUrl.trim()
        if (trimmed.isEmpty()) return err("invalid_arg", "Provide a URL.")
        val normalized = if (trimmed.startsWith("http://", true) || trimmed.startsWith("https://", true)) {
            trimmed
        } else {
            "https://$trimmed"
        }
        val uri = Uri.parse(normalized)
        val scheme = uri.scheme?.lowercase()
        if (scheme != "http" && scheme != "https") {
            return err("blocked_url", "Only http and https URLs are allowed.")
        }
        val intent = Intent(Intent.ACTION_VIEW, uri).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        return runCatching {
            appContext.startActivity(intent)
            JsonObject().apply {
                addProperty("ok", true)
                addProperty("url", normalized)
            }
        }.getOrElse {
            err("open_url_failed", "No browser handled this URL.")
        }
    }

    fun mediaControl(action: String): JsonObject {
        val keyCode = when (action.trim().lowercase()) {
            "play" -> KeyEvent.KEYCODE_MEDIA_PLAY
            "pause" -> KeyEvent.KEYCODE_MEDIA_PAUSE
            "toggle", "play_pause" -> KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE
            "next" -> KeyEvent.KEYCODE_MEDIA_NEXT
            "previous", "prev" -> KeyEvent.KEYCODE_MEDIA_PREVIOUS
            "stop" -> KeyEvent.KEYCODE_MEDIA_STOP
            else -> return err("invalid_action", "Use play, pause, toggle, next, previous, or stop.")
        }
        val audio = appContext.getSystemService(Context.AUDIO_SERVICE) as AudioManager
        audio.dispatchMediaKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, keyCode))
        audio.dispatchMediaKeyEvent(KeyEvent(KeyEvent.ACTION_UP, keyCode))
        return JsonObject().apply {
            addProperty("ok", true)
            addProperty("action", action.lowercase())
        }
    }

    fun setVolume(percent: Int?, direction: String?): JsonObject {
        val audio = appContext.getSystemService(Context.AUDIO_SERVICE) as AudioManager
        val stream = AudioManager.STREAM_MUSIC
        val max = audio.getStreamMaxVolume(stream).coerceAtLeast(1)

        if (percent != null) {
            val clamped = percent.coerceIn(0, 100)
            val target = (clamped * max + 50) / 100
            audio.setStreamVolume(stream, target, 0)
            return JsonObject().apply {
                addProperty("ok", true)
                addProperty("percent", clamped)
            }
        }

        val dir = direction?.trim()?.lowercase()
        when (dir) {
            "up" -> audio.adjustStreamVolume(stream, AudioManager.ADJUST_RAISE, 0)
            "down" -> audio.adjustStreamVolume(stream, AudioManager.ADJUST_LOWER, 0)
            "mute" -> audio.adjustStreamVolume(stream, AudioManager.ADJUST_MUTE, 0)
            "unmute" -> audio.adjustStreamVolume(stream, AudioManager.ADJUST_UNMUTE, 0)
            else -> return err("invalid_arg", "Specify percent (0-100) or direction (up/down/mute/unmute).")
        }
        val currentPct = (audio.getStreamVolume(stream) * 100) / max
        return JsonObject().apply {
            addProperty("ok", true)
            addProperty("percent", currentPct)
        }
    }

    fun setFlashlight(on: Boolean): JsonObject {
        val cam = appContext.getSystemService(Context.CAMERA_SERVICE) as CameraManager
        val cameraId = cam.cameraIdList.firstOrNull { id ->
            val chars = cam.getCameraCharacteristics(id)
            val hasFlash = chars.get(CameraCharacteristics.FLASH_INFO_AVAILABLE) == true
            val backFacing = chars.get(CameraCharacteristics.LENS_FACING) == CameraCharacteristics.LENS_FACING_BACK
            hasFlash && backFacing
        } ?: cam.cameraIdList.firstOrNull { id ->
            cam.getCameraCharacteristics(id).get(CameraCharacteristics.FLASH_INFO_AVAILABLE) == true
        } ?: return err("no_flashlight", "No flashlight hardware available.")

        return runCatching {
            cam.setTorchMode(cameraId, on)
            JsonObject().apply {
                addProperty("ok", true)
                addProperty("on", on)
            }
        }.getOrElse {
            err("flashlight_failed", "Could not toggle flashlight.")
        }
    }

    fun setAlarm(hour: Int, minute: Int, label: String?): JsonObject {
        if (hour !in 0..23 || minute !in 0..59) {
            return err("invalid_time", "Hour must be 0-23 and minute 0-59.")
        }
        val intent = Intent(AlarmClock.ACTION_SET_ALARM).apply {
            putExtra(AlarmClock.EXTRA_HOUR, hour)
            putExtra(AlarmClock.EXTRA_MINUTES, minute)
            if (!label.isNullOrBlank()) putExtra(AlarmClock.EXTRA_MESSAGE, label.trim())
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        return runCatching {
            appContext.startActivity(intent)
            JsonObject().apply {
                addProperty("ok", true)
                addProperty("hour", hour)
                addProperty("minute", minute)
            }
        }.getOrElse {
            err("alarm_failed", "No clock app handled setting an alarm.")
        }
    }

    fun setTimer(seconds: Int, label: String?): JsonObject {
        if (seconds <= 0) return err("invalid_duration", "Timer seconds must be positive.")
        val intent = Intent(AlarmClock.ACTION_SET_TIMER).apply {
            putExtra(AlarmClock.EXTRA_LENGTH, seconds)
            if (!label.isNullOrBlank()) putExtra(AlarmClock.EXTRA_MESSAGE, label.trim())
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        return runCatching {
            appContext.startActivity(intent)
            JsonObject().apply {
                addProperty("ok", true)
                addProperty("seconds", seconds)
            }
        }.getOrElse {
            err("timer_failed", "No clock app handled setting a timer.")
        }
    }

    @SuppressLint("MissingPermission")
    suspend fun callContact(nameOrNumber: String, userConfirmed: Boolean): JsonObject {
        val query = nameOrNumber.trim()
        if (query.isEmpty()) return err("invalid_arg", "Provide a contact name or phone number.")

        val granted = PermissionProxyActivity.ensurePermissions(
            appContext,
            arrayOf(Manifest.permission.READ_CONTACTS, Manifest.permission.CALL_PHONE)
        )
        if (!granted) {
            return err("permission_denied", "Contacts or call permission was denied.")
        }

        val resolved = resolvePhoneNumber(query)
            ?: return err("contact_not_found", "No contact matched $query.")

        val (displayName, number) = resolved
        val normalized = normalizePhone(number)
        if (!preferences.isNumberCalled(normalized) && !userConfirmed) {
            return err(
                "needs_confirmation",
                "Ask the user to confirm calling $displayName before setting user_confirmed=true."
            )
        }

        val callIntent = Intent(Intent.ACTION_CALL, Uri.parse("tel:${Uri.encode(number)}")).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        return runCatching {
            appContext.startActivity(callIntent)
            preferences.markNumberCalled(normalized)
            JsonObject().apply {
                addProperty("ok", true)
                addProperty("contact", displayName)
            }
        }.getOrElse {
            err("call_failed", "Could not start the phone call.")
        }
    }

    private fun resolvePhoneNumber(query: String): Pair<String, String>? {
        val digitsOnly = query.filter { it.isDigit() || it == '+' }
        if (digitsOnly.count { it.isDigit() } >= 3 && query.all { it.isDigit() || it in "+-() " }) {
            return query to digitsOnly
        }

        val uri = ContactsContract.CommonDataKinds.Phone.CONTENT_URI
        val projection = arrayOf(
            ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME,
            ContactsContract.CommonDataKinds.Phone.NUMBER
        )
        val selection = "${ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME} LIKE ?"
        val args = arrayOf("%$query%")

        val matches = mutableListOf<Pair<String, String>>()
        appContext.contentResolver.query(uri, projection, selection, args, null)?.use { cursor ->
            val nameIdx = cursor.getColumnIndexOrThrow(ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME)
            val numIdx = cursor.getColumnIndexOrThrow(ContactsContract.CommonDataKinds.Phone.NUMBER)
            while (cursor.moveToNext()) {
                val n = cursor.getString(nameIdx).orEmpty().trim()
                val p = cursor.getString(numIdx).orEmpty().trim()
                if (n.isNotEmpty() && p.isNotEmpty()) {
                    matches.add(n to p)
                }
            }
        }
        return matches.firstOrNull { it.first.equals(query, ignoreCase = true) }
            ?: matches.firstOrNull()
    }

    private fun normalizePhone(number: String): String {
        val digits = number.filter { it.isDigit() }
        return if (digits.length > 10) digits.takeLast(10) else digits
    }

    private fun err(error: String, hint: String): JsonObject {
        return JsonObject().apply {
            addProperty("ok", false)
            addProperty("error", error)
            addProperty("hint", hint)
        }
    }
}
