package com.example.rtmp.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.rtmp.R
import com.example.rtmp.StreamController
import com.example.rtmp.stream.StreamConfig
import com.example.rtmp.stream.StreamState

@Composable
internal fun ServerCard(
    config: StreamConfig,
    state: StreamState,
    streaming: Boolean,
    controller: StreamController,
) {
    SectionCard {
        SectionTitle(stringResource(R.string.section_server))
        val history by controller.endpointHistory.collectAsStateWithLifecycle()
        val focusManager = LocalFocusManager.current
        val keyboard = LocalSoftwareKeyboardController.current
        val density = LocalDensity.current
        val urlFocus = remember { FocusRequester() }
        var showKey by remember { mutableStateOf(false) }
        var showMenu by remember { mutableStateOf(false) }
        var urlFieldWidth by remember { mutableStateOf(0.dp) }
        // Writing a picked address has to leave the cursor after it, not before.
        var urlField by remember { mutableStateOf(TextFieldValue(config.serverUrl)) }
        fun fieldWithCursorAtEnd(text: String) = TextFieldValue(text, TextRange(text.length))
        LaunchedEffect(config.serverUrl) {
            if (config.serverUrl != urlField.text) {
                urlField = fieldWithCursorAtEnd(config.serverUrl)
            }
        }
        // Source and encoder settings are locked while live, the address included.
        val editable = !streaming
        LaunchedEffect(streaming) {
            if (streaming) showMenu = false
        }
        Box {
            OutlinedTextField(
                value = urlField,
                onValueChange = { value ->
                    urlField = value
                    controller.updateConfig { it.copy(serverUrl = value.text) }
                },
                label = { Text(stringResource(R.string.label_server_url)) },
                singleLine = true,
                enabled = editable,
                trailingIcon = if (editable) {
                    {
                        IconButton(onClick = { showMenu = true }) {
                            Icon(
                                Icons.Filled.ArrowDropDown,
                                contentDescription = stringResource(R.string.endpoint_history_show),
                            )
                        }
                    }
                } else {
                    null
                },
                modifier = Modifier
                    .fillMaxWidth()
                    .focusRequester(urlFocus)
                    .onSizeChanged { urlFieldWidth = with(density) { it.width.toDp() } },
            )
            DropdownMenu(
                expanded = showMenu,
                onDismissRequest = { showMenu = false },
                // Same width as the field it drops out of, so the rows line up with the input.
                modifier = if (urlFieldWidth > 0.dp) Modifier.width(urlFieldWidth) else Modifier,
            ) {
                // Always first: one tap gives the scheme without typing it.
                DropdownMenuItem(
                    text = { Text(StreamConfig.SCHEME) },
                    onClick = {
                        controller.applyScheme()
                        urlField = fieldWithCursorAtEnd(StreamConfig.SCHEME)
                        showMenu = false
                        // Straight into typing: the scheme is already there.
                        urlFocus.requestFocus()
                        keyboard?.show()
                    },
                )
                if (history.isNotEmpty()) {
                    HorizontalDivider()
                }
                for (endpoint in history) {
                    DropdownMenuItem(
                        text = {
                            Text(
                                endpoint.serverUrl,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        },
                        onClick = {
                            controller.applyEndpoint(endpoint)
                            showMenu = false
                            focusManager.clearFocus()
                        },
                        trailingIcon = {
                            IconButton(
                                onClick = { controller.removeEndpoint(endpoint.serverUrl) },
                            ) {
                                Icon(
                                    Icons.Filled.Close,
                                    contentDescription = stringResource(
                                        R.string.endpoint_history_remove,
                                    ),
                                    modifier = Modifier.size(18.dp),
                                )
                            }
                        },
                    )
                }
            }
        }
        Spacer(Modifier.height(8.dp))
        OutlinedTextField(
            value = config.streamKey,
            onValueChange = { value -> controller.updateConfig { it.copy(streamKey = value) } },
            label = { Text(stringResource(R.string.label_stream_key)) },
            singleLine = true,
            enabled = !streaming,
            visualTransformation = if (showKey) VisualTransformation.None
            else PasswordVisualTransformation(),
            trailingIcon = {
                IconButton(onClick = { showKey = !showKey }) {
                    Icon(
                        imageVector = if (showKey) Icons.Filled.Visibility
                        else Icons.Filled.VisibilityOff,
                        contentDescription = stringResource(
                            if (showKey) R.string.stream_key_hide else R.string.stream_key_show,
                        ),
                    )
                }
            },
            modifier = Modifier.fillMaxWidth(),
        )
        Spacer(Modifier.height(6.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                Modifier
                    .size(7.dp)
                    .clip(CircleShape)
                    .background(statusColor(state)),
            )
            Spacer(Modifier.width(8.dp))
            Text(
                statusText(state),
                style = MaterialTheme.typography.bodySmall,
                color = statusColor(state),
            )
        }
    }
}
