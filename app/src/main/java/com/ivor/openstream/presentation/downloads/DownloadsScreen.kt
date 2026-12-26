@file:OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)

package com.ivor.openstream.presentation.downloads

import android.Manifest
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyGridScope
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.DownloadForOffline
import androidx.compose.material.icons.filled.SearchOff
import androidx.compose.material.icons.filled.VideoLibrary
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import com.ivor.openstream.R
import com.ivor.openstream.data.local.entity.DownloadEntity
import com.ivor.openstream.data.local.entity.LocalMediaEntity
import com.ivor.openstream.domain.model.DownloadStatus
import com.ivor.openstream.presentation.components.ConnectedChoiceGroup
import com.ivor.openstream.presentation.components.ExpressiveBackButton
import com.ivor.openstream.presentation.components.LibraryEmptyState
import com.ivor.openstream.presentation.components.SkeletonBox
import com.ivor.openstream.presentation.components.bottomContentPadding
import com.ivor.openstream.presentation.player.components.icon
import com.ivor.openstream.presentation.profiles.colors
import kotlin.coroutines.resume
import kotlin.math.min
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.launch

/** From here what is on its way stays beside what is ready. */
private val WIDE_MIN_WIDTH = 900.dp

@Composable
fun DownloadsScreen(
    onBackClick: () -> Unit,
    onDownloadClick: (DownloadEntity) -> Unit,
    onLocalMediaClick: (LocalMediaEntity) -> Unit = {},
    viewModel: DownloadViewModel = hiltViewModel()
) {
    val state by viewModel.uiState.collectAsState()
    val everything = remember(state.library, state.inProgress) { state.library.flatMap { it.items } + state.inProgress }
    // Ids, not rows: rememberSaveable can only keep saveable values.
    var openKey by rememberSaveable { mutableStateOf<String?>(null) }
    var subtitlesId by rememberSaveable { mutableStateOf<String?>(null) }
    var deletingId by rememberSaveable { mutableStateOf<String?>(null) }
    var deletingKey by rememberSaveable { mutableStateOf<String?>(null) }
    var deletingAll by rememberSaveable { mutableStateOf(false) }
    var removingId by rememberSaveable { mutableStateOf<Long?>(null) }
    val open = openKey?.let { key -> state.library.firstOrNull { it.key == key } }
    // Its last video is gone. Forgotten, so downloading it again does not open the sheet by itself.
    LaunchedEffect(open == null, state.isLoading) { if (open == null && !state.isLoading) openKey = null }

    // Finished downloads are saved to the Downloads folder on their own; Android 9 and older need
    // the storage permission for that, asked once here.
    val storagePermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) viewModel.saveFinishedToStorage()
    }
    LaunchedEffect(state.library.isNotEmpty()) {
        if (state.library.isNotEmpty() && viewModel.storageExporter.needsStoragePermission()) {
            storagePermission.launch(Manifest.permission.WRITE_EXTERNAL_STORAGE)
        }
    }
    val addVideos = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris ->
        if (uris.isNotEmpty()) viewModel.importFiles(uris)
    }
    val snackbarHostState = remember { SnackbarHostState() }
    LaunchedEffect(viewModel) { viewModel.events.collect { snackbarHostState.showSnackbar(it) } }

    val header: @Composable () -> Unit = { DownloadsHeader(state, onBackClick, viewModel::setSelectedTab) }
    val active: @Composable (DownloadEntity, Modifier) -> Unit = { download, modifier ->
        ActiveDownload(
            download = download,
            onPause = { viewModel.pause(download) },
            onResume = { viewModel.resume(download) },
            onRetry = { viewModel.retry(download) },
            onCancel = { deletingId = download.downloadId },
            modifier = modifier
        )
    }
    val deleteAll: @Composable () -> Unit = {
        TextButton(onClick = { deletingAll = true }, shapes = ButtonDefaults.shapes(), modifier = Modifier.fillMaxWidth().padding(top = 16.dp).heightIn(min = 48.dp)) {
            Text(stringResource(R.string.down_delete_everything), color = MaterialTheme.colorScheme.error, fontWeight = FontWeight.Bold)
        }
    }

    BoxWithConstraints(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
        val wide = maxWidth >= WIDE_MIN_WIDTH && !state.isLoading && !state.isEmpty
        if (state.selectedTab == DownloadTab.LOCAL_FILES) MyVideosPage(
            state = state,
            header = header,
            onAdd = { addVideos.launch(arrayOf("video/*")) },
            onPlay = onLocalMediaClick,
            onRemove = { removingId = it.id },
            onQueryChange = viewModel::setSearchQuery,
            onSortChange = viewModel::setSortOrder
        ) else Row(Modifier.fillMaxSize()) {
            if (wide) Column(
                verticalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.width(400.dp).fillMaxHeight().verticalScroll(rememberScrollState()).padding(start = 24.dp, end = 8.dp, bottom = 32.dp)
            ) {
                header()
                SpaceCard(state.storedBytes, state.freeBytes)
                if (state.inProgress.isNotEmpty()) SectionTitle(stringResource(R.string.downloads_now))
                state.inProgress.forEach { download -> key(download.downloadId) { active(download, Modifier) } }
                deleteAll()
            }
            LazyVerticalGrid(
                columns = GridCells.Adaptive(if (wide) 150.dp else 104.dp),
                contentPadding = PaddingValues(start = 16.dp, end = if (wide) 24.dp else 16.dp, bottom = bottomContentPadding),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.weight(1f).fillMaxHeight()
            ) {
                if (!wide) {
                    wholeRow("header") { header() }
                    when {
                        state.isLoading -> items(6) { SkeletonBox(Modifier.fillMaxWidth().aspectRatio(0.68f), RoundedCornerShape(24.dp)) }
                        state.isEmpty -> wholeRow("empty") {
                            LibraryEmptyState(
                                icon = Icons.Default.DownloadForOffline,
                                title = stringResource(R.string.downloads_none_title),
                                body = stringResource(R.string.downloads_none_body)
                            )
                        }
                        else -> wholeRow("space") { SpaceCard(state.storedBytes, state.freeBytes) }
                    }
                    if (state.inProgress.isNotEmpty()) {
                        wholeRow("now") { SectionTitle(stringResource(R.string.downloads_now)) }
                        items(state.inProgress, key = { "active:${it.downloadId}" }, span = { GridItemSpan(maxLineSpan) }) { active(it, Modifier.animateItem()) }
                    }
                }
                if (wide || state.library.isNotEmpty()) wholeRow("ready") {
                    // Beside the other column it lines up with the big title there.
                    Box(if (wide) Modifier.statusBarsPadding().padding(top = 80.dp) else Modifier) {
                        SectionTitle(stringResource(if (state.library.isEmpty()) R.string.dl_nothing_finished else R.string.downloads_ready))
                    }
                }
                items(state.library, key = { "group:${it.key}" }) { group ->
                    val next = remember(group, state.progress) { upNext(group.items, state::progressOf) }
                    ReadyPoster(
                        group = group,
                        seen = state.progressOf(next)?.takeIf { !it.completed }?.fraction ?: 0f,
                        onOpen = { openKey = group.key },
                        onPlay = { onDownloadClick(next) },
                        modifier = Modifier.animateItem().padding(bottom = 8.dp)
                    )
                }
                if (!wide && !state.isLoading && !state.isEmpty) wholeRow("delete-all") { deleteAll() }
            }
        }
        SnackbarHost(snackbarHostState, Modifier.align(Alignment.BottomCenter).padding(bottom = bottomContentPadding))
    }

    if (open != null) ReadySheet(
        group = open,
        next = remember(open, state.progress) { upNext(open.items, state::progressOf) },
        progress = state::progressOf,
        subtitleCount = state::subtitleCount,
        onPlay = {
            openKey = null
            onDownloadClick(it)
        },
        onSubtitles = { subtitlesId = it.downloadId },
        onDelete = { deletingId = it.downloadId },
        onDeleteAll = { deletingKey = open.key },
        onDismiss = { openKey = null }
    )

    everything.firstOrNull { it.downloadId == subtitlesId }?.let { download ->
        DownloadSubtitlesSheet(download, viewModel = hiltViewModel(), onDismiss = { subtitlesId = null })
    }

    everything.firstOrNull { it.downloadId == deletingId }?.let { download ->
        val name = if (download.mediaType == "movie") download.displayTitle
        else "${download.displayTitle} · ${stringResource(R.string.season_episode_format, download.season, download.episode)}"
        val finished = download.status == DownloadStatus.COMPLETED || download.status == DownloadStatus.FAILED
        ConfirmDialog(
            title = stringResource(if (finished) R.string.dl_delete_confirm else R.string.dl_cancel_confirm),
            body = stringResource(if (finished) R.string.dl_delete_body else R.string.dl_cancel_body, name),
            action = stringResource(if (finished) R.string.action_delete else R.string.down_stop),
            onConfirm = { viewModel.remove(download) },
            onDismiss = { deletingId = null }
        )
    }
    state.library.firstOrNull { it.key == deletingKey }?.let { group ->
        ConfirmDialog(
            title = pluralStringResource(R.plurals.dl_delete_episodes, group.items.size, group.items.size),
            body = pluralStringResource(R.plurals.dl_delete_group_body, group.items.size, group.items.size, group.title),
            action = stringResource(R.string.action_delete),
            onConfirm = { viewModel.removeGroup(group) },
            onDismiss = { deletingKey = null }
        )
    }
    if (deletingAll) ConfirmDialog(
        title = stringResource(R.string.dl_delete_all_confirm),
        body = stringResource(R.string.dl_delete_all_body),
        action = stringResource(R.string.action_delete_all),
        onConfirm = viewModel::removeAll,
        onDismiss = { deletingAll = false }
    )
    state.localFiles.firstOrNull { it.id == removingId }?.let { media ->
        ConfirmDialog(
            title = stringResource(R.string.local_delete_confirm_title),
            body = "${media.displayName}\n\n${stringResource(R.string.local_delete_confirm_body)}",
            action = stringResource(R.string.action_remove),
            onConfirm = { viewModel.removeLocalMedia(media.id) },
            onDismiss = { removingId = null }
        )
    }
}

@Composable
private fun MyVideosPage(
    state: DownloadsUiState,
    header: @Composable () -> Unit,
    onAdd: () -> Unit,
    onPlay: (LocalMediaEntity) -> Unit,
    onRemove: (LocalMediaEntity) -> Unit,
    onQueryChange: (String) -> Unit,
    onSortChange: (LocalMediaSortOrder) -> Unit
) {
    val searching = state.searchQuery.isNotBlank()
    val none = state.localFiles.isEmpty()
    LazyVerticalGrid(
        columns = GridCells.Adaptive(156.dp),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = bottomContentPadding),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
        modifier = Modifier.fillMaxSize()
    ) {
        wholeRow("header") { header() }
        if (searching || !none) wholeRow("tools") { MyVideosTools(state.searchQuery, state.sortOrder, onQueryChange, onSortChange) }
        when {
            none && searching -> wholeRow("no-match") {
                LibraryEmptyState(
                    icon = Icons.Default.SearchOff,
                    title = stringResource(R.string.down_no_match_title),
                    body = stringResource(R.string.down_no_match_body, state.searchQuery)
                )
            }
            none && !state.isImporting && !state.isLoading -> wholeRow("empty") {
                LibraryEmptyState(
                    icon = Icons.Default.VideoLibrary,
                    title = stringResource(R.string.files_none_title),
                    body = stringResource(R.string.files_none_body)
                ) {
                    Button(onClick = onAdd, shapes = ButtonDefaults.shapes(), modifier = Modifier.heightIn(min = 56.dp)) {
                        Text(stringResource(R.string.files_add), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Black)
                    }
                }
            }
            else -> {
                if (!searching) item(key = "add") { AddVideosTile(state.isImporting, onAdd, Modifier.animateItem()) }
                items(state.localFiles, key = { "local:${it.id}" }) { media ->
                    MyVideoCard(media, onClick = { onPlay(media) }, onRemove = { onRemove(media) }, Modifier.animateItem())
                }
            }
        }
    }
}

private fun LazyGridScope.wholeRow(key: String, content: @Composable () -> Unit) =
    item(key = key, span = { GridItemSpan(maxLineSpan) }) { content() }

@Composable
private fun DownloadsHeader(state: DownloadsUiState, onBackClick: () -> Unit, onTabSelect: (DownloadTab) -> Unit) {
    val downloads = state.selectedTab == DownloadTab.DOWNLOADS
    val count = if (downloads) state.completedCount else state.localFiles.size
    Column(Modifier.statusBarsPadding().padding(top = 16.dp, bottom = 12.dp)) {
        ExpressiveBackButton(onClick = onBackClick)
        Text(
            stringResource(if (downloads) R.string.downloads_tab_app else R.string.downloads_tab_phone),
            style = MaterialTheme.typography.displayMedium,
            fontWeight = FontWeight.Black,
            modifier = Modifier.padding(top = 20.dp).semantics { heading() }
        )
        if (count > 0) Text(
            if (count == 1) stringResource(R.string.dl_video_one) else stringResource(R.string.dl_videos_on_device, count),
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        ConnectedChoiceGroup(
            options = DownloadTab.entries,
            selected = state.selectedTab,
            label = { stringResource(if (it == DownloadTab.DOWNLOADS) R.string.downloads_tab_app else R.string.downloads_tab_phone) },
            onSelect = onTabSelect,
            modifier = Modifier.padding(top = 16.dp)
        )
    }
}

@Composable
private fun SectionTitle(text: String) {
    Text(
        text,
        style = MaterialTheme.typography.headlineSmall,
        fontWeight = FontWeight.Black,
        modifier = Modifier.padding(start = 4.dp, top = 16.dp, bottom = 4.dp).semantics { heading() }
    )
}

/** Asked before anything leaves the device. */
@Composable
private fun ConfirmDialog(title: String, body: String, action: String, onConfirm: () -> Unit, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title, fontWeight = FontWeight.Black) },
        text = { Text(body, style = MaterialTheme.typography.bodyLarge) },
        confirmButton = {
            Button(
                onClick = {
                    onDismiss()
                    onConfirm()
                },
                shapes = ButtonDefaults.shapes(),
                colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error, contentColor = MaterialTheme.colorScheme.onError)
            ) { Text(action, fontWeight = FontWeight.Bold) }
        },
        dismissButton = {
            TextButton(onClick = onDismiss, shapes = ButtonDefaults.shapes()) { Text(stringResource(R.string.action_keep), fontWeight = FontWeight.Bold) }
        }
    )
}
