package com.voxora.app

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.ContextCompat
import android.content.pm.PackageManager
import kotlinx.coroutines.CancellableContinuation
import java.io.ByteArrayOutputStream
import kotlin.coroutines.resume
import kotlinx.coroutines.suspendCancellableCoroutine

class MainActivity : ComponentActivity() {
    private var permissionContinuation: CancellableContinuation<Boolean>? = null
    private var fileContinuation: CancellableContinuation<ByteArray?>? = null

    private val microphonePermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        permissionContinuation?.let { continuation ->
            permissionContinuation = null
            if (continuation.isActive) continuation.resume(granted)
        }
    }

    private val wavPickerLauncher = registerForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri ->
        val result = runCatching {
            uri?.let { selected ->
                contentResolver.openInputStream(selected)?.use { input ->
                    val output = ByteArrayOutputStream()
                    val buffer = ByteArray(64 * 1024)
                    while (true) {
                        val count = input.read(buffer)
                        if (count < 0) break
                        output.write(buffer, 0, count)
                    }
                    output.toByteArray()
                }
            }
        }.getOrNull()
        fileContinuation?.let { continuation ->
            fileContinuation = null
            if (continuation.isActive) continuation.resume(result)
        }
    }

    private var platform: AndroidPlatform? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        platform = AndroidPlatform(this)
        setContent { App(requireNotNull(platform)) }
    }

    override fun onDestroy() {
        platform?.release()
        platform = null
        super.onDestroy()
    }

    suspend fun ensureMicrophonePermission(): Boolean {
        if (ContextCompat.checkSelfPermission(this, android.Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) {
            return true
        }
        return suspendCancellableCoroutine { continuation ->
            permissionContinuation = continuation
            continuation.invokeOnCancellation { permissionContinuation = null }
            microphonePermissionLauncher.launch(android.Manifest.permission.RECORD_AUDIO)
        }
    }

    suspend fun pickWavFile(): ByteArray? = suspendCancellableCoroutine { continuation ->
        fileContinuation = continuation
        continuation.invokeOnCancellation { fileContinuation = null }
        wavPickerLauncher.launch(arrayOf("audio/wav", "audio/x-wav"))
    }

    fun copyText(text: String) {
        val clipboard = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        clipboard.setPrimaryClip(ClipData.newPlainText("Voxora transcript", text))
    }
}
