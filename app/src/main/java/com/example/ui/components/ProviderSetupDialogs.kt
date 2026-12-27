package com.example.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Shield
import androidx.compose.material.icons.outlined.Visibility
import androidx.compose.material.icons.outlined.VisibilityOff
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.material.icons.automirrored.outlined.Login
import androidx.compose.ui.platform.LocalContext
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.material3.CircularProgressIndicator
import androidx.credentials.CredentialManager
import com.example.core.security.onGoogleSignInClicked
import com.example.core.security.safeCurrentFirebaseUser
import androidx.compose.runtime.rememberCoroutineScope
import com.example.ai.ProviderHealth
import com.example.ai.ProviderId
import com.example.core.security.KeySourceStatus
import com.example.core.security.SecretProviderKey
import com.example.ui.theme.LocalAioVisualTokens

/**
 * Unified provider setup modal supporting:
 * - Gemini (Firebase AI Logic with App Check + Direct REST BYOK via AI Studio `AIza...` or Vertex AI Express `AQ...`)
 * - Pollinations (Optional Flux image generation fallback — text models removed)
 * - OpenRouter / Groq / Cerebras / Cloudflare / DeepSeek / xAI / Anthropic / OpenAI (AES-256 Encrypted Vault key setup)
 */
internal fun secretKeyForProvider(providerId: ProviderId): SecretProviderKey? = when (providerId) {
    ProviderId.GEMINI -> SecretProviderKey.GEMINI
    ProviderId.POLLINATIONS -> SecretProviderKey.POLLINATIONS
    ProviderId.OPENROUTER -> SecretProviderKey.OPENROUTER
    ProviderId.GROQ -> SecretProviderKey.GROQ
    ProviderId.CEREBRAS -> SecretProviderKey.CEREBRAS
    ProviderId.CLOUDFLARE -> SecretProviderKey.CLOUDFLARE
    ProviderId.DEEPSEEK -> SecretProviderKey.DEEPSEEK
    ProviderId.XAI -> SecretProviderKey.XAI
    ProviderId.ANTHROPIC -> SecretProviderKey.ANTHROPIC
    ProviderId.OPENAI -> SecretProviderKey.OPENAI
    ProviderId.CUSTOM -> null
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ProviderSetupSheet(
    providerId: ProviderId,
    health: ProviderHealth?,
    keyStatuses: List<KeySourceStatus>,
    onSaveApiKey: (SecretProviderKey, String) -> Unit,
    onClearApiKey: (SecretProviderKey) -> Unit,
    onRefreshCatalog: () -> Unit,
    onDismiss: () -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val tokens = LocalAioVisualTokens.current

    val secretKey: SecretProviderKey? = remember(providerId) { secretKeyForProvider(providerId) }
    val keyStatus = secretKey?.let { sk -> keyStatuses.firstOrNull { it.providerKey == sk } }

    var inputKey by remember(providerId) { mutableStateOf("") }
    var revealKey by remember { mutableStateOf(false) }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.surface,
        contentColor = MaterialTheme.colorScheme.onSurface,
        shape = RoundedCornerShape(topStart = 20.dp, topEnd = 20.dp)
    ) {
        SyncSheetSystemBars(isDark = tokens.isDark)
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .navigationBarsPadding()
                .padding(horizontal = 20.dp)
                .padding(bottom = 26.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    Surface(
                        color = MaterialTheme.colorScheme.primaryContainer,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.size(42.dp)
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            ProviderEmblemIcon(
                                providerId = providerId.id,
                                tint = MaterialTheme.colorScheme.onPrimaryContainer,
                                accent = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(22.dp)
                            )
                        }
                    }
                    Column {
                        Text(
                            text = "Setup ${providerId.displayName}",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            text = providerId.authDescription,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
                IconButton(onClick = onDismiss, modifier = Modifier.size(48.dp)) {
                    Icon(
                        imageVector = Icons.Outlined.Close,
                        contentDescription = "Close setup",
                        tint = MaterialTheme.colorScheme.onSurface
                    )
                }
            }

            StudioCard(highlighted = health?.configured == true) {
                Column(
                    modifier = Modifier.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.CheckCircle,
                            contentDescription = null,
                            tint = if (health?.configured == true) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(18.dp)
                        )
                        Text(
                            text = if (health?.configured == true) "Connected" else "Setup Required",
                            style = MaterialTheme.typography.labelLarge,
                            color = if (health?.configured == true) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface
                        )
                    }
                    Text(
                        text = health?.statusMessage ?: "Checking provider state...",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                when (providerId) {
                    ProviderId.GEMINI -> {
                        Text(
                            text = "Google Sign-In, Firebase AI & Free AI Studio Key",
                            style = MaterialTheme.typography.titleSmall,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            text = "Use Firebase AI with Google Sign-In, OR paste a free Google AI Studio key (AIza…) below so Gemini 4 Vision, Chat & Creations never depend on device Play Integrity tokens.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )

                        val context = LocalContext.current
                        val scope = rememberCoroutineScope()
                        val credentialManager = remember { CredentialManager.create(context) }
                        val currentUser = remember { safeCurrentFirebaseUser(context) }
                        var signInError by remember { mutableStateOf<String?>(null) }
                        var isSigningIn by remember { mutableStateOf(false) }

                        Row(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            OutlinedButton(
                                onClick = {
                                    val intent = android.content.Intent(
                                        android.content.Intent.ACTION_VIEW,
                                        android.net.Uri.parse("https://aistudio.google.com/apikey")
                                    ).addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)
                                    runCatching { context.startActivity(intent) }
                                },
                                shape = RoundedCornerShape(12.dp),
                                modifier = Modifier
                                    .heightIn(min = 48.dp)
                                    .testTag("provider_gemini_get_free_key_btn")
                            ) {
                                Text("Get Free AI Studio Key")
                            }
                        }

                        if (currentUser == null) {
                            Spacer(Modifier.height(4.dp))
                            Button(
                                onClick = {
                                    signInError = null
                                    isSigningIn = true
                                    onGoogleSignInClicked(
                                        context = context,
                                        credentialManager = credentialManager,
                                        scope = scope,
                                        onAuthSuccess = {
                                            isSigningIn = false
                                            onRefreshCatalog()
                                        },
                                        onAuthError = { err ->
                                            isSigningIn = false
                                            signInError = err
                                        },
                                        onAuthCancelled = {
                                            isSigningIn = false
                                        }
                                    )
                                },
                                enabled = !isSigningIn,
                                shape = RoundedCornerShape(12.dp),
                                modifier = Modifier
                                    .heightIn(min = 48.dp)
                                    .testTag("provider_google_signin_btn")
                            ) {
                                if (isSigningIn) {
                                    CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp)
                                } else {
                                    Icon(Icons.AutoMirrored.Outlined.Login, null, Modifier.size(18.dp))
                                }
                                Spacer(Modifier.width(6.dp))
                                Text(if (isSigningIn) "Signing in…" else "Sign in with Google")
                            }
                            signInError?.let {
                                Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
                            }
                        } else {
                            Text(
                                text = "Signed in as ${currentUser.email ?: currentUser.displayName ?: currentUser.uid}",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.primary,
                                fontWeight = FontWeight.Medium
                            )
                        }
                    }
                    ProviderId.POLLINATIONS -> {
                        Text(
                            text = "Optional Flux Image Fallback",
                            style = MaterialTheme.typography.titleSmall,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            text = "Pollinations text models have been removed. It is used solely as an optional Flux image-generation fallback with zero key required, or you can store an optional personal token in your AES-256-GCM vault.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    else -> {
                        Text(
                            text = "API Key (${secretKey?.envVarName.orEmpty()})",
                            style = MaterialTheme.typography.titleSmall,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            text = when (providerId) {
                                ProviderId.OPENROUTER -> "Get a free key at openrouter.ai/keys. Unlocks hosted & :free models."
                                ProviderId.GROQ -> "Get a free-tier key at console.groq.com/keys for instant Llama 3.3 70B & Qwen inference."
                                ProviderId.CEREBRAS -> "Get a free-tier key at cloud.cerebras.ai for high-speed Llama & Qwen inference."
                                ProviderId.CLOUDFLARE -> "Enter ACCOUNT_ID:API_TOKEN from dash.cloudflare.com (10,000 free daily Workers AI neurons)."
                                ProviderId.DEEPSEEK -> "Get a key at platform.deepseek.com for DeepSeek Chat & Reasoner."
                                ProviderId.XAI -> "Get an xAI API key at console.x.ai for Grok models."
                                ProviderId.ANTHROPIC -> "Get an Anthropic key at console.anthropic.com."
                                ProviderId.OPENAI -> "Get an OpenAI API key at platform.openai.com (unlocks Whisper STT & TTS-1 voices too)."
                                else -> "Stored locally using Android Keystore AES-256-GCM."
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }

                if (secretKey == null) {
                    Surface(
                        color = MaterialTheme.colorScheme.surfaceContainerLow,
                        contentColor = MaterialTheme.colorScheme.onSurface,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier.padding(14.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.Shield,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(18.dp)
                            )
                            Text(
                                text = if (providerId == ProviderId.CUSTOM) {
                                    "Custom OpenAI-compatible endpoints are managed directly in Settings."
                                } else {
                                    "No API key needed for optional Flux image fallback."
                                },
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                } else {
                    if (keyStatus?.isConfigured == true) {
                        Text(
                            text = "Saved credential: ${keyStatus.maskedPreview} (${keyStatus.sourceLabel})",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.primary
                        )
                    }

                    OutlinedTextField(
                        value = inputKey,
                        onValueChange = { inputKey = it },
                        label = {
                            Text(
                                if (keyStatus?.isConfigured == true) "Replace key" else "Paste API key"
                            )
                        },
                        singleLine = true,
                        visualTransformation = if (revealKey) VisualTransformation.None else PasswordVisualTransformation(),
                        trailingIcon = {
                            IconButton(onClick = { revealKey = !revealKey }, modifier = Modifier.size(48.dp)) {
                                Icon(
                                    imageVector = if (revealKey) Icons.Outlined.VisibilityOff else Icons.Outlined.Visibility,
                                    contentDescription = "Toggle key visibility"
                                )
                            }
                        },
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("provider_setup_key_input")
                    )

                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        Button(
                            onClick = {
                                if (inputKey.isNotBlank()) {
                                    onSaveApiKey(secretKey, inputKey.trim())
                                    inputKey = ""
                                }
                            },
                            enabled = inputKey.isNotBlank(),
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 48.dp)
                                .testTag("provider_setup_save_btn")
                        ) {
                            Text("Save Key")
                        }
                        if (keyStatus?.isConfigured == true) {
                            OutlinedButton(
                                onClick = { onClearApiKey(secretKey) },
                                shape = RoundedCornerShape(12.dp),
                                modifier = Modifier
                                    .heightIn(min = 48.dp)
                                    .testTag("provider_setup_clear_btn")
                            ) {
                                Text("Clear")
                            }
                        }
                    }
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.End
            ) {
                TextButton(
                    onClick = onRefreshCatalog,
                    modifier = Modifier.heightIn(min = 48.dp)
                ) {
                    Icon(Icons.Outlined.Refresh, null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.size(4.dp))
                    Text("Refresh Models")
                }
                TextButton(
                    onClick = onDismiss,
                    modifier = Modifier.heightIn(min = 48.dp)
                ) {
                    Text("Done")
                }
            }
        }
    }
}
