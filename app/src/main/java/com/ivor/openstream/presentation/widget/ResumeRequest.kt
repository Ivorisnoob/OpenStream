package com.ivor.openstream.presentation.widget

import android.content.Context
import android.content.Intent
import android.net.Uri
import com.ivor.openstream.MainActivity

/** Something to resume from the home screen; [nonce] makes tapping the same row twice count. */
data class ResumeRequest(
    /** Whose progress the row came from; ignored when someone else is active by now. */
    val profileId: Long,
    val mediaType: String,
    val tmdbId: Int,
    val season: Int,
    val episode: Int,
    val nonce: Long = System.nanoTime()
) {
    /** The link is unique per episode, which is what keeps the rows' pending intents apart. */
    fun toIntent(context: Context): Intent = Intent(context, MainActivity::class.java)
        .setAction(ACTION)
        .setData(Uri.parse("openstream://resume/$profileId/$mediaType/$tmdbId/$season/$episode"))
        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)

    companion object {
        private const val ACTION = "com.ivor.openstream.RESUME"

        fun from(intent: Intent?): ResumeRequest? {
            if (intent?.action != ACTION) return null
            val parts = intent.data?.pathSegments?.takeIf { it.size == 5 } ?: return null
            return ResumeRequest(
                profileId = parts[0].toLongOrNull() ?: return null,
                mediaType = parts[1].takeIf { it == "movie" || it == "tv" } ?: return null,
                tmdbId = parts[2].toIntOrNull() ?: return null,
                season = parts[3].toIntOrNull() ?: return null,
                episode = parts[4].toIntOrNull() ?: return null
            )
        }
    }
}
