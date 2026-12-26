@file:OptIn(ExperimentalMaterial3ExpressiveApi::class)

package com.ivor.openstream.presentation.player.components

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RadialGradient
import android.graphics.Rect
import android.graphics.Shader
import androidx.annotation.StringRes
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.foundation.Image
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.graphics.createBitmap
import androidx.core.graphics.scale
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import coil3.SingletonImageLoader
import coil3.request.ImageRequest
import coil3.request.SuccessResult
import coil3.request.allowHardware
import coil3.toBitmap
import com.ivor.openstream.R
import com.ivor.openstream.data.playback.LookPainter
import com.ivor.openstream.data.playback.moves
import com.ivor.openstream.data.settings.VideoShaderCustomization
import com.ivor.openstream.data.settings.VideoShaderPreset
import com.ivor.openstream.presentation.components.ExpressiveMotion
import com.ivor.openstream.presentation.components.squish
import java.lang.ref.SoftReference
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

// The picture looks, each shown on a real picture rather than described: in Settings and in the player.

/** What a look is for, which is how the gallery is sorted. */
internal enum class LookGroup(@StringRes val titleRes: Int) {
    MOOD(R.string.look_group_mood),
    ANIME(R.string.look_group_anime),
    FUN(R.string.look_group_fun),
    YOURS(R.string.look_group_yours)
}

internal val VideoShaderPreset.group: LookGroup
    get() = when (this) {
        VideoShaderPreset.NONE, VideoShaderPreset.VIVID, VideoShaderPreset.CLARITY, VideoShaderPreset.FILM,
        VideoShaderPreset.NOIR, VideoShaderPreset.NEON, VideoShaderPreset.DREAM -> LookGroup.MOOD
        VideoShaderPreset.ANIME, VideoShaderPreset.ANIMATION_RESTORE, VideoShaderPreset.ANIMATION_DENOISE -> LookGroup.ANIME
        VideoShaderPreset.VINTAGE, VideoShaderPreset.VHS, VideoShaderPreset.CRT, VideoShaderPreset.PIXEL,
        VideoShaderPreset.COMIC, VideoShaderPreset.SKETCH, VideoShaderPreset.NIGHT_VISION -> LookGroup.FUN
        VideoShaderPreset.CUSTOM -> LookGroup.YOURS
    }

// region The picture they are shown on

/** The picture the looks are shown on. */
@Stable
internal class LookStill(val source: String?, val bitmap: Bitmap) {
    val plain: ImageBitmap = bitmap.asImageBitmap()

    /** This still in each look, small; filled in one by one. */
    val looks = mutableStateMapOf<VideoShaderPreset, ImageBitmap>()
}

private object LookStills {
    private const val WIDTH = 960
    private const val HEIGHT = 540
    private const val PATIENCE_MS = 4_000L

    /** Coming back to the page finds everything already drawn, unless memory was needed. */
    private var last = SoftReference<LookStill>(null)

    fun known(source: String?): LookStill? = last.get()?.takeIf { it.source == source }

    suspend fun find(context: Context, source: String?): LookStill = known(source) ?: withContext(Dispatchers.Default) {
        val picture = source?.let { withTimeoutOrNull(PATIENCE_MS) { load(context, it) } }
        LookStill(source, picture ?: evening()).also { if (picture != null || source == null) last = SoftReference(it) }
    }

    private suspend fun load(context: Context, source: String): Bitmap? {
        val request = ImageRequest.Builder(context).data(source).size(WIDTH, HEIGHT).allowHardware(false).build()
        val bitmap = (SingletonImageLoader.get(context).execute(request) as? SuccessResult)?.image?.toBitmap() ?: return null
        // The middle of it, in the shape of a video.
        val wide = bitmap.width * HEIGHT > bitmap.height * WIDTH
        val w = if (wide) bitmap.height * WIDTH / HEIGHT else bitmap.width
        val h = if (wide) bitmap.height else bitmap.width * HEIGHT / WIDTH
        val left = (bitmap.width - w) / 2
        val top = (bitmap.height - h) / 2
        return createBitmap(WIDTH, HEIGHT).also {
            Canvas(it).drawBitmap(bitmap, Rect(left, top, left + w, top + h), Rect(0, 0, WIDTH, HEIGHT), Paint(Paint.FILTER_BITMAP_FLAG))
        }
    }

    /** An evening by a lake, for before anything has been watched: bright, dark, warm and cold in one picture. */
    private fun evening(): Bitmap = createBitmap(WIDTH, HEIGHT).also { bitmap ->
        val canvas = Canvas(bitmap)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        val shore = 360f
        fun fill(top: Float, bottom: Float, vararg colors: Long) {
            paint.shader = LinearGradient(0f, top, 0f, bottom, colors.map { it.toInt() }.toIntArray(), null, Shader.TileMode.CLAMP)
            canvas.drawRect(0f, top, WIDTH.toFloat(), bottom, paint)
            paint.shader = null
        }
        fun ridge(color: Long, vararg points: Float) {
            val path = Path().apply {
                moveTo(0f, shore)
                points.toList().chunked(2).forEach { (x, y) -> lineTo(x, y) }
                lineTo(WIDTH.toFloat(), shore)
                close()
            }
            paint.color = color.toInt()
            canvas.drawPath(path, paint)
        }
        fill(0f, shore, 0xFF1B2A5C, 0xFF6B3F87, 0xFFE8705F, 0xFFFFC46B)
        paint.shader = RadialGradient(640f, 268f, 190f, 0xE6FFF1C4.toInt(), 0x00FFC46B, Shader.TileMode.CLAMP)
        canvas.drawCircle(640f, 268f, 190f, paint)
        paint.shader = null
        paint.color = 0xFFFFF6D8.toInt()
        canvas.drawCircle(640f, 268f, 44f, paint)
        ridge(0xFF7A4B80, 0f, 250f, 120f, 176f, 230f, 262f, 340f, 196f, 470f, 300f, 600f, 330f, 760f, 262f, 880f, 214f, 960f, 268f)
        ridge(0xFF3A2C5E, 0f, 300f, 90f, 270f, 210f, 332f, 330f, 300f, 460f, 346f, 700f, 350f, 820f, 306f, 960f, 326f)
        fill(shore, HEIGHT.toFloat(), 0xFFE9886A, 0xFF7C4A86, 0xFF1F2857)
        paint.color = 0xB3FFE3A8.toInt()
        for (i in 0 until 9) {
            val half = 70f - i * 5f
            canvas.drawRoundRect(640f - half, shore + 8f + i * 18f, 640f + half, shore + 13f + i * 18f, 3f, 3f, paint)
        }
        // A cabin with its lights on.
        paint.color = 0xFF2B1F3D.toInt()
        canvas.drawRect(170f, 300f, 300f, 372f, paint)
        canvas.drawPath(Path().apply { moveTo(154f, 304f); lineTo(235f, 250f); lineTo(316f, 304f); close() }, paint)
        paint.color = 0xFFFFD36B.toInt()
        canvas.drawRect(190f, 318f, 220f, 344f, paint)
        canvas.drawRect(248f, 318f, 278f, 344f, paint)
        // A red boat.
        paint.color = 0xFFD8323C.toInt()
        canvas.drawPath(Path().apply { moveTo(700f, 440f); lineTo(880f, 440f); lineTo(846f, 476f); lineTo(730f, 476f); close() }, paint)
        paint.color = 0xFFF4F1E8.toInt()
        canvas.drawPath(Path().apply { moveTo(786f, 326f); lineTo(786f, 430f); lineTo(862f, 430f); close() }, paint)
        paint.color = 0xFF2F9E8F.toInt()
        canvas.drawPath(Path().apply { moveTo(776f, 346f); lineTo(776f, 430f); lineTo(722f, 430f); close() }, paint)
    }
}

/**
 * The picture at [source], or a drawn scene when there is none or it can't be loaded.
 *
 * @param known false while the page is still finding out which picture to use.
 */
@Composable
internal fun rememberLookStill(source: String?, known: Boolean = true): LookStill? {
    val context = LocalContext.current
    val still by produceState(if (known) LookStills.known(source) else null, source, known) {
        if (known && value == null) value = LookStills.find(context, source)
    }
    return still
}

private const val SMALL_WIDTH = 320
private const val SMALL_HEIGHT = 180

/** A moment in which grain, wobble and rolling bars all show. */
private const val STILL_TIME_US = 3_200_000L

/** Draws this still in every look, in the order the gallery shows them. */
@Composable
private fun PaintLooks(still: LookStill?, ownShader: String) {
    LaunchedEffect(still, ownShader) {
        if (still == null) return@LaunchedEffect
        val missing = VideoShaderPreset.entries.filter { it == VideoShaderPreset.CUSTOM || it !in still.looks }.sortedBy { it.group }
        val painter = LookPainter(still.bitmap.scale(SMALL_WIDTH, SMALL_HEIGHT))
        try {
            missing.forEach { preset ->
                val look = VideoShaderCustomization(masterEnabled = true, activePreset = preset, customShaderSource = ownShader)
                painter.paint(look, STILL_TIME_US)?.let { still.looks[preset] = it.asImageBitmap() }
            }
        } finally {
            painter.close()
        }
    }
}

// endregion

/**
 * The look on a big picture, moving if the look moves. Hold it to see the picture without.
 */
@Composable
internal fun LookStage(still: LookStill?, look: VideoShaderCustomization, modifier: Modifier = Modifier) {
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val moving = look.moves && !ExpressiveMotion.reducedMotion()
    val painter = remember(still) { still?.let { LookPainter(it.bitmap) } }
    DisposableEffect(painter) { onDispose { painter?.close() } }
    var painted by remember(still) { mutableStateOf<ImageBitmap?>(null) }
    // Drawn in turn, so the one on screen is never the one being drawn.
    val reel = remember(still) { still?.let { List(3) { _ -> createBitmap(it.bitmap.width, it.bitmap.height) } }.orEmpty() }
    var turn by remember(still) { mutableStateOf(0) }
    LaunchedEffect(painter, look, moving) {
        if (painter == null) return@LaunchedEffect
        if (!look.isEffectActive) {
            painted = null
            return@LaunchedEffect
        }
        lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            val start = System.nanoTime()
            do {
                val time = STILL_TIME_US + (System.nanoTime() - start) / 1_000
                turn = (turn + 1) % reel.size
                painted = painter.paint(look, time, reel[turn])?.asImageBitmap()
                delay(50)
            } while (moving)
        }
    }
    var held by remember { mutableStateOf(false) }
    Surface(shape = RoundedCornerShape(32.dp), color = MaterialTheme.colorScheme.surfaceContainerHighest, modifier = modifier.aspectRatio(16f / 9f)) {
        Box(
            Modifier.pointerInput(Unit) {
                detectTapGestures(
                    onPress = {
                        held = true
                        tryAwaitRelease()
                        held = false
                    }
                )
            }
        ) {
            val shown = if (held) still?.plain else painted ?: still?.plain
            if (shown != null) Image(shown, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
            if (look.isEffectActive && still != null) Surface(
                shape = CircleShape,
                color = MaterialTheme.colorScheme.inverseSurface.copy(alpha = 0.86f),
                contentColor = MaterialTheme.colorScheme.inverseOnSurface,
                modifier = Modifier.align(Alignment.BottomStart).padding(12.dp)
            ) {
                Text(
                    stringResource(if (held) R.string.vsp_preset_none else R.string.look_hold),
                    style = MaterialTheme.typography.labelLarge,
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp)
                )
            }
        }
    }
}

/** Every look as a small picture of itself, sorted by what it is for. */
internal fun LazyListScope.lookGallery(
    still: LookStill?,
    look: VideoShaderCustomization,
    columns: Int,
    onPick: (VideoShaderPreset) -> Unit
) {
    LookGroup.entries.forEach { group ->
        item(key = group.name) { PageHeading(stringResource(group.titleRes)) }
        VideoShaderPreset.entries.filter { it.group == group }.chunked(columns).forEach { row ->
            item(key = "looks-${row.first().id}") {
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth().padding(bottom = 10.dp)) {
                    row.forEach { preset ->
                        LookTile(preset, still?.looks?.get(preset), selected = look.activePreset == preset, Modifier.weight(1f)) { onPick(preset) }
                    }
                    repeat(columns - row.size) { Spacer(Modifier.weight(1f)) }
                }
            }
        }
    }
}

@Composable
private fun LookTile(preset: VideoShaderPreset, picture: ImageBitmap?, selected: Boolean, modifier: Modifier, onClick: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    val interaction = remember { MutableInteractionSource() }
    val corner by animateDpAsState(if (selected) 26.dp else 16.dp, ExpressiveMotion.spatialSpec(), label = "Look corner")
    val shape = RoundedCornerShape(corner.coerceAtLeast(0.dp))
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = modifier
            .squish(interaction)
            .clip(RoundedCornerShape(20.dp))
            .selectable(selected = selected, interactionSource = interaction, indication = null, role = Role.RadioButton, onClick = onClick)
    ) {
        Box(Modifier.fillMaxWidth().aspectRatio(16f / 9f)) {
            Surface(shape = shape, color = colors.surfaceContainerHighest, contentColor = colors.onSurfaceVariant, modifier = Modifier.fillMaxSize()) {
                // The icon stands in until the picture is drawn, and stays where it can't be.
                if (picture != null) Image(picture, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
                else Box(contentAlignment = Alignment.Center) { Icon(preset.icon, contentDescription = null) }
            }
            if (selected) {
                Box(Modifier.matchParentSize().border(4.dp, colors.primary, shape))
                Surface(shape = CircleShape, color = colors.primary, contentColor = colors.onPrimary, modifier = Modifier.align(Alignment.BottomEnd).padding(6.dp).size(24.dp)) {
                    Icon(Icons.Default.Check, contentDescription = null, modifier = Modifier.padding(4.dp))
                }
            }
        }
        Text(
            stringResource(preset.titleRes),
            style = MaterialTheme.typography.labelLarge,
            fontWeight = if (selected) FontWeight.Black else FontWeight.SemiBold,
            color = if (selected) colors.primary else colors.onSurface,
            textAlign = TextAlign.Center,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(horizontal = 2.dp, vertical = 6.dp)
        )
    }
}

/** The sliders that tune whichever look is on, and the way back. */
@Composable
internal fun FineTune(
    look: VideoShaderCustomization,
    onPreview: (VideoShaderCustomization) -> Unit,
    onChange: (VideoShaderCustomization) -> Unit
) {
    Column {
        PageHeading(stringResource(R.string.sp_video_shaders_picture))
        Surface(shape = RoundedCornerShape(28.dp), color = MaterialTheme.colorScheme.surfaceContainerHigh, modifier = Modifier.fillMaxWidth()) {
            Column(Modifier.padding(16.dp)) {
                ShaderPictureSliders(settings = look, onPreview = onPreview, onChange = onChange)
                if (!look.isPictureNeutral) FilledTonalButton(
                    onClick = { onChange(look.withNeutralPicture()) },
                    shapes = ButtonDefaults.shapes(),
                    modifier = Modifier.fillMaxWidth().padding(top = 8.dp).heightIn(min = 48.dp)
                ) { Text(stringResource(R.string.vs_reset_picture), fontWeight = FontWeight.Bold) }
            }
        }
    }
}

/** Keeps the gallery's pictures coming while it is on screen. */
@Composable
internal fun rememberGallery(source: String?, known: Boolean, ownShader: String): LookStill? {
    val still = rememberLookStill(source, known)
    PaintLooks(still, ownShader)
    return still
}

/** The player's Looks page. The video itself is behind it, so picking one shows it there too. */
@Composable
internal fun LooksPage(model: PlayerSettingsModel, actions: PlayerSettingsActions) {
    val look = model.videoShaders.asShown()
    val still = rememberGallery(model.artwork, known = true, look.customShaderSource)
    LazyColumn(contentPadding = PagePadding) {
        lookGallery(still, look, columns = 3) { actions.onVideoShadersChange(look.selectPreset(it)) }
        item(key = "fine-tune") { FineTune(look, actions.onPreviewVideoShaders, actions.onVideoShadersChange) }
    }
}
