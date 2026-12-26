package com.ivor.openstream.presentation.widget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.res.Configuration
import android.graphics.Bitmap
import android.graphics.BitmapShader
import android.graphics.Canvas
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Shader
import android.util.Log
import android.view.View
import android.widget.RemoteViews
import coil3.SingletonImageLoader
import coil3.request.ImageRequest
import coil3.request.allowHardware
import coil3.toBitmap
import com.ivor.openstream.MainActivity
import com.ivor.openstream.R
import com.ivor.openstream.data.images.TmdbImages
import com.ivor.openstream.data.local.dao.WatchProgressDao
import com.ivor.openstream.data.local.entity.WatchProgressEntity
import com.ivor.openstream.data.repository.ProfileRepository
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withTimeoutOrNull
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Draws the Continue watching widgets for the active profile and keeps them current while the app
 * runs. Progress only changes while the app runs, so the widget needs no timer of its own.
 *
 * A profile with a PIN shows no titles: the home screen is open to anyone holding the phone.
 */
@OptIn(ExperimentalCoroutinesApi::class, FlowPreview::class)
@Singleton
class ContinueWatchingWidgetUpdater @Inject constructor(
    @ApplicationContext private val context: Context,
    private val progressDao: WatchProgressDao,
    profileRepository: ProfileRepository
) {
    private data class Row(val request: ResumeRequest, val title: String, val image: String?, val upNext: Boolean, val percent: Int)
    private data class Content(val rows: List<Row>, val locked: Boolean)

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val drawing = Mutex()
    private var started = false

    /** Read for the profile's own id, so a switch can never show one person's rows as another's. */
    private val content: Flow<Content> = profileRepository.activeProfile
        .filterNotNull()
        .map { it.id to it.hasPin }
        .distinctUntilChanged()
        .flatMapLatest { (id, hasPin) ->
            if (hasPin) {
                flowOf(Content(emptyList(), locked = true))
            } else {
                progressDao.observeContinueWatching(id, MAX_ROWS).map { rows ->
                    Content(rows.map { it.toRow() }, locked = false)
                }
            }
        }
        .distinctUntilChanged()

    /** Follows the active profile's progress; call once from [com.ivor.openstream.OpenStreamApp.onCreate]. */
    fun start() {
        if (started) return
        started = true
        scope.launch { content.debounce(SETTLE_MS).collectLatest { draw(it) } }
    }

    /** Draws every widget now: one was added or resized. */
    suspend fun redraw() = draw(content.first())

    private suspend fun draw(content: Content) {
        val manager: AppWidgetManager = AppWidgetManager.getInstance(context) ?: return
        val ids = manager.getAppWidgetIds(ComponentName(context, ContinueWatchingWidget::class.java))
        if (ids.isEmpty()) return
        try {
            val images = coroutineScope {
                content.rows.map { row -> async { row.image?.let { loadImage(it) } } }.awaitAll()
            }
            drawing.withLock {
                ids.forEach { id -> manager.updateAppWidget(id, buildViews(content, images, rowsThatFit(manager, id))) }
            }
        } catch (error: Exception) {
            // Let a newer draw cancel this one; anything else must not take the app down.
            currentCoroutineContext().ensureActive()
            Log.w(TAG, "Could not draw the widget: ${error.message}")
        }
    }

    private fun buildViews(content: Content, images: List<Bitmap?>, rowCount: Int): RemoteViews {
        val views = RemoteViews(context.packageName, R.layout.widget_continue_watching)
        views.setTextViewText(R.id.widget_title, context.getString(R.string.home_continue_watching))
        views.setOnClickPendingIntent(android.R.id.background, openApp())
        views.removeAllViews(R.id.widget_rows)
        content.rows.take(rowCount).forEachIndexed { index, row ->
            views.addView(R.id.widget_rows, buildRow(row, images.getOrNull(index)))
        }
        views.setViewVisibility(R.id.widget_message, if (content.rows.isEmpty()) View.VISIBLE else View.GONE)
        views.setTextViewText(
            R.id.widget_message,
            context.getString(if (content.locked) R.string.widget_locked else R.string.widget_empty)
        )
        return views
    }

    private fun buildRow(row: Row, image: Bitmap?): RemoteViews {
        val views = RemoteViews(context.packageName, R.layout.widget_continue_row)
        views.setTextViewText(R.id.widget_row_title, row.title)
        val request = row.request
        val subtitle = if (request.mediaType == "movie") null else {
            val code = context.getString(R.string.li_episode_code, request.season, request.episode)
            if (row.upNext) "${context.getString(R.string.player_up_next)} · $code" else code
        }
        views.setTextViewText(R.id.widget_row_subtitle, subtitle.orEmpty())
        views.setViewVisibility(R.id.widget_row_subtitle, if (subtitle == null) View.GONE else View.VISIBLE)
        views.setProgressBar(R.id.widget_row_progress, 100, row.percent, false)
        views.setViewVisibility(R.id.widget_row_progress, if (row.percent > 0) View.VISIBLE else View.INVISIBLE)
        if (image != null) views.setImageViewBitmap(R.id.widget_row_image, image)
        views.setOnClickPendingIntent(R.id.widget_row, activity(request.toIntent(context)))
        return views
    }

    private fun openApp(): PendingIntent = activity(
        Intent(context, MainActivity::class.java)
            .setAction(Intent.ACTION_MAIN)
            .addCategory(Intent.CATEGORY_LAUNCHER)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    )

    private fun activity(intent: Intent): PendingIntent = PendingIntent.getActivity(
        context,
        REQUEST_CODE,
        intent,
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
    )

    /** The launcher reports one height per orientation: the taller one is portrait's. */
    private fun rowsThatFit(manager: AppWidgetManager, id: Int): Int {
        val portrait = context.resources.configuration.orientation != Configuration.ORIENTATION_LANDSCAPE
        val height = manager.getAppWidgetOptions(id).getInt(
            if (portrait) AppWidgetManager.OPTION_APPWIDGET_MAX_HEIGHT else AppWidgetManager.OPTION_APPWIDGET_MIN_HEIGHT
        )
        if (height <= 0) return DEFAULT_ROWS
        return ((height - HEADER_DP) / ROW_DP).coerceIn(1, MAX_ROWS)
    }

    private suspend fun loadImage(url: String): Bitmap? = withTimeoutOrNull(IMAGE_TIMEOUT_MS) {
        val request = ImageRequest.Builder(context).data(url).allowHardware(false).build()
        SingletonImageLoader.get(context).execute(request).image?.toBitmap()?.let(::thumbnail)
    }

    /** Cropped and rounded here: widgets can't clip a picture before Android 12. */
    private fun thumbnail(source: Bitmap): Bitmap {
        val scale = maxOf(IMAGE_WIDTH / source.width.toFloat(), IMAGE_HEIGHT / source.height.toFloat())
        val shader = BitmapShader(source, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP)
        shader.setLocalMatrix(
            Matrix().apply {
                setScale(scale, scale)
                postTranslate((IMAGE_WIDTH - source.width * scale) / 2f, (IMAGE_HEIGHT - source.height * scale) / 2f)
            }
        )
        val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG).apply { this.shader = shader }
        val output = Bitmap.createBitmap(IMAGE_WIDTH, IMAGE_HEIGHT, Bitmap.Config.ARGB_8888)
        Canvas(output).drawRoundRect(
            0f, 0f, IMAGE_WIDTH.toFloat(), IMAGE_HEIGHT.toFloat(), IMAGE_CORNER, IMAGE_CORNER, paint
        )
        return output
    }

    private fun WatchProgressEntity.toRow(): Row {
        val percent = if (durationMs > 0) (positionMs * 100 / durationMs).toInt().coerceIn(0, 100) else 0
        return Row(
            request = ResumeRequest(profileId, mediaType, tmdbId, season, episode, nonce = 0L),
            title = title,
            // The size Home's row uses, so the picture is usually on disk already.
            image = TmdbImages.url("w500", stillPath ?: backdropPath ?: posterPath),
            upNext = positionMs <= 0L,
            // In steps, so an episode being watched doesn't redraw the widget at every save.
            percent = percent / PERCENT_STEP * PERCENT_STEP
        )
    }

    private companion object {
        const val TAG = "ContinueWidget"
        const val MAX_ROWS = 4
        const val DEFAULT_ROWS = 2
        const val HEADER_DP = 56
        const val ROW_DP = 64
        const val PERCENT_STEP = 5
        const val REQUEST_CODE = 0
        const val SETTLE_MS = 1_000L
        const val IMAGE_TIMEOUT_MS = 5_000L
        const val IMAGE_WIDTH = 256
        const val IMAGE_HEIGHT = 144
        const val IMAGE_CORNER = 32f
    }
}
