package com.ivor.openstream.presentation.player.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Hearing
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.ivor.openstream.R

/** "What did they say?": captions that are on only until the video is back at [untilMs]. */
internal data class CaptionReplay(val option: SubtitleOption, val untilMs: Long) {
    /** Back where it was asked, or somewhere else altogether. */
    fun isOver(positionMs: Long): Boolean = positionMs >= untilMs || positionMs < untilMs - FAR_MS

    companion object {
        /** How far one press goes back. */
        const val BACK_MS = 10_000L

        /** Captions stay a moment longer, so a line being said when it was asked is read to its end. */
        const val TAIL_MS = 1_500L

        /** The longest the picture waits for a captions file. */
        const val WAIT_MS = 6_000L
        private const val FAR_MS = 90_000L
    }
}

/**
 * The captions that say what was just said: in the language the viewer chose before, else the one
 * being [spoken], else English. The video's own come before files that have to be fetched, and
 * tracks that only translate signs come last.
 */
internal fun captionForReplay(options: List<SubtitleOption>, preferred: String?, spoken: String?): SubtitleOption? {
    val usable = options.filterNot { it.isDisabled }
    return listOfNotNull(preferred.takeIf { it != SUBTITLES_OFF }, spoken, "en").firstNotNullOfOrNull { language ->
        usable.filter { sameLanguage(it.language, language) }
            .minByOrNull { (if (it.trackIndex == -1) 1 else 0) + (if (SIGNS_ONLY.containsMatchIn(it.label)) 2 else 0) }
    }
}

private val SIGNS_ONLY = Regex("\\b(forced|signs|songs)\\b", RegexOption.IGNORE_CASE)

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun CaptionReplayPill(state: SubtitleLoadingState, onKeep: () -> Unit, modifier: Modifier = Modifier) {
    Surface(
        shape = CircleShape,
        color = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.92f),
        contentColor = MaterialTheme.colorScheme.onSurface,
        modifier = modifier.semantics { liveRegion = LiveRegionMode.Polite }
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.heightIn(min = 48.dp).padding(start = 16.dp, end = if (state == SubtitleLoadingState.ERROR) 20.dp else 4.dp)
        ) {
            if (state == SubtitleLoadingState.LOADING) LoadingIndicator(Modifier.size(24.dp))
            else Icon(Icons.Default.Hearing, contentDescription = null, modifier = Modifier.size(20.dp))
            Text(
                stringResource(
                    when (state) {
                        SubtitleLoadingState.LOADING -> R.string.replay_loading
                        SubtitleLoadingState.ERROR -> R.string.replay_failed
                        else -> R.string.replay_on
                    }
                ),
                style = MaterialTheme.typography.labelLarge
            )
            if (state != SubtitleLoadingState.ERROR) {
                TextButton(onClick = onKeep) { Text(stringResource(R.string.replay_keep), fontWeight = FontWeight.Bold) }
            }
        }
    }
}
