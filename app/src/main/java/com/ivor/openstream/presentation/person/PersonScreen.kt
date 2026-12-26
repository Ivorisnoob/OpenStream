package com.ivor.openstream.presentation.person

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CloudOff
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.toShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import coil3.compose.AsyncImage
import com.ivor.openstream.R
import com.ivor.openstream.data.remote.model.AnimeDto
import com.ivor.openstream.data.remote.model.PersonDto
import com.ivor.openstream.presentation.components.ExpressiveBackButton
import com.ivor.openstream.presentation.components.LibraryEmptyState
import com.ivor.openstream.presentation.components.PosterCard
import com.ivor.openstream.presentation.components.SkeletonBox
import com.ivor.openstream.presentation.components.bottomContentPadding
import com.ivor.openstream.presentation.components.byWidth
import com.ivor.openstream.presentation.components.isCompactWidth
import com.ivor.openstream.presentation.details.Overview
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.util.Locale

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun PersonScreen(
    onBackClick: () -> Unit,
    onOpenTitle: (id: Int, mediaType: String) -> Unit,
    viewModel: PersonViewModel = hiltViewModel()
) {
    val uiState by viewModel.uiState.collectAsState()

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
    ) {
        when (val state = uiState) {
            PersonUiState.Loading -> PersonSkeleton()

            is PersonUiState.Error -> LibraryEmptyState(
                icon = Icons.Default.CloudOff,
                title = stringResource(R.string.details_error_title),
                body = stringResource(R.string.details_error_body),
                modifier = Modifier.align(Alignment.Center),
                action = { Button(onClick = viewModel::load, shapes = ButtonDefaults.shapes()) { Text(stringResource(R.string.action_try_again)) } }
            )

            is PersonUiState.Success -> LazyVerticalGrid(
                columns = GridCells.Adaptive(minSize = byWidth(compact = 108.dp, medium = 128.dp, expanded = 140.dp)),
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = bottomContentPadding),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                item(key = "header", span = { GridItemSpan(maxLineSpan) }) {
                    PersonHeader(state.person)
                }
                if (state.credits.isNotEmpty()) {
                    item(key = "credits-title", span = { GridItemSpan(maxLineSpan) }) {
                        Text(
                            text = stringResource(R.string.person_seen_in),
                            style = MaterialTheme.typography.headlineSmall,
                            fontWeight = FontWeight.ExtraBold,
                            modifier = Modifier
                                .padding(top = 8.dp)
                                .semantics { heading() }
                        )
                    }
                }
                items(state.credits, key = { "${it.mediaType}:${it.id}" }) { title ->
                    CreditCard(
                        title = title,
                        onClick = { onOpenTitle(title.id, if (title.isMovie) "movie" else "tv") }
                    )
                }
            }
        }

        ExpressiveBackButton(
            onClick = onBackClick,
            modifier = Modifier
                .statusBarsPadding()
                .padding(start = 16.dp, top = 16.dp)
        )
    }
}

@Composable
private fun PersonHeader(person: PersonDto) {
    if (isCompactWidth) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .statusBarsPadding()
                .padding(top = 72.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            PersonPhoto(person, size = 216.dp)
            Spacer(Modifier.height(16.dp))
            PersonText(person, centered = true)
        }
    } else {
        // Tablets: photo beside the text, so the bio keeps a readable line length.
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .statusBarsPadding()
                .padding(top = 72.dp, start = 8.dp),
            verticalAlignment = Alignment.Top
        ) {
            PersonPhoto(person, size = 240.dp)
            Column(
                modifier = Modifier
                    .padding(start = 28.dp, top = 8.dp)
                    .widthIn(max = 640.dp)
            ) {
                PersonText(person, centered = false)
            }
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun PersonPhoto(person: PersonDto, size: androidx.compose.ui.unit.Dp) {
    AsyncImage(
        model = person.profilePath?.let { "https://image.tmdb.org/t/p/h632$it" },
        contentDescription = person.name,
        contentScale = ContentScale.Crop,
        alignment = Alignment.TopCenter,
        modifier = Modifier
            .size(size)
            .clip(MaterialShapes.Cookie9Sided.toShape())
            .background(MaterialTheme.colorScheme.primaryContainer)
    )
}

@Composable
private fun PersonText(person: PersonDto, centered: Boolean) {
    val align = if (centered) TextAlign.Center else TextAlign.Start
    Text(
        text = person.name,
        style = MaterialTheme.typography.displaySmall,
        fontWeight = FontWeight.Black,
        textAlign = align,
        modifier = Modifier.semantics { heading() }
    )
    personFacts(person)?.let {
        Text(
            text = it,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = align,
            modifier = Modifier.padding(top = 4.dp)
        )
    }
    person.biography?.takeIf { it.isNotBlank() }?.let { Overview(it, Modifier.padding(top = 16.dp)) }
}

@Composable
private fun PersonSkeleton() {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(14.dp),
        modifier = Modifier.fillMaxWidth().statusBarsPadding().padding(top = 72.dp, start = 16.dp, end = 16.dp)
    ) {
        SkeletonBox(Modifier.size(216.dp), shape = CircleShape)
        SkeletonBox(Modifier.size(width = 220.dp, height = 32.dp), shape = CircleShape)
        SkeletonBox(Modifier.size(width = 150.dp, height = 14.dp), shape = CircleShape)
        Row(Modifier.padding(top = 40.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            repeat(3) { SkeletonBox(Modifier.weight(1f).aspectRatio(0.68f), shape = RoundedCornerShape(22.dp)) }
        }
    }
}

@Composable
private fun CreditCard(title: AnimeDto, onClick: () -> Unit) {
    Column {
        PosterCard(
            mediaType = if (title.isMovie) "movie" else "tv",
            id = title.id,
            title = title.name,
            posterPath = title.posterPath,
            backdropPath = title.backdropPath,
            row = "person",
            onOpen = onClick,
            modifier = Modifier.fillMaxWidth()
        )
        title.date.take(4).takeIf { it.isNotBlank() }?.let {
            Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(horizontal = 6.dp))
        }
    }
}

/** "Born 11 November 1974 in Los Angeles", from whatever TMDB has. */
@Composable
private fun personFacts(person: PersonDto): String? {
    val born = person.birthday?.let { longDate(it) }?.let { date ->
        person.placeOfBirth?.takeIf { it.isNotBlank() }?.let { stringResource(R.string.ps_born_in, date, it) } ?: stringResource(R.string.ps_born, date)
    }
    val died = person.deathday?.let { stringResource(R.string.ps_died, longDate(it)) }
    return listOfNotNull(born, died).joinToString("\n").takeIf { it.isNotBlank() }
}

private fun longDate(iso: String): String = runCatching {
    DateTimeFormatter.ofLocalizedDate(FormatStyle.LONG).withLocale(Locale.getDefault()).format(LocalDate.parse(iso))
}.getOrDefault(iso)
