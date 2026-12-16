package com.example.totalcheck.ui.main.settings.global

import android.content.Context
import android.net.Uri
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import com.example.totalcheck.R
import com.example.totalcheck.data.io.DocumentUriReader
import com.example.totalcheck.data.parser.AppBackupParseResult
import com.example.totalcheck.data.parser.AppBackupPayload
import com.example.totalcheck.ui.main.AppBackupImportOutcome
import com.example.totalcheck.ui.main.tactile.TactileHaptics
import com.example.totalcheck.ui.main.tactile.rememberTactileHaptics
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Immutable
internal data class PendingBackupReview(
    val sourceLabel: String,
    val payload: AppBackupPayload
)

@Stable
internal class BackupSessionController(
    private val context: Context,
    private val scope: CoroutineScope,
    private val tactileHaptics: TactileHaptics,
    onReadClipboardText: () -> String,
    onParseBackupJson: (String) -> AppBackupParseResult,
    onApplyAppBackup: (
        payload: AppBackupPayload,
        overwriteExisting: Boolean,
        applyPreferences: Boolean,
        onCompleted: (Result<AppBackupImportOutcome>) -> Unit
    ) -> Unit
) {
    private var currentOnReadClipboardText: () -> String = onReadClipboardText
    private var currentOnParseBackupJson: (String) -> AppBackupParseResult = onParseBackupJson
    private var currentOnApplyAppBackup: (
        payload: AppBackupPayload,
        overwriteExisting: Boolean,
        applyPreferences: Boolean,
        onCompleted: (Result<AppBackupImportOutcome>) -> Unit
    ) -> Unit = onApplyAppBackup

    var pendingBackup by mutableStateOf<PendingBackupReview?>(null)
        private set
    var errorMessage by mutableStateOf<String?>(null)
        private set
    var applyPrefsOnMerge by mutableStateOf(false)
        private set
    var isOverwriteArmed by mutableStateOf(false)
        private set
    var isApplyingBackup by mutableStateOf(false)
        private set

    fun updateCallbacks(
        onReadClipboardText: () -> String,
        onParseBackupJson: (String) -> AppBackupParseResult,
        onApplyAppBackup: (
            payload: AppBackupPayload,
            overwriteExisting: Boolean,
            applyPreferences: Boolean,
            onCompleted: (Result<AppBackupImportOutcome>) -> Unit
        ) -> Unit
    ) {
        currentOnReadClipboardText = onReadClipboardText
        currentOnParseBackupJson = onParseBackupJson
        currentOnApplyAppBackup = onApplyAppBackup
    }

    fun dismissError() {
        errorMessage = null
    }

    fun toggleApplyPrefsOnMerge() {
        applyPrefsOnMerge = !applyPrefsOnMerge
        tactileHaptics.performUiToggle()
    }

    fun cancelPendingBackup() {
        pendingBackup = null
        isOverwriteArmed = false
        errorMessage = null
    }

    fun cancelOverwriteArm() {
        isOverwriteArmed = false
    }

    fun importFromClipboard() {
        val clipText = currentOnReadClipboardText()
        handleParsedResult(
            sourceLabel = context.getString(R.string.global_settings_backup_source_clipboard),
            rawText = clipText
        )
    }

    fun importFromDocumentUri(uri: Uri?) {
        if (uri == null) return
        scope.launch {
            val loaded = withContext(Dispatchers.IO) {
                DocumentUriReader.readUtf8Document(context, uri)
            }
            if (loaded == null) {
                pendingBackup = null
                isOverwriteArmed = false
                errorMessage = context.getString(R.string.global_settings_backup_error_read_file)
                tactileHaptics.performErrorShake()
            } else {
                handleParsedResult(
                    sourceLabel = loaded.displayName
                        ?: context.getString(R.string.global_settings_backup_source_file),
                    rawText = loaded.content
                )
            }
        }
    }

    fun handleParsedResult(sourceLabel: String, rawText: String) {
        when (val result = currentOnParseBackupJson(rawText)) {
            AppBackupParseResult.Empty -> {
                pendingBackup = null
                isOverwriteArmed = false
                errorMessage = context.getString(R.string.global_settings_backup_error_empty)
                tactileHaptics.performErrorShake()
            }
            AppBackupParseResult.SingleChecklistFormatDetected -> {
                pendingBackup = null
                isOverwriteArmed = false
                errorMessage = context.getString(R.string.global_settings_backup_error_single_checklist)
                tactileHaptics.performErrorShake()
            }
            is AppBackupParseResult.Invalid -> {
                pendingBackup = null
                isOverwriteArmed = false
                errorMessage = context.getString(R.string.global_settings_backup_error_invalid)
                tactileHaptics.performErrorShake()
            }
            is AppBackupParseResult.Success -> {
                errorMessage = null
                isOverwriteArmed = false
                applyPrefsOnMerge = false
                pendingBackup = PendingBackupReview(
                    sourceLabel = sourceLabel,
                    payload = result.payload
                )
                tactileHaptics.performUiToggle()
            }
        }
    }

    fun confirmMerge() {
        val review = pendingBackup ?: return
        if (isApplyingBackup) return
        applyReview(
            payload = review.payload,
            overwriteExisting = false,
            applyPreferences = applyPrefsOnMerge
        )
    }

    fun tapOverwrite() {
        val review = pendingBackup ?: return
        if (isApplyingBackup) return
        if (!isOverwriteArmed) {
            isOverwriteArmed = true
            return
        }
        applyReview(
            payload = review.payload,
            overwriteExisting = true,
            applyPreferences = true
        )
    }

    private fun applyReview(
        payload: AppBackupPayload,
        overwriteExisting: Boolean,
        applyPreferences: Boolean
    ) {
        isApplyingBackup = true
        isOverwriteArmed = false
        try {
            currentOnApplyAppBackup(
                payload,
                overwriteExisting,
                applyPreferences
            ) { result ->
                try {
                    if (result.isSuccess) {
                        pendingBackup = null
                        errorMessage = null
                    } else {
                        errorMessage = context.getString(
                            R.string.global_settings_backup_error_invalid
                        )
                        tactileHaptics.performErrorShake()
                    }
                } finally {
                    isApplyingBackup = false
                }
            }
        } catch (_: Throwable) {
            isApplyingBackup = false
            errorMessage = context.getString(
                R.string.global_settings_backup_error_invalid
            )
            tactileHaptics.performErrorShake()
        }
    }
}

@Composable
internal fun rememberBackupSessionController(
    onReadClipboardText: () -> String,
    onParseBackupJson: (String) -> AppBackupParseResult,
    onApplyAppBackup: (
        payload: AppBackupPayload,
        overwriteExisting: Boolean,
        applyPreferences: Boolean,
        onCompleted: (Result<AppBackupImportOutcome>) -> Unit
    ) -> Unit
): BackupSessionController {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val tactileHaptics = rememberTactileHaptics()
    val controller = remember(context, scope, tactileHaptics) {
        BackupSessionController(
            context = context,
            scope = scope,
            tactileHaptics = tactileHaptics,
            onReadClipboardText = onReadClipboardText,
            onParseBackupJson = onParseBackupJson,
            onApplyAppBackup = onApplyAppBackup
        )
    }
    controller.updateCallbacks(
        onReadClipboardText = onReadClipboardText,
        onParseBackupJson = onParseBackupJson,
        onApplyAppBackup = onApplyAppBackup
    )
    return controller
}
