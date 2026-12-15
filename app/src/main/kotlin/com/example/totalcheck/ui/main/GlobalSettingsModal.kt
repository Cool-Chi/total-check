package com.example.totalcheck.ui.main

import android.net.Uri
import android.provider.OpenableColumns
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.AnimationVector1D
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Backup
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.ContentPasteGo
import androidx.compose.material.icons.rounded.FileDownload
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.Language
import androidx.compose.material.icons.rounded.LocalOffer
import androidx.compose.material.icons.rounded.RestartAlt
import androidx.compose.material.icons.rounded.Vibration
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Snackbar
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.isSpecified
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.util.lerp
import androidx.compose.ui.zIndex
import com.example.totalcheck.R
import com.example.totalcheck.data.io.DocumentUriReader
import com.example.totalcheck.data.model.TagCatalog
import com.example.totalcheck.data.model.TagDefinition
import com.example.totalcheck.data.model.TagScope
import com.example.totalcheck.data.parser.AppBackupParseResult
import com.example.totalcheck.data.parser.AppBackupPayload
import com.example.totalcheck.data.preferences.AppLanguage
import com.example.totalcheck.data.preferences.HapticSettings
import com.example.totalcheck.data.preferences.SoundSettings
import com.example.totalcheck.data.preferences.VoiceInputMode
import com.example.totalcheck.data.preferences.VoiceInputSettings
import com.example.totalcheck.data.reminder.ReminderReliabilityStatus
import com.example.totalcheck.ui.theme.LocalReducedMotion
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

private val GlobalSettingsExpandEasing = CubicBezierEasing(0.05f, 0.7f, 0.1f, 1.0f)
private val GlobalSettingsCollapseEasing = CubicBezierEasing(0.3f, 0.0f, 0.2f, 1.0f)
private val BackupDisplayDateFormatter = DateTimeFormatter.ofPattern("yyyy/MM/dd HH:mm")

private data class PendingBackupReview(
    val sourceLabel: String,
    val payload: AppBackupPayload
)

/**
 * 全域設定面板（UI-47c）：
 * - 採全螢幕浮動彈窗架構，佔據安全區域內近乎完整螢幕空間（水平 12.dp、垂直 10.dp 邊距、26.dp 圓角）。
 * - 進出場以頂欄設定鈕中心為真實 TransformOrigin 錨點，零重組平滑縮放展開並收縮回按鈕位置，同步帶動齒輪按鈕旋轉。
 * - 內容採單頁垂直捲動、分組膠囊卡片版面：1. 應用程式語言、2. 觸覺回饋（總開關＋3 分組開關）、3. 通知與背景可靠度（3 項即時狀態健檢）、4. 全域標籤（固定 6 格非滑動圖示列）、5. 設定與資料備份。
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun GlobalSettingsModalOverlay(
    isOpen: Boolean,
    openProgress: Animatable<Float, AnimationVector1D>,
    anchorCenterInRoot: Offset,
    onRequestClose: () -> Unit,
    onExited: () -> Unit,
    appLanguage: AppLanguage,
    onSelectAppLanguage: (AppLanguage) -> Unit,
    hapticSettings: HapticSettings,
    onSetHapticsMasterEnabled: (Boolean) -> Unit,
    onSetHapticsUiClicksEnabled: (Boolean) -> Unit,
    onSetHapticsListAndDragEnabled: (Boolean) -> Unit,
    onSetHapticsHoldAndWheelEnabled: (Boolean) -> Unit,
    soundSettings: SoundSettings,
    onSetSoundsMasterEnabled: (Boolean) -> Unit,
    onSetSoundsUiClicksEnabled: (Boolean) -> Unit,
    onSetSoundsListAndDragEnabled: (Boolean) -> Unit,
    onSetSoundsHoldAndWheelEnabled: (Boolean) -> Unit,
    reliabilityStatus: ReminderReliabilityStatus,
    offlineSpeechAvailability: OfflineSpeechAvailability,
    offlineSpeechDiagnostics: OfflineSpeechDiagnosticsController,
    voiceInputSettings: VoiceInputSettings,
    onSelectVoiceInputMode: (VoiceInputMode) -> Unit,
    onSelectVoicePreferredService: (String?) -> Unit,
    onReprobeOfflineSpeech: () -> Unit,
    onTriggerOfflineSpeechModelDownload: (String) -> Unit,
    onClearOfflineSpeechLastError: () -> Unit,
    globalTagPool: List<TagDefinition>,
    onCreateGlobalTag: (name: String, iconKey: String) -> Unit,
    onUpdateGlobalTag: (originalTag: TagDefinition, newName: String, newIconKey: String) -> Unit = { _, _, _ -> },
    onDeleteGlobalTag: (TagDefinition) -> Unit,
    totalChecklistCount: Int,
    totalActiveItemCount: Int,
    totalArchivedItemCount: Int,
    totalReminderCount: Int,
    onExportBackupToFile: () -> Unit,
    onCopyBackupJsonToClipboard: () -> Unit,
    onReadClipboardText: () -> String,
    onParseBackupJson: (String) -> AppBackupParseResult,
    onApplyAppBackup: (
        payload: AppBackupPayload,
        overwriteExisting: Boolean,
        applyPreferences: Boolean,
        onCompleted: (Result<AppBackupImportOutcome>) -> Unit
    ) -> Unit,
    snackbarHostState: SnackbarHostState,
    modifier: Modifier = Modifier
) {
    val colorScheme = MaterialTheme.colorScheme
    val context = LocalContext.current
    val tactileHaptics = rememberTactileHaptics()
    val tactileSounds = rememberTactileSounds()
    val focusManager = LocalFocusManager.current
    val keyboardController = LocalSoftwareKeyboardController.current
    val isReducedMotion = LocalReducedMotion.current
    val scope = rememberCoroutineScope()

    var targetSheetBoundsInRoot by remember { mutableStateOf<Rect?>(null) }

    // 單頁面板內各區塊狀態
    var newGlobalTagName by remember { mutableStateOf("") }
    var selectedGlobalIconKey by remember { mutableStateOf(TagCatalog.DEFAULT_ICON_KEY) }
    var editingGlobalTag by remember { mutableStateOf<TagDefinition?>(null) }
    var pendingBackup by remember { mutableStateOf<PendingBackupReview?>(null) }
    var backupErrorMessage by remember { mutableStateOf<String?>(null) }
    var applyPrefsOnMerge by remember { mutableStateOf(false) }
    var isOverwriteArmed by remember { mutableStateOf(false) }
    var isApplyingBackup by remember { mutableStateOf(false) }

    LaunchedEffect(globalTagPool, editingGlobalTag) {
        val currentEdit = editingGlobalTag
        if (currentEdit != null && globalTagPool.none { it.name == currentEdit.name }) {
            editingGlobalTag = null
            newGlobalTagName = ""
            selectedGlobalIconKey = TagCatalog.DEFAULT_ICON_KEY
        }
    }
    LaunchedEffect(isOpen) {
        if (isOpen) {
            tactileSounds.playModalOpen()
        } else {
            tactileSounds.playModalClose()
            if (editingGlobalTag != null) {
                editingGlobalTag = null
                newGlobalTagName = ""
                selectedGlobalIconKey = TagCatalog.DEFAULT_ICON_KEY
            }
        }
    }

    LaunchedEffect(isOpen, isReducedMotion) {
        if (isOpen) {
            if (isReducedMotion) {
                openProgress.snapTo(1f)
            } else {
                openProgress.animateTo(
                    targetValue = 1f,
                    animationSpec = tween(
                        durationMillis = 340,
                        easing = GlobalSettingsExpandEasing
                    )
                )
            }
        } else {
            keyboardController?.hide()
            focusManager.clearFocus()
            if (isReducedMotion) {
                openProgress.snapTo(0f)
            } else {
                openProgress.animateTo(
                    targetValue = 0f,
                    animationSpec = tween(
                        durationMillis = 250,
                        easing = GlobalSettingsCollapseEasing
                    )
                )
            }
            onExited()
        }
    }

    BackHandler(enabled = isOpen) {
        onRequestClose()
    }

    val handleParsedResult: (sourceLabel: String, rawText: String) -> Unit = { sourceLabel, rawText ->
        when (val result = onParseBackupJson(rawText)) {
            AppBackupParseResult.Empty -> {
                pendingBackup = null
                isOverwriteArmed = false
                backupErrorMessage = context.getString(R.string.global_settings_backup_error_empty)
                tactileHaptics.performErrorShake()
            }
            AppBackupParseResult.SingleChecklistFormatDetected -> {
                pendingBackup = null
                isOverwriteArmed = false
                backupErrorMessage = context.getString(R.string.global_settings_backup_error_single_checklist)
                tactileHaptics.performErrorShake()
            }
            is AppBackupParseResult.Invalid -> {
                pendingBackup = null
                isOverwriteArmed = false
                backupErrorMessage = context.getString(R.string.global_settings_backup_error_invalid)
                tactileHaptics.performErrorShake()
            }
            is AppBackupParseResult.Success -> {
                backupErrorMessage = null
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

    val openBackupFileLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            val loaded = withContext(Dispatchers.IO) {
                DocumentUriReader.readUtf8Document(context, uri)
            }
            if (loaded == null) {
                pendingBackup = null
                isOverwriteArmed = false
                backupErrorMessage = context.getString(R.string.global_settings_backup_error_read_file)
                tactileHaptics.performErrorShake()
            } else {
                handleParsedResult(
                    loaded.displayName ?: context.getString(R.string.global_settings_backup_source_file),
                    loaded.content
                )
            }
        }
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .zIndex(60f)
            .testTag("global_settings_modal_overlay")
    ) {
        // 半透明遮罩（零重組讀取 openProgress.value）
        Box(
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer {
                    alpha = openProgress.value.coerceIn(0f, 1f) * 0.52f
                }
                .background(Color.Black)
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    enabled = isOpen,
                    onClick = {
                        tactileHaptics.performUiClick()
                        onRequestClose()
                    }
                )
        )

        // 未縮放的目標空間量測容器：頂部保留 62.dp（高於 56.dp 頂欄），確保開啟時仍能清楚看見設定按鈕，且 TransformOrigin 錨點穩定不飄移
        Box(
            modifier = Modifier
                .fillMaxSize()
                .windowInsetsPadding(WindowInsets.safeDrawing)
                .imePadding()
                .padding(start = 12.dp, end = 12.dp, top = 62.dp, bottom = 10.dp),
            contentAlignment = Alignment.Center
        ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .widthIn(max = 600.dp)
                    .onGloballyPositioned { coords ->
                        if (coords.isAttached) {
                            targetSheetBoundsInRoot = coords.boundsInRoot()
                        }
                    }
            ) {
                Surface(
                    modifier = Modifier
                        .fillMaxSize()
                        .graphicsLayer {
                            val p = openProgress.value.coerceIn(0f, 1f)
                            val rect = targetSheetBoundsInRoot
                            val pivotX = if (anchorCenterInRoot.isSpecified && rect != null && rect.width > 1f) {
                                ((anchorCenterInRoot.x - rect.left) / rect.width).coerceIn(0f, 1f)
                            } else {
                                0.84f
                            }
                            val pivotY = if (anchorCenterInRoot.isSpecified && rect != null && rect.height > 1f) {
                                ((anchorCenterInRoot.y - rect.top) / rect.height).coerceIn(0f, 1f)
                            } else {
                                0.04f
                            }
                            transformOrigin = TransformOrigin(pivotX, pivotY)
                            val s = if (isReducedMotion) 1f else lerp(0.06f, 1f, p)
                            scaleX = s
                            scaleY = s
                            alpha = if (isReducedMotion) p else (p * 1.45f).coerceIn(0f, 1f)
                        }
                        .testTag("global_settings_modal_sheet"),
                    shape = RoundedCornerShape(26.dp),
                    color = colorScheme.surfaceContainer,
                    border = BorderStroke(1.dp, colorScheme.outlineVariant),
                    shadowElevation = 16.dp
                ) {
                    Column(modifier = Modifier.fillMaxSize()) {
                        // 固定頂部標題列（移除左側圖示與副標，僅保留主文字與右側關閉鈕）
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(start = 16.dp, end = 14.dp, top = 14.dp, bottom = 12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                text = stringResource(R.string.global_settings_title),
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold,
                                color = colorScheme.onSurface,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f)
                            )

                            Spacer(modifier = Modifier.width(8.dp))

                            TactileIconButton(
                                onClick = onRequestClose,
                                modifier = Modifier
                                    .size(36.dp)
                                    .testTag("close_global_settings_button"),
                                shape = CircleShape,
                                containerColor = colorScheme.surfaceContainerHighest,
                                contentColor = colorScheme.onSurfaceVariant,
                                border = BorderStroke(1.dp, colorScheme.outlineVariant)
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Close,
                                    contentDescription = stringResource(R.string.action_close),
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        }

                        HorizontalDivider(color = colorScheme.outlineVariant.copy(alpha = 0.55f))

                        // 單頁垂直捲動分組膠囊卡片區
                        Column(
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxWidth()
                                .verticalScroll(rememberScrollState())
                                .padding(horizontal = 14.dp, vertical = 14.dp),
                            verticalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            // 卡片 1：應用程式語言
                            AppLanguageSettingsCard(
                                selectedLanguage = appLanguage,
                                onSelectLanguage = onSelectAppLanguage
                            )

                            // 卡片 2：觸覺回饋（總開關＋3 分組開關）
                            HapticSettingsCard(
                                settings = hapticSettings,
                                onMasterChange = { enabled ->
                                    if (enabled) {
                                        onSetHapticsMasterEnabled(true)
                                        tactileHaptics.performGroupEnablePreview(HapticPreviewGroup.Master)
                                    } else {
                                        tactileHaptics.performGroupToggleOffFeedback()
                                        onSetHapticsMasterEnabled(false)
                                    }
                                },
                                onUiClicksChange = { enabled ->
                                    if (enabled) {
                                        onSetHapticsUiClicksEnabled(true)
                                        tactileHaptics.performGroupEnablePreview(HapticPreviewGroup.UiClicks)
                                    } else {
                                        tactileHaptics.performGroupToggleOffFeedback()
                                        onSetHapticsUiClicksEnabled(false)
                                    }
                                },
                                onListAndDragChange = { enabled ->
                                    if (enabled) {
                                        onSetHapticsListAndDragEnabled(true)
                                        tactileHaptics.performGroupEnablePreview(HapticPreviewGroup.ListAndDrag)
                                    } else {
                                        tactileHaptics.performGroupToggleOffFeedback()
                                        onSetHapticsListAndDragEnabled(false)
                                    }
                                },
                                onHoldAndWheelChange = { enabled ->
                                    if (enabled) {
                                        onSetHapticsHoldAndWheelEnabled(true)
                                        tactileHaptics.performGroupEnablePreview(HapticPreviewGroup.HoldAndWheel)
                                    } else {
                                        tactileHaptics.performGroupToggleOffFeedback()
                                        onSetHapticsHoldAndWheelEnabled(false)
                                    }
                                }
                            )

                            // 卡片 3：操作音效（總開關＋3 分組開關，完全跟隨系統音量並自動尊重靜音／震動模式）
                            SoundSettingsCard(
                                settings = soundSettings,
                                onMasterChange = { enabled ->
                                    tactileHaptics.performUiClick(playSound = false)
                                    if (enabled) {
                                        onSetSoundsMasterEnabled(true)
                                        tactileSounds.playGroupEnablePreview(SoundPreviewGroup.Master)
                                    } else {
                                        tactileSounds.playGroupToggleOffFeedback()
                                        onSetSoundsMasterEnabled(false)
                                    }
                                },
                                onUiClicksChange = { enabled ->
                                    tactileHaptics.performUiClick(playSound = false)
                                    if (enabled) {
                                        onSetSoundsUiClicksEnabled(true)
                                        tactileSounds.playGroupEnablePreview(SoundPreviewGroup.UiClicks)
                                    } else {
                                        tactileSounds.playGroupToggleOffFeedback()
                                        onSetSoundsUiClicksEnabled(false)
                                    }
                                },
                                onListAndDragChange = { enabled ->
                                    tactileHaptics.performUiClick(playSound = false)
                                    if (enabled) {
                                        onSetSoundsListAndDragEnabled(true)
                                        tactileSounds.playGroupEnablePreview(SoundPreviewGroup.ListAndDrag)
                                    } else {
                                        tactileSounds.playGroupToggleOffFeedback()
                                        onSetSoundsListAndDragEnabled(false)
                                    }
                                },
                                onHoldAndWheelChange = { enabled ->
                                    tactileHaptics.performUiClick(playSound = false)
                                    if (enabled) {
                                        onSetSoundsHoldAndWheelEnabled(true)
                                        tactileSounds.playGroupEnablePreview(SoundPreviewGroup.HoldAndWheel)
                                    } else {
                                        tactileSounds.playGroupToggleOffFeedback()
                                        onSetSoundsHoldAndWheelEnabled(false)
                                    }
                                }
                            )

                            // 卡片 3：通知與背景可靠度（ON_RESUME 即時狀態健檢）
                            NotificationReliabilitySettingsCard(
                                status = reliabilityStatus
                            )

                            // 卡片 4：離線語音輸入（常駐顯示狀態、原地即時／系統彈窗切換、引擎指定、模型診斷／下載與系統語音設定捷徑）
                            OfflineSpeechSettingsCard(
                                availability = offlineSpeechAvailability,
                                settings = voiceInputSettings,
                                diagnostics = offlineSpeechDiagnostics,
                                onSelectMode = onSelectVoiceInputMode,
                                onSelectPreferredService = onSelectVoicePreferredService,
                                onReprobeSupport = onReprobeOfflineSpeech,
                                onTriggerModelDownload = onTriggerOfflineSpeechModelDownload,
                                onClearLastError = onClearOfflineSpeechLastError
                            )

                            // 卡片 4：全域標籤（自資訊卡設定面板遷移至此，沿用固定 6 格非滑動圖示列＋氣泡浮窗）
                            GlobalTagsSettingsCard(
                                tags = globalTagPool,
                                newTagName = newGlobalTagName,
                                onNewTagNameChange = { newGlobalTagName = it },
                                selectedIconKey = selectedGlobalIconKey,
                                onSelectIconKey = { selectedGlobalIconKey = it },
                                editingTag = editingGlobalTag,
                                onSelectTagToEdit = { tagDef ->
                                    if (editingGlobalTag?.name == tagDef.name && editingGlobalTag?.scope == tagDef.scope) {
                                        editingGlobalTag = null
                                        newGlobalTagName = ""
                                        selectedGlobalIconKey = TagCatalog.DEFAULT_ICON_KEY
                                        keyboardController?.hide()
                                        focusManager.clearFocus()
                                    } else {
                                        editingGlobalTag = tagDef
                                        newGlobalTagName = tagDef.name
                                        selectedGlobalIconKey = tagDef.iconKey
                                    }
                                },
                                onCancelEditTag = {
                                    editingGlobalTag = null
                                    newGlobalTagName = ""
                                    selectedGlobalIconKey = TagCatalog.DEFAULT_ICON_KEY
                                    keyboardController?.hide()
                                    focusManager.clearFocus()
                                },
                                onUpdateTag = { original, cleanName, iconKey ->
                                    onUpdateGlobalTag(original, cleanName, iconKey)
                                    editingGlobalTag = null
                                    newGlobalTagName = ""
                                    selectedGlobalIconKey = TagCatalog.DEFAULT_ICON_KEY
                                    keyboardController?.hide()
                                    focusManager.clearFocus()
                                    tactileHaptics.performUiToggle()
                                },
                                onCreateTag = { cleanName, iconKey ->
                                    onCreateGlobalTag(cleanName, iconKey)
                                    newGlobalTagName = ""
                                    keyboardController?.hide()
                                    focusManager.clearFocus()
                                    tactileHaptics.performUiToggle()
                                },
                                onDeleteTag = { tagDef ->
                                    if (editingGlobalTag?.name == tagDef.name && editingGlobalTag?.scope == tagDef.scope) {
                                        editingGlobalTag = null
                                        newGlobalTagName = ""
                                        selectedGlobalIconKey = TagCatalog.DEFAULT_ICON_KEY
                                    }
                                    onDeleteGlobalTag(tagDef)
                                }
                            )

                            // 卡片 4：設定與資料備份（SAF 檔案匯出匯入為主，另附剪貼簿複製與貼上）
                            AppBackupSettingsCard(
                                totalChecklistCount = totalChecklistCount,
                                totalActiveItemCount = totalActiveItemCount,
                                totalArchivedItemCount = totalArchivedItemCount,
                                totalGlobalTagCount = globalTagPool.size,
                                totalReminderCount = totalReminderCount,
                                pendingBackup = pendingBackup,
                                errorMessage = backupErrorMessage,
                                applyPrefsOnMerge = applyPrefsOnMerge,
                                isOverwriteArmed = isOverwriteArmed,
                                isApplyingBackup = isApplyingBackup,
                                onDismissError = { backupErrorMessage = null },
                                onExportToFile = onExportBackupToFile,
                                onCopyJsonToClipboard = onCopyBackupJsonToClipboard,
                                onImportFromFile = {
                                    openBackupFileLauncher.launch(arrayOf("application/json", "text/*", "*/*"))
                                },
                                onImportFromClipboard = {
                                    val clipText = onReadClipboardText()
                                    handleParsedResult(
                                        context.getString(R.string.global_settings_backup_source_clipboard),
                                        clipText
                                    )
                                },
                                onToggleApplyPrefsOnMerge = {
                                    applyPrefsOnMerge = !applyPrefsOnMerge
                                    tactileHaptics.performUiToggle()
                                },
                                onCancelPendingBackup = {
                                    pendingBackup = null
                                    isOverwriteArmed = false
                                    backupErrorMessage = null
                                },
                                onConfirmMerge = {
                                    val review = pendingBackup ?: return@AppBackupSettingsCard
                                    if (isApplyingBackup) return@AppBackupSettingsCard
                                    isApplyingBackup = true
                                    isOverwriteArmed = false
                                    try {
                                        onApplyAppBackup(
                                            review.payload,
                                            false,
                                            applyPrefsOnMerge
                                        ) { result ->
                                            try {
                                                if (result.isSuccess) {
                                                    pendingBackup = null
                                                    backupErrorMessage = null
                                                } else {
                                                    backupErrorMessage = context.getString(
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
                                        backupErrorMessage = context.getString(
                                            R.string.global_settings_backup_error_invalid
                                        )
                                        tactileHaptics.performErrorShake()
                                    }
                                },
                                onTapOverwrite = {
                                    val review = pendingBackup ?: return@AppBackupSettingsCard
                                    if (isApplyingBackup) return@AppBackupSettingsCard
                                    if (!isOverwriteArmed) {
                                        isOverwriteArmed = true
                                    } else {
                                        isApplyingBackup = true
                                        isOverwriteArmed = false
                                        try {
                                            onApplyAppBackup(
                                                review.payload,
                                                true,
                                                true
                                            ) { result ->
                                                try {
                                                    if (result.isSuccess) {
                                                        pendingBackup = null
                                                        backupErrorMessage = null
                                                    } else {
                                                        backupErrorMessage = context.getString(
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
                                            backupErrorMessage = context.getString(
                                                R.string.global_settings_backup_error_invalid
                                            )
                                            tactileHaptics.performErrorShake()
                                        }
                                    }
                                },
                                onCancelOverwriteArm = { isOverwriteArmed = false }
                            )

                            Spacer(modifier = Modifier.height(6.dp))
                        }
                    }
                }
            }
        }

        // 彈窗內層級頂置 SnackbarHost，確保刪除全域標籤「復原」與備份回饋不被彈窗遮蔽
        SnackbarHost(
            hostState = snackbarHostState,
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .windowInsetsPadding(WindowInsets.safeDrawing)
                .imePadding()
                .padding(horizontal = 20.dp, vertical = 18.dp)
                .zIndex(10f)
        ) { data ->
            Snackbar(
                snackbarData = data,
                shape = RoundedCornerShape(20.dp),
                containerColor = colorScheme.inverseSurface,
                contentColor = colorScheme.inverseOnSurface,
                actionColor = colorScheme.inversePrimary
            )
        }
    }
}

@Composable
private fun GlobalSettingsSectionHeader(
    icon: ImageVector,
    title: String,
    badgeText: String? = null,
    modifier: Modifier = Modifier
) {
    val colorScheme = MaterialTheme.colorScheme
    Row(
        modifier = modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = colorScheme.primary,
            modifier = Modifier.size(18.dp)
        )
        Text(
            text = title,
            style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.Bold,
            color = colorScheme.onSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f, fill = false)
        )
        if (badgeText != null) {
            Surface(
                shape = RoundedCornerShape(50),
                color = colorScheme.surfaceContainerHighest
            ) {
                Text(
                    text = badgeText,
                    style = MaterialTheme.typography.labelSmall.copy(
                        fontFeatureSettings = "tnum"
                    ),
                    fontWeight = FontWeight.Bold,
                    color = colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp)
                )
            }
        }
    }
}

@Composable
private fun AppLanguageSettingsCard(
    selectedLanguage: AppLanguage,
    onSelectLanguage: (AppLanguage) -> Unit
) {
    val colorScheme = MaterialTheme.colorScheme
    val systemLabel = stringResource(R.string.global_settings_lang_system)
    val zhHantLabel = stringResource(R.string.global_settings_lang_zh_hant)
    val englishLabel = stringResource(R.string.global_settings_lang_en)

    val options = remember(systemLabel, zhHantLabel, englishLabel) {
        listOf(
            AppLanguage.SYSTEM to systemLabel,
            AppLanguage.ZH_HANT to zhHantLabel,
            AppLanguage.EN to englishLabel
        )
    }
    val selectedIndex = options.indexOfFirst { it.first == selectedLanguage }.coerceAtLeast(0)

    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("global_settings_language_card"),
        shape = RoundedCornerShape(20.dp),
        color = colorScheme.surfaceContainerHigh,
        border = BorderStroke(1.dp, colorScheme.outlineVariant.copy(alpha = 0.72f))
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            GlobalSettingsSectionHeader(
                icon = Icons.Rounded.Language,
                title = stringResource(R.string.global_settings_language_title)
            )

            LiquidTabBar(
                labels = options.map { it.second },
                selectedIndex = selectedIndex,
                onSelect = { idx ->
                    val target = options.getOrNull(idx)?.first ?: return@LiquidTabBar
                    if (target != selectedLanguage) {
                        onSelectLanguage(target)
                    }
                },
                equalWidth = true,
                scrollable = false,
                containerColor = colorScheme.surfaceContainerHighest,
                indicatorColor = colorScheme.primaryContainer,
                selectedContentColor = colorScheme.onPrimaryContainer,
                unselectedContentColor = colorScheme.onSurfaceVariant,
                containerPadding = 3.dp,
                itemSpacing = 3.dp,
                itemContentPadding = PaddingValues(horizontal = 8.dp, vertical = 8.dp),
                textStyle = MaterialTheme.typography.labelMedium,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("global_settings_language_bar")
            )
        }
    }
}

@Composable
private fun HapticSettingsCard(
    settings: HapticSettings,
    onMasterChange: (Boolean) -> Unit,
    onUiClicksChange: (Boolean) -> Unit,
    onListAndDragChange: (Boolean) -> Unit,
    onHoldAndWheelChange: (Boolean) -> Unit
) {
    val colorScheme = MaterialTheme.colorScheme
    val isReducedMotion = LocalReducedMotion.current
    val groupsAlpha by animateFloatAsState(
        targetValue = if (settings.masterEnabled) 1f else 0.45f,
        animationSpec = tween(durationMillis = if (isReducedMotion) 1 else 180),
        label = "hapticsSubgroupsAlpha"
    )

    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("global_settings_haptics_card"),
        shape = RoundedCornerShape(20.dp),
        color = colorScheme.surfaceContainerHigh,
        border = BorderStroke(1.dp, colorScheme.outlineVariant.copy(alpha = 0.72f))
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            // 標題列內建總開關，維持 [INV-04] 潔淨卡片標頭規範（不置放右上角說明副標）
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .defaultMinSize(minHeight = 40.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .clickable(
                        role = Role.Switch,
                        onClick = { onMasterChange(!settings.masterEnabled) }
                    )
                    .testTag("global_settings_haptics_master_row"),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Vibration,
                        contentDescription = null,
                        tint = colorScheme.primary,
                        modifier = Modifier.size(18.dp)
                    )
                    Text(
                        text = stringResource(R.string.global_settings_haptics_title),
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                        color = colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                Spacer(modifier = Modifier.width(8.dp))

                Switch(
                    checked = settings.masterEnabled,
                    onCheckedChange = onMasterChange,
                    modifier = Modifier.testTag("global_settings_haptics_master_switch")
                )
            }

            HorizontalDivider(color = colorScheme.outlineVariant.copy(alpha = 0.45f))

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .alpha(groupsAlpha),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                SettingsGroupToggleRow(
                    title = stringResource(R.string.global_settings_haptics_ui_clicks_title),
                    description = stringResource(R.string.global_settings_haptics_ui_clicks_desc),
                    checked = settings.uiClicksEnabled,
                    enabled = settings.masterEnabled,
                    rowTestTag = "global_settings_haptics_ui_clicks_row",
                    switchTestTag = "global_settings_haptics_ui_clicks_switch",
                    onCheckedChange = onUiClicksChange
                )
                SettingsGroupToggleRow(
                    title = stringResource(R.string.global_settings_haptics_list_drag_title),
                    description = stringResource(R.string.global_settings_haptics_list_drag_desc),
                    checked = settings.listAndDragEnabled,
                    enabled = settings.masterEnabled,
                    rowTestTag = "global_settings_haptics_list_drag_row",
                    switchTestTag = "global_settings_haptics_list_drag_switch",
                    onCheckedChange = onListAndDragChange
                )
                SettingsGroupToggleRow(
                    title = stringResource(R.string.global_settings_haptics_hold_wheel_title),
                    description = stringResource(R.string.global_settings_haptics_hold_wheel_desc),
                    checked = settings.holdAndWheelEnabled,
                    enabled = settings.masterEnabled,
                    rowTestTag = "global_settings_haptics_hold_wheel_row",
                    switchTestTag = "global_settings_haptics_hold_wheel_switch",
                    onCheckedChange = onHoldAndWheelChange
                )
            }
        }
    }
}

@Composable
private fun SoundSettingsCard(
    settings: SoundSettings,
    onMasterChange: (Boolean) -> Unit,
    onUiClicksChange: (Boolean) -> Unit,
    onListAndDragChange: (Boolean) -> Unit,
    onHoldAndWheelChange: (Boolean) -> Unit
) {
    val colorScheme = MaterialTheme.colorScheme
    val isReducedMotion = LocalReducedMotion.current
    val groupsAlpha by animateFloatAsState(
        targetValue = if (settings.masterEnabled) 1f else 0.45f,
        animationSpec = tween(durationMillis = if (isReducedMotion) 1 else 180),
        label = "soundsSubgroupsAlpha"
    )

    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("global_settings_sounds_card"),
        shape = RoundedCornerShape(20.dp),
        color = colorScheme.surfaceContainerHigh,
        border = BorderStroke(1.dp, colorScheme.outlineVariant.copy(alpha = 0.72f))
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            // 標題列內建總開關，維持 [INV-04] 潔淨卡片標頭規範（不置放右上角說明副標）
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .defaultMinSize(minHeight = 40.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .clickable(
                        role = Role.Switch,
                        onClick = { onMasterChange(!settings.masterEnabled) }
                    )
                    .testTag("global_settings_sounds_master_row"),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Rounded.VolumeUp,
                        contentDescription = null,
                        tint = colorScheme.primary,
                        modifier = Modifier.size(18.dp)
                    )
                    Text(
                        text = stringResource(R.string.global_settings_sounds_title),
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                        color = colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                Spacer(modifier = Modifier.width(8.dp))

                Switch(
                    checked = settings.masterEnabled,
                    onCheckedChange = onMasterChange,
                    modifier = Modifier.testTag("global_settings_sounds_master_switch")
                )
            }

            HorizontalDivider(color = colorScheme.outlineVariant.copy(alpha = 0.45f))

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .alpha(groupsAlpha),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Text(
                    text = stringResource(R.string.global_settings_sounds_system_volume_hint),
                    style = MaterialTheme.typography.bodySmall,
                    color = colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 4.dp, vertical = 2.dp)
                )
                SettingsGroupToggleRow(
                    title = stringResource(R.string.global_settings_sounds_ui_clicks_title),
                    description = stringResource(R.string.global_settings_sounds_ui_clicks_desc),
                    checked = settings.uiClicksEnabled,
                    enabled = settings.masterEnabled,
                    rowTestTag = "global_settings_sounds_ui_clicks_row",
                    switchTestTag = "global_settings_sounds_ui_clicks_switch",
                    onCheckedChange = onUiClicksChange
                )
                SettingsGroupToggleRow(
                    title = stringResource(R.string.global_settings_sounds_list_drag_title),
                    description = stringResource(R.string.global_settings_sounds_list_drag_desc),
                    checked = settings.listAndDragEnabled,
                    enabled = settings.masterEnabled,
                    rowTestTag = "global_settings_sounds_list_drag_row",
                    switchTestTag = "global_settings_sounds_list_drag_switch",
                    onCheckedChange = onListAndDragChange
                )
                SettingsGroupToggleRow(
                    title = stringResource(R.string.global_settings_sounds_hold_wheel_title),
                    description = stringResource(R.string.global_settings_sounds_hold_wheel_desc),
                    checked = settings.holdAndWheelEnabled,
                    enabled = settings.masterEnabled,
                    rowTestTag = "global_settings_sounds_hold_wheel_row",
                    switchTestTag = "global_settings_sounds_hold_wheel_switch",
                    onCheckedChange = onHoldAndWheelChange
                )
            }
        }
    }
}

@Composable
private fun SettingsGroupToggleRow(
    title: String,
    description: String,
    checked: Boolean,
    enabled: Boolean,
    rowTestTag: String,
    switchTestTag: String,
    onCheckedChange: (Boolean) -> Unit
) {
    val colorScheme = MaterialTheme.colorScheme
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .defaultMinSize(minHeight = 48.dp)
            .clip(RoundedCornerShape(12.dp))
            .clickable(
                enabled = enabled,
                role = Role.Switch,
                onClick = { onCheckedChange(!checked) }
            )
            .padding(horizontal = 4.dp, vertical = 4.dp)
            .testTag(rowTestTag),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.SemiBold,
                color = colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = description,
                style = MaterialTheme.typography.bodySmall,
                color = colorScheme.onSurfaceVariant,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
        }
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            enabled = enabled,
            modifier = Modifier.testTag(switchTestTag)
        )
    }
}

@Composable
private fun GlobalTagsSettingsCard(
    tags: List<TagDefinition>,
    newTagName: String,
    onNewTagNameChange: (String) -> Unit,
    selectedIconKey: String,
    onSelectIconKey: (String) -> Unit,
    editingTag: TagDefinition?,
    onSelectTagToEdit: (TagDefinition) -> Unit,
    onCancelEditTag: () -> Unit,
    onUpdateTag: (originalTag: TagDefinition, cleanName: String, iconKey: String) -> Unit,
    onCreateTag: (cleanName: String, iconKey: String) -> Unit,
    onDeleteTag: (TagDefinition) -> Unit
) {
    val colorScheme = MaterialTheme.colorScheme

    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("global_settings_tags_card"),
        shape = RoundedCornerShape(20.dp),
        color = colorScheme.surfaceContainerHigh,
        border = BorderStroke(1.dp, colorScheme.outlineVariant.copy(alpha = 0.72f))
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            GlobalSettingsSectionHeader(
                icon = Icons.Rounded.LocalOffer,
                title = stringResource(R.string.info_settings_card_global_title),
                badgeText = tags.size.toString()
            )

            TagPoolEditorSection(
                scope = TagScope.GLOBAL,
                compact = false,
                tags = tags,
                newTagName = newTagName,
                onNewTagNameChange = onNewTagNameChange,
                selectedIconKey = selectedIconKey,
                onSelectIconKey = onSelectIconKey,
                onCreateTag = onCreateTag,
                onDeleteTag = onDeleteTag,
                editingTag = editingTag,
                onSelectTagToEdit = onSelectTagToEdit,
                onCancelEditTag = onCancelEditTag,
                onUpdateTag = onUpdateTag
            )
        }
    }
}

@Composable
private fun AppBackupSettingsCard(
    totalChecklistCount: Int,
    totalActiveItemCount: Int,
    totalArchivedItemCount: Int,
    totalGlobalTagCount: Int,
    totalReminderCount: Int,
    pendingBackup: PendingBackupReview?,
    errorMessage: String?,
    applyPrefsOnMerge: Boolean,
    isOverwriteArmed: Boolean,
    isApplyingBackup: Boolean,
    onDismissError: () -> Unit,
    onExportToFile: () -> Unit,
    onCopyJsonToClipboard: () -> Unit,
    onImportFromFile: () -> Unit,
    onImportFromClipboard: () -> Unit,
    onToggleApplyPrefsOnMerge: () -> Unit,
    onCancelPendingBackup: () -> Unit,
    onConfirmMerge: () -> Unit,
    onTapOverwrite: () -> Unit,
    onCancelOverwriteArm: () -> Unit
) {
    val colorScheme = MaterialTheme.colorScheme

    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("global_settings_backup_card"),
        shape = RoundedCornerShape(20.dp),
        color = colorScheme.surfaceContainerHigh,
        border = BorderStroke(1.dp, colorScheme.outlineVariant.copy(alpha = 0.72f))
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            GlobalSettingsSectionHeader(
                icon = Icons.Rounded.Backup,
                title = stringResource(R.string.global_settings_backup_title)
            )

            // 當前裝置資料概覽條
            Surface(
                shape = RoundedCornerShape(14.dp),
                color = colorScheme.surfaceContainer,
                border = BorderStroke(1.dp, colorScheme.outlineVariant.copy(alpha = 0.45f)),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 10.dp, vertical = 8.dp),
                    horizontalArrangement = Arrangement.SpaceEvenly,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    BackupStatPill(
                        value = totalChecklistCount,
                        label = stringResource(R.string.global_settings_stat_checklists)
                    )
                    BackupStatPill(
                        value = totalActiveItemCount + totalArchivedItemCount,
                        label = stringResource(R.string.global_settings_stat_items)
                    )
                    BackupStatPill(
                        value = totalGlobalTagCount,
                        label = stringResource(R.string.global_settings_stat_global_tags)
                    )
                    BackupStatPill(
                        value = totalReminderCount,
                        label = stringResource(R.string.global_settings_stat_schedules)
                    )
                }
            }

            // 匯出操作列（系統存檔為主，另附複製 JSON）
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                TactileButton(
                    onClick = onExportToFile,
                    enabled = !isApplyingBackup,
                    shape = RoundedCornerShape(14.dp),
                    containerColor = colorScheme.primaryContainer,
                    contentColor = colorScheme.onPrimaryContainer,
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp),
                    modifier = Modifier
                        .weight(1.28f)
                        .testTag("global_settings_export_file_button")
                ) {
                    Icon(
                        imageVector = Icons.Rounded.FileDownload,
                        contentDescription = null,
                        modifier = Modifier.size(17.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = stringResource(R.string.global_settings_backup_export_file),
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                TactileButton(
                    onClick = onCopyJsonToClipboard,
                    enabled = !isApplyingBackup,
                    shape = RoundedCornerShape(14.dp),
                    containerColor = colorScheme.surfaceContainerHighest,
                    contentColor = colorScheme.onSurface,
                    border = BorderStroke(1.dp, colorScheme.outlineVariant.copy(alpha = 0.72f)),
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 10.dp),
                    modifier = Modifier
                        .weight(1f)
                        .testTag("global_settings_copy_json_button")
                ) {
                    Icon(
                        imageVector = Icons.Rounded.ContentCopy,
                        contentDescription = null,
                        tint = colorScheme.primary,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(modifier = Modifier.width(5.dp))
                    Text(
                        text = stringResource(R.string.global_settings_backup_copy_json),
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            // 匯入操作列（系統讀檔為主，另附貼上備份）
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                TactileButton(
                    onClick = onImportFromFile,
                    enabled = !isApplyingBackup,
                    shape = RoundedCornerShape(14.dp),
                    containerColor = colorScheme.surfaceContainerHighest,
                    contentColor = colorScheme.onSurface,
                    border = BorderStroke(1.dp, colorScheme.outlineVariant.copy(alpha = 0.72f)),
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp),
                    modifier = Modifier
                        .weight(1.28f)
                        .testTag("global_settings_import_file_button")
                ) {
                    Icon(
                        imageVector = Icons.Rounded.FolderOpen,
                        contentDescription = null,
                        tint = colorScheme.primary,
                        modifier = Modifier.size(17.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = stringResource(R.string.global_settings_backup_import_file),
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                TactileButton(
                    onClick = onImportFromClipboard,
                    enabled = !isApplyingBackup,
                    shape = RoundedCornerShape(14.dp),
                    containerColor = colorScheme.surfaceContainerHighest,
                    contentColor = colorScheme.onSurface,
                    border = BorderStroke(1.dp, colorScheme.outlineVariant.copy(alpha = 0.72f)),
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 10.dp),
                    modifier = Modifier
                        .weight(1f)
                        .testTag("global_settings_paste_json_button")
                ) {
                    Icon(
                        imageVector = Icons.Rounded.ContentPasteGo,
                        contentDescription = null,
                        tint = colorScheme.primary,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(modifier = Modifier.width(5.dp))
                    Text(
                        text = stringResource(R.string.global_settings_backup_paste_json),
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            // 解析錯誤提示
            AnimatedVisibility(
                visible = errorMessage != null,
                enter = fadeIn() + expandVertically(),
                exit = fadeOut() + shrinkVertically()
            ) {
                if (errorMessage != null) {
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = colorScheme.errorContainer.copy(alpha = 0.78f),
                        border = BorderStroke(1.dp, colorScheme.error.copy(alpha = 0.4f)),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("global_settings_backup_error_banner")
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 10.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.WarningAmber,
                                contentDescription = null,
                                tint = colorScheme.onErrorContainer,
                                modifier = Modifier.size(16.dp)
                            )
                            Text(
                                text = errorMessage,
                                style = MaterialTheme.typography.bodySmall,
                                color = colorScheme.onErrorContainer,
                                modifier = Modifier.weight(1f)
                            )
                            Box(
                                modifier = Modifier
                                    .size(22.dp)
                                    .slideOutCancelClickable(
                                        shape = CircleShape,
                                        role = Role.Button,
                                        onClick = onDismissError
                                    ),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Close,
                                    contentDescription = stringResource(R.string.action_close),
                                    tint = colorScheme.onErrorContainer,
                                    modifier = Modifier.size(14.dp)
                                )
                            }
                        }
                    }
                }
            }

            // 匯入前備份摘要確認區（支援合併匯入 / 完整覆蓋還原）
            AnimatedVisibility(
                visible = pendingBackup != null,
                enter = fadeIn() + expandVertically(),
                exit = fadeOut() + shrinkVertically()
            ) {
                val review = pendingBackup
                if (review != null) {
                    val payload = review.payload
                    val exportedTimeText = remember(payload.exportedAtMillis) {
                        if (payload.exportedAtMillis > 0L) {
                            runCatching {
                                Instant.ofEpochMilli(payload.exportedAtMillis)
                                    .atZone(ZoneId.systemDefault())
                                    .format(BackupDisplayDateFormatter)
                            }.getOrNull()
                        } else {
                            null
                        }
                    }

                    Surface(
                        shape = RoundedCornerShape(16.dp),
                        color = colorScheme.surfaceContainer,
                        border = BorderStroke(1.2.dp, colorScheme.primary.copy(alpha = 0.55f)),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("global_settings_backup_preview_card")
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(12.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Column(
                                    modifier = Modifier.weight(1f),
                                    verticalArrangement = Arrangement.spacedBy(2.dp)
                                ) {
                                    Text(
                                        text = stringResource(R.string.global_settings_backup_preview_title),
                                        style = MaterialTheme.typography.labelLarge,
                                        fontWeight = FontWeight.Bold,
                                        color = colorScheme.primary
                                    )
                                    Text(
                                        text = if (exportedTimeText != null) {
                                            stringResource(
                                                R.string.global_settings_backup_preview_meta,
                                                review.sourceLabel,
                                                exportedTimeText
                                            )
                                        } else {
                                            review.sourceLabel
                                        },
                                        style = MaterialTheme.typography.labelSmall,
                                        color = colorScheme.onSurfaceVariant,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }

                                Box(
                                    modifier = Modifier
                                        .size(26.dp)
                                        .slideOutCancelClickable(
                                            shape = CircleShape,
                                            role = Role.Button,
                                            onClick = onCancelPendingBackup
                                        ),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.Close,
                                        contentDescription = stringResource(R.string.action_cancel),
                                        tint = colorScheme.onSurfaceVariant,
                                        modifier = Modifier.size(16.dp)
                                    )
                                }
                            }

                            // 備份內容數據摘要
                            Text(
                                text = stringResource(
                                    R.string.global_settings_backup_preview_counts,
                                    payload.checklistCount,
                                    payload.activeItemCount,
                                    payload.archivedItemCount,
                                    payload.globalTagCount,
                                    payload.reminderCount
                                ),
                                style = MaterialTheme.typography.bodySmall.copy(
                                    fontFeatureSettings = "tnum"
                                ),
                                fontWeight = FontWeight.Medium,
                                color = colorScheme.onSurface
                            )

                            // 偏好設定摘要與合併套用開關
                            val backupPrefs = payload.preferences
                            if (backupPrefs != null) {
                                val themeSummary = stringResource(
                                    if (backupPrefs.isDarkMode) {
                                        R.string.global_settings_backup_pref_dark
                                    } else {
                                        R.string.global_settings_backup_pref_light
                                    }
                                )
                                val dynamicSummary = stringResource(
                                    when {
                                        backupPrefs.useDynamicColor -> R.string.global_settings_backup_pref_dynamic_on
                                        backupPrefs.customPrimaryArgb != null || backupPrefs.customTertiaryArgb != null ->
                                            R.string.global_settings_backup_pref_custom_colors
                                        else -> R.string.global_settings_backup_pref_dynamic_off
                                    }
                                )
                                val langSummary = when (backupPrefs.appLanguage) {
                                    AppLanguage.SYSTEM -> stringResource(R.string.global_settings_lang_system)
                                    AppLanguage.ZH_HANT -> stringResource(R.string.global_settings_lang_zh_hant)
                                    AppLanguage.EN -> stringResource(R.string.global_settings_lang_en)
                                }
                                Text(
                                    text = stringResource(
                                        R.string.global_settings_backup_preview_prefs,
                                        themeSummary,
                                        dynamicSummary,
                                        langSummary
                                    ),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = colorScheme.onSurfaceVariant
                                )

                                val toggleBg by animateColorAsState(
                                    targetValue = if (applyPrefsOnMerge) {
                                        colorScheme.primaryContainer.copy(alpha = 0.7f)
                                    } else {
                                        colorScheme.surfaceContainerHigh
                                    },
                                    label = "mergePrefsToggleBg"
                                )
                                Surface(
                                    shape = RoundedCornerShape(12.dp),
                                    color = toggleBg,
                                    border = BorderStroke(
                                        1.dp,
                                        if (applyPrefsOnMerge) {
                                            colorScheme.primary.copy(alpha = 0.6f)
                                        } else {
                                            colorScheme.outlineVariant.copy(alpha = 0.6f)
                                        }
                                    ),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .slideOutCancelClickable(
                                            shape = RoundedCornerShape(12.dp),
                                            role = Role.Checkbox,
                                            clickHaptic = TactileClickFeedback.ToggleConfirm,
                                            onClick = onToggleApplyPrefsOnMerge
                                        )
                                        .testTag("global_settings_merge_apply_prefs_toggle")
                                ) {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(horizontal = 10.dp, vertical = 7.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        Surface(
                                            shape = CircleShape,
                                            color = if (applyPrefsOnMerge) {
                                                colorScheme.primary
                                            } else {
                                                colorScheme.surfaceContainerHighest
                                            },
                                            modifier = Modifier.size(18.dp)
                                        ) {
                                            if (applyPrefsOnMerge) {
                                                Box(contentAlignment = Alignment.Center) {
                                                    Icon(
                                                        imageVector = Icons.Rounded.Check,
                                                        contentDescription = null,
                                                        tint = colorScheme.onPrimary,
                                                        modifier = Modifier.size(12.dp)
                                                    )
                                                }
                                            }
                                        }
                                        Text(
                                            text = stringResource(R.string.global_settings_backup_merge_apply_prefs),
                                            style = MaterialTheme.typography.labelSmall,
                                            fontWeight = FontWeight.Medium,
                                            color = if (applyPrefsOnMerge) {
                                                colorScheme.onPrimaryContainer
                                            } else {
                                                colorScheme.onSurfaceVariant
                                            }
                                        )
                                    }
                                }
                            }

                            if (isOverwriteArmed) {
                                Surface(
                                    shape = RoundedCornerShape(12.dp),
                                    color = colorScheme.errorContainer.copy(alpha = 0.8f),
                                    border = BorderStroke(1.dp, colorScheme.error.copy(alpha = 0.45f)),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Text(
                                        text = stringResource(R.string.global_settings_backup_overwrite_warning),
                                        style = MaterialTheme.typography.labelSmall,
                                        color = colorScheme.onErrorContainer,
                                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp)
                                    )
                                }
                            }

                            // 匯入執行按鈕列：合併匯入 vs 兩段式確認覆蓋還原
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                if (isOverwriteArmed) {
                                    TactileButton(
                                        onClick = onCancelOverwriteArm,
                                        enabled = !isApplyingBackup,
                                        shape = RoundedCornerShape(12.dp),
                                        containerColor = colorScheme.surfaceContainerHighest,
                                        contentColor = colorScheme.onSurface,
                                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 9.dp),
                                        modifier = Modifier.weight(0.85f)
                                    ) {
                                        Text(
                                            text = stringResource(R.string.action_cancel),
                                            style = MaterialTheme.typography.labelMedium,
                                            fontWeight = FontWeight.SemiBold
                                        )
                                    }
                                } else {
                                    TactileButton(
                                        onClick = onConfirmMerge,
                                        enabled = !isApplyingBackup,
                                        clickHaptic = TactileClickFeedback.ToggleConfirm,
                                        shape = RoundedCornerShape(12.dp),
                                        containerColor = colorScheme.primaryContainer,
                                        contentColor = colorScheme.onPrimaryContainer,
                                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 9.dp),
                                        modifier = Modifier
                                            .weight(1f)
                                            .testTag("global_settings_backup_merge_button")
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.Add,
                                            contentDescription = null,
                                            modifier = Modifier.size(15.dp)
                                        )
                                        Spacer(modifier = Modifier.width(4.dp))
                                        Text(
                                            text = stringResource(R.string.global_settings_backup_action_merge),
                                            style = MaterialTheme.typography.labelMedium,
                                            fontWeight = FontWeight.Bold,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                }

                                TactileButton(
                                    onClick = onTapOverwrite,
                                    enabled = !isApplyingBackup,
                                    clickHaptic = TactileClickFeedback.DestructiveConfirm,
                                    shape = RoundedCornerShape(12.dp),
                                    containerColor = if (isOverwriteArmed) {
                                        colorScheme.error
                                    } else {
                                        colorScheme.errorContainer.copy(alpha = 0.78f)
                                    },
                                    contentColor = if (isOverwriteArmed) {
                                        colorScheme.onError
                                    } else {
                                        colorScheme.onErrorContainer
                                    },
                                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 9.dp),
                                    modifier = Modifier
                                        .weight(if (isOverwriteArmed) 1.35f else 1f)
                                        .testTag("global_settings_backup_overwrite_button")
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.RestartAlt,
                                        contentDescription = null,
                                        modifier = Modifier.size(15.dp)
                                    )
                                    Spacer(modifier = Modifier.width(4.dp))
                                    Text(
                                        text = stringResource(
                                            if (isOverwriteArmed) {
                                                R.string.global_settings_backup_action_overwrite_confirm
                                            } else {
                                                R.string.global_settings_backup_action_overwrite
                                            }
                                        ),
                                        style = MaterialTheme.typography.labelMedium,
                                        fontWeight = FontWeight.Bold,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun BackupStatPill(
    value: Int,
    label: String
) {
    val colorScheme = MaterialTheme.colorScheme
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(1.dp)
    ) {
        Text(
            text = value.toString(),
            style = MaterialTheme.typography.titleSmall.copy(
                fontFeatureSettings = "tnum"
            ),
            fontWeight = FontWeight.ExtraBold,
            color = colorScheme.onSurface
        )
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = colorScheme.onSurfaceVariant,
            maxLines = 1
        )
    }
}

