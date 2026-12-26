@file:OptIn(ExperimentalMaterial3ExpressiveApi::class)

package com.ivor.openstream.presentation.settings

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import com.ivor.openstream.R
import com.ivor.openstream.data.images.TmdbImages
import com.ivor.openstream.data.settings.VideoShaderCustomization
import com.ivor.openstream.data.settings.VideoShaderPreset
import com.ivor.openstream.presentation.components.ExpressiveBackButton
import com.ivor.openstream.presentation.components.ExpressiveMotion
import com.ivor.openstream.presentation.player.components.FineTune
import com.ivor.openstream.presentation.player.components.LookStage
import com.ivor.openstream.presentation.player.components.asShown
import com.ivor.openstream.presentation.player.components.lookGallery
import com.ivor.openstream.presentation.player.components.rememberGallery

private val WIDE_MIN_WIDTH = 720.dp

/**
 * Settings > Picture looks: every look drawn on a picture from what was watched last, with the
 * chosen one big above them. That picture stays put while the looks and sliders scroll under it, so
 * a change is always seen as it is made.
 *
 * The player has the same gallery over the video. It reads the stored value, so a change made here
 * reaches a video already playing.
 */
@Composable
fun VideoShaderSettingsScreen(
    onBackClick: () -> Unit,
    viewModel: SettingsViewModel = hiltViewModel()
) {
    val appSettings by viewModel.appSettings.collectAsState()
    val haptics = LocalHapticFeedback.current
    val stored = appSettings.videoShaders
    val look = stored.asShown()
    val save: (VideoShaderCustomization) -> Unit = viewModel::setVideoShaders
    // Which picture, once that is known; none is an answer too.
    val picture by produceState<Pair<Boolean, String?>>(false to null) { value = true to viewModel.pictureForLooks()?.let { TmdbImages.url("w780", it) } }
    val still = rememberGallery(picture.second, known = picture.first, look.customShaderSource)
    // Where a slider is while a finger is on it; stored when it lifts.
    var dragged by remember(stored) { mutableStateOf<VideoShaderCustomization?>(null) }

    val stage: @Composable () -> Unit = {
        Column {
            LookStage(still, dragged ?: look, Modifier.fillMaxWidth())
            LookCaption(
                look = look,
                on = stored.masterEnabled,
                nextVideo = stored.masterEnabled && !viewModel.shadersApplyNow,
                onChange = { on ->
                    haptics.performHapticFeedback(if (on) HapticFeedbackType.ToggleOn else HapticFeedbackType.ToggleOff)
                    save(stored.copy(masterEnabled = on))
                }
            )
        }
    }
    val choices: @Composable (Modifier, Int) -> Unit = { modifier, columns ->
        LazyColumn(modifier, contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 32.dp)) {
            lookGallery(still, look, columns) { preset ->
                haptics.performHapticFeedback(HapticFeedbackType.SegmentTick)
                save(look.selectPreset(preset))
            }
            item(key = "workshop") { ShaderWorkshop(stored, save) }
            item(key = "fine-tune") { FineTune(look, onPreview = { dragged = it }, onChange = save) }
            item(key = "note") {
                Text(
                    stringResource(R.string.look_note),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(start = 8.dp, end = 8.dp, top = 20.dp)
                )
            }
        }
    }

    Surface(color = MaterialTheme.colorScheme.background, modifier = Modifier.fillMaxSize()) {
        BoxWithConstraints(contentAlignment = Alignment.TopCenter, modifier = Modifier.statusBarsPadding().navigationBarsPadding()) {
            val wide = maxWidth >= WIDE_MIN_WIDTH
            Column(Modifier.widthIn(max = 1200.dp)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(16.dp),
                    modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 16.dp, bottom = 16.dp)
                ) {
                    ExpressiveBackButton(onClick = onBackClick)
                    Text(
                        stringResource(R.string.sp_video_shaders),
                        style = MaterialTheme.typography.headlineLarge,
                        fontWeight = FontWeight.Black,
                        modifier = Modifier.semantics { heading() }
                    )
                }
                if (wide) Row {
                    // Scrolls only where the window is too low for the picture and its words.
                    Box(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(start = 16.dp, bottom = 16.dp)) { stage() }
                    choices(Modifier.weight(1f), 3)
                } else {
                    Box(Modifier.padding(horizontal = 16.dp)) { stage() }
                    choices(Modifier.weight(1f), 3)
                }
            }
        }
    }
}

/** What the look is and does, and the switch for having any at all. */
@Composable
private fun LookCaption(look: VideoShaderCustomization, on: Boolean, nextVideo: Boolean, onChange: (Boolean) -> Unit) {
    val label = stringResource(R.string.sp_video_shaders)
    val fade = ExpressiveMotion.finiteEffectsSpec()
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(16.dp),
        modifier = Modifier.fillMaxWidth().padding(start = 8.dp, end = 4.dp, top = 12.dp, bottom = 8.dp)
    ) {
        AnimatedContent(
            targetState = look.activePreset.takeIf { on },
            transitionSpec = { fadeIn(fade) togetherWith fadeOut(fade) },
            label = "Look",
            modifier = Modifier.weight(1f)
        ) { preset ->
            Column {
                Text(
                    stringResource(preset?.titleRes ?: R.string.look_off),
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Black
                )
                Text(
                    stringResource(
                        when {
                            preset == null -> R.string.look_off_body
                            nextVideo -> R.string.sp_video_shaders_restart
                            preset == VideoShaderPreset.CUSTOM -> R.string.look_own_sub
                            else -> preset.descriptionRes
                        }
                    ),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    minLines = 2
                )
            }
        }
        Switch(checked = on, onCheckedChange = onChange, modifier = Modifier.semantics { contentDescription = label })
    }
}
