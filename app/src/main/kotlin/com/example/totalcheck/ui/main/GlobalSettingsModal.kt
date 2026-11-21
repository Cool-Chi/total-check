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
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.WarningAmber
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
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.isSpecified
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalHapticFeedback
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
import com.example.totalcheck.data.parser.AppBackupParseResult
import com.example.totalcheck.data.parser.AppBackupPayload
import com.example.totalcheck.data.preferences.AppLanguage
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
 * - 內容採單頁垂直捲動、分組膠囊卡片版面：1. 應用程式語言、2. 全域標籤（固定 6 格非滑動圖示列）、3. 設定與資料備份。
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
    globalTagPool: List<TagDefinition>,
    onCreateGlobalTag: (name: String, iconKey: String) -> Unit,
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
        onCompleted: (AppBackupImportOutcome) -> Unit
    ) -> Unit,
    snackbarHostState: SnackbarHostState,
    modifier: Modifier = Modifier
) {
    val colorScheme = MaterialTheme.colorScheme
    val context = LocalContext.current
    val haptic = LocalHapticFeedback.current
    val focusManager = LocalFocusManager.current
    val keyboardController = LocalSoftwareKeyboardController.current
    val isReducedMotion = LocalReducedMotion.current
    val scope = rememberCoroutineScope()

    var targetSheetBoundsInRoot by remember { mutableStateOf<Rect?>(null) }

    // 單頁面板內各區塊狀態
    var newGlobalTagName by remember { mutableStateOf("") }
    var selectedGlobalIconKey by remember { mutableStateOf(TagCatalog.DEFAULT_ICON_KEY) }
    var pendingBackup by remember { mutableStateOf<PendingBackupReview?>(null) }
    var backupErrorMessage by remember { mutableStateOf<String?>(null) }
    var applyPrefsOnMerge by remember { mutableStateOf(false) }
    var isOverwriteArmed by remember { mutableStateOf(false) }
    var isApplyingBackup by remember { mutableStateOf(false) }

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
            }
            AppBackupParseResult.SingleChecklistFormatDetected -> {
                pendingBackup = null
                isOverwriteArmed = false
                backupErrorMessage = context.getString(R.string.global_settings_backup_error_single_checklist)
            }
            is AppBackupParseResult.Invalid -> {
                pendingBackup = null
                isOverwriteArmed = false
                backupErrorMessage = context.getString(R.string.global_settings_backup_error_invalid)
            }
            is AppBackupParseResult.Success -> {
                backupErrorMessage = null
                isOverwriteArmed = false
                applyPrefsOnMerge = false
                pendingBackup = PendingBackupReview(
                    sourceLabel = sourceLabel,
                    payload = result.payload
                )
                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
            }
        }
    }

    val openBackupFileLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            val (displayName, content) = withContext(Dispatchers.IO) {
                val resolvedName = resolveBackupUriDisplayName(context, uri)
                val text = runCatching {
                    context.contentResolver.openInputStream(uri)?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }
                }.getOrNull()
                resolvedName to text
            }
            if (content == null) {
                pendingBackup = null
                isOverwriteArmed = false
                backupErrorMessage = context.getString(R.string.global_settings_backup_error_read_file)
            } else {
                handleParsedResult(
                    displayName ?: context.getString(R.string.global_settings_backup_source_file),
                    content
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
                    onClick = onRequestClose
                )
        )

        // 未縮放的目標空間量測容器：確保 TransformOrigin 錨點於整個縮放動畫期間保持絕對穩定、不飄移
        Box(
            modifier = Modifier
                .fillMaxSize()
                .windowInsetsPadding(WindowInsets.safeDrawing)
                .imePadding()
                .padding(horizontal = 12.dp, vertical = 10.dp),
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
                        // 固定頂部標題列
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(start = 16.dp, end = 14.dp, top = 14.dp, bottom = 12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                                modifier = Modifier.weight(1f)
                            ) {
                                Surface(
                                    shape = RoundedCornerShape(12.dp),
                                    color = colorScheme.primaryContainer,
                                    modifier = Modifier.size(36.dp)
                                ) {
                                    Box(contentAlignment = Alignment.Center) {
                                        Icon(
                                            imageVector = Icons.Rounded.Settings,
                                            contentDescription = null,
                                            tint = colorScheme.onPrimaryContainer,
                                            modifier = Modifier
                                                .size(20.dp)
                                                .graphicsLayer {
                                                    if (!isReducedMotion) {
                                                        rotationZ = (1f - openProgress.value.coerceIn(0f, 1f)) * -90f
                                                    }
                                                }
                                        )
                                    }
                                }
                                Column(verticalArrangement = Arrangement.spacedBy(1.dp)) {
                                    Text(
                                        text = stringResource(R.string.global_settings_title),
                                        style = MaterialTheme.typography.titleMedium,
                                        fontWeight = FontWeight.Bold,
                                        color = colorScheme.onSurface,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        text = stringResource(R.string.global_settings_subtitle),
                                        style = MaterialTheme.typography.labelSmall,
                                        color = colorScheme.onSurfaceVariant,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }

                            Spacer(modifier = Modifier.width(8.dp))

                            TactileIconButton(
                                onClick = {
                                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    onRequestClose()
                                },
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
                                onSelectLanguage = { lang ->
                                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    onSelectAppLanguage(lang)
                                }
                            )

                            // 卡片 2：全域標籤（自資訊卡設定面板遷移至此，沿用固定 6 格非滑動圖示列＋氣泡浮窗）
                            GlobalTagsSettingsCard(
                                tags = globalTagPool,
                                newTagName = newGlobalTagName,
                                onNewTagNameChange = { newGlobalTagName = it },
                                selectedIconKey = selectedGlobalIconKey,
                                onSelectIconKey = { selectedGlobalIconKey = it },
                                onCreateTag = { cleanName, iconKey ->
                                    onCreateGlobalTag(cleanName, iconKey)
                                    newGlobalTagName = ""
                                    keyboardController?.hide()
                                    focusManager.clearFocus()
                                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                },
                                onDeleteTag = onDeleteGlobalTag
                            )

                            // 卡片 3：設定與資料備份（SAF 檔案匯出匯入為主，另附剪貼簿複製與貼上）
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
                                onExportToFile = {
                                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    onExportBackupToFile()
                                },
                                onCopyJsonToClipboard = {
                                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    onCopyBackupJsonToClipboard()
                                },
                                onImportFromFile = {
                                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    openBackupFileLauncher.launch(arrayOf("application/json", "text/*", "*/*"))
                                },
                                onImportFromClipboard = {
                                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    val clipText = onReadClipboardText()
                                    handleParsedResult(
                                        context.getString(R.string.global_settings_backup_source_clipboard),
                                        clipText
                                    )
                                },
                                onToggleApplyPrefsOnMerge = { applyPrefsOnMerge = !applyPrefsOnMerge },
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
                                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    onApplyAppBackup(
                                        review.payload,
                                        false,
                                        applyPrefsOnMerge
                                    ) {
                                        isApplyingBackup = false
                                        pendingBackup = null
                                        backupErrorMessage = null
                                    }
                                },
                                onTapOverwrite = {
                                    val review = pendingBackup ?: return@AppBackupSettingsCard
                                    if (isApplyingBackup) return@AppBackupSettingsCard
                                    if (!isOverwriteArmed) {
                                        isOverwriteArmed = true
                                        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                    } else {
                                        isApplyingBackup = true
                                        isOverwriteArmed = false
                                        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                        onApplyAppBackup(
                                            review.payload,
                                            true,
                                            true
                                        ) {
                                            isApplyingBackup = false
                                            pendingBackup = null
                                            backupErrorMessage = null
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
    subtitle: String,
    badgeText: String? = null,
    modifier: Modifier = Modifier
) {
    val colorScheme = MaterialTheme.colorScheme
    Row(
        modifier = modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.weight(1f, fill = false)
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

        Spacer(modifier = Modifier.width(8.dp))

        Text(
            text = subtitle,
            style = MaterialTheme.typography.labelSmall,
            color = colorScheme.onSurfaceVariant.copy(alpha = 0.85f),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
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
                title = stringResource(R.string.global_settings_language_title),
                subtitle = stringResource(R.string.global_settings_language_subtitle)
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

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun GlobalTagsSettingsCard(
    tags: List<TagDefinition>,
    newTagName: String,
    onNewTagNameChange: (String) -> Unit,
    selectedIconKey: String,
    onSelectIconKey: (String) -> Unit,
    onCreateTag: (cleanName: String, iconKey: String) -> Unit,
    onDeleteTag: (TagDefinition) -> Unit
) {
    val colorScheme = MaterialTheme.colorScheme
    val haptic = LocalHapticFeedback.current
    val sanitizedName = TagCatalog.sanitizeTagName(newTagName)
    val canCreate = sanitizedName.isNotEmpty()

    val submit: () -> Unit = {
        if (canCreate) {
            onCreateTag(sanitizedName, selectedIconKey)
        }
    }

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
                badgeText = tags.size.toString(),
                subtitle = stringResource(R.string.info_settings_card_global_subtitle)
            )

            // 新增全域標籤輸入列
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Surface(
                    modifier = Modifier
                        .weight(1f)
                        .height(38.dp),
                    shape = RoundedCornerShape(14.dp),
                    color = colorScheme.surfaceContainerHighest,
                    border = BorderStroke(1.dp, colorScheme.outlineVariant)
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(horizontal = 12.dp),
                        contentAlignment = Alignment.CenterStart
                    ) {
                        if (newTagName.isEmpty()) {
                            Text(
                                text = stringResource(R.string.item_tags_new_global_placeholder),
                                style = MaterialTheme.typography.bodySmall,
                                color = colorScheme.onSurfaceVariant.copy(alpha = 0.72f),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        BasicTextField(
                            value = newTagName,
                            onValueChange = onNewTagNameChange,
                            singleLine = true,
                            textStyle = MaterialTheme.typography.bodySmall.copy(
                                color = colorScheme.onSurface,
                                fontWeight = FontWeight.Medium
                            ),
                            cursorBrush = SolidColor(colorScheme.primary),
                            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                            keyboardActions = KeyboardActions(onDone = { submit() }),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("global_settings_new_tag_input")
                        )
                    }
                }

                TactileButton(
                    onClick = submit,
                    enabled = canCreate,
                    shape = RoundedCornerShape(14.dp),
                    containerColor = colorScheme.primary,
                    contentColor = colorScheme.onPrimary,
                    disabledContainerColor = colorScheme.surfaceContainerHighest.copy(alpha = 0.45f),
                    disabledContentColor = colorScheme.onSurface.copy(alpha = 0.38f),
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 0.dp),
                    modifier = Modifier
                        .height(38.dp)
                        .testTag("global_settings_create_tag_button")
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Add,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(modifier = Modifier.width(3.dp))
                    Text(
                        text = stringResource(R.string.action_create),
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.Bold
                    )
                }
            }

            // 固定 6 格非滑動實心圖示選擇列＋第 6 格「⋯」氣泡浮窗格選取更多圖示
            LiquidFixedTagIconRow(
                scope = TagScope.GLOBAL,
                selectedKey = selectedIconKey,
                onSelectKey = { key ->
                    onSelectIconKey(key)
                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                },
                modifier = Modifier.fillMaxWidth()
            )

            // 現有全域標籤池
            if (tags.isEmpty()) {
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = colorScheme.surfaceContainer,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = stringResource(R.string.settings_global_tags_empty_hint),
                        style = MaterialTheme.typography.bodySmall,
                        color = colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 14.dp)
                    )
                }
            } else {
                FlowRow(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    tags.forEach { tagDef ->
                        Surface(
                            shape = RoundedCornerShape(50),
                            color = colorScheme.surfaceContainerHighest,
                            border = BorderStroke(1.dp, colorScheme.outlineVariant),
                            modifier = Modifier.testTag("global_settings_tag_chip_${tagDef.storageToken}")
                        ) {
                            Row(
                                modifier = Modifier.padding(
                                    start = 10.dp,
                                    end = 5.dp,
                                    top = 5.dp,
                                    bottom = 5.dp
                                ),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(
                                    imageVector = TagCatalog.resolveTagIcon(
                                        iconKey = tagDef.iconKey,
                                        scope = TagScope.GLOBAL
                                    ),
                                    contentDescription = null,
                                    tint = colorScheme.primary,
                                    modifier = Modifier.size(15.dp)
                                )
                                Spacer(modifier = Modifier.width(5.dp))
                                Text(
                                    text = tagDef.name,
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = FontWeight.SemiBold,
                                    color = colorScheme.onSurface,
                                    maxLines = 1
                                )
                                Spacer(modifier = Modifier.width(5.dp))
                                TactileIconButton(
                                    onClick = {
                                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                        onDeleteTag(tagDef)
                                    },
                                    modifier = Modifier
                                        .size(22.dp)
                                        .testTag("global_settings_delete_tag_${tagDef.storageToken}"),
                                    shape = CircleShape,
                                    containerColor = colorScheme.errorContainer.copy(alpha = 0.65f),
                                    contentColor = colorScheme.onErrorContainer
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.Close,
                                        contentDescription = stringResource(
                                            R.string.cd_delete_tag_from_pool,
                                            tagDef.name
                                        ),
                                        modifier = Modifier.size(12.dp)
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
                title = stringResource(R.string.global_settings_backup_title),
                subtitle = stringResource(R.string.global_settings_backup_subtitle)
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
                                    .clip(CircleShape)
                                    .clickable(role = Role.Button, onClick = onDismissError),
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
                                        .clip(CircleShape)
                                        .clickable(role = Role.Button, onClick = onCancelPendingBackup),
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
                                    if (backupPrefs.useDynamicColor) {
                                        R.string.global_settings_backup_pref_dynamic_on
                                    } else {
                                        R.string.global_settings_backup_pref_dynamic_off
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

private fun resolveBackupUriDisplayName(context: android.content.Context, uri: Uri): String? {
    return runCatching {
        context.contentResolver.query(
            uri,
            arrayOf(OpenableColumns.DISPLAY_NAME),
            null,
            null,
            null
        )?.use { cursor ->
            val idx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
            if (idx >= 0 && cursor.moveToFirst()) cursor.getString(idx) else null
        }
    }.getOrNull()?.takeIf { it.isNotBlank() }
}
