@file:OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)

package com.ivor.openstream.presentation.profiles

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.spring
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Casino
import androidx.compose.material.icons.filled.ChildCare
import androidx.compose.material.icons.filled.Face
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.ivor.openstream.R
import com.ivor.openstream.domain.model.Profile
import com.ivor.openstream.domain.model.ProfilePicture
import com.ivor.openstream.domain.model.StreamFace
import com.ivor.openstream.presentation.components.ExpressiveMotion
import com.ivor.openstream.presentation.components.SeedTheme
import kotlinx.coroutines.launch

private enum class EditorPage { PROFILE, NEW_PIN, SAME_PIN }

/**
 * Makes or changes a profile. The whole sheet takes the picked picture's colour, so what is seen
 * here is what the picker will show. A PIN is chosen in the same sheet and saved straight away.
 */
@Composable
internal fun ProfileEditorSheet(
    /** Null for a new one, which can only be locked once it exists. */
    initial: Profile?,
    /** Copies a photo in and returns its name, or null when it can't be opened. */
    onPickPhoto: suspend (Uri) -> String?,
    onSave: (name: String, avatar: String, isKids: Boolean) -> Unit,
    onDismiss: () -> Unit,
    onSavePin: (String) -> Unit = {},
    onRemovePin: () -> Unit = {},
    /** Null when this is the only profile. */
    onDelete: (() -> Unit)? = null
) {
    var name by remember { mutableStateOf(initial?.name.orEmpty()) }
    var picture by remember { mutableStateOf(initial?.let { ProfilePicture.decode(it.avatar) } ?: ProfilePicture(StreamFace.random())) }
    var isKids by remember { mutableStateOf(initial?.isKids ?: false) }
    var hasPin by remember { mutableStateOf(initial?.hasPin ?: false) }
    var page by remember { mutableStateOf(EditorPage.PROFILE) }
    var firstPin by remember { mutableStateOf("") }
    val mismatch = stringResource(R.string.pin_mismatch)
    val fade = ExpressiveMotion.finiteEffectsSpec()

    SeedTheme(picture.face.colors.accent) {
        ModalBottomSheet(
            onDismissRequest = onDismiss,
            sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
            containerColor = MaterialTheme.colorScheme.surfaceContainerLow
        ) {
            AnimatedContent(page, transitionSpec = { fadeIn(fade) togetherWith fadeOut(fade) }, label = "Editor page") { shown ->
                when (shown) {
                    EditorPage.PROFILE -> Column(Modifier.fillMaxWidth().navigationBarsPadding().imePadding()) {
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            modifier = Modifier
                                .weight(1f, fill = false)
                                .fillMaxWidth()
                                .verticalScroll(rememberScrollState())
                                .padding(horizontal = 24.dp)
                        ) {
                            Text(
                                stringResource(if (initial == null) R.string.st_new_profile else R.string.st_edit_profile),
                                style = MaterialTheme.typography.headlineMedium,
                                fontWeight = FontWeight.Black,
                                modifier = Modifier.semantics { heading() }
                            )
                            LivePicture(picture)
                            PhotoButtons(picture, onPickPhoto, onChange = { picture = it })
                            OutlinedTextField(
                                value = name,
                                onValueChange = { name = it.take(24) },
                                label = { Text(stringResource(R.string.pf_name)) },
                                singleLine = true,
                                shape = RoundedCornerShape(24.dp),
                                textStyle = MaterialTheme.typography.titleLarge,
                                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Words),
                                modifier = Modifier.fillMaxWidth()
                            )
                            FaceMaker(picture, onChange = { picture = it }, Modifier.padding(top = 16.dp))
                            Surface(
                                color = MaterialTheme.colorScheme.surfaceContainerHighest,
                                shape = RoundedCornerShape(28.dp),
                                modifier = Modifier.fillMaxWidth().padding(top = 16.dp)
                            ) {
                                EditorRow(
                                    icon = { Icon(Icons.Default.ChildCare, contentDescription = null) },
                                    title = stringResource(R.string.pf_kids_profile),
                                    detail = stringResource(R.string.pf_kids_hint),
                                    modifier = Modifier.toggleable(isKids, role = Role.Switch) { isKids = it }
                                ) { Switch(checked = isKids, onCheckedChange = null) }
                            }
                            if (initial != null) Surface(
                                color = MaterialTheme.colorScheme.surfaceContainerHighest,
                                shape = RoundedCornerShape(28.dp),
                                modifier = Modifier.fillMaxWidth().padding(top = 8.dp)
                            ) {
                                EditorRow(
                                    icon = { Icon(Icons.Default.Lock, contentDescription = null) },
                                    title = stringResource(if (hasPin) R.string.pin_on else R.string.pf_pin_off),
                                    detail = stringResource(R.string.pf_pin_hint)
                                ) {
                                    if (hasPin) TextButton(onClick = {
                                        hasPin = false
                                        onRemovePin()
                                    }) { Text(stringResource(R.string.pin_remove)) }
                                    else FilledTonalButton(onClick = { page = EditorPage.NEW_PIN }, shapes = ButtonDefaults.shapes()) {
                                        Text(stringResource(R.string.pin_set))
                                    }
                                }
                            }
                            if (onDelete != null) TextButton(
                                onClick = onDelete,
                                colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error),
                                modifier = Modifier.padding(top = 8.dp).heightIn(min = 48.dp)
                            ) { Text(stringResource(R.string.pf_delete_this)) }
                        }
                        // Always in reach, however far down the options go.
                        Button(
                            onClick = { onSave(name.trim(), picture.encode(), isKids) },
                            enabled = name.isNotBlank(),
                            shapes = ButtonDefaults.shapes(),
                            modifier = Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 12.dp).heightIn(min = 60.dp)
                        ) { Text(stringResource(R.string.action_save), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold) }
                    }

                    EditorPage.NEW_PIN, EditorPage.SAME_PIN -> Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier.fillMaxWidth().heightIn(max = 640.dp).navigationBarsPadding().padding(horizontal = 24.dp, vertical = 8.dp)
                    ) {
                        PinPad(
                            title = stringResource(if (shown == EditorPage.NEW_PIN) R.string.pin_enter_new else R.string.pin_confirm),
                            avatar = picture.encode(),
                            onColor = false,
                            check = { pin ->
                                when {
                                    shown == EditorPage.NEW_PIN -> {
                                        firstPin = pin
                                        PinAnswer.Accepted
                                    }
                                    pin == firstPin -> PinAnswer.Accepted
                                    else -> PinAnswer.Refused(mismatch)
                                }
                            },
                            onAccepted = {
                                if (shown == EditorPage.NEW_PIN) page = EditorPage.SAME_PIN
                                else {
                                    hasPin = true
                                    onSavePin(firstPin)
                                    page = EditorPage.PROFILE
                                }
                            },
                            onCancel = { page = EditorPage.PROFILE }
                        )
                    }
                }
            }
        }
    }
}

/** The picture, big and alive: it minds being poked. A new look rolls in. */
@Composable
internal fun LivePicture(picture: ProfilePicture) {
    val still = ExpressiveMotion.reducedMotion()
    val scope = rememberCoroutineScope()
    val haptics = LocalHapticFeedback.current
    val life = rememberFaceLife()
    val roll = remember { Animatable(1f) }
    var seen by remember { mutableStateOf(picture) }
    LaunchedEffect(picture) {
        if (still || picture == seen) return@LaunchedEffect
        // A different shape or photo rolls in; a change to the face only bounces.
        val big = picture.face.shape != seen.face.shape || picture.photo != seen.photo
        seen = picture
        roll.snapTo(if (big) 0f else 0.6f)
        roll.animateTo(1f, spring(dampingRatio = 0.45f, stiffness = 300f))
    }
    val face = rememberPhoto(picture) == null
    ProfileAvatarBadge(
        avatar = picture.encode(),
        size = 168.dp,
        life = life,
        modifier = Modifier
            .padding(vertical = 12.dp)
            .graphicsLayer {
                val scale = 0.8f + 0.2f * roll.value
                scaleX = scale
                scaleY = scale
                rotationZ = -40f * (1f - roll.value)
            }
            .then(
                if (face) Modifier.clickable(
                    interactionSource = null,
                    indication = null,
                    onClickLabel = stringResource(R.string.pf_poke)
                ) {
                    haptics.performHapticFeedback(HapticFeedbackType.ContextClick)
                    life.poke(scope, still)
                } else Modifier
            )
    )
}

@Composable
internal fun PhotoButtons(picture: ProfilePicture, onPickPhoto: suspend (Uri) -> String?, onChange: (ProfilePicture) -> Unit) {
    val scope = rememberCoroutineScope()
    val haptics = LocalHapticFeedback.current
    val latest by rememberUpdatedState(picture)
    var failed by remember { mutableStateOf(false) }
    val gallery = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) scope.launch {
            val photo = onPickPhoto(uri)
            failed = photo == null
            if (photo != null) onChange(latest.copy(photo = photo))
        }
    }
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally), modifier = Modifier.fillMaxWidth()) {
        FilledTonalButton(
            onClick = {
                haptics.performHapticFeedback(HapticFeedbackType.SegmentTick)
                onChange(if (picture.photo == null) ProfilePicture(StreamFace.random()) else picture.copy(photo = null))
            },
            shapes = ButtonDefaults.shapes(),
            modifier = Modifier.heightIn(min = 48.dp)
        ) {
            Icon(if (picture.photo == null) Icons.Default.Casino else Icons.Default.Face, contentDescription = null, modifier = Modifier.size(20.dp))
            Text(stringResource(if (picture.photo == null) R.string.pf_surprise else R.string.pf_remove_photo), Modifier.padding(start = 8.dp))
        }
        FilledTonalButton(
            onClick = { gallery.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) },
            shapes = ButtonDefaults.shapes(),
            modifier = Modifier.heightIn(min = 48.dp)
        ) {
            Icon(Icons.Default.Image, contentDescription = null, modifier = Modifier.size(20.dp))
            Text(stringResource(if (picture.photo == null) R.string.pf_use_photo else R.string.pf_other_photo), Modifier.padding(start = 8.dp))
        }
    }
    if (failed) Text(
        stringResource(R.string.pf_photo_failed),
        color = MaterialTheme.colorScheme.error,
        style = MaterialTheme.typography.bodyMedium,
        modifier = Modifier.padding(top = 4.dp).semantics { liveRegion = LiveRegionMode.Polite }
    )
    Spacer(Modifier.height(12.dp))
}

/** One thing about a face that can be changed, and its choices. */
private enum class FacePart(val label: Int, val count: Int, val get: (StreamFace) -> Int, val set: (StreamFace, Int) -> StreamFace) {
    CHARACTERS(R.string.pf_part_characters, StreamFace.Characters.size, { StreamFace.Characters.indexOf(it) }, { _, i -> StreamFace.Characters[i] }),
    SHAPE(R.string.pf_part_shape, StreamFace.SHAPES, { Math.floorMod(it.shape, StreamFace.SHAPES) }, { f, i -> f.copy(shape = i) }),
    COLOUR(R.string.pf_part_colour, StreamFace.COLORS, { Math.floorMod(it.color, StreamFace.COLORS) }, { f, i -> f.copy(color = i) }),
    EYES(R.string.pf_part_eyes, StreamFace.EYES, { Math.floorMod(it.eyes, StreamFace.EYES) }, { f, i -> f.copy(eyes = i) }),
    MOUTH(R.string.pf_part_mouth, StreamFace.MOUTHS, { Math.floorMod(it.mouth, StreamFace.MOUTHS) }, { f, i -> f.copy(mouth = i) }),
    EXTRA(R.string.pf_part_extra, StreamFace.EXTRAS, { Math.floorMod(it.extra, StreamFace.EXTRAS) }, { f, i -> f.copy(extra = i) })
}

/** Start from a ready-made character or change one part at a time; every choice is shown on their own face. */
@Composable
internal fun FaceMaker(picture: ProfilePicture, onChange: (ProfilePicture) -> Unit, modifier: Modifier = Modifier) {
    val haptics = LocalHapticFeedback.current
    // A photo only has a shape and a colour to pick.
    val parts = if (picture.photo == null) FacePart.entries else listOf(FacePart.SHAPE, FacePart.COLOUR)
    var chosen by remember { mutableStateOf(FacePart.CHARACTERS) }
    val part = if (chosen in parts) chosen else parts.first()
    val face = picture.face
    Column(modifier.fillMaxWidth()) {
        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            items(parts, key = { it.name }) { option ->
                FilterChip(
                    selected = option == part,
                    onClick = { chosen = option },
                    label = { Text(stringResource(option.label), style = MaterialTheme.typography.labelLarge) },
                    shape = CircleShape,
                    modifier = Modifier.heightIn(min = 48.dp)
                )
            }
        }
        Surface(
            color = MaterialTheme.colorScheme.surfaceContainerHighest,
            shape = RoundedCornerShape(28.dp),
            modifier = Modifier.fillMaxWidth().padding(top = 8.dp).animateContentSize(ExpressiveMotion.finiteSizeSpec())
        ) {
            Column(Modifier.padding(12.dp)) {
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(4.dp, Alignment.CenterHorizontally),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                    modifier = Modifier.fillMaxWidth().selectableGroup()
                ) {
                    val name = stringResource(part.label)
                    repeat(part.count) { index ->
                        val picked = part.get(face) == index
                        val label = stringResource(R.string.pf_part_option, name, index + 1)
                        val look = part.set(face, index)
                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier
                                .size(64.dp)
                                .clip(RoundedCornerShape(20.dp))
                                .background(if (picked) MaterialTheme.colorScheme.primaryContainer else Color.Transparent)
                                .selectable(picked, role = Role.RadioButton) {
                                    haptics.performHapticFeedback(HapticFeedbackType.SegmentTick)
                                    onChange(picture.copy(face = look))
                                }
                                .semantics { contentDescription = label }
                        ) {
                            if (part == FacePart.COLOUR) Box(Modifier.size(40.dp).clip(CircleShape).background(look.colors.fill))
                            else ProfileAvatarBadge(ProfilePicture(look).encode(), size = 54.dp, life = null)
                        }
                    }
                }
                if (picture.photo == null) Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .padding(top = 4.dp)
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(20.dp))
                        .toggleable(face.blush, role = Role.Switch) { onChange(picture.copy(face = face.copy(blush = it))) }
                        .padding(horizontal = 12.dp, vertical = 8.dp)
                ) {
                    Text(stringResource(R.string.pf_blush), style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                    Switch(checked = face.blush, onCheckedChange = null)
                }
            }
        }
    }
}

@Composable
internal fun EditorRow(
    icon: @Composable () -> Unit,
    title: String,
    detail: String,
    modifier: Modifier = Modifier,
    trailing: @Composable () -> Unit
) {
    Row(modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 14.dp), verticalAlignment = Alignment.CenterVertically) {
        icon()
        Column(Modifier.weight(1f).padding(horizontal = 14.dp)) {
            Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
            Text(detail, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Start)
        }
        trailing()
    }
}
