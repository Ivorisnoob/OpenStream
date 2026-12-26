@file:OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)

package com.ivor.openstream.presentation.player.components

import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.Cast
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Dns
import androidx.compose.material.icons.filled.Tv
import androidx.compose.material.icons.filled.Wifi
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.material3.toShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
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
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.mediarouter.media.MediaRouteSelector
import androidx.mediarouter.media.MediaRouter
import com.ivor.openstream.R
import com.ivor.openstream.presentation.components.ExpressiveMotion
import com.ivor.openstream.presentation.components.squish
import com.ivor.openstream.presentation.player.session.CastStatus
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

internal class CastChoice(val label: String, val selected: Boolean, val onPick: () -> Unit)

internal class CastChoices(val title: String?, val options: List<CastChoice>)

/** Things to change about what the TV plays. Picking one closes the sheet; the one in use does nothing. */
@Composable
internal fun CastChoicesSheet(title: String, groups: List<CastChoices>, onDismiss: () -> Unit, onChooseSource: (() -> Unit)? = null) {
    val state = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val scope = rememberCoroutineScope()
    val haptics = LocalHapticFeedback.current
    fun close(then: () -> Unit) {
        haptics.performHapticFeedback(HapticFeedbackType.SegmentTick)
        scope.launch { state.hide() }.invokeOnCompletion {
            onDismiss()
            then()
        }
    }
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = state) {
        LazyColumn(
            verticalArrangement = Arrangement.spacedBy(2.dp),
            modifier = Modifier.fillMaxWidth().navigationBarsPadding().padding(horizontal = 16.dp)
        ) {
            item { SheetTitle(title) }
            if (onChooseSource != null) item {
                ChoiceRow(stringResource(R.string.player_other_source), Icons.Default.Dns, selected = false, first = true, last = true) { close(onChooseSource) }
            }
            groups.filter { it.options.isNotEmpty() }.forEach { group ->
                if (group.title != null) item {
                    Text(
                        group.title,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.padding(start = 12.dp, top = 16.dp, bottom = 6.dp).semantics { heading() }
                    )
                }
                itemsIndexed(group.options) { index, option ->
                    ChoiceRow(
                        option.label,
                        icon = if (option.selected) Icons.Default.Check else null,
                        selected = option.selected,
                        first = index == 0,
                        last = index == group.options.lastIndex
                    ) { close { if (!option.selected) option.onPick() } }
                }
            }
            item { Box(Modifier.size(16.dp)) }
        }
    }
}

@Composable
private fun ChoiceRow(label: String, icon: ImageVector?, selected: Boolean, first: Boolean, last: Boolean, onClick: () -> Unit) {
    val top = if (first) 24.dp else 6.dp
    val bottom = if (last) 24.dp else 6.dp
    Surface(
        onClick = onClick,
        shape = if (selected) RoundedCornerShape(24.dp) else RoundedCornerShape(top, top, bottom, bottom),
        color = if (selected) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceContainerHighest,
        modifier = Modifier.fillMaxWidth().semantics { this.selected = selected }
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.heightIn(min = 60.dp).padding(horizontal = 20.dp, vertical = 8.dp)) {
            Text(label, style = MaterialTheme.typography.titleMedium, fontWeight = if (selected) FontWeight.Black else FontWeight.Medium, modifier = Modifier.weight(1f))
            if (icon != null) Icon(icon, contentDescription = null, modifier = Modifier.padding(start = 12.dp))
        }
    }
}

@Composable
private fun SheetTitle(text: String) {
    Text(
        text,
        style = MaterialTheme.typography.headlineMedium,
        fontWeight = FontWeight.Black,
        maxLines = 2,
        overflow = TextOverflow.Ellipsis,
        modifier = Modifier.padding(start = 8.dp, end = 8.dp, bottom = 16.dp).semantics { heading() }
    )
}

/**
 * Lists Cast receivers on the network (scanning while open) and, while casting, offers to stop.
 * Picking a device starts a session through the Cast framework; [CastStatus] reports the rest, and
 * the sheet stays until the TV answers, so a connection that fails is seen.
 */
@Composable
fun CastDeviceSheet(
    selector: MediaRouteSelector?,
    status: CastStatus,
    onStopCasting: () -> Unit,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val haptics = LocalHapticFeedback.current
    val router = remember(context) { MediaRouter.getInstance(context.applicationContext) }
    var routes by remember { mutableStateOf<List<MediaRouter.RouteInfo>>(emptyList()) }

    DisposableEffect(selector) {
        if (selector == null) return@DisposableEffect onDispose {}
        fun refresh() {
            routes = router.routes.filter { !it.isDefaultOrBluetooth && it.isEnabled && it.matchesSelector(selector) }
        }
        val callback = object : MediaRouter.Callback() {
            override fun onRouteAdded(router: MediaRouter, route: MediaRouter.RouteInfo) = refresh()
            override fun onRouteRemoved(router: MediaRouter, route: MediaRouter.RouteInfo) = refresh()
            override fun onRouteChanged(router: MediaRouter, route: MediaRouter.RouteInfo) = refresh()
            override fun onRouteSelected(router: MediaRouter, route: MediaRouter.RouteInfo) = refresh()
        }
        router.addCallback(selector, callback, MediaRouter.CALLBACK_FLAG_PERFORM_ACTIVE_SCAN)
        refresh()
        onDispose { router.removeCallback(callback) }
    }

    /** The TV that was tapped and hasn't answered yet, by id and name. */
    var waitingFor by remember { mutableStateOf<Pair<String, String>?>(null) }
    var unreachable by remember { mutableStateOf<String?>(null) }
    var wasConnecting by remember { mutableStateOf(false) }
    val latestDismiss by rememberUpdatedState(onDismiss)
    LaunchedEffect(status, waitingFor) {
        val waiting = waitingFor ?: return@LaunchedEffect
        when {
            status.isCasting -> {
                haptics.performHapticFeedback(HapticFeedbackType.Confirm)
                latestDismiss()
            }
            status.connecting -> wasConnecting = true
            else -> {
                // Between connecting and connected there is a moment that is neither. One that
                // never even starts connecting gets longer.
                delay(if (wasConnecting) 2_000 else 15_000)
                haptics.performHapticFeedback(HapticFeedbackType.Reject)
                unreachable = waiting.second
                waitingFor = null
                wasConnecting = false
            }
        }
    }

    // Phone only: on TV the cast sheet is never opened (its only triggers are
    // guarded by tvControls in PlayerScreen), so this ModalBottomSheet is
    // unreachable from TvNavigation.
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .navigationBarsPadding()
                .padding(start = 20.dp, end = 20.dp, bottom = 20.dp)
                .animateContentSize(ExpressiveMotion.finiteSizeSpec())
        ) {
            if (status.isCasting) {
                LittleTv(artworkUrl = null, on = true, modifier = Modifier.width(200.dp).padding(vertical = 12.dp))
                SheetTitle(stringResource(R.string.player_playing_on, status.deviceName.orEmpty()))
                Tip(Icons.AutoMirrored.Filled.VolumeUp, stringResource(R.string.cast_volume_tip))
                Tip(Icons.Default.Wifi, stringResource(R.string.player_cast_phone_wifi))
                Button(
                    onClick = {
                        haptics.performHapticFeedback(HapticFeedbackType.Confirm)
                        onStopCasting()
                        onDismiss()
                    },
                    shapes = ButtonDefaults.shapes(),
                    modifier = Modifier.padding(top = 20.dp).fillMaxWidth().heightIn(min = 60.dp)
                ) { Text(stringResource(R.string.action_stop_casting), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold) }
                return@Column
            }

            SheetTitle(stringResource(R.string.cast_where))
            unreachable?.let {
                Text(
                    stringResource(R.string.cast_unreachable, it),
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.error,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.padding(bottom = 12.dp).semantics { liveRegion = LiveRegionMode.Polite }
                )
            }
            if (routes.isEmpty()) LookingForTvs()
            else Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                routes.forEach { route ->
                    DeviceCard(
                        route,
                        connecting = waitingFor?.first == route.id || route.connectionState == MediaRouter.RouteInfo.CONNECTION_STATE_CONNECTING,
                        enabled = waitingFor == null
                    ) {
                        haptics.performHapticFeedback(HapticFeedbackType.ContextClick)
                        unreachable = null
                        waitingFor = route.id to route.name
                        router.selectRoute(route)
                    }
                }
            }
        }
    }
}

@Composable
private fun DeviceCard(route: MediaRouter.RouteInfo, connecting: Boolean, enabled: Boolean, onClick: () -> Unit) {
    val interaction = remember { MutableInteractionSource() }
    val colors = MaterialTheme.colorScheme
    Surface(
        onClick = onClick,
        enabled = enabled,
        interactionSource = interaction,
        shape = RoundedCornerShape(32.dp),
        color = if (connecting) colors.primaryContainer else colors.surfaceContainerHighest,
        modifier = Modifier.fillMaxWidth().squish(interaction, 0.98f)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(14.dp)) {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier.size(60.dp).clip(MaterialShapes.Cookie9Sided.toShape()).background(colors.primary)
            ) {
                if (connecting) LoadingIndicator(color = colors.onPrimary, modifier = Modifier.size(40.dp))
                else Icon(
                    if (route.deviceType == MediaRouter.RouteInfo.DEVICE_TYPE_TV) Icons.Default.Tv else Icons.Default.Cast,
                    contentDescription = null,
                    tint = colors.onPrimary
                )
            }
            Column(Modifier.weight(1f).padding(horizontal = 16.dp)) {
                Text(route.name, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Black, maxLines = 1, overflow = TextOverflow.Ellipsis)
                (if (connecting) stringResource(R.string.cast_connecting) else route.description)?.let {
                    Text(it, style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
        }
    }
}

/** Rings going out from a TV, and after a while what to check. */
@Composable
private fun LookingForTvs() {
    var takingLong by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        delay(8_000)
        takingLong = true
    }
    val still = ExpressiveMotion.reducedMotion()
    val wave = if (still) null else rememberInfiniteTransition(label = "Looking")
        .animateFloat(0f, 1f, infiniteRepeatable(tween(2_600, easing = LinearEasing)), label = "Rings")
    val colors = MaterialTheme.colorScheme
    val ring = colors.primary
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier.size(200.dp).drawBehind {
            val from = 40.dp.toPx()
            val reach = size.minDimension / 2 - from
            repeat(3) { index ->
                val at = ((wave?.value ?: 0.2f) + index / 3f) % 1f
                drawCircle(ring.copy(alpha = (1f - at) * 0.5f), from + reach * at, style = Stroke(3.dp.toPx()))
            }
        }
    ) {
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier.size(88.dp).clip(MaterialShapes.Cookie9Sided.toShape()).background(colors.primary)
        ) { Icon(Icons.Default.Tv, contentDescription = null, tint = colors.onPrimary, modifier = Modifier.size(40.dp)) }
    }
    Text(
        stringResource(if (takingLong) R.string.cast_none_yet else R.string.cast_looking),
        style = MaterialTheme.typography.bodyLarge,
        color = colors.onSurfaceVariant,
        textAlign = TextAlign.Center,
        modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp).semantics { liveRegion = LiveRegionMode.Polite }
    )
}

@Composable
private fun Tip(icon: ImageVector, text: String) {
    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 6.dp)) {
        Icon(icon, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
        Text(text, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.padding(start = 16.dp))
    }
}
