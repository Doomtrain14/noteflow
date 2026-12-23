package com.noteflow.app.ui.components

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Cloud
import androidx.compose.material.icons.rounded.Dns
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExposedDropdownMenuBox
import androidx.compose.material3.ExposedDropdownMenuDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MenuAnchorType
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.unit.dp
import com.noteflow.app.data.ServerMode
import com.noteflow.app.data.ServerConfig
import com.noteflow.app.ui.ServerCheckResult
import com.noteflow.app.ui.theme.NoteFlowColors

/** NoteFlow Cloud / Use self-hosted select field (Material exposed dropdown anchored to the field). */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ServerModeDropdown(
    mode: ServerMode,
    onSelect: (ServerMode) -> Unit,
    modifier: Modifier = Modifier,
    label: String = "Server"
) {
    var expanded by remember { mutableStateOf(false) }
    val focusManager = LocalFocusManager.current
    ExposedDropdownMenuBox(expanded = expanded, onExpandedChange = { expanded = it }, modifier = modifier) {
        OutlinedTextField(
            value = if (mode == ServerMode.CLOUD) ServerConfig.CLOUD_LABEL else ServerConfig.SELF_HOSTED_LABEL,
            onValueChange = {},
            readOnly = true,
            singleLine = true,
            label = { Text(label) },
            leadingIcon = {
                Icon(
                    if (mode == ServerMode.CLOUD) Icons.Rounded.Cloud else Icons.Rounded.Dns,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary
                )
            },
            trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = expanded) },
            shape = NfFieldShape,
            colors = nfOutlinedFieldColors(),
            modifier = Modifier
                .fillMaxWidth()
                .menuAnchor(MenuAnchorType.PrimaryNotEditable)
        )
        ExposedDropdownMenu(
            expanded = expanded,
            onDismissRequest = {
                expanded = false
                focusManager.clearFocus()
            },
            shape = RoundedCornerShape(NfRadius.field),
            containerColor = MaterialTheme.colorScheme.surfaceContainer,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
            shadowElevation = 8.dp
        ) {
            NfMenuItem(ServerConfig.CLOUD_LABEL, selected = mode == ServerMode.CLOUD, icon = Icons.Rounded.Cloud, onClick = {
                expanded = false
                focusManager.clearFocus()
                onSelect(ServerMode.CLOUD)
            })
            NfMenuItem(ServerConfig.SELF_HOSTED_LABEL, selected = mode == ServerMode.CUSTOM, icon = Icons.Rounded.Dns, onClick = {
                expanded = false
                focusManager.clearFocus()
                onSelect(ServerMode.CUSTOM)
            })
        }
    }
}

/** "Checking…" spinner, then the health-check result. */
@Composable
fun ServerCheckStatus(isChecking: Boolean, result: ServerCheckResult?, modifier: Modifier = Modifier) {
    AnimatedContent(
        targetState = if (isChecking) null else result,
        transitionSpec = { fadeIn() togetherWith fadeOut() },
        modifier = modifier,
        label = "serverCheck"
    ) { shown ->
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            when {
                isChecking && shown == null -> {
                    CircularProgressIndicator(modifier = Modifier.size(14.dp), strokeWidth = 2.dp)
                    Text("Checking server…", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                shown != null -> {
                    val color = if (shown.ok) NoteFlowColors.SuccessGreen else MaterialTheme.colorScheme.error
                    Icon(if (shown.ok) Icons.Rounded.CheckCircle else Icons.Rounded.ErrorOutline, contentDescription = null, tint = color, modifier = Modifier.size(16.dp))
                    Text(shown.message, style = MaterialTheme.typography.bodySmall, color = color)
                }
            }
        }
    }
}
