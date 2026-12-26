package com.ivor.openstream.presentation.settings

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Code
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.ivor.openstream.R
import com.ivor.openstream.data.playback.VideoShaderValidator
import com.ivor.openstream.data.settings.VideoShaderCustomization
import com.ivor.openstream.data.settings.VideoShaderPreset
import com.ivor.openstream.presentation.components.ExpressiveMotion
import com.ivor.openstream.presentation.player.components.asShown
import com.ivor.openstream.ui.theme.ExpressiveShapes
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** The way in for people who write shaders. Folded, as it means nothing to anyone else. */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun ShaderWorkshop(shaders: VideoShaderCustomization, onSave: (VideoShaderCustomization) -> Unit) {
    var open by rememberSaveable { mutableStateOf(false) }
    // Kept here, so folding the card away doesn't lose what was typed.
    var draft by rememberSaveable(shaders.customShaderSource) { mutableStateOf(shaders.customShaderSource) }
    val turn by animateFloatAsState(if (open) 180f else 0f, ExpressiveMotion.spatialSpec(), label = "Fold")
    val state = stringResource(if (open) R.string.cd_expanded else R.string.cd_collapsed)
    val fade = ExpressiveMotion.finiteEffectsSpec()
    val grow = ExpressiveMotion.finiteSizeSpec()
    Surface(shape = RoundedCornerShape(28.dp), color = MaterialTheme.colorScheme.surfaceContainerHigh, modifier = Modifier.fillMaxWidth()) {
        Column {
            Surface(onClick = { open = !open }, color = MaterialTheme.colorScheme.surfaceContainerHigh, modifier = Modifier.semantics { stateDescription = state }) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp), modifier = Modifier.padding(16.dp)) {
                    RowIcon(Icons.Default.Code)
                    Column(Modifier.weight(1f)) {
                        Text(stringResource(R.string.sp_video_shaders_custom), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Black)
                        Text(stringResource(R.string.look_own_body), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    Icon(Icons.Default.KeyboardArrowDown, contentDescription = null, modifier = Modifier.graphicsLayer { rotationZ = turn })
                }
            }
            AnimatedVisibility(open, enter = fadeIn(fade) + expandVertically(grow), exit = fadeOut(fade) + shrinkVertically(grow)) {
                ShaderEditor(shaders, draft, onDraftChange = { draft = it }, onSave)
            }
        }
    }
}

/** What the last Apply did, kept apart from whether the line is still on screen. */
private sealed interface ShaderCheck {
    data object Built : ShaderCheck
    data class Failed(val log: String) : ShaderCheck
}

/**
 * The editor for a shader of your own.
 *
 * Apply is the only thing that stores anything: a template fills the field and nothing else, so an
 * example cannot replace a stored shader until it is compiled and applied. Apply always stores the
 * text - a shader that will not compile is worth keeping to fix - but only promotes Custom to the
 * preset when it builds, since a preset that draws nothing is worse than the one already chosen.
 */
@OptIn(ExperimentalLayoutApi::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun ShaderEditor(
    shaders: VideoShaderCustomization,
    draft: String,
    onDraftChange: (String) -> Unit,
    onSave: (VideoShaderCustomization) -> Unit
) {
    val haptics = LocalHapticFeedback.current
    val scope = rememberCoroutineScope()
    val stored by rememberUpdatedState(shaders)
    var checking by remember { mutableStateOf(false) }
    var check by remember { mutableStateOf<ShaderCheck>(ShaderCheck.Built) }
    var checkShown by remember { mutableStateOf(false) }
    val canApply = draft.isNotBlank() && !checking &&
        (draft != shaders.customShaderSource || shaders.asShown().activePreset != VideoShaderPreset.CUSTOM)

    Column(
        modifier = Modifier.padding(start = 16.dp, end = 16.dp, bottom = 16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(
                text = stringResource(R.string.sp_video_shaders_custom_template),
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.primary
            )
            // Wrapping rather than scrolling sideways, so no example sits off the edge.
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                VideoShaderCustomization.STARTER_TEMPLATES.forEach { template ->
                    AssistChip(
                        onClick = {
                            haptics.performHapticFeedback(HapticFeedbackType.SegmentTick)
                            onDraftChange(template.source)
                            checkShown = false
                        },
                        label = {
                            Text(
                                text = stringResource(template.titleRes),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    )
                }
            }
        }

        OutlinedTextField(
            value = draft,
            onValueChange = {
                onDraftChange(it)
                checkShown = false
            },
            label = { Text(stringResource(R.string.sp_video_shaders_custom_field)) },
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 200.dp, max = 340.dp),
            textStyle = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
            // Code: a keyboard that capitalises or corrects it breaks it.
            keyboardOptions = KeyboardOptions(
                capitalization = KeyboardCapitalization.None,
                autoCorrectEnabled = false
            ),
            shape = ExpressiveShapes.large
        )

        Text(
            text = stringResource(R.string.sp_video_shaders_custom_guide),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )

        AnimatedVisibility(visible = checkShown) {
            when (val result = check) {
                is ShaderCheck.Failed -> Surface(
                    shape = ExpressiveShapes.medium,
                    color = MaterialTheme.colorScheme.errorContainer,
                    contentColor = MaterialTheme.colorScheme.onErrorContainer,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(
                                imageVector = Icons.Default.ErrorOutline,
                                contentDescription = null,
                                modifier = Modifier.size(20.dp)
                            )
                            Spacer(modifier = Modifier.width(10.dp))
                            Text(
                                text = stringResource(R.string.sp_video_shaders_custom_error),
                                style = MaterialTheme.typography.labelLarge
                            )
                        }
                        if (result.log.isNotBlank()) {
                            Text(
                                text = result.log,
                                style = MaterialTheme.typography.bodySmall.copy(
                                    fontFamily = FontFamily.Monospace
                                )
                            )
                        }
                    }
                }

                ShaderCheck.Built -> Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Icon(
                        imageVector = Icons.Default.CheckCircle,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(20.dp)
                    )
                    Spacer(modifier = Modifier.width(10.dp))
                    Text(
                        text = stringResource(R.string.sp_video_shaders_custom_ready),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.primary
                    )
                }
            }
        }

        Button(
            onClick = {
                val source = draft
                checking = true
                scope.launch {
                    // Compiles on a throwaway context the way playback would build it, which
                    // blocks, so it is done off the main thread.
                    val problem = withContext(Dispatchers.Default) {
                        VideoShaderValidator.check(source)
                    }
                    checking = false
                    check = if (problem == null) ShaderCheck.Built else ShaderCheck.Failed(problem)
                    checkShown = true
                    haptics.performHapticFeedback(
                        if (problem == null) HapticFeedbackType.Confirm else HapticFeedbackType.LongPress
                    )
                    onSave(
                        (if (problem == null) stored.asShown().selectPreset(VideoShaderPreset.CUSTOM) else stored)
                            .copy(customShaderSource = source)
                    )
                }
            },
            enabled = canApply,
            shapes = ButtonDefaults.shapes(),
            modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp)
        ) {
            if (checking) {
                LoadingIndicator(
                    modifier = Modifier.size(18.dp),
                    color = LocalContentColor.current
                )
            } else {
                Icon(
                    imageVector = Icons.Default.Check,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp)
                )
            }
            Spacer(modifier = Modifier.width(8.dp))
            Text(
                text = stringResource(R.string.sp_video_shaders_custom_compile),
                maxLines = 1
            )
        }
    }
}
