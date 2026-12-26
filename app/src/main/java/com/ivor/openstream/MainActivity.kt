package com.ivor.openstream

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.view.View
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.core.view.ViewCompat
import com.ivor.openstream.presentation.components.LocalIgnoreSafeAreas
import com.ivor.openstream.presentation.components.applyAppWindowChrome
import com.ivor.openstream.presentation.components.reassertHiddenBars
import com.ivor.openstream.presentation.components.withoutCutout
import androidx.compose.ui.hapticfeedback.HapticFeedback
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import com.ivor.openstream.presentation.navigation.AppNavigation
import com.ivor.openstream.presentation.navigation.DeepLinkRequest
import com.ivor.openstream.presentation.navigation.DeepLinks
import com.ivor.openstream.presentation.tv.TvNavigation
import com.ivor.openstream.presentation.tv.rememberTvMode
import androidx.compose.material3.windowsizeclass.calculateWindowSizeClass
import androidx.compose.material3.windowsizeclass.ExperimentalMaterial3WindowSizeClassApi
import com.ivor.openstream.data.settings.AppSettingsStore
import com.ivor.openstream.data.settings.AppLocale
import com.ivor.openstream.data.settings.ThemeMode
import com.ivor.openstream.presentation.player.session.PlaybackSession
import com.ivor.openstream.presentation.shortcuts.AppShortcut
import com.ivor.openstream.presentation.shortcuts.ShortcutRequest
import com.ivor.openstream.presentation.widget.ResumeRequest
import com.ivor.openstream.ui.theme.OpenStreamTheme
import dagger.hilt.android.AndroidEntryPoint
import javax.inject.Inject

@OptIn(ExperimentalMaterial3WindowSizeClassApi::class)
@AndroidEntryPoint
class MainActivity : ComponentActivity() {

    @Inject
    lateinit var appSettings: AppSettingsStore

    @Inject
    lateinit var playbackSession: PlaybackSession

    private var shortcutRequest by mutableStateOf<ShortcutRequest?>(null)
    private var deepLinkRequest by mutableStateOf<DeepLinkRequest?>(null)
    private var resumeRequest by mutableStateOf<ResumeRequest?>(null)

    override fun attachBaseContext(newBase: Context) {
        super.attachBaseContext(AppLocale.wrap(newBase, AppLocale.savedTag(newBase)))
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        // Mirror the saved theme into AppCompat's night mode so the cold-start window
        // (DayNight theme) matches the Compose theme even with forced light/dark.
        // Runtime switches stay recompose-only; this is re-applied on every creation.
        androidx.appcompat.app.AppCompatDelegate.setDefaultNightMode(
            when (appSettings.current.themeMode) {
                ThemeMode.LIGHT -> androidx.appcompat.app.AppCompatDelegate.MODE_NIGHT_NO
                ThemeMode.DARK -> androidx.appcompat.app.AppCompatDelegate.MODE_NIGHT_YES
                ThemeMode.SYSTEM -> androidx.appcompat.app.AppCompatDelegate.MODE_NIGHT_FOLLOW_SYSTEM
            }
        )

        // AMOLED's page is true black, so the window behind Compose must be black too; otherwise
        // the charcoal DayNight surface shows through during the first frame and in transient
        // gaps such as rotation. The setting only changes dark surfaces, so light themes keep
        // their normal window color.
        val startsDark = when (appSettings.current.themeMode) {
            ThemeMode.LIGHT -> false
            ThemeMode.DARK -> true
            ThemeMode.SYSTEM -> {
                val nightMode = resources.configuration.uiMode and
                    android.content.res.Configuration.UI_MODE_NIGHT_MASK
                nightMode == android.content.res.Configuration.UI_MODE_NIGHT_YES
            }
        }
        if (appSettings.current.amoledBlack && startsDark) {
            window.setBackgroundDrawable(
                android.graphics.drawable.ColorDrawable(android.graphics.Color.BLACK)
            )
        }

        // First launch only; re-asking on every rotation while the user decides is a bug.
        if (savedInstanceState == null &&
            android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.TIRAMISU
        ) {
            androidx.core.app.ActivityCompat.requestPermissions(
                this,
                arrayOf(android.Manifest.permission.POST_NOTIFICATIONS),
                0
            )
        }

        playbackSession.initCast()
        AppShortcut.publish(this)
        // Only a fresh launch; a recreated activity already acted on its shortcut.
        if (savedInstanceState == null) handleLaunchIntent(intent)

        enableEdgeToEdge()

        // "Ignore safe areas": the camera cutout is reported as no inset to every Compose inset
        // reader below, so content can use the area beside a notch. Installed once; it reads the
        // live setting, so a toggle only needs a fresh dispatch. The bars are handled by hiding
        // them (applyAppWindowChrome), not here.
        ViewCompat.setOnApplyWindowInsetsListener(findViewById<View>(android.R.id.content)) { _, insets ->
            if (appSettings.current.ignoreSafeAreas) insets.withoutCutout() else insets
        }
        // Before the first frame, so the app does not open with bars that vanish a moment later.
        if (appSettings.current.ignoreSafeAreas) applyAppWindowChrome(window, ignoreSafeAreas = true)

        setContent {
            val windowSizeClass = calculateWindowSizeClass(this)
            val settings by appSettings.settings.collectAsState()
            val ignoreSafeAreas = settings.ignoreSafeAreas
            // Only on a change: the initial state was applied above.
            var appliedSafeAreas by remember { mutableStateOf(ignoreSafeAreas) }
            LaunchedEffect(ignoreSafeAreas) {
                if (appliedSafeAreas == ignoreSafeAreas) return@LaunchedEffect
                appliedSafeAreas = ignoreSafeAreas
                applyAppWindowChrome(window, ignoreSafeAreas)
                ViewCompat.requestApplyInsets(window.decorView)
            }
            val tvMode = rememberTvMode()
            val amoled = settings.amoledBlack
            val darkTheme = if (tvMode) true else when (settings.themeMode) {
                ThemeMode.SYSTEM -> isSystemInDarkTheme()
                ThemeMode.LIGHT -> false
                ThemeMode.DARK -> true
            }
            CompositionLocalProvider(LocalIgnoreSafeAreas provides ignoreSafeAreas) {
            OpenStreamTheme(
                darkTheme = darkTheme,
                dynamicColor = if (tvMode) false else settings.dynamicColor,
                amoled = amoled,
                television = tvMode
            ) {
                // Most screens draw their own background without a Scaffold, so this root
                // Surface is what gives un-styled Text the theme's onBackground color.
                Surface(modifier = Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
                    if (tvMode) {
                        TvNavigation()
                    } else {
                        // Haptics off: every screen's ticks and taps go to a feedback that does nothing.
                        val haptics = if (settings.hapticsEnabled) LocalHapticFeedback.current else NoHapticFeedback
                        CompositionLocalProvider(LocalHapticFeedback provides haptics) {
                            AppNavigation(
                                windowSizeClass = windowSizeClass.widthSizeClass,
                                shortcutRequest = shortcutRequest,
                                onShortcutHandled = { shortcutRequest = null },
                                deepLinkRequest = deepLinkRequest,
                                onDeepLinkHandled = { deepLinkRequest = null },
                                resumeRequest = resumeRequest,
                                onResumeHandled = { resumeRequest = null }
                            )
                        }
                    }
                }
            }
            }
        }
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        // A dialog, sheet, the keyboard or recents brought the bars back; put them away again.
        if (hasFocus && appSettings.current.ignoreSafeAreas) reassertHiddenBars(window)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleLaunchIntent(intent)
    }

    private fun handleLaunchIntent(intent: Intent?) {
        AppShortcut.from(intent)?.let { shortcutRequest = ShortcutRequest(it) }
        DeepLinks.from(intent)?.let { deepLinkRequest = it }
        ResumeRequest.from(intent)?.let { resumeRequest = it }
        if (DeepLinks.isUnrecognisedShare(intent)) {
            Toast.makeText(this, getString(R.string.er_tmdb_links), Toast.LENGTH_LONG).show()
        }
    }

    /** While casting, the volume keys change the TV's volume rather than the phone's. */
    override fun dispatchKeyEvent(event: android.view.KeyEvent): Boolean {
        val up = when (event.keyCode) {
            android.view.KeyEvent.KEYCODE_VOLUME_UP -> true
            android.view.KeyEvent.KEYCODE_VOLUME_DOWN -> false
            else -> return super.dispatchKeyEvent(event)
        }
        if (!playbackSession.castStatus.value.isCasting) return super.dispatchKeyEvent(event)
        if (event.action == android.view.KeyEvent.ACTION_DOWN) playbackSession.adjustCastVolume(up)
        return true
    }
}

/** Haptics turned off in Settings: feedback that does nothing. */
private object NoHapticFeedback : HapticFeedback {
    override fun performHapticFeedback(hapticFeedbackType: HapticFeedbackType) = Unit
}
