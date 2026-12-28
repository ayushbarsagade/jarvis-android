package com.jarvis.assistant.wake

import android.content.Context
import android.content.res.AssetManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.vosk.LibVosk
import org.vosk.LogLevel
import org.vosk.Model
import java.io.File
import java.io.FileOutputStream
import java.io.IOException

object VoskModelLoader {
    private const val ASSET_DIR = "model-en-us"
    private const val TARGET_DIR_NAME = "vosk-model-en-us"
    private const val MARKER_NAME = ".unpacked_v1"

    suspend fun loadOrUnpack(context: Context): Model = withContext(Dispatchers.IO) {
        LibVosk.setLogLevel(LogLevel.WARNINGS)
        val appContext = context.applicationContext
        val destDir = File(appContext.filesDir, TARGET_DIR_NAME)
        val marker = File(destDir, MARKER_NAME)

        if (!marker.exists()) {
            if (destDir.exists()) {
                destDir.deleteRecursively()
            }
            if (!destDir.mkdirs() && !destDir.isDirectory) {
                throw IOException("Could not create Vosk model directory")
            }
            copyAssetDir(appContext.assets, ASSET_DIR, destDir)
            if (!marker.createNewFile()) {
                throw IOException("Could not write Vosk unpack marker")
            }
        }

        Model(destDir.absolutePath)
    }

    private fun copyAssetDir(assets: AssetManager, assetPath: String, destDir: File) {
        val entries = assets.list(assetPath) ?: emptyArray()
        if (entries.isEmpty()) {
            copyAssetFile(assets, assetPath, destDir)
            return
        }
        if (!destDir.exists() && !destDir.mkdirs()) {
            throw IOException("Failed to create dir: ${destDir.name}")
        }
        for (entry in entries) {
            val childAsset = "$assetPath/$entry"
            val childEntries = assets.list(childAsset) ?: emptyArray()
            val childDest = File(destDir, entry)
            if (childEntries.isNotEmpty()) {
                copyAssetDir(assets, childAsset, childDest)
            } else {
                copyAssetFile(assets, childAsset, childDest)
            }
        }
    }

    private fun copyAssetFile(assets: AssetManager, assetFile: String, outFile: File) {
        assets.open(assetFile).use { input ->
            FileOutputStream(outFile).use { output ->
                val buffer = ByteArray(16 * 1024)
                while (true) {
                    val count = input.read(buffer)
                    if (count <= 0) break
                    output.write(buffer, 0, count)
                }
                output.flush()
            }
        }
    }
}
