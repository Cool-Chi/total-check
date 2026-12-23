package com.example.totalcheck.ui.main.settings.global

import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.AnimationVector1D
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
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
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Snackbar
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.isSpecified
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.util.lerp
import androidx.compose.ui.zIndex
import com.example.totalcheck.R
import com.example.totalcheck.data.local.ChecklistEntity
import com.example.totalcheck.data.model.TagCatalog
import com.example.totalcheck.data.model.TagDefinition
import com.example.totalcheck.data.parser.AppBackupParseResult
import com.example.totalcheck.data.parser.AppBackupPayload
import com.example.totalcheck.data.preferences.AppLanguage
import com.example.totalcheck.data.preferences.HapticSettings
import com.example.totalcheck.data.preferences.QuickAddNotificationSettings
import com.example.totalcheck.data.preferences.SoundSettings
import com.example.totalcheck.data.preferences.VoiceInputMode
import com.example.totalcheck.data.preferences.VoiceInputSettings
import com.example.totalcheck.data.reminder.ReminderReliabilityStatus
import com.example.totalcheck.ui.main.AppBackupImportOutcome
import com.example.totalcheck.ui.main.reminder.NotificationReliabilitySettingsCard
import com.example.totalcheck.ui.main.speech.OfflineSpeechAvailability
import com.example.totalcheck.ui.main.speech.OfflineSpeechDiagnosticsController
import com.example.totalcheck.ui.main.speech.OfflineSpeechSettingsCard
import com.example.totalcheck.ui.main.tactile.HapticPreviewGroup
import com.example.totalcheck.ui.main.tactile.SoundPreviewGroup
import com.example.totalcheck.ui.main.tactile.TactileIconButton
import com.example.totalcheck.ui.main.tactile.rememberTactileHaptics
import com.example.totalcheck.ui.main.tactile.rememberTactileSounds
import com.example.totalcheck.ui.theme.LocalReducedMotion

private val GlobalSettingsExpandEasing = CubicBezierEasing(0.05f, 0.7f, 0.1f, 1.0f)
private val GlobalSettingsCollapseEasing = CubicBezierEasing(0.3f, 0.0f, 0.2f, 1.0f)

/**
 * 全域設定面板（UI-47c）：
 * - 採全螢幕浮動彈窗架構，佔據安全區域內近乎完整螢幕空間（水平 12.dp、頂部保留 62.dp 露出頂欄設定鈕 UI-05、底邊距 10.dp、26.dp 圓角）。
 * - 進出場以頂欄設定鈕中心為真實 TransformOrigin 錨點，零重組平滑縮放展開並收縮回按鈕位置，同步帶動齒輪按鈕旋轉。
 * - 內容採單頁垂直捲動、分組膠囊卡片版面（嚴守 ADR-008 零副標小字）。
 */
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
    checklists: List<ChecklistEntity>,
    activeChecklistId: Long?,
    quickAddSettings: QuickAddNotificationSettings,
    onUpdateQuickAddNotification: (enabled: Boolean, checklistId: Long) -> Unit,
    onQuickAddPermissionDenied: () -> Unit,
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
    val tactileHaptics = rememberTactileHaptics()
    val tactileSounds = rememberTactileSounds()
    val focusManager = LocalFocusManager.current
    val keyboardController = LocalSoftwareKeyboardController.current
    val isReducedMotion = LocalReducedMotion.current

    var targetSheetBoundsInRoot by remember { mutableStateOf<Rect?>(null) }

    // 單頁面板內全域標籤草稿與備份工作階段控制器
    var newGlobalTagName by remember { mutableStateOf("") }
    var selectedGlobalIconKey by remember { mutableStateOf(TagCatalog.DEFAULT_ICON_KEY) }
    var editingGlobalTag by remember { mutableStateOf<TagDefinition?>(null) }

    val backupSession = rememberBackupSessionController(
        onReadClipboardText = onReadClipboardText,
        onParseBackupJson = onParseBackupJson,
        onApplyAppBackup = onApplyAppBackup
    )

    val openBackupFileLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        backupSession.importFromDocumentUri(uri)
    }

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

                            // 卡片 4：通知與背景可靠度（ON_RESUME 即時狀態健檢）
                            NotificationReliabilitySettingsCard(
                                status = reliabilityStatus
                            )

                            // 卡片 5：通知列常駐快速新增（UI-51）
                            QuickAddNotificationSettingsCard(
                                settings = quickAddSettings,
                                checklists = checklists,
                                activeChecklistId = activeChecklistId,
                                notificationsEnabled = reliabilityStatus.notificationsEnabled,
                                onUpdateQuickAdd = onUpdateQuickAddNotification,
                                onPermissionDenied = onQuickAddPermissionDenied
                            )

                            // 卡片 6：離線語音輸入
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

                            // 卡片 6：全域標籤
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

                            // 卡片 7：設定與資料備份
                            AppBackupSettingsCard(
                                totalChecklistCount = totalChecklistCount,
                                totalActiveItemCount = totalActiveItemCount,
                                totalArchivedItemCount = totalArchivedItemCount,
                                totalGlobalTagCount = globalTagPool.size,
                                totalReminderCount = totalReminderCount,
                                pendingBackup = backupSession.pendingBackup,
                                errorMessage = backupSession.errorMessage,
                                applyPrefsOnMerge = backupSession.applyPrefsOnMerge,
                                isOverwriteArmed = backupSession.isOverwriteArmed,
                                isApplyingBackup = backupSession.isApplyingBackup,
                                onDismissError = backupSession::dismissError,
                                onExportToFile = onExportBackupToFile,
                                onCopyJsonToClipboard = onCopyBackupJsonToClipboard,
                                onImportFromFile = {
                                    openBackupFileLauncher.launch(arrayOf("application/json", "text/*", "*/*"))
                                },
                                onImportFromClipboard = backupSession::importFromClipboard,
                                onToggleApplyPrefsOnMerge = backupSession::toggleApplyPrefsOnMerge,
                                onCancelPendingBackup = backupSession::cancelPendingBackup,
                                onConfirmMerge = backupSession::confirmMerge,
                                onTapOverwrite = backupSession::tapOverwrite,
                                onCancelOverwriteArm = backupSession::cancelOverwriteArm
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
