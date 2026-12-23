package com.noteflow.app

import android.net.Uri
import android.os.Bundle
import android.provider.OpenableColumns
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.biometric.BiometricPrompt
import androidx.compose.material3.windowsizeclass.ExperimentalMaterial3WindowSizeClassApi
import androidx.compose.material3.windowsizeclass.calculateWindowSizeClass
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.core.content.ContextCompat
import androidx.fragment.app.FragmentActivity
import com.noteflow.app.ui.NoteFlowViewModel
import com.noteflow.app.ui.navigation.NoteFlowAppShell
import com.noteflow.app.ui.theme.NoteFlowTheme

class MainActivity : FragmentActivity() {
    private val vm: NoteFlowViewModel by viewModels()
    private var pendingUploadNoteId: String? = null

    private val photoPicker = registerForActivityResult(ActivityResultContracts.GetContent()) { uri: Uri? ->
        val noteId = pendingUploadNoteId ?: return@registerForActivityResult
        if (uri != null) {
            val (name, mime, bytes) = readUriBytes(uri, "photo.jpg", "image/jpeg") ?: return@registerForActivityResult
            vm.uploadPhotoToNote(noteId, name, mime, bytes)
        }
    }

    private val filePicker = registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
        val noteId = pendingUploadNoteId ?: return@registerForActivityResult
        if (uri != null) {
            val (name, mime, bytes) = readUriBytes(uri, "attachment.bin", "application/octet-stream") ?: return@registerForActivityResult
            vm.uploadAttachmentToNote(noteId, name, mime, bytes)
        }
    }

    @OptIn(ExperimentalMaterial3WindowSizeClassApi::class)
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            val state by vm.state.collectAsState()
            val windowSizeClass = calculateWindowSizeClass(this)
            NoteFlowTheme(
                themeMode = state.themeMode,
                accentColorHex = state.accentHex
            ) {
                NoteFlowAppShell(
                    state = state,
                    vm = vm,
                    widthSizeClass = windowSizeClass.widthSizeClass,
                    onRequestBiometric = { promptBiometricUnlock() },
                    onPickPhoto = { noteId ->
                        pendingUploadNoteId = noteId
                        photoPicker.launch("image/*")
                    },
                    onPickFile = { noteId ->
                        pendingUploadNoteId = noteId
                        filePicker.launch(arrayOf("*/*"))
                    }
                )
            }
        }
    }

    override fun onStart() {
        super.onStart()
        vm.onAppForegrounded()
    }

    override fun onStop() {
        super.onStop()
        vm.onAppBackgrounded()
    }

    private fun promptBiometricUnlock() {
        val executor = ContextCompat.getMainExecutor(this)
        val prompt = BiometricPrompt(
            this,
            executor,
            object : BiometricPrompt.AuthenticationCallback() {
                override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) {
                    vm.unlockWithBiometricSuccess()
                }
            }
        )
        val info = BiometricPrompt.PromptInfo.Builder()
            .setTitle("Unlock NoteFlow Vault")
            .setSubtitle("Verify your identity to view locked notes")
            .setNegativeButtonText("Use PIN")
            .build()
        prompt.authenticate(info)
    }

    private fun readUriBytes(uri: Uri, fallbackName: String, fallbackMime: String): Triple<String, String, ByteArray>? {
        val mime = contentResolver.getType(uri) ?: fallbackMime
        var name = fallbackName
        contentResolver.query(uri, null, null, null, null)?.use { cursor ->
            val idx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
            if (idx >= 0 && cursor.moveToFirst()) {
                cursor.getString(idx)?.takeIf { it.isNotBlank() }?.let { name = it }
            }
        }
        val bytes = contentResolver.openInputStream(uri)?.use { it.readBytes() } ?: return null
        return Triple(name, mime, bytes)
    }
}
