package com.ivor.openstream.presentation.player.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp

/** A line over the video about the connection, with at most one thing to do about it. */
@Composable
internal fun PlayerNote(
    icon: ImageVector,
    text: String,
    modifier: Modifier = Modifier,
    action: String? = null,
    onAction: () -> Unit = {}
) {
    Surface(
        shape = CircleShape,
        color = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.92f),
        contentColor = MaterialTheme.colorScheme.onSurface,
        modifier = modifier.semantics { liveRegion = LiveRegionMode.Polite }
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.heightIn(min = 48.dp).padding(start = 16.dp, end = if (action == null) 20.dp else 4.dp)
        ) {
            Icon(icon, contentDescription = null, modifier = Modifier.size(20.dp))
            Text(text, style = MaterialTheme.typography.labelLarge, modifier = Modifier.weight(1f, fill = false))
            if (action != null) TextButton(onClick = onAction) { Text(action, fontWeight = FontWeight.Bold) }
        }
    }
}

/**
 * The next step down from what is on screen, for a connection that can't keep up. Before the first
 * frame there is nothing to step down from, so it is the best one that is light on data.
 */
internal fun lighterQuality(options: List<QualityOption>, selected: QualityOption?, activeHeight: Int): QualityOption? {
    val fixed = options.filter { !it.isAuto && it.height > 0 }
    val playing = activeHeight.takeIf { it > 0 } ?: selected?.takeIf { !it.isAuto }?.height
    if (playing != null) return fixed.filter { it.height < playing }.maxByOrNull { it.height }
    if (fixed.size < 2) return null
    return fixed.filter { it.height <= LIGHT_HEIGHT }.maxByOrNull { it.height } ?: fixed.minByOrNull { it.height }
}

private const val LIGHT_HEIGHT = 480
