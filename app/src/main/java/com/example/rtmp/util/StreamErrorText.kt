package com.example.rtmp.util

import android.content.Context
import androidx.annotation.StringRes
import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import com.example.rtmp.R
import com.example.rtmp.stream.StreamError

@StringRes
private fun StreamError.staticRes(): Int? = when (this) {
    is StreamError.Config -> null
    StreamError.ScreenNeedsProjection -> R.string.error_screen_needs_projection
    StreamError.VideoEncoderFailed -> R.string.error_video_encoder
    StreamError.AudioEncoderFailed -> R.string.error_audio_encoder
    StreamError.PrepareFailed -> R.string.error_prepare
    StreamError.StartFailed -> R.string.error_start
    StreamError.AuthFailed -> R.string.error_auth
    StreamError.ProjectionStopped -> R.string.error_projection_stopped
    is StreamError.Connection -> R.string.error_connection
    is StreamError.SourceSwitch -> R.string.error_source_switch
    is StreamError.AudioSwitch -> R.string.error_audio_switch
}

/** Non-composable variant for services and the activity. */
fun StreamError.text(context: Context): String = when (this) {
    is StreamError.Config -> context.getString(reason.messageRes())
    is StreamError.Connection -> context.getString(R.string.error_connection, reason)
    is StreamError.SourceSwitch -> reasonString(
        context,
        reason,
        R.string.error_source_switch,
        R.string.error_source_switch_reason,
    )

    is StreamError.AudioSwitch -> reasonString(
        context,
        reason,
        R.string.error_audio_switch,
        R.string.error_audio_switch_reason,
    )

    else -> context.getString(requireNotNull(staticRes()))
}

@Composable
fun StreamError.text(): String = when (this) {
    is StreamError.Config -> stringResource(reason.messageRes())
    is StreamError.Connection -> stringResource(R.string.error_connection, reason)
    is StreamError.SourceSwitch -> if (reason.isNullOrBlank()) {
        stringResource(R.string.error_source_switch)
    } else {
        stringResource(R.string.error_source_switch_reason, reason)
    }

    is StreamError.AudioSwitch -> if (reason.isNullOrBlank()) {
        stringResource(R.string.error_audio_switch)
    } else {
        stringResource(R.string.error_audio_switch_reason, reason)
    }

    else -> stringResource(requireNotNull(staticRes()))
}

private fun reasonString(
    context: Context,
    reason: String?,
    @StringRes plain: Int,
    @StringRes withReason: Int,
): String = if (reason.isNullOrBlank()) {
    context.getString(plain)
} else {
    context.getString(withReason, reason)
}
