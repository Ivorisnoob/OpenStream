package com.ivor.openstream.presentation.profiles

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.size
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.toShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import com.ivor.openstream.data.images.ProfilePhotos
import com.ivor.openstream.domain.model.ProfilePicture
import com.ivor.openstream.ui.theme.artworkColorScheme

/** The colour the pages about someone are made from. */
internal fun profileSeed(avatar: String?): Color = ProfilePicture.decode(avatar).face.colors.accent

/** A quiet surface in someone's colour, and what is drawn on it. Unlike their face, it follows the theme. */
@Composable
internal fun avatarColors(avatar: String?): Pair<Color, Color> {
    val dark = MaterialTheme.colorScheme.background.luminance() < 0.5f
    return remember(avatar, dark) { artworkColorScheme(profileSeed(avatar), dark).let { it.primaryContainer to it.onPrimaryContainer } }
}

/**
 * A profile's picture: their photo in the shape they picked, else their face. It draws its own
 * outline, ears and hat included, so nothing should clip or frame it. Decorative; callers label it.
 *
 * @param avatar what the profile has saved.
 * @param life blinks and looks about; null for a still picture.
 * @param mood overrides the look on its face.
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun ProfileAvatarBadge(
    avatar: String,
    size: Dp,
    modifier: Modifier = Modifier,
    life: FaceLife? = rememberFaceLife(),
    mood: FaceMood? = null
) {
    val picture = remember(avatar) { ProfilePicture.decode(avatar) }
    val shape = picture.face.polygon.toShape()
    val photo = rememberPhoto(picture)
    if (photo != null) {
        AsyncImage(
            model = photo,
            contentDescription = null,
            contentScale = ContentScale.Crop,
            modifier = modifier.size(size).clip(shape).background(picture.face.colors.fill)
        )
        return
    }
    val head = remember(picture.face.shape) { FaceHead(picture.face.polygon) }
    val page = MaterialTheme.colorScheme.background
    val edge = MaterialTheme.colorScheme.outline.takeIf { contrast(picture.face.colors.fill, page) < 1.5f }
    Spacer(
        modifier
            .size(size)
            .graphicsLayer {
                val squash = life?.squash?.value ?: 0f
                transformOrigin = TransformOrigin(0.5f, 1f)
                scaleX = 1f + 0.12f * squash
                scaleY = 1f - 0.16f * squash
                rotationZ = life?.roll ?: 0f
            }
            .drawWithCache {
                val body = shape.createOutline(Size(this.size.width * BODY, this.size.height * BODY), layoutDirection, this)
                onDrawBehind { drawStreamFace(picture.face, body, head, life, mood ?: life?.mood ?: FaceMood.Own, edge) }
            }
    )
}

/** Their photo's file, or null when there is none or it is gone. */
@Composable
internal fun rememberPhoto(picture: ProfilePicture) = LocalContext.current.let { context ->
    remember(picture.photo) { picture.photo?.let { ProfilePhotos.file(context, it) }?.takeIf { it.exists() } }
}

private fun contrast(a: Color, b: Color): Float =
    (maxOf(a.luminance(), b.luminance()) + 0.05f) / (minOf(a.luminance(), b.luminance()) + 0.05f)

/** Avatar size for small places like the Home top bar. */
val SmallAvatar = 40.dp
