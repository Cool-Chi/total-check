package com.example.totalcheck.ui.main.infocard

import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.totalcheck.R
import com.example.totalcheck.data.preferences.ChecklistDisplayConfig
import kotlinx.coroutines.delay

@Composable
internal fun DisplayTextVisualSection(
    sectionTitle: String,
    previewContent: @Composable () -> Unit,
    content: @Composable () -> Unit
) {
    val colorScheme = MaterialTheme.colorScheme
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(14.dp),
        color = colorScheme.surfaceContainerLow,
        border = BorderStroke(1.dp, colorScheme.outlineVariant.copy(alpha = 0.42f))
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 7.dp, vertical = 6.dp),
            verticalArrangement = Arrangement.spacedBy(5.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = sectionTitle,
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false)
                )
                Spacer(modifier = Modifier.width(6.dp))
                previewContent()
            }
            content()
        }
    }
}

@Composable
internal fun CompactSettingsTextField(
    syncKey: Long,
    label: String,
    value: String,
    placeholder: String,
    maxLength: Int,
    onValueChange: (String) -> Unit,
    onTextInputFocusChanged: (Boolean) -> Unit = {},
    fieldTestTag: String,
    modifier: Modifier = Modifier
) {
    val colorScheme = MaterialTheme.colorScheme
    val focusManager = LocalFocusManager.current
    val keyboardController = LocalSoftwareKeyboardController.current

    var localText by remember(syncKey) { mutableStateOf(value) }
    var isFocused by remember(syncKey) { mutableStateOf(false) }
    var hasPendingLocalEdit by remember(syncKey) { mutableStateOf(false) }
    var lastObservedExternalValue by remember(syncKey) { mutableStateOf(value) }
    val currentOnTextInputFocusChanged by rememberUpdatedState(onTextInputFocusChanged)

    val flushHolder = remember(syncKey) {
        object {
            var onValueChange: (String) -> Unit = onValueChange
            var localText: String = value
            var externalValue: String = value
            var hasPendingEdit: Boolean = false
        }
    }
    flushHolder.onValueChange = onValueChange
    flushHolder.localText = localText
    flushHolder.externalValue = value
    flushHolder.hasPendingEdit = hasPendingLocalEdit

    DisposableEffect(syncKey) {
        onDispose {
            if (flushHolder.hasPendingEdit) {
                flushHolder.hasPendingEdit = false
                val flushed = flushHolder.localText.trim()
                if (flushed != flushHolder.externalValue) {
                    flushHolder.onValueChange(flushed)
                }
            }
            if (isFocused) {
                isFocused = false
                currentOnTextInputFocusChanged(false)
            }
        }
    }

    LaunchedEffect(syncKey, localText, hasPendingLocalEdit) {
        if (!hasPendingLocalEdit) return@LaunchedEffect
        delay(300L)
        if (hasPendingLocalEdit) {
            hasPendingLocalEdit = false
            flushHolder.hasPendingEdit = false
            if (localText != flushHolder.externalValue) {
                flushHolder.onValueChange(localText)
            }
        }
    }

    LaunchedEffect(value, isFocused) {
        val externalChanged = value != lastObservedExternalValue
        if (externalChanged) {
            lastObservedExternalValue = value
            if (localText != value) {
                // 外部主動變更（例如點擊語意範本或恢復預設）時立即同步並清除待送草稿
                hasPendingLocalEdit = false
                flushHolder.hasPendingEdit = false
                localText = value
            }
        } else if (!hasPendingLocalEdit && !isFocused && localText != value) {
            localText = value
        }
    }

    val borderColor by animateColorAsState(
        targetValue = if (isFocused) {
            colorScheme.primary
        } else {
            colorScheme.outlineVariant.copy(alpha = 0.72f)
        },
        label = "compactFieldBorder_$fieldTestTag"
    )

    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(12.dp),
        color = colorScheme.surfaceContainerHigh,
        border = BorderStroke(if (isFocused) 1.5.dp else 1.dp, borderColor)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 9.dp, vertical = 5.dp),
            verticalArrangement = Arrangement.spacedBy(1.dp)
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = if (isFocused) colorScheme.primary else colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    modifier = Modifier.weight(1f),
                    contentAlignment = Alignment.CenterStart
                ) {
                    if (localText.isEmpty()) {
                        Text(
                            text = placeholder,
                            style = MaterialTheme.typography.bodySmall,
                            color = colorScheme.onSurfaceVariant.copy(alpha = 0.56f),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    BasicTextField(
                        value = localText,
                        onValueChange = { raw ->
                            val clean = ChecklistDisplayConfig.sanitizeSingleLineInput(raw, maxLength)
                            if (clean != localText) {
                                localText = clean
                                hasPendingLocalEdit = true
                                flushHolder.localText = clean
                                flushHolder.hasPendingEdit = true
                            }
                        },
                        singleLine = true,
                        textStyle = MaterialTheme.typography.bodySmall.copy(
                            color = colorScheme.onSurface,
                            fontWeight = FontWeight.Medium
                        ),
                        cursorBrush = SolidColor(colorScheme.primary),
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                        keyboardActions = KeyboardActions(
                            onDone = {
                                keyboardController?.hide()
                                focusManager.clearFocus()
                            }
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .onFocusChanged { focusState ->
                                val nextFocused = focusState.isFocused
                                if (isFocused != nextFocused) {
                                    isFocused = nextFocused
                                    currentOnTextInputFocusChanged(nextFocused)
                                }
                                if (!nextFocused) {
                                    val trimmed = localText.trim()
                                    val hadPending = hasPendingLocalEdit
                                    hasPendingLocalEdit = false
                                    flushHolder.hasPendingEdit = false
                                    if (trimmed != localText) {
                                        localText = trimmed
                                        flushHolder.localText = trimmed
                                    }
                                    if (hadPending || trimmed != value) {
                                        onValueChange(trimmed)
                                    }
                                }
                            }
                            .testTag(fieldTestTag)
                    )
                }
                if (localText.isNotEmpty()) {
                    Spacer(modifier = Modifier.width(4.dp))
                    Box(
                        modifier = Modifier
                            .size(18.dp)
                            .clip(CircleShape)
                            .clickable(
                                role = Role.Button,
                                onClick = {
                                    hasPendingLocalEdit = false
                                    flushHolder.hasPendingEdit = false
                                    localText = ""
                                    flushHolder.localText = ""
                                    onValueChange("")
                                }
                            ),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Close,
                            contentDescription = stringResource(R.string.cd_clear_text),
                            tint = colorScheme.onSurfaceVariant.copy(alpha = 0.72f),
                            modifier = Modifier.size(12.dp)
                        )
                    }
                }
            }
        }
    }
}
