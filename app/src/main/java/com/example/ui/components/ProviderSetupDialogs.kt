package com.example.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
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
import com.example.ai.ProviderHealth
import com.example.ai.ProviderId
import com.example.core.security.KeySourceStatus
import com.example.core.security.SecretProviderKey
import com.example.ui.theme.LocalAioVisualTokens

/**
 * Unified provider setup modal supporting:
 * - Gemini (Firebase AI Logic with App Check + Direct REST BYOK via AI Studio `AIza...` or Vertex AI Express `AQ...`)
 * - Pollinations (Zero-key public text & Flux image gateway — never borrows another provider's key)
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
        shape = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp)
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
                IconButton(onClick = onDismiss) {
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
                            text = "Personal Gemini API Key",
                            style = MaterialTheme.typography.titleSmall,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            text = "Uses Firebase AI Logic when available, or connects directly over REST with a Google AI Studio key (AIza…) or Vertex AI Express key (AQ.…). Stored on-device in your AES-256-GCM vault.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    ProviderId.POLLINATIONS -> {
                        Text(
                            text = "Keyless Public Gateway + Optional Token",
                            style = MaterialTheme.typography.titleSmall,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            text = "Pollinations works out of the box with zero API key. Optionally save a personal Pollinations token in your AES-256-GCM vault for higher throughput tiers — AIO respects endpoint cooldowns and never shares credentials with other providers.",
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
                        shape = RoundedCornerShape(14.dp),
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
                                    "No API key needed. Tap Refresh Models to sync the latest public Pollinations roster."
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
                            IconButton(onClick = { revealKey = !revealKey }) {
                                Icon(
                                    imageVector = if (revealKey) Icons.Outlined.VisibilityOff else Icons.Outlined.Visibility,
                                    contentDescription = "Toggle key visibility"
                                )
                            }
                        },
                        shape = RoundedCornerShape(14.dp),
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
                            modifier = Modifier
                                .weight(1f)
                                .testTag("provider_setup_save_btn")
                        ) {
                            Text("Save Key")
                        }
                        if (keyStatus?.isConfigured == true) {
                            OutlinedButton(
                                onClick = { onClearApiKey(secretKey) },
                                modifier = Modifier.testTag("provider_setup_clear_btn")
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
                TextButton(onClick = onRefreshCatalog) {
                    Icon(Icons.Outlined.Refresh, null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.size(4.dp))
                    Text("Refresh Models")
                }
                TextButton(onClick = onDismiss) {
                    Text("Done")
                }
            }
        }
    }
}
