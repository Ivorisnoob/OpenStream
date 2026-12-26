@file:OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)

package com.ivor.openstream.presentation.downloads

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.ToggleButton
import androidx.compose.material3.ToggleButtonDefaults
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.material3.toShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.ivor.openstream.R
import com.ivor.openstream.data.local.entity.DownloadEntity
import com.ivor.openstream.data.remote.model.SubtitleDto
import com.ivor.openstream.data.subtitles.SavedSubtitle
import com.ivor.openstream.data.subtitles.SavedSubtitleRepository
import com.ivor.openstream.presentation.components.ArtworkTheme
import com.ivor.openstream.presentation.components.ExpressiveMotion
import com.ivor.openstream.presentation.player.components.PageHeading
import com.ivor.openstream.presentation.player.components.PageNote
import com.ivor.openstream.presentation.settings.PickerSheet
import kotlin.math.min
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

/** How many of a language are shown before the rest is asked for. The first ones fit best. */
private const val SHOWN_FIRST = 4

/**
 * Subtitles for one finished download: what is saved on the device (these play offline), results
 * from the subtitle sites to tick and save, and importing a file the user already has.
 */
@Composable
fun DownloadSubtitlesSheet(
    download: DownloadEntity,
    viewModel: DownloadSubtitlesViewModel,
    onDismiss: () -> Unit
) = ArtworkTheme(download.posterPath) {
    LaunchedEffect(download.downloadId) { viewModel.open(download) }
    val state by viewModel.uiState.collectAsState()
    var pickingLanguage by remember { mutableStateOf(false) }
    var showingAll by remember { mutableStateOf(emptySet<String?>()) }
    val importLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri -> uri?.let(viewModel::importFile) }
    val fade = ExpressiveMotion.finiteEffectsSpec()
    val grow = ExpressiveMotion.finiteSizeSpec()

    ModalBottomSheet(
        onDismissRequest = {
            viewModel.close()
            onDismiss()
        },
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ) {
        LazyColumn(
            modifier = Modifier.weight(1f, fill = false),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 16.dp),
            verticalArrangement = Arrangement.spacedBy(ListItemDefaults.SegmentedGap)
        ) {
            item(key = "header") {
                Column(Modifier.padding(start = 8.dp, end = 8.dp, bottom = 8.dp)) {
                    Text(
                        stringResource(R.string.player_subtitles),
                        style = MaterialTheme.typography.headlineMedium,
                        fontWeight = FontWeight.Black,
                        modifier = Modifier.semantics { heading() }
                    )
                    Text(
                        if (download.mediaType == "movie") download.displayTitle
                        else "${download.displayTitle} · ${stringResource(R.string.episode_in_words, download.season, download.episode)}",
                        style = MaterialTheme.typography.bodyLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            item(key = "saved-title") { PageHeading(stringResource(R.string.down_saved_here)) }
            itemsIndexed(state.saved, key = { _, item -> "saved:${item.id}" }) { index, saved ->
                SavedRow(saved, first = index == 0, onDelete = { viewModel.delete(saved) }, Modifier.animateItem())
            }
            item(key = "import") {
                AddFileRow(nothingSaved = state.saved.isEmpty(), busy = state.isImporting, onClick = { importLauncher.launch(arrayOf("*/*")) })
            }
            state.message?.let { message ->
                item(key = "message") {
                    Surface(
                        shape = RoundedCornerShape(24.dp),
                        color = MaterialTheme.colorScheme.tertiaryContainer,
                        modifier = Modifier.fillMaxWidth().padding(top = 8.dp).semantics { liveRegion = LiveRegionMode.Polite }
                    ) { Text(message, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.padding(horizontal = 20.dp, vertical = 14.dp)) }
                }
            }

            item(key = "online-title") { PageHeading(stringResource(R.string.down_get_more), Modifier.padding(top = 12.dp)) }
            item(key = "filters") {
                Filters(state, onLanguage = viewModel::setLanguageFilter, onHideHearingImpaired = viewModel::setHideHearingImpaired, onOtherLanguage = { pickingLanguage = true })
            }

            val groups = state.groupedOnline
            val language = state.languageFilter
            val searching = state.isSearching || state.isCheckingSource || (language != null && language in state.searchingLanguages)
            if (groups.isEmpty() && searching) item(key = "searching") { Searching(stringResource(R.string.down_looking)) }
            else if (groups.isEmpty()) item(key = "online-empty") {
                PageNote(
                    title = stringResource(R.string.down_none_title),
                    body = when {
                        language != null -> stringResource(R.string.sub_no_lang_found_title, SavedSubtitleRepository.languageName(language))
                        state.online.isEmpty() -> stringResource(R.string.dl_nothing_found_offline)
                        else -> stringResource(R.string.search_hidden_by_filters)
                    },
                    action = stringResource(R.string.action_search_again),
                    onAction = { if (language != null) viewModel.searchLanguage(language) else viewModel.retrySearch() }
                )
            }
            groups.forEach { (code, subtitles) ->
                val all = code in showingAll || subtitles.size <= SHOWN_FIRST + 1
                val shown = if (all) subtitles else subtitles.take(SHOWN_FIRST)
                item(key = "group:$code") {
                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(start = 8.dp, top = 8.dp).heightIn(min = 56.dp)) {
                        Text(
                            languageName(code),
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.Black,
                            modifier = Modifier.weight(1f).semantics { heading() }
                        )
                        if (code != null && code in state.searchingLanguages) LoadingIndicator(Modifier.size(48.dp))
                        else if (code != null) TextButton(
                            onClick = {
                                showingAll = showingAll + code
                                viewModel.searchLanguage(code)
                            },
                            shapes = ButtonDefaults.shapes(),
                            modifier = Modifier.heightIn(min = 48.dp)
                        ) { Text(stringResource(R.string.down_look_for_more), fontWeight = FontWeight.Bold) }
                    }
                }
                itemsIndexed(shown, key = { _, item -> "online:${item.id}:${item.url}" }) { index, subtitle ->
                    OnlineRow(
                        subtitle = subtitle,
                        language = languageName(code),
                        index = index,
                        count = shown.size,
                        isSaved = subtitle.id in state.savedOriginIds,
                        isSaving = subtitle.id in state.saving,
                        isSelected = subtitle.id in state.selected,
                        onToggle = { viewModel.toggle(subtitle) },
                        modifier = Modifier.animateItem()
                    )
                }
                if (!all) item(key = "more:$code") {
                    MoreButton(stringResource(R.string.down_show_all, subtitles.size)) { showingAll = showingAll + code }
                }
            }
            if (searching && groups.isNotEmpty() && (language == null || language !in state.searchingLanguages)) item(key = "searching-more") {
                Searching(stringResource(R.string.down_still_looking))
            }
        }

        AnimatedVisibility(
            visible = state.selected.isNotEmpty(),
            enter = expandVertically(grow) + fadeIn(fade),
            exit = shrinkVertically(grow) + fadeOut(fade)
        ) {
            // Still says what it did while it leaves.
            var count by remember { mutableIntStateOf(state.selected.size) }
            if (state.selected.isNotEmpty()) count = state.selected.size
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp)) {
                FilledTonalButton(onClick = viewModel::clearSelection, shapes = ButtonDefaults.shapes(), modifier = Modifier.heightIn(min = 60.dp)) {
                    Text(stringResource(R.string.action_clear), fontWeight = FontWeight.Bold)
                }
                Button(onClick = viewModel::saveSelected, shapes = ButtonDefaults.shapes(), modifier = Modifier.weight(1f).heightIn(min = 60.dp)) {
                    Text(
                        if (count == 1) stringResource(R.string.down_save_one) else stringResource(R.string.down_save_many, count),
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Black
                    )
                }
            }
        }
        Spacer(Modifier.navigationBarsPadding())
    }

    if (pickingLanguage) {
        val languages = remember {
            SavedSubtitleRepository.COMMON_LANGUAGES.map { it to SavedSubtitleRepository.languageName(it) }.sortedBy { it.second }
        }
        PickerSheet<String?>(
            title = stringResource(R.string.down_which_language),
            options = languages,
            current = state.languageFilter,
            onSelect = {
                pickingLanguage = false
                if (it != null) viewModel.searchLanguage(it)
            },
            onDismiss = { pickingLanguage = false }
        )
    }
}

@Composable
private fun languageName(code: String?): String =
    code?.let { SavedSubtitleRepository.languageName(it) } ?: stringResource(R.string.sub_other_languages)

@Composable
private fun Searching(words: String) {
    Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.fillMaxWidth().padding(16.dp).semantics { liveRegion = LiveRegionMode.Polite }) {
        LoadingIndicator(Modifier.size(56.dp))
        Text(words, style = MaterialTheme.typography.bodyLarge, textAlign = TextAlign.Center, modifier = Modifier.padding(top = 4.dp))
    }
}

@Composable
private fun MoreButton(text: String, onClick: () -> Unit) {
    FilledTonalButton(onClick = onClick, shapes = ButtonDefaults.shapes(), modifier = Modifier.fillMaxWidth().padding(top = 6.dp).heightIn(min = 48.dp)) {
        Text(text, fontWeight = FontWeight.Bold)
    }
}

@Composable
private fun Filters(state: DownloadSubtitlesUiState, onLanguage: (String?) -> Unit, onHideHearingImpaired: (Boolean) -> Unit, onOtherLanguage: () -> Unit) {
    val chosen = state.languageFilter
    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(bottom = 4.dp)) {
        item(key = "all") { Pill(stringResource(R.string.dl_all_languages), chosen == null) { onLanguage(null) } }
        // A language searched by name stays in the row even before results come back.
        items(if (chosen != null && chosen !in state.languages) listOf(chosen) + state.languages else state.languages, key = { it }) { language ->
            Pill(SavedSubtitleRepository.languageName(language), chosen == language) { onLanguage(if (chosen == language) null else language) }
        }
        item(key = "other") {
            FilledTonalButton(onClick = onOtherLanguage, shapes = ButtonDefaults.shapes(), modifier = Modifier.heightIn(min = 48.dp)) {
                Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(20.dp))
                Text(stringResource(R.string.dl_another_language), modifier = Modifier.padding(start = 6.dp))
            }
        }
        item(key = "sdh") { Pill(stringResource(R.string.player_hide_sdh), state.hideHearingImpaired) { onHideHearingImpaired(!state.hideHearingImpaired) } }
    }
}

@Composable
private fun Pill(text: String, on: Boolean, onClick: () -> Unit) {
    ToggleButton(
        checked = on,
        onCheckedChange = { onClick() },
        colors = ToggleButtonDefaults.colors(
            containerColor = MaterialTheme.colorScheme.surfaceContainerHighest,
            contentColor = MaterialTheme.colorScheme.onSurface
        ),
        modifier = Modifier.heightIn(min = 48.dp)
    ) {
        Text(text, fontWeight = if (on) FontWeight.Black else FontWeight.Medium)
    }
}

/** On the device already, so it is lit. The file row closes the group. */
@Composable
private fun SavedRow(saved: SavedSubtitle, first: Boolean, onDelete: () -> Unit, modifier: Modifier = Modifier) {
    val top = if (first) 24.dp else 6.dp
    Surface(
        shape = RoundedCornerShape(top, top, 6.dp, 6.dp),
        color = MaterialTheme.colorScheme.primaryContainer,
        contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
        modifier = modifier.fillMaxWidth()
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.heightIn(min = 64.dp).padding(start = 14.dp, end = 4.dp, top = 8.dp, bottom = 8.dp)) {
            Mark(MarkLook.DONE)
            Column(Modifier.weight(1f).padding(start = 14.dp)) {
                Text(saved.label, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Black, maxLines = 1, overflow = TextOverflow.Ellipsis)
                val detail = listOfNotNull(saved.release, saved.origin).joinToString(" · ")
                if (detail.isNotEmpty()) Text(detail, style = MaterialTheme.typography.bodySmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            IconButton(onClick = onDelete, shapes = IconButtonDefaults.shapes(), modifier = Modifier.size(48.dp)) {
                Icon(Icons.Default.Close, contentDescription = stringResource(R.string.cd_delete_subtitles, saved.label))
            }
        }
    }
}

@Composable
private fun AddFileRow(nothingSaved: Boolean, busy: Boolean, onClick: () -> Unit) {
    val top = if (nothingSaved) 24.dp else 6.dp
    Surface(
        onClick = onClick,
        enabled = !busy,
        shape = RoundedCornerShape(top, top, 24.dp, 24.dp),
        color = MaterialTheme.colorScheme.surfaceContainerHighest,
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.heightIn(min = 64.dp).padding(horizontal = 14.dp, vertical = 10.dp)) {
            Mark(if (busy) MarkLook.BUSY else MarkLook.ADD)
            Column(Modifier.padding(start = 14.dp)) {
                Text(stringResource(R.string.down_add_file), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                if (nothingSaved) Text(stringResource(R.string.dl_nothing_saved_yet), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}

@Composable
private fun OnlineRow(
    subtitle: SubtitleDto,
    /** What the group it is in is called, so rows only say it when they differ. */
    language: String,
    index: Int,
    count: Int,
    isSaved: Boolean,
    isSaving: Boolean,
    isSelected: Boolean,
    onToggle: () -> Unit,
    modifier: Modifier = Modifier
) {
    // The video's own were made for this exact file.
    val own = subtitle.id.startsWith("stream_")
    val variant = subtitle.display?.takeIf { !it.equals(language, ignoreCase = true) }
    val from = if (own) stringResource(R.string.down_from_video) else subtitle.source
    val scheme = MaterialTheme.colorScheme
    val corner by animateDpAsState(if (isSelected) 30.dp else 6.dp, ExpressiveMotion.spatialSpec(), label = "Corner")
    val inner = corner.coerceAtLeast(0.dp)
    val top = if (index == 0) maxOf(inner, 24.dp) else inner
    val bottom = if (index == count - 1) maxOf(inner, 24.dp) else inner
    Surface(
        checked = isSelected,
        onCheckedChange = { onToggle() },
        enabled = !isSaved && !isSaving,
        shape = RoundedCornerShape(top, top, bottom, bottom),
        color = if (isSelected) scheme.secondaryContainer else scheme.surfaceContainerHighest,
        contentColor = if (isSelected) scheme.onSecondaryContainer else scheme.onSurface,
        modifier = modifier.fillMaxWidth()
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.heightIn(min = 64.dp).padding(horizontal = 14.dp, vertical = 8.dp)) {
            Mark(
                when {
                    isSaved -> MarkLook.DONE
                    isSaving -> MarkLook.BUSY
                    isSelected -> MarkLook.PICKED
                    else -> MarkLook.ADD
                }
            )
            Column(Modifier.weight(1f).padding(start = 14.dp)) {
                Text(variant ?: from ?: language, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(
                    when {
                        isSaved -> stringResource(R.string.down_saved)
                        isSaving -> stringResource(R.string.misc_saving)
                        else -> listOfNotNull(from.takeIf { variant != null }, subtitle.release).joinToString(" · ")
                    },
                    style = MaterialTheme.typography.bodySmall,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

private enum class MarkLook { ADD, PICKED, BUSY, DONE }

/** What a row will do or has done: a plus that turns into a tick on a cookie. */
@Composable
private fun Mark(look: MarkLook) {
    val scheme = MaterialTheme.colorScheme
    val on = look == MarkLook.PICKED || look == MarkLook.DONE
    if (look == MarkLook.BUSY) LoadingIndicator(Modifier.size(40.dp))
    else Surface(
        shape = if (on) MaterialShapes.Cookie9Sided.toShape() else CircleShape,
        color = if (on) scheme.primary else scheme.secondaryContainer,
        contentColor = if (on) scheme.onPrimary else scheme.onSecondaryContainer
    ) { Icon(if (on) Icons.Default.Check else Icons.Default.Add, contentDescription = null, modifier = Modifier.padding(8.dp).size(24.dp)) }
}
