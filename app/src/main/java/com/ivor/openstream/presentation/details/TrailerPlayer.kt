package com.ivor.openstream.presentation.details

import android.annotation.SuppressLint
import android.content.Context
import android.view.ViewGroup
import android.webkit.ConsoleMessage
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.ivor.openstream.BuildConfig
import com.ivor.openstream.R
import com.ivor.openstream.data.remote.model.VideoDto
import com.ivor.openstream.ui.theme.onScrim
import kotlinx.coroutines.delay

private enum class TrailerState { LOADING, READY, FAILED }

/**
 * Plays a YouTube trailer over the app with YouTube's own embedded player. Some owners don't allow
 * their videos to be embedded; those say so and offer YouTube instead, as does no answer in time.
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun TrailerPlayerDialog(video: VideoDto, onDismiss: () -> Unit) {
    val uriHandler = LocalUriHandler.current
    var state by remember(video.key) {
        mutableStateOf(if (YOUTUBE_KEY.matches(video.key)) TrailerState.LOADING else TrailerState.FAILED)
    }
    LaunchedEffect(video.key) {
        delay(LOAD_TIMEOUT_MS)
        if (state == TrailerState.LOADING) state = TrailerState.FAILED
    }
    val openOnYouTube = {
        onDismiss()
        uriHandler.openUri(watchUrl(video.key))
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)
    ) {
        Surface(
            color = MaterialTheme.colorScheme.scrim,
            contentColor = MaterialTheme.colorScheme.onScrim,
            modifier = Modifier.fillMaxSize()
        ) {
            Column(Modifier.safeDrawingPadding()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 4.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    IconButton(onClick = onDismiss) {
                        Icon(Icons.Default.Close, contentDescription = stringResource(R.string.cd_close))
                    }
                    Text(
                        text = video.name,
                        style = MaterialTheme.typography.titleMedium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                    IconButton(onClick = openOnYouTube) {
                        Icon(
                            Icons.AutoMirrored.Filled.OpenInNew,
                            contentDescription = stringResource(R.string.trailer_open_youtube)
                        )
                    }
                }
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth(),
                    contentAlignment = Alignment.Center
                ) {
                    if (state != TrailerState.FAILED) {
                        TrailerWebView(
                            videoKey = video.key,
                            onReady = { if (state == TrailerState.LOADING) state = TrailerState.READY },
                            onFailed = { state = TrailerState.FAILED },
                            onOpenLink = uriHandler::openUri
                        )
                    }
                    when (state) {
                        TrailerState.LOADING -> LoadingIndicator()
                        TrailerState.FAILED -> Column(
                            modifier = Modifier.padding(32.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(16.dp)
                        ) {
                            Text(
                                text = stringResource(R.string.trailer_failed),
                                style = MaterialTheme.typography.bodyLarge,
                                textAlign = TextAlign.Center
                            )
                            Button(onClick = openOnYouTube) { Text(stringResource(R.string.trailer_open_youtube)) }
                        }
                        TrailerState.READY -> Unit
                    }
                }
            }
        }
    }
}

@Composable
private fun TrailerWebView(
    videoKey: String,
    onReady: () -> Unit,
    onFailed: () -> Unit,
    onOpenLink: (String) -> Unit
) {
    val context = LocalContext.current
    // Devices without a working WebView throw here; YouTube itself is still on offer then.
    val webView = remember(videoKey) {
        runCatching { createTrailerView(context, videoKey, onReady, onFailed, onOpenLink) }.getOrNull()
    }
    if (webView == null) {
        LaunchedEffect(videoKey) { onFailed() }
        return
    }

    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner, webView) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_PAUSE -> webView.onPause()
                Lifecycle.Event.ON_RESUME -> webView.onResume()
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    AndroidView(
        factory = { webView },
        onRelease = { view ->
            view.stopLoading()
            view.destroy()
        },
        modifier = Modifier
            .aspectRatio(16f / 9f)
            .background(MaterialTheme.colorScheme.scrim)
    )
}

@SuppressLint("SetJavaScriptEnabled")
private fun createTrailerView(
    context: Context,
    videoKey: String,
    onReady: () -> Unit,
    onFailed: () -> Unit,
    onOpenLink: (String) -> Unit
): WebView = WebView(context).apply {
    // Without this the view is wrap_content, and WebView then gives the page no height to fill:
    // the trailer is heard but not seen.
    layoutParams = ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
    setBackgroundColor(android.graphics.Color.BLACK)
    keepScreenOn = true
    settings.javaScriptEnabled = true
    settings.domStorageEnabled = true
    settings.mediaPlaybackRequiresUserGesture = false
    settings.allowFileAccess = false
    settings.allowContentAccess = false
    webViewClient = object : WebViewClient() {
        /** The page never leaves the player: YouTube's own links open outside the app. */
        override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean {
            if (!request.isForMainFrame) return false
            val url = request.url
            if (url.scheme == "https" && request.hasGesture()) onOpenLink(url.toString())
            return true
        }
    }
    webChromeClient = object : WebChromeClient() {
        override fun onConsoleMessage(message: ConsoleMessage): Boolean {
            when (message.message()) {
                SIGNAL_READY -> onReady()
                SIGNAL_FAILED -> onFailed()
            }
            return true
        }
    }
    // YouTube refuses embeds that don't say who is asking; an app names itself by its id.
    val origin = "https://${BuildConfig.APPLICATION_ID}"
    loadDataWithBaseURL(origin, playerPage(videoKey, origin), "text/html", "utf-8", null)
}

private fun playerPage(videoKey: String, origin: String) = """
    <!DOCTYPE html>
    <html><head>
    <meta name="viewport" content="width=device-width, initial-scale=1">
    <meta name="referrer" content="strict-origin-when-cross-origin">
    <style>html,body{margin:0;height:100%;background:#000;overflow:hidden}
    #player{position:fixed;top:0;left:0;width:100%;height:100%;border:0}</style>
    </head><body><div id="player"></div><script>
    function failed(){console.log('$SIGNAL_FAILED')}
    function onYouTubeIframeAPIReady(){
      new YT.Player('player',{width:'100%',height:'100%',videoId:'$videoKey',
        playerVars:{autoplay:1,playsinline:1,rel:0,fs:0,origin:'$origin'},
        events:{onError:failed,onReady:function(e){console.log('$SIGNAL_READY');e.target.playVideo()}}})
    }
    var api=document.createElement('script');
    api.src='https://www.youtube.com/iframe_api';api.onerror=failed;
    document.head.appendChild(api);
    </script></body></html>
""".trimIndent()

private fun watchUrl(key: String) = "https://www.youtube.com/watch?v=$key"

/** The key goes into the page's script, so anything that isn't a plain video id is refused. */
private val YOUTUBE_KEY = Regex("[A-Za-z0-9_-]{6,20}")
private const val SIGNAL_READY = "openstream-trailer-ready"
private const val SIGNAL_FAILED = "openstream-trailer-failed"
private const val LOAD_TIMEOUT_MS = 20_000L
