package com.ivor.openstream.presentation.marketplace

import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import com.ivor.openstream.R
import com.ivor.openstream.domain.model.ExtensionRepo
import com.ivor.openstream.domain.model.MarketplaceExtension
import java.util.concurrent.TimeUnit
import kotlin.math.roundToInt

@Composable
fun extensionSubtitle(extension: MarketplaceExtension, repoLabel: String? = null): String {
    val manifest = extension.manifest
    val parts = mutableListOf<String>()
    repoLabel?.takeIf { it.isNotBlank() }?.let { parts += it }
    parts += manifest.language
    parts += "v${manifest.versionName}"
    if (manifest.installs > 0) parts += stringResource(R.string.misc_installs, formatCount(manifest.installs))
    extension.usage.successRate?.let { parts += stringResource(R.string.misc_success_rate, (it * 100).roundToInt()) }
    if (manifest.isFallback) parts += stringResource(R.string.mk_fallback_tag)
    return parts.joinToString(" · ")
}

/**
 * The repository an extension was installed from, as shown beside it: "Official" for the one that
 * ships with the app, otherwise the repository's own name.
 */
@Composable
fun extensionRepoLabel(repos: List<ExtensionRepo>, repoId: String): String {
    val repo = repos.firstOrNull { it.id == repoId }
    return if (repo?.isBuiltIn == true) {
        stringResource(R.string.src_repo_official)
    } else {
        repo?.name.orEmpty().ifEmpty { stringResource(R.string.st_unknown_repo) }
    }
}

fun formatCount(value: Long): String = when {
    value >= 1_000_000 -> "${value / 100_000 / 10.0}M"
    value >= 1_000 -> "${value / 100 / 10.0}k"
    else -> value.toString()
}

@Composable
fun lastSyncLabel(timestamp: Long): String {
    if (timestamp <= 0L) return stringResource(R.string.up_never_synced)
    val elapsed = System.currentTimeMillis() - timestamp
    val minutes = TimeUnit.MILLISECONDS.toMinutes(elapsed)
    val hours = TimeUnit.MILLISECONDS.toHours(elapsed)
    val days = TimeUnit.MILLISECONDS.toDays(elapsed)
    return when {
        minutes < 1 -> stringResource(R.string.hi_just_now)
        minutes < 60 -> stringResource(R.string.misc_mins_ago, minutes)
        hours < 24 -> stringResource(R.string.misc_hours_ago, hours)
        days < 30 -> stringResource(R.string.misc_days_ago, days)
        else -> stringResource(R.string.misc_months_ago, days / 30)
    }
}
