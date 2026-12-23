package com.noteflow.app.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Dns
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.noteflow.app.BuildConfig
import com.noteflow.app.R
import com.noteflow.app.ui.NoteFlowUiState
import com.noteflow.app.ui.components.*

@Composable
fun AuthScreen(
    state: NoteFlowUiState,
    onLogin: (String, String) -> Unit,
    onRegister: (String, String, String) -> Unit,
    onUpdateServer: (String) -> Unit
) {
    var isRegister by remember { mutableStateOf(false) }
    var identifier by remember { mutableStateOf("") }
    var username by remember { mutableStateOf("") }
    var email by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var showPassword by remember { mutableStateOf(false) }
    var editingServer by remember { mutableStateOf(false) }
    var serverDraft by remember(state.serverUrl) { mutableStateOf(state.serverUrl) }

    val scheme = MaterialTheme.colorScheme
    val primary = scheme.primary
    val canSubmit = !state.isLoading && password.length >= 6 &&
        (if (isRegister) username.isNotBlank() && email.isNotBlank() else identifier.isNotBlank())

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(scheme.background)
            .drawBehind {
                drawRect(Brush.radialGradient(listOf(primary.copy(alpha = 0.18f), Color.Transparent), center = Offset(size.width * 0.18f, size.height * 0.12f), radius = size.width * 0.9f))
                drawRect(Brush.radialGradient(listOf(Color(0x2914B8A6), Color.Transparent), center = Offset(size.width * 0.9f, size.height * 0.9f), radius = size.width * 0.9f))
            }
            .statusBarsPadding()
            .navigationBarsPadding()
            .imePadding(),
        contentAlignment = Alignment.Center
    ) {
        Column(
            modifier = Modifier
                .widthIn(max = 420.dp)
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 22.dp, vertical = 28.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Image(
                painter = painterResource(R.drawable.noteflow_logo),
                contentDescription = "NoteFlow",
                modifier = Modifier.size(80.dp).shadow(12.dp, RoundedCornerShape(16.dp), spotColor = primary)
            )
            Spacer(Modifier.height(16.dp))
            Text("NoteFlow", style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold)
            Spacer(Modifier.height(4.dp))
            Text(
                "Fast, private notes synced across iOS, Android & Web.",
                style = MaterialTheme.typography.bodyMedium,
                color = scheme.onSurfaceVariant,
                textAlign = TextAlign.Center
            )
            Spacer(Modifier.height(14.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                NfChip(text = state.serverUrl, icon = Icons.Rounded.Dns, onClick = { editingServer = !editingServer })
                Spacer(Modifier.width(2.dp))
                androidx.compose.material3.Icon(
                    Icons.Rounded.ExpandMore,
                    contentDescription = null,
                    tint = scheme.onSurfaceVariant,
                    modifier = Modifier.size(18.dp).rotate(if (editingServer) 180f else 0f)
                )
            }

            AnimatedVisibility(visible = editingServer, enter = expandVertically() + fadeIn(), exit = shrinkVertically() + fadeOut()) {
                Row(
                    modifier = Modifier
                        .padding(top = 12.dp)
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(NfRadius.lg))
                        .background(scheme.surfaceVariant)
                        .padding(10.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    NfTextField(
                        value = serverDraft,
                        onValueChange = { serverDraft = it },
                        placeholder = "https://notes.yourdomain.com",
                        modifier = Modifier.weight(1f),
                        height = 42.dp,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri)
                    )
                    NfButton(text = "Save", onClick = {
                        onUpdateServer(serverDraft)
                        editingServer = false
                    }, height = 42.dp)
                }
            }

            Spacer(Modifier.height(22.dp))
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(NfRadius.xl))
                    .background(scheme.surface)
                    .border(1.dp, scheme.outline, RoundedCornerShape(NfRadius.xl))
                    .padding(18.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                NfSegmented(
                    options = listOf(false to "Sign in", true to "Create account"),
                    selected = isRegister,
                    onSelect = { isRegister = it }
                )

                if (!isRegister) {
                    FieldLabel("Email or username")
                    NfTextField(value = identifier, onValueChange = { identifier = it }, placeholder = "you@example.com or username", modifier = Modifier.fillMaxWidth())
                } else {
                    FieldLabel("Username")
                    NfTextField(value = username, onValueChange = { username = it }, placeholder = "yourname", modifier = Modifier.fillMaxWidth())
                    FieldLabel("Email")
                    NfTextField(
                        value = email,
                        onValueChange = { email = it },
                        placeholder = "you@example.com",
                        modifier = Modifier.fillMaxWidth(),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email)
                    )
                }

                FieldLabel("Password")
                NfTextField(
                    value = password,
                    onValueChange = { password = it },
                    placeholder = "••••••••",
                    isPassword = !showPassword,
                    modifier = Modifier.fillMaxWidth(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                    trailing = {
                        NfIconButton(
                            icon = if (showPassword) Icons.Rounded.VisibilityOff else Icons.Rounded.Visibility,
                            contentDescription = if (showPassword) "Hide password" else "Show password",
                            onClick = { showPassword = !showPassword },
                            size = 36.dp
                        )
                    }
                )

                AnimatedVisibility(visible = !state.errorMessage.isNullOrBlank()) {
                    Text(
                        state.errorMessage.orEmpty(),
                        color = scheme.error,
                        style = MaterialTheme.typography.bodySmall,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(NfRadius.md))
                            .background(scheme.error.copy(alpha = 0.1f))
                            .padding(10.dp)
                    )
                }

                NfButton(
                    text = if (isRegister) "Create account" else "Sign in",
                    onClick = {
                        if (isRegister) onRegister(username, email, password) else onLogin(identifier, password)
                    },
                    enabled = canSubmit,
                    loading = state.isLoading,
                    modifier = Modifier.fillMaxWidth(),
                    height = 46.dp
                )
            }

            Spacer(Modifier.height(16.dp))
            Text("NoteFlow v${BuildConfig.VERSION_NAME}", style = MaterialTheme.typography.bodySmall, color = scheme.onSurfaceVariant)
        }
    }
}

@Composable
internal fun FieldLabel(text: String) {
    Text(
        text,
        style = MaterialTheme.typography.labelMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(bottom = 0.dp)
    )
}
