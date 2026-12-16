package com.example.totalcheck.ui.main.input

import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.totalcheck.R
import com.example.totalcheck.data.preferences.ChecklistDisplayConfig
import com.example.totalcheck.ui.main.tactile.TactileIconButton

@Composable
internal fun RowScope.QuickInputPlaceholderEditor(
    placeholderDraft: TextFieldValue,
    onDraftChange: (TextFieldValue) -> Unit,
    placeholderFocusRequester: FocusRequester,
    onInputFocused: () -> Unit,
    onCommit: () -> Unit,
    onCancel: () -> Unit,
) {
    val colorScheme = MaterialTheme.colorScheme

    OutlinedTextField(
        value = placeholderDraft,
        onValueChange = { next ->
            val sanitized = ChecklistDisplayConfig.sanitizeSingleLineInput(
                raw = next.text,
                maxLength = ChecklistDisplayConfig.MAX_PLACEHOLDER_LEN
            )
            onDraftChange(
                if (sanitized == next.text) {
                    next
                } else {
                    next.copy(
                        text = sanitized,
                        selection = TextRange(
                            next.selection.start.coerceAtMost(sanitized.length),
                            next.selection.end.coerceAtMost(sanitized.length)
                        )
                    )
                }
            )
        },
        modifier = Modifier
            .weight(1f)
            .focusRequester(placeholderFocusRequester)
            .onFocusChanged { if (it.isFocused) onInputFocused() }
            .testTag("quick_input_placeholder_edit_field"),
        leadingIcon = {
            Surface(
                shape = RoundedCornerShape(8.dp),
                color = colorScheme.tertiaryContainer,
                modifier = Modifier.padding(start = 6.dp)
            ) {
                Text(
                    text = stringResource(R.string.quick_input_edit_placeholder_badge),
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.Bold,
                    color = colorScheme.onTertiaryContainer,
                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 3.dp)
                )
            }
        },
        trailingIcon = if (placeholderDraft.text.isNotEmpty()) {
            {
                TactileIconButton(
                    onClick = { onDraftChange(TextFieldValue("")) },
                    modifier = Modifier
                        .size(34.dp)
                        .testTag("clear_quick_input_placeholder_button"),
                    shape = CircleShape,
                    contentColor = colorScheme.onSurfaceVariant
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Close,
                        contentDescription = stringResource(R.string.cd_clear_text),
                        modifier = Modifier.size(16.dp)
                    )
                }
            }
        } else {
            null
        },
        placeholder = {
            Text(
                text = stringResource(R.string.quick_input_edit_placeholder_hint),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        },
        singleLine = true,
        shape = RoundedCornerShape(16.dp),
        colors = OutlinedTextFieldDefaults.colors(
            focusedContainerColor = colorScheme.surfaceContainerHigh,
            unfocusedContainerColor = colorScheme.surfaceContainerHigh,
            focusedBorderColor = colorScheme.tertiary,
            unfocusedBorderColor = colorScheme.tertiary.copy(alpha = 0.72f)
        ),
        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
        keyboardActions = KeyboardActions(onDone = { onCommit() })
    )
    Spacer(modifier = Modifier.width(8.dp))
    TactileIconButton(
        onClick = onCommit,
        modifier = Modifier
            .size(44.dp)
            .testTag("save_quick_input_placeholder_button"),
        containerColor = colorScheme.tertiary,
        contentColor = colorScheme.onTertiary
    ) {
        Icon(
            imageVector = Icons.Rounded.Check,
            contentDescription = stringResource(R.string.cd_save_quick_input_placeholder),
            modifier = Modifier.size(20.dp)
        )
    }
    Spacer(modifier = Modifier.width(6.dp))
    TactileIconButton(
        onClick = onCancel,
        modifier = Modifier
            .size(44.dp)
            .testTag("cancel_quick_input_placeholder_button"),
        containerColor = colorScheme.surfaceContainerHighest,
        contentColor = colorScheme.onSurfaceVariant
    ) {
        Icon(
            imageVector = Icons.Rounded.Close,
            contentDescription = stringResource(R.string.cd_cancel_quick_input_placeholder),
            modifier = Modifier.size(20.dp)
        )
    }
}
