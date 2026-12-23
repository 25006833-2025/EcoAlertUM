package com.ecoalertum.android.assistant

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel

@Composable
fun AssistantScreen(
    modifier: Modifier = Modifier,
    alertId: String? = null,
    viewModel: AssistantViewModel = viewModel(),
) {
    val state by viewModel.uiState
        .collectAsStateWithLifecycle()

    val configuration = LocalConfiguration.current

    val language =
        if (configuration.locales[0].language == "ms") {
            "ms"
        } else {
            "en"
        }

    val isMalay = language == "ms"

    val listState = rememberLazyListState()

    LaunchedEffect(alertId, language) {
        viewModel.initialize(alertId, language)
    }

    LaunchedEffect(
        state.messages.size,
        state.isLoading,
    ) {
        val itemCount = state.messages.size +
                if (state.isLoading) 1 else 0

        if (itemCount > 0) {
            listState.animateScrollToItem(itemCount - 1)
        }
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .imePadding()
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(
                text = if (isMalay) {
                    "Pembantu AI"
                } else {
                    "AI Assistant"
                },
                style = MaterialTheme.typography.headlineSmall,
            )

            TextButton(
                onClick = viewModel::clearConversation,
                enabled = state.messages.isNotEmpty(),
            ) {
                Text(
                    if (isMalay) {
                        "Kosongkan"
                    } else {
                        "Clear chat"
                    }
                )
            }
        }

        Card(
            modifier = Modifier.fillMaxWidth(),
        ) {
            Text(
                text = if (alertId != null) {
                    if (isMalay) {
                        "Konteks: Amaran bahaya terpilih"
                    } else {
                        "Context: Selected hazard alert"
                    }
                } else {
                    if (isMalay) {
                        "Konteks: Keselamatan kampus UM"
                    } else {
                        "Context: UM campus safety"
                    }
                },
                modifier = Modifier.padding(12.dp),
                style = MaterialTheme.typography.bodyMedium,
            )
        }

        if (
            state.messages.isEmpty() &&
            !state.isLoading
        ) {
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth(),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = if (isMalay) {
                        "Tanya tentang amaran bahaya, " +
                                "cuaca dan keselamatan kampus."
                    } else {
                        "Ask about hazard alerts, weather " +
                                "and campus safety."
                    },
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme
                        .onSurfaceVariant,
                )
            }
        } else {
            LazyColumn(
                modifier = Modifier.weight(1f),
                state = listState,
                verticalArrangement =
                    Arrangement.spacedBy(12.dp),
            ) {
                items(state.messages) { message ->
                    AssistantMessageBubble(
                        message = message,
                        isMalay = isMalay,
                    )
                }

                if (state.isLoading) {
                    item {
                        Row(
                            verticalAlignment =
                                Alignment.CenterVertically,
                            horizontalArrangement =
                                Arrangement.spacedBy(8.dp),
                        ) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(20.dp),
                                strokeWidth = 2.dp,
                            )

                            Text(
                                if (isMalay) {
                                    "Menjana respons..."
                                } else {
                                    "Generating response..."
                                }
                            )
                        }
                    }
                }
            }
        }

        state.error?.let { error ->
            Text(
                text = error,
                color = MaterialTheme.colorScheme.error,
                style = MaterialTheme.typography.bodySmall,
            )
        }

        // Debug and userTest builds: the real error code, so testers can screenshot it.
        state.errorDetail?.let { detail ->
            Text(
                text = detail,
                color = MaterialTheme.colorScheme.error,
                style = MaterialTheme.typography.labelSmall,
            )
        }

        if (!state.isLoading) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement =
                    Arrangement.spacedBy(8.dp),
            ) {
                OutlinedButton(
                    modifier = Modifier.weight(1f),
                    onClick = {
                        viewModel.sendMessage(
                            if (isMalay) {
                                "Apakah nombor kecemasan?"
                            } else {
                                "What are the emergency contacts?"
                            }
                        )
                    },
                ) {
                    Text(
                        if (isMalay) {
                            "Kenalan kecemasan"
                        } else {
                            "Emergency contacts"
                        }
                    )
                }

                OutlinedButton(
                    modifier = Modifier.weight(1f),
                    onClick = {
                        viewModel.sendMessage(
                            if (alertId != null) {
                                if (isMalay) {
                                    "Bilakah amaran ini tamat?"
                                } else {
                                    "When does this alert end?"
                                }
                            } else {
                                if (isMalay) {
                                    "Apakah keadaan bahaya terkini?"
                                } else {
                                    "What are the latest hazards?"
                                }
                            }
                        )
                    },
                ) {
                    Text(
                        if (alertId != null) {
                            if (isMalay) {
                                "Bila tamat?"
                            } else {
                                "When does it end?"
                            }
                        } else {
                            if (isMalay) {
                                "Bahaya terkini"
                            } else {
                                "Latest hazards"
                            }
                        }
                    )
                }
            }
        }

        HorizontalDivider()

        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement =
                Arrangement.spacedBy(8.dp),
        ) {
            OutlinedTextField(
                value = state.input,
                onValueChange = viewModel::updateInput,
                modifier = Modifier.weight(1f),
                placeholder = {
                    Text(
                        if (isMalay) {
                            "Tanya tentang keselamatan..."
                        } else {
                            "Ask about campus safety..."
                        }
                    )
                },
                maxLines = 4,
                enabled = !state.isLoading,
            )

            Button(
                onClick = {
                    viewModel.sendMessage()
                },
                enabled = state.input.isNotBlank() &&
                        !state.isLoading,
            ) {
                Text(
                    if (isMalay) "Hantar" else "Send"
                )
            }
        }
    }
}

@Composable
private fun AssistantMessageBubble(
    message: AssistantChatMessage,
    isMalay: Boolean,
) {
    val isUser = message.role == "user"

    Box(
        modifier = Modifier.fillMaxWidth(),
        contentAlignment = if (isUser) {
            Alignment.CenterEnd
        } else {
            Alignment.CenterStart
        },
    ) {
        Card(
            modifier = Modifier.fillMaxWidth(
                if (isUser) 0.85f else 0.95f
            ),
            colors = CardDefaults.cardColors(
                containerColor = if (isUser) {
                    MaterialTheme.colorScheme.primaryContainer
                } else {
                    MaterialTheme.colorScheme.surfaceVariant
                }
            ),
        ) {
            Column(
                modifier = Modifier.padding(12.dp),
                verticalArrangement =
                    Arrangement.spacedBy(8.dp),
            ) {
                Text(
                    text = if (isUser) {
                        if (isMalay) "Anda" else "You"
                    } else {
                        "EcoAlert UM Assistant"
                    },
                    style = MaterialTheme.typography.labelMedium,
                )

                if (message.status == "fallback") {
                    Text(
                        text = if (isMalay) {
                            "Panduan terhad"
                        } else {
                            "Limited guidance"
                        },
                        color = MaterialTheme.colorScheme.error,
                        style = MaterialTheme.typography.labelMedium,
                    )
                }

                if (message.status == "declined") {
                    Text(
                        text = if (isMalay) {
                            "Di luar skop"
                        } else {
                            "Outside assistant scope"
                        },
                        style = MaterialTheme.typography.labelMedium,
                    )
                }

                Text(
                    text = message.content,
                    style = MaterialTheme.typography.bodyMedium,
                )

                if (message.steps.isNotEmpty()) {
                    Text(
                        text = if (isMalay) {
                            "Langkah keselamatan"
                        } else {
                            "What to do now"
                        },
                        style = MaterialTheme.typography.titleSmall,
                    )

                    message.steps.forEachIndexed { index, step ->
                        Text("${index + 1}. $step")
                    }
                }

                if (message.sources.isNotEmpty()) {
                    HorizontalDivider()

                    Text(
                        text = if (isMalay) {
                            "Sumber konteks tersedia"
                        } else {
                            "Available context sources"
                        },
                        style = MaterialTheme.typography.titleSmall,
                    )

                    message.sources.forEach { source ->
                        Text(
                            text = source,
                            style = MaterialTheme.typography.bodySmall,
                        )
                    }
                }
            }
        }
    }
}