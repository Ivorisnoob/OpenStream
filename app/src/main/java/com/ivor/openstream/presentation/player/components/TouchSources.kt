@file:OptIn(ExperimentalMaterial3ExpressiveApi::class)

package com.ivor.openstream.presentation.player.components

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Download
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearWavyProgressIndicator
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.ToggleButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.ivor.openstream.R
import com.ivor.openstream.domain.model.StreamAudio
import com.ivor.openstream.domain.model.StreamQuality
import com.ivor.openstream.domain.model.VideoServer
import com.ivor.openstream.presentation.components.ExpressiveMotion
import com.ivor.openstream.presentation.player.ServersState
import com.ivor.openstream.presentation.player.sourceOrigin

/** Where a video can be played from, on a phone or tablet. A TV has its own list, in `SourcesPage.kt`. */
@Composable
internal fun TouchSourcesPage(state: ServersState, filter: SourceFilter, actions: SourcesPageActions, modifier: Modifier = Modifier) {
    val servers = state.availableServers
    val qualities = servers.map { it.quality.filterLabel() }.distinct()
        .sortedWith(compareByDescending<String> { qualityRank(it) }.thenBy { it })
    val quality = filter.quality.value?.takeIf { it in qualities }
    // Only worth asking when they differ, such as some Sub and some Dub.
    val audios = servers.map { it.audio }.filter { it != StreamAudio.UNKNOWN }.distinct().sortedByDescending { it.rank }
    val audio = filter.audio.value?.takeIf { it in audios && audios.size > 1 }
    val shown = servers
        .filter { quality == null || it.quality.filterLabel() == quality }
        .filter { audio == null || it.audio == audio }

    LazyColumn(modifier = modifier.fillMaxWidth(), contentPadding = PagePadding, verticalArrangement = Arrangement.spacedBy(2.dp)) {
        if (state is ServersState.Resolving) item(key = "looking") { Looking(state, Modifier.padding(bottom = 8.dp)) }

        if (state is ServersState.Empty) item(key = "empty") {
            PageNote(
                stringResource(R.string.player_no_source_ready),
                stringResource(R.string.player_hosts_change),
                action = stringResource(R.string.action_search_again),
                onAction = actions.onRetry
            )
        }

        if (audios.size > 1) item(key = "audio-filter") {
            Filters(audios, audio, stringResource(R.string.player_any_audio), { option -> option.labelRes?.let { stringResource(it) } ?: option.label }) { filter.audio.value = it }
        }
        if (qualities.size > 1) item(key = "quality-filter") {
            Filters(
                qualities,
                quality,
                stringResource(R.string.set_any_quality),
                { if (it == StreamQuality.UNKNOWN.filterLabel()) stringResource(R.string.sheet_auto) else it }
            ) { filter.quality.value = it }
        }

        // Both filters can be set to a pair nothing offers.
        if (servers.isNotEmpty() && shown.isEmpty()) item(key = "filtered-out") {
            PageNote(
                stringResource(R.string.player_no_source_matches_filters),
                stringResource(R.string.player_no_source_matches_filters_hint),
                action = stringResource(R.string.search_clear_filters),
                onAction = {
                    filter.quality.value = null
                    filter.audio.value = null
                }
            )
        }

        itemsIndexed(shown, key = { _, server -> server.id }) { index, server ->
            SourceCard(server, server.id == state.selectedServerId, index == 0, index == shown.lastIndex, actions)
        }

        // Slower places are only searched when asked, but often have more languages.
        if (servers.isNotEmpty() && state is ServersState.Ready) item(key = "more") {
            PageNote(
                stringResource(R.string.dl_missing_dub),
                stringResource(R.string.dl_search_too),
                Modifier.padding(top = 10.dp),
                action = stringResource(R.string.action_find_more),
                onAction = actions.onRetry
            )
        }

        val silent = state.unavailableProviders.distinct()
        if (silent.isNotEmpty() && servers.isNotEmpty()) item(key = "silent") {
            Text(
                stringResource(R.string.player_not_responding, silent.joinToString()),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 8.dp, vertical = 12.dp)
            )
        }
    }
}

/** Fills up as each place answers. */
@Composable
private fun Looking(state: ServersState.Resolving, modifier: Modifier) {
    val done by animateFloatAsState(
        if (state.totalProviders > 0) state.completedProviders.toFloat() / state.totalProviders else 0f,
        ExpressiveMotion.effectsSpec(),
        label = "Looked in"
    )
    val colors = MaterialTheme.colorScheme
    Surface(color = colors.secondaryContainer, contentColor = colors.onSecondaryContainer, shape = RoundedCornerShape(28.dp), modifier = modifier.fillMaxWidth()) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp), modifier = Modifier.padding(18.dp)) {
            LoadingIndicator(color = colors.onSecondaryContainer, modifier = Modifier.size(44.dp))
            Column(verticalArrangement = Arrangement.spacedBy(4.dp), modifier = Modifier.weight(1f)) {
                Text(stringResource(R.string.player_checking_sources), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Black)
                Text(stringResource(R.string.player_results_as_respond), style = MaterialTheme.typography.bodyMedium)
                LinearWavyProgressIndicator(
                    progress = { done.coerceIn(0f, 1f) },
                    color = colors.onSecondaryContainer,
                    trackColor = colors.onSecondaryContainer.copy(alpha = 0.2f),
                    modifier = Modifier.fillMaxWidth().padding(top = 6.dp)
                )
            }
        }
    }
}

/** @param chosen null when any will do. */
@Composable
private fun <T : Any> Filters(options: List<T>, chosen: T?, any: String, label: @Composable (T) -> String, onPick: (T?) -> Unit) {
    LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp)) {
        items(listOf<T?>(null) + options) { option ->
            ToggleButton(
                checked = option == chosen,
                onCheckedChange = { onPick(option) },
                contentPadding = ButtonDefaults.ContentPadding,
                modifier = Modifier.heightIn(min = 48.dp)
            ) { Text(option?.let { label(it) } ?: any, fontWeight = FontWeight.Bold, maxLines = 1) }
        }
    }
}

@Composable
private fun SourceCard(server: VideoServer, selected: Boolean, first: Boolean, last: Boolean, actions: SourcesPageActions) {
    val haptics = LocalHapticFeedback.current
    val colors = MaterialTheme.colorScheme
    ChoiceCard(
        title = server.name,
        selected = selected,
        first = first,
        last = last,
        detail = if (selected) stringResource(R.string.er_now_playing) else null,
        finePrint = "${server.sourceOrigin(LocalContext.current)} · ${server.streamType}",
        tag = server.audio.takeIf { it != StreamAudio.UNKNOWN }?.let { audio -> audio.labelRes?.let { stringResource(it) } ?: audio.label },
        leading = {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .size(width = 68.dp, height = 48.dp)
                    .background(if (selected) colors.primary else colors.secondaryContainer, RoundedCornerShape(18.dp))
            ) {
                Text(
                    if (server.quality == StreamQuality.UNKNOWN) stringResource(R.string.sheet_auto) else server.quality.label,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Black,
                    color = if (selected) colors.onPrimary else colors.onSecondaryContainer,
                    maxLines = 1
                )
            }
        },
        trailing = if (!server.isDownloadable) null else {
            {
                IconButton(onClick = { actions.onDownload(server) }, modifier = Modifier.size(48.dp)) {
                    Icon(Icons.Default.Download, contentDescription = stringResource(R.string.cd_download_from, server.name))
                }
            }
        },
        onClick = {
            haptics.performHapticFeedback(HapticFeedbackType.Confirm)
            actions.onSelect(server)
        }
    )
}
