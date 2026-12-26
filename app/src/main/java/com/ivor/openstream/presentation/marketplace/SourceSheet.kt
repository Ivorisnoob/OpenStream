@file:OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)

package com.ivor.openstream.presentation.marketplace

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.ivor.openstream.R
import com.ivor.openstream.domain.model.ExtensionStatus
import com.ivor.openstream.domain.model.MarketplaceExtension
import com.ivor.openstream.presentation.components.SeedTheme
import kotlin.math.roundToInt

/** Everything about one source, in its own colour: what it has, how it is doing, and what to do with it. */
@Composable
internal fun SourceSheet(
    extension: MarketplaceExtension,
    collection: String,
    onDismiss: () -> Unit,
    onAdd: () -> Unit,
    onRemove: () -> Unit,
    onUpdate: () -> Unit,
    onEnabledChange: (Boolean) -> Unit
) = SeedTheme(sourceSeed(extension.key)) {
    val manifest = extension.manifest
    val links = LocalUriHandler.current
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(16.dp),
            modifier = Modifier.verticalScroll(rememberScrollState()).navigationBarsPadding().padding(start = 24.dp, end = 24.dp, bottom = 24.dp)
        ) {
            SourceFace(manifest, 104.dp)
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text(
                    manifest.name,
                    style = MaterialTheme.typography.headlineLarge,
                    fontWeight = FontWeight.Black,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.semantics { heading() }
                )
                Text(stringResource(R.string.store_from, collection), style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center)
            }
            val language = manifest.language.takeUnless { it.equals("Multi", ignoreCase = true) } ?: stringResource(R.string.store_many_languages)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterHorizontally), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                (SourceKind.entries.filter { it.of(manifest) }.map { stringResource(it.labelRes) } + language).forEach { Pill(it) }
            }
            if (manifest.description.isNotBlank()) Text(manifest.description, style = MaterialTheme.typography.bodyLarge, textAlign = TextAlign.Center)
            Standing(extension)
            if (extension.isInstalled && manifest.isSupported) UseRow(extension.isEnabled, onEnabledChange)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                val big = Modifier.weight(1f).heightIn(min = 56.dp)
                if (extension.isInstalled) FilledTonalButton(onClick = onRemove, shapes = ButtonDefaults.shapes(), modifier = big) {
                    Text(stringResource(R.string.action_remove), fontWeight = FontWeight.Bold)
                }
                if (extension.hasUpdate) Button(onClick = onUpdate, shapes = ButtonDefaults.shapes(), modifier = big) {
                    Text(stringResource(R.string.action_update), fontWeight = FontWeight.Bold)
                }
                if (!extension.isInstalled && manifest.isSupported && !extension.isGone) Button(onClick = onAdd, shapes = ButtonDefaults.shapes(), modifier = big) {
                    Text(stringResource(R.string.store_add), fontWeight = FontWeight.Bold)
                }
                if (manifest.homepage != null) FilledTonalButton(onClick = { runCatching { links.openUri(manifest.homepage) } }, shapes = ButtonDefaults.shapes(), modifier = big) {
                    Text(stringResource(R.string.up_website), fontWeight = FontWeight.Bold)
                }
            }
            // For those who want to know.
            Text(
                listOfNotNull(
                    stringResource(R.string.misc_author_version, manifest.author, manifest.versionName),
                    manifest.updatedAt.takeIf { it > 0L }?.let { stringResource(R.string.store_updated, lastSyncLabel(it)) },
                    manifest.engine.type.key
                ).joinToString(" · "),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center
            )
        }
    }
}

@Composable
private fun Pill(text: String) {
    Surface(shape = CircleShape, color = MaterialTheme.colorScheme.secondaryContainer, contentColor = MaterialTheme.colorScheme.onSecondaryContainer) {
        Text(text, style = MaterialTheme.typography.labelLarge, modifier = Modifier.padding(horizontal = 14.dp, vertical = 7.dp))
    }
}

/** How well it works: on this device once it has been tried enough, otherwise what its makers say. */
@Composable
private fun Standing(extension: MarketplaceExtension) {
    val colors = MaterialTheme.colorScheme
    val rate = extension.usage.successRate?.let { (it * 100).roundToInt() }
    val bad = extension.isGone || !extension.manifest.isSupported
    Surface(
        shape = RoundedCornerShape(28.dp),
        color = if (bad) colors.errorContainer else colors.primaryContainer,
        contentColor = if (bad) colors.onErrorContainer else colors.onPrimaryContainer,
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp), modifier = Modifier.padding(horizontal = 20.dp, vertical = 16.dp)) {
            if (!bad && rate != null) Text(stringResource(R.string.down_percent, rate), style = MaterialTheme.typography.displaySmall, fontWeight = FontWeight.Black)
            Text(
                stringResource(
                    when {
                        !extension.manifest.isSupported -> R.string.st_needs_newer_app
                        extension.isGone -> R.string.store_gone_body
                        rate != null -> R.string.store_rate_body
                        extension.manifest.isFallback -> R.string.store_backup_body
                        extension.manifest.status == ExtensionStatus.SLOW -> R.string.store_slow
                        extension.manifest.status == ExtensionStatus.BETA -> R.string.store_new_body
                        else -> R.string.store_fine_body
                    }
                ),
                style = MaterialTheme.typography.bodyLarge,
                modifier = Modifier.weight(1f)
            )
        }
    }
}

@Composable
private fun UseRow(on: Boolean, onChange: (Boolean) -> Unit) {
    Surface(shape = RoundedCornerShape(28.dp), color = MaterialTheme.colorScheme.surfaceContainerHighest, modifier = Modifier.fillMaxWidth()) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.toggleable(value = on, role = Role.Switch, onValueChange = onChange).heightIn(min = 64.dp).padding(horizontal = 20.dp)
        ) {
            Text(stringResource(R.string.sheet_use_resolving), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
            Switch(checked = on, onCheckedChange = null)
        }
    }
}
