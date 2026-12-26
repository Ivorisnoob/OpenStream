@file:OptIn(ExperimentalMaterial3ExpressiveApi::class)

package com.ivor.openstream.presentation.update

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.CloudOff
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.LifecycleResumeEffect
import coil3.compose.AsyncImage
import com.ivor.openstream.R
import com.ivor.openstream.data.remote.GithubReleaseDto
import com.ivor.openstream.presentation.components.AppMark
import com.ivor.openstream.presentation.components.EmptyStateBadge
import com.ivor.openstream.presentation.components.ExpressiveBackButton
import com.ivor.openstream.presentation.components.ExpressiveMotion
import java.time.OffsetDateTime
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.util.Locale

private const val REPO_URL = "https://github.com/Ivorisnoob/OpenStream"
private val PAGE_MAX_WIDTH = 640.dp
private val TWO_PANE_WIDTH = 840.dp

/**
 * App updates: one card that carries an update from "there is one" to "install it", and what is new
 * in it below, or beside it where there is room.
 */
@Composable
fun UpdateScreen(
    onBackClick: () -> Unit,
    viewModel: UpdateViewModel = hiltViewModel()
) {
    val state by viewModel.uiState.collectAsState()
    val release = state.release()
    val notes = remember(release?.body) { parseReleaseNotes(release?.body.orEmpty()) }
    val newer = state !is UpdateUiState.UpToDate
    val top = WindowInsets.statusBars.asPaddingValues().calculateTopPadding() + 16.dp

    Surface(color = MaterialTheme.colorScheme.background, modifier = Modifier.fillMaxSize()) {
        BoxWithConstraints {
            if (maxWidth >= TWO_PANE_WIDTH) Row(horizontalArrangement = Arrangement.spacedBy(24.dp), modifier = Modifier.padding(horizontal = 24.dp)) {
                LazyColumn(verticalArrangement = Arrangement.spacedBy(16.dp), contentPadding = PaddingValues(top = top, bottom = 32.dp), modifier = Modifier.weight(0.8f)) {
                    item(key = "header") { Header(state, viewModel, onBackClick) }
                    item(key = "stage") { UpdateCard(state, viewModel) }
                    item(key = "links") { Links(release) }
                }
                LazyColumn(contentPadding = PaddingValues(top = top, bottom = 32.dp), modifier = Modifier.weight(1f)) { notes(notes, release, newer) }
            } else {
                val gutter = ((maxWidth - PAGE_MAX_WIDTH) / 2).coerceAtLeast(16.dp)
                LazyColumn(contentPadding = PaddingValues(start = gutter, end = gutter, top = top, bottom = 48.dp)) {
                    item(key = "header") { Header(state, viewModel, onBackClick) }
                    item(key = "stage") { Box(Modifier.padding(top = 16.dp)) { UpdateCard(state, viewModel) } }
                    notes(notes, release, newer)
                    item(key = "links") { Box(Modifier.padding(top = 24.dp)) { Links(release) } }
                }
            }
        }
    }
}

@Composable
private fun Header(state: UpdateUiState, viewModel: UpdateViewModel, onBack: () -> Unit) {
    Column {
        Row(verticalAlignment = Alignment.CenterVertically) {
            ExpressiveBackButton(onClick = onBack)
            Box(Modifier.weight(1f))
            // Not while an update is on its way or waiting: checking again would drop it.
            if (state is UpdateUiState.UpToDate || state is UpdateUiState.Available) FilledTonalIconButton(
                onClick = viewModel::checkForUpdate,
                shapes = IconButtonDefaults.shapes(),
                modifier = Modifier.size(48.dp)
            ) { Icon(Icons.Default.Refresh, contentDescription = stringResource(R.string.action_check_again)) }
        }
        Text(
            stringResource(R.string.st_updates),
            style = MaterialTheme.typography.displayMedium,
            fontWeight = FontWeight.Black,
            modifier = Modifier.padding(top = 20.dp).semantics { heading() }
        )
    }
}

// region The card

@Composable
private fun UpdateCard(state: UpdateUiState, viewModel: UpdateViewModel) {
    val colors = MaterialTheme.colorScheme
    val container by animateColorAsState(
        when (state) {
            is UpdateUiState.Available, is UpdateUiState.ReadyToInstall -> colors.primaryContainer
            is UpdateUiState.Failed -> colors.errorContainer
            else -> colors.surfaceContainerHigh
        },
        ExpressiveMotion.effectsSpec(),
        label = "Update card"
    )
    // Fills up from the bottom as the update comes in.
    val filled by animateFloatAsState((state as? UpdateUiState.Downloading)?.progress ?: 0f, ExpressiveMotion.effectsSpec(), label = "Filled")
    val fade = ExpressiveMotion.finiteEffectsSpec()
    Surface(
        shape = RoundedCornerShape(40.dp),
        color = container,
        contentColor = when (state) {
            is UpdateUiState.Available, is UpdateUiState.ReadyToInstall -> colors.onPrimaryContainer
            is UpdateUiState.Failed -> colors.onErrorContainer
            else -> colors.onSurface
        },
        modifier = Modifier.fillMaxWidth()
    ) {
        AnimatedContent(
            targetState = state,
            contentKey = { it::class },
            transitionSpec = { (fadeIn(fade) + scaleIn(fade, initialScale = 0.92f)) togetherWith fadeOut(fade) },
            label = "Update",
            modifier = Modifier
                .drawBehind { if (filled > 0f) drawRect(colors.primaryContainer, topLeft = Offset(0f, size.height * (1f - filled))) }
                .animateContentSize(ExpressiveMotion.finiteSizeSpec())
        ) { current ->
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(16.dp),
                modifier = Modifier.fillMaxWidth().padding(24.dp)
            ) {
                when (current) {
                    UpdateUiState.Checking -> {
                        Box(contentAlignment = Alignment.Center, modifier = Modifier.size(128.dp)) { LoadingIndicator(Modifier.size(112.dp)) }
                        Words(stringResource(R.string.up_checking), stringResource(R.string.st_looking_github))
                    }

                    is UpdateUiState.UpToDate -> {
                        Box {
                            AppMark(128.dp)
                            Surface(shape = CircleShape, color = colors.primary, contentColor = colors.onPrimary, modifier = Modifier.align(Alignment.BottomEnd).size(40.dp)) {
                                Icon(Icons.Default.Check, contentDescription = null, modifier = Modifier.padding(8.dp))
                            }
                        }
                        Words(stringResource(R.string.st_up_to_date), stringResource(R.string.up_latest_version, viewModel.currentVersion.numbers()))
                    }

                    is UpdateUiState.Available -> {
                        AppMark(128.dp)
                        Words(
                            stringResource(R.string.up_is_here, current.release.tagName.numbers()),
                            listOfNotNull(
                                current.release.publishedDate()?.let { stringResource(R.string.up_released_on, it) },
                                current.asset?.let { formatSize(it.size) }
                            ).joinToString(" · ")
                        )
                        VersionStep(viewModel.currentVersion.numbers(), current.release.tagName.numbers())
                        if (current.asset != null) BigButton(stringResource(R.string.action_download_update)) { viewModel.download(current.release, current.asset) }
                        else {
                            // The release has no APK attached yet; its page still has the notes.
                            val links = LocalUriHandler.current
                            BigButton(stringResource(R.string.action_open_github_release)) { links.openUri(current.release.htmlUrl) }
                        }
                    }

                    is UpdateUiState.Downloading -> {
                        if (current.totalBytes > 0) Text(
                            stringResource(R.string.down_percent, (current.progress * 100).toInt()),
                            style = MaterialTheme.typography.displayLarge.copy(fontFeatureSettings = "tnum"),
                            fontWeight = FontWeight.Black
                        ) else LoadingIndicator(Modifier.size(96.dp))
                        Words(
                            stringResource(R.string.up_downloading, current.release.tagName.numbers()),
                            if (current.totalBytes > 0) stringResource(R.string.down_size_of, formatSize(current.downloadedBytes), formatSize(current.totalBytes))
                            else stringResource(R.string.up_starting_download)
                        )
                        Text(stringResource(R.string.up_carrier), style = MaterialTheme.typography.bodyMedium, textAlign = TextAlign.Center)
                        TextButton(onClick = viewModel::cancelDownload, shapes = ButtonDefaults.shapes(), modifier = Modifier.heightIn(min = 48.dp)) {
                            Text(stringResource(R.string.action_cancel), fontWeight = FontWeight.Bold)
                        }
                    }

                    is UpdateUiState.ReadyToInstall -> {
                        // Asked again on the way back from the phone's own settings, where it is allowed.
                        var allowed by remember { mutableStateOf(viewModel.canInstall()) }
                        LifecycleResumeEffect(Unit) {
                            allowed = viewModel.canInstall()
                            onPauseOrDispose {}
                        }
                        val context = LocalContext.current
                        AppMark(128.dp)
                        Words(stringResource(R.string.st_ready_install), stringResource(if (allowed) R.string.st_android_confirm_update else R.string.st_allow_install_note))
                        BigButton(stringResource(if (allowed) R.string.action_install else R.string.action_allow_installs)) {
                            if (allowed) viewModel.install(current.apk) else context.startActivity(viewModel.installPermissionIntent())
                        }
                    }

                    is UpdateUiState.Failed -> {
                        EmptyStateBadge(Icons.Default.CloudOff)
                        Words(stringResource(R.string.er_something_wrong), current.message)
                        BigButton(stringResource(R.string.action_try_again), viewModel::checkForUpdate)
                    }
                }
            }
        }
    }
}

@Composable
private fun Words(title: String, body: String) {
    Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(
            title,
            style = MaterialTheme.typography.headlineMedium,
            fontWeight = FontWeight.Black,
            textAlign = TextAlign.Center,
            modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite }
        )
        if (body.isNotBlank()) Text(body, style = MaterialTheme.typography.bodyLarge, textAlign = TextAlign.Center)
    }
}

/** The version in use, and the one it would become. */
@Composable
private fun VersionStep(from: String, to: String) {
    val colors = MaterialTheme.colorScheme
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.semantics(mergeDescendants = true) {}) {
        Surface(shape = CircleShape, color = colors.surface, contentColor = colors.onSurface) {
            Text(stringResource(R.string.up_you_have, from), style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp))
        }
        Icon(Icons.AutoMirrored.Filled.ArrowForward, contentDescription = null)
        Surface(shape = CircleShape, color = colors.primary, contentColor = colors.onPrimary) {
            Text(to, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Black, modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp))
        }
    }
}

@Composable
private fun BigButton(label: String, onClick: () -> Unit) {
    Button(onClick = onClick, shapes = ButtonDefaults.shapes(), modifier = Modifier.fillMaxWidth().heightIn(min = 60.dp)) {
        Text(label, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
    }
}

// endregion

// region What's new

private fun LazyListScope.notes(notes: ReleaseNotes, release: GithubReleaseDto?, newer: Boolean) {
    if (release == null || (notes.intro.isEmpty() && notes.chapters.isEmpty())) return
    item(key = "notes-title") {
        Column(verticalArrangement = Arrangement.spacedBy(12.dp), modifier = Modifier.padding(top = 28.dp, bottom = 12.dp)) {
            Text(
                if (newer) stringResource(R.string.st_whats_new) else stringResource(R.string.up_whats_in, release.tagName.numbers()),
                style = MaterialTheme.typography.headlineMedium,
                fontWeight = FontWeight.Black,
                modifier = Modifier.padding(start = 4.dp).semantics { heading() }
            )
            notes.cover?.takeIf { it.startsWith("https://") }?.let {
                AsyncImage(model = it, contentDescription = null, contentScale = ContentScale.FillWidth, modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(28.dp)))
            }
            notes.intro.forEach { NoteText(it, MaterialTheme.typography.bodyLarge) }
        }
    }
    notes.chapters.filter { it.isHighlights }.forEach { chapter ->
        items(chapter.lines, key = { "highlight-${chapter.title}-${it.name}-${it.text.hashCode()}" }) { Highlight(it) }
    }
    val rest = notes.chapters.filterNot { it.isHighlights }
    itemsIndexed(rest, key = { index, chapter -> "chapter-$index-${chapter.title}" }) { index, chapter ->
        Box(Modifier.padding(top = if (index == 0) 12.dp else ListItemDefaults.SegmentedGap)) { Chapter(chapter, index, rest.size) }
    }
}

@Composable
private fun Highlight(line: NoteLine) {
    Surface(shape = RoundedCornerShape(28.dp), color = MaterialTheme.colorScheme.secondaryContainer, contentColor = MaterialTheme.colorScheme.onSecondaryContainer, modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp)) {
        Column(verticalArrangement = Arrangement.spacedBy(2.dp), modifier = Modifier.padding(horizontal = 20.dp, vertical = 16.dp)) {
            Text(line.name.orEmpty(), style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Black)
            Text(inline(line.text), style = MaterialTheme.typography.bodyLarge)
        }
    }
}

/** A part of the app and what changed in it. Folded to start with, unless it is all there is. */
@Composable
private fun Chapter(chapter: NoteChapter, index: Int, count: Int) {
    var open by rememberSaveable { mutableStateOf(count == 1) }
    val turn by animateFloatAsState(if (open) 180f else 0f, ExpressiveMotion.spatialSpec(), label = "Fold")
    val state = stringResource(if (open) R.string.cd_expanded else R.string.cd_collapsed)
    val fade = ExpressiveMotion.finiteEffectsSpec()
    val grow = ExpressiveMotion.finiteSizeSpec()
    Surface(shape = ListItemDefaults.segmentedShapes(index = index, count = count).shape, color = MaterialTheme.colorScheme.surfaceContainerHigh, modifier = Modifier.fillMaxWidth()) {
        Column {
            Surface(onClick = { open = !open }, color = MaterialTheme.colorScheme.surfaceContainerHigh, modifier = Modifier.semantics { stateDescription = state }) {
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.heightIn(min = 72.dp).padding(horizontal = 20.dp, vertical = 12.dp)) {
                    Column(Modifier.weight(1f)) {
                        Text(chapter.title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Black)
                        Text(
                            pluralStringResource(R.plurals.up_changes, chapter.lines.size, chapter.lines.size),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Icon(Icons.Default.KeyboardArrowDown, contentDescription = null, modifier = Modifier.rotate(turn))
                }
            }
            AnimatedVisibility(open, enter = fadeIn(fade) + expandVertically(grow), exit = fadeOut(fade) + shrinkVertically(grow)) {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.padding(start = 20.dp, end = 20.dp, bottom = 20.dp)) {
                    chapter.lines.forEach { NoteText(it, MaterialTheme.typography.bodyLarge) }
                }
            }
        }
    }
}

@Composable
private fun NoteText(line: NoteLine, style: TextStyle) {
    val words = buildAnnotatedString {
        if (line.name != null) withStyle(SpanStyle(fontWeight = FontWeight.Black)) { append(line.name + ". ") }
        append(inline(line.text))
    }
    if (line.isPoint) Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Box(Modifier.padding(top = 9.dp).size(7.dp).clip(CircleShape).drawPoint(MaterialTheme.colorScheme.primary))
        Text(words, style = style)
    } else Text(words, style = style, modifier = Modifier.padding(horizontal = 4.dp))
}

private fun Modifier.drawPoint(color: Color) = drawBehind { drawCircle(color) }

/** Bold, code and links inside a line. */
@Composable
private fun inline(text: String): AnnotatedString {
    val codeBackground = MaterialTheme.colorScheme.surfaceContainerHighest
    return buildAnnotatedString {
        var cursor = 0
        Regex("""\*\*(.+?)\*\*|`(.+?)`|\[(.+?)]\((.+?)\)""").findAll(text).forEach { match ->
            append(text.substring(cursor, match.range.first))
            val (bold, code, link) = Triple(match.groups[1]?.value, match.groups[2]?.value, match.groups[3]?.value)
            when {
                bold != null -> withStyle(SpanStyle(fontWeight = FontWeight.Bold)) { append(bold) }
                code != null -> withStyle(SpanStyle(background = codeBackground, fontFamily = FontFamily.Monospace)) { append(code) }
                link != null -> withStyle(SpanStyle(fontWeight = FontWeight.SemiBold)) { append(link) }
            }
            cursor = match.range.last + 1
        }
        append(text.substring(cursor))
    }
}

// endregion

@Composable
private fun Links(release: GithubReleaseDto?) {
    val links = LocalUriHandler.current
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally), modifier = Modifier.fillMaxWidth()) {
        listOfNotNull(
            release?.let { stringResource(R.string.st_this_release) to it.htmlUrl },
            stringResource(R.string.up_all_versions) to "$REPO_URL/releases",
            stringResource(R.string.up_source_code) to REPO_URL
        ).forEach { (label, url) ->
            FilledTonalButton(onClick = { runCatching { links.openUri(url) } }, shapes = ButtonDefaults.shapes(), modifier = Modifier.heightIn(min = 48.dp)) { Text(label) }
        }
    }
}

private fun UpdateUiState.release(): GithubReleaseDto? = when (this) {
    is UpdateUiState.UpToDate -> latest
    is UpdateUiState.Available -> release
    is UpdateUiState.Downloading -> release
    is UpdateUiState.ReadyToInstall -> release
    is UpdateUiState.Failed -> release
    UpdateUiState.Checking -> null
}

/** "2.4" out of a tag or version name like "v2.4" or "2.4-debug". */
private fun String.numbers(): String = Regex("""\d+(\.\d+)*""").find(this)?.value ?: this

private fun GithubReleaseDto.publishedDate(): String? = runCatching {
    OffsetDateTime.parse(publishedAt).format(DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM))
}.getOrNull()

private fun formatSize(bytes: Long): String =
    if (bytes >= 1_048_576) String.format(Locale.getDefault(), "%.1f MB", bytes / 1_048_576f) else "${bytes / 1024} KB"
