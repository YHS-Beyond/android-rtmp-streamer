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
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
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
        var showKey by remember { mutableStateOf(false) }
        OutlinedTextField(
            value = config.serverUrl,
            onValueChange = { value -> controller.updateConfig { it.copy(serverUrl = value) } },
            label = { Text(stringResource(R.string.label_server_url)) },
            singleLine = true,
            enabled = !streaming,
            modifier = Modifier.fillMaxWidth(),
        )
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
