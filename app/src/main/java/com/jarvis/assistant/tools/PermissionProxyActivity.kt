package com.jarvis.assistant.tools

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.ContextCompat
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicLong

class PermissionProxyActivity : ComponentActivity() {
    private val launcher = registerForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { results ->
        val reqId = intent.getLongExtra(EXTRA_REQ_ID, -1L)
        val granted = results.values.isNotEmpty() && results.values.all { it }
        pendingRequests.remove(reqId)?.complete(granted)
        finish()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val reqId = intent.getLongExtra(EXTRA_REQ_ID, -1L)
        val permissions = intent.getStringArrayExtra(EXTRA_PERMISSIONS)
        if (permissions.isNullOrEmpty()) {
            pendingRequests.remove(reqId)?.complete(false)
            finish()
            return
        }
        launcher.launch(permissions)
    }

    override fun onDestroy() {
        val reqId = intent.getLongExtra(EXTRA_REQ_ID, -1L)
        if (isFinishing) {
            pendingRequests.remove(reqId)?.complete(false)
        }
        super.onDestroy()
    }

    companion object {
        private const val EXTRA_REQ_ID = "req_id"
        private const val EXTRA_PERMISSIONS = "permissions"
        private val nextId = AtomicLong(1L)
        private val pendingRequests = ConcurrentHashMap<Long, CompletableDeferred<Boolean>>()

        suspend fun ensurePermissions(context: Context, permissions: Array<String>): Boolean {
            val missing = permissions.filter {
                ContextCompat.checkSelfPermission(context, it) != PackageManager.PERMISSION_GRANTED
            }
            if (missing.isEmpty()) return true

            val reqId = nextId.getAndIncrement()
            val deferred = CompletableDeferred<Boolean>()
            pendingRequests[reqId] = deferred

            withContext(Dispatchers.Main) {
                val intent = Intent(context, PermissionProxyActivity::class.java).apply {
                    putExtra(EXTRA_REQ_ID, reqId)
                    putExtra(EXTRA_PERMISSIONS, missing.toTypedArray())
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
                runCatching { context.startActivity(intent) }.onFailure {
                    pendingRequests.remove(reqId)
                    deferred.complete(false)
                }
            }

            return deferred.await()
        }
    }
}
