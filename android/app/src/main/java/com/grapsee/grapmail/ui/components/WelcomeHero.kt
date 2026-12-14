package com.grapsee.grapmail.ui.components

import android.annotation.SuppressLint
import android.webkit.JavascriptInterface
import android.view.View
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameMillis
import androidx.compose.ui.platform.LocalContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import com.grapsee.grapmail.R
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.core.graphics.ColorUtils
import java.io.ByteArrayInputStream

/**
 * The welcome illustration: the founder's `GrapMail_Autoplay_Mailbox.html`,
 * bundled in `assets/` and drawn by a WebView.
 *
 * It is pure illustration: a phone in an envelope playing a short product tour
 * inside its own mini screen. It carries NO headline or tagline — "Welcome to
 * GrapMail" and the promise line are real, localized Compose text drawn by
 * [com.grapsee.grapmail.ui.screens.WelcomeScreen] below it, so they follow the
 * font-size setting and never appear twice.
 *
 * It is a picture, not a page. The file is ours and travels in the APK; the view
 * has no navigation (every URL except the asset itself is refused), no network
 * (`blockNetworkLoads`), no storage, no zoom, no scrollbars, no text selection
 * and no touch target — the surrounding screen's scroll keeps the touches, so the
 * envelope can never be dragged or the page panned out of its frame.
 *
 * Sizing is the caller's job: the artwork is authored in a 400 x 440 box
 * (`getFrame()` in the page) and the HTML mini-screen is positioned in
 * percentages of that box, so the host MUST hand it exactly that aspect ratio
 * (width = height * 400 / 440). Inside that box the whole drawing — orbit,
 * badges, glow — fits without cropping. The page carries a small host-mode
 * style block that makes the stage fill the view exactly; the welcome screen
 * paints the backdrop, so there is never a second rectangle around the envelope.
 *
 * [still] is the "Remove animations" reading ([rememberMotionReduced]): the
 * page is shown as one settled inbox frame — every CSS animation and
 * transition is switched off and the scripted tour is never started. The
 * caller keys the composable on it, so flipping the switch rebuilds the view.
 *
 * The animation is JS + CSS compositor work inside the WebView, so it stays off
 * the Compose recomposition path entirely.
 */
@Composable
fun WelcomeHero(
    accent: Color,
    backdrop: Color,
    modifier: Modifier = Modifier,
    still: Boolean = false,
) {
    BundledAnimation(
        asset = "GrapMail_Autoplay_Mailbox.html",
        accent = accent,
        backdrop = backdrop,
        description = stringResource(R.string.mail_welcome_hero_description),
        modifier = modifier,
        still = still,
    )
}

@SuppressLint("SetJavaScriptEnabled")
@Composable
internal fun BundledAnimation(
    asset: String,
    accent: Color,
    backdrop: Color,
    description: String,
    modifier: Modifier = Modifier,
    interactive: Boolean = false,
    onOpenMailbox: (() -> Unit)? = null,
    still: Boolean = false,
    /** Snapshot-host only: composite this WebView in software so screencap
     *  captures it. On the CI emulator the opaque WebView presents through
     *  a SurfaceFlinger hardware overlay that display capture drops - the
     *  scene renders (draw calls, DOM caption) but frames show backdrop
     *  only. Real launches never set this. */
    testCapture: Boolean = false,
) {
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val currentOpenMailbox by rememberUpdatedState(onOpenMailbox)
    val isOnboardingFilm = asset.startsWith("onboarding/")
    // A holder, not state: this must not key the effect below. Keying it made
    // the first effect's dispose clear the state, which recomposed, disposed the
    // effect that owned the WebView, and destroyed the view one frame after it
    // was created (blank hero, "destroy() called while still attached" in logcat).
    val holder = remember { arrayOfNulls<WebView>(1) }
    val context = LocalContext.current

    // The themed document, read off the main thread and only after the first
    // frames have drawn. This used to happen inside the AndroidView factory
    // below: a 51 KB asset read plus the recolor pass, synchronously on the
    // main thread during the first composition of the welcome screen - the
    // same composition that owns the buttons a first tap lands on. The
    // WebView constructor itself must stay on the main thread, but it no
    // longer has to share that first frame: the surrounding box already
    // paints the screen's backdrop colour, so one empty frame reads as the
    // page it is about to become. A failed read leaves the hero empty
    // instead of crashing the screen over a decorative illustration.
    var themedHtml by remember(asset, accent, backdrop, still) { mutableStateOf<String?>(null) }
    LaunchedEffect(asset, accent, backdrop, still) {
        withFrameMillis { }
        withFrameMillis { }
        themedHtml = withContext(Dispatchers.IO) {
            runCatching {
                context.assets
                    .open(asset)
                    .bufferedReader()
                    .use { themeAnimationHtml(it.readText(), accent) }
                    .let { document ->
                        val background = (backdrop.toArgb() and 0xFFFFFF).toString(16).padStart(6, '0')
                        val caption = if (ColorUtils.calculateLuminance(backdrop.toArgb()) > 0.45) "#34435d" else "#c7d9f4"
                        val style = "<style>:root { --grapmail-native-background: #$background; --grapmail-host-caption: $caption; color-scheme: only light; }</style>"
                        val stillStyle = if (still) STILL_STYLE else ""
                        val themed = document.replaceFirst("</head>", "$style$stillStyle</head>")
                        // Reduced motion: never start the scripted tour. The page
                        // has already drawn its first inbox frame synchronously
                        // (`init();inbox();`) before this call, so a settled
                        // picture remains. A page without the call is unchanged.
                        if (still) themed.replaceFirst(TOUR_START, TOUR_SKIPPED) else themed
                    }
            }.getOrNull()
        }
    }

    Box(
        modifier = modifier.semantics {
            contentDescription = description
        }
    ) {
        themedHtml?.let { html ->
        AndroidView(
            modifier = Modifier.fillMaxSize(),
            factory = { viewContext ->
                WebView(viewContext).apply {
                    // Opaque, not transparent. A transparent WebView forces
                    // Chromium to composite the whole document into an
                    // alpha-blended layer; on several Android WebView builds
                    // (and every emulator using SwiftShader) that layer is
                    // drawn at a few percent alpha, so the artwork is there in
                    // the DOM — DevTools shows it — but the screen shows an
                    // empty box. Painting the screen's own backdrop colour
                    // instead costs nothing visually (the welcome page is
                    // transparent by design and the five scenes paint their own
                    // gradient over it) and keeps the view on the ordinary,
                    // fully opaque compositing path.
                    setBackgroundColor(backdrop.toArgb())
                    if (testCapture) setLayerType(View.LAYER_TYPE_SOFTWARE, null)
                    isVerticalScrollBarEnabled = false
                    isHorizontalScrollBarEnabled = false
                    overScrollMode = View.OVER_SCROLL_NEVER
                    if (!interactive) {
                        isFocusable = false
                        isFocusableInTouchMode = false
                        isLongClickable = false
                        isHapticFeedbackEnabled = false
                        isEnabled = false
                        importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS
                    }

                    if (asset == "onboarding/onboarding_scene_5.html" && onOpenMailbox != null) {
                        val sourceView = this
                        var mailboxOpened = false
                        addJavascriptInterface(object {
                            @JavascriptInterface
                            fun postMessage(message: String) {
                                val payload = runCatching { org.json.JSONObject(message) }.getOrNull() ?: return
                                if (payload.optString("type") != "grapmail:open-mailbox" ||
                                    payload.optInt("scene", -1) != 5) return
                                sourceView.post {
                                    if (holder[0] === sourceView && !mailboxOpened &&
                                        lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)) {
                                        mailboxOpened = true
                                        currentOpenMailbox?.invoke()
                                    }
                                }
                            }
                        }, "ReactNativeWebView")
                    }

                    settings.apply {
                        javaScriptEnabled = true
                        // The page is one local file; nothing may leave the APK.
                        blockNetworkLoads = true
                        allowFileAccess = true
                        allowContentAccess = false
                        domStorageEnabled = false
                        databaseEnabled = false
                        cacheMode = WebSettings.LOAD_NO_CACHE
                        setSupportZoom(false)
                        builtInZoomControls = false
                        displayZoomControls = false
                        textZoom = 100
                    }

                    webViewClient = object : WebViewClient() {
                        override fun onPageFinished(view: WebView, url: String?) {
                            super.onPageFinished(view, url)
                            if (isOnboardingFilm && holder[0] === view) {
                                view.setFilmActive(lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED))
                            }
                        }

                        override fun shouldOverrideUrlLoading(
                            view: WebView?,
                            request: WebResourceRequest?,
                        ): Boolean = true // the animation never navigates

                        override fun shouldInterceptRequest(
                            view: WebView?,
                            request: WebResourceRequest?,
                        ): WebResourceResponse? {
                            val url = request?.url?.toString().orEmpty()
                            val allowed = url.startsWith(ASSET_BASE) ||
                                url.startsWith("data:") ||
                                url.startsWith("about:")
                            return if (allowed) {
                                null
                            } else {
                                WebResourceResponse(
                                    "text/plain",
                                    "utf-8",
                                    ByteArrayInputStream(ByteArray(0)),
                                )
                            }
                        }
                    }

                    holder[0] = this
                    val active = lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)
                    // TEMP-DIAGNOSTIC (revert after gate diagnosis): periodic
                    // state probe so the emulator logcat shows exactly where
                    // the scene script stalls - never shipped.
                    val gmProbe = "<script>addEventListener('error',function(e){console.log('[GM-PROBE] error: '+(e.message||'')+' line:'+(e.lineno||''))});" +
                        "setInterval(function(){try{var G=window.GrapMail3D;var c=document.querySelector('canvas');var cap=document.getElementById('caption');" +
                        "console.log('[GM-PROBE] hidden='+document.hidden+' vis='+document.visibilityState+' host='+window.__grapmailHostActive+" +
                        "' three='+typeof window.THREE+' gm3d='+(G?('scene'+G.scene+' calls='+(G.renderer?G.renderer.calls:'?')+' meshes='+G.meshes+' time='+G.time+' active='+G.active+' lost='+G.contextLost):'undef')+" +
                        "' caption='+(cap?cap.textContent:'none')+' canvas='+(c?c.width+'x'+c.height:'none'))}catch(e){console.log('[GM-PROBE] probeerr '+e)}},3000);" +
                        "console.log('[GM-PROBE] installed');</script>"
                    val initialHtml = if (isOnboardingFilm) html.replaceFirst(
                        "</head>",
                        "<script>window.__grapmailHostActive=$active;</script>$gmProbe</head>",
                    ) else html
                    loadDataWithBaseURL(ASSET_BASE, initialHtml, "text/html", "UTF-8", null)
                    if (!active) onPause()
                }
            },
            onRelease = { view ->
                if (holder[0] === view) holder[0] = null
                view.removeJavascriptInterface("ReactNativeWebView")
                view.stopLoading()
                view.destroy()
            },
        )
        }
    }

    // A WebView keeps running timers while it believes it is visible; pausing it
    // with the screen is what makes leaving the app actually stop the tour
    // instead of animating behind the launcher.
    DisposableEffect(lifecycle) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_RESUME -> holder[0]?.let {
                    it.onResume()
                    if (isOnboardingFilm) it.setFilmActive(true)
                }
                Lifecycle.Event.ON_PAUSE -> holder[0]?.let {
                    if (isOnboardingFilm) it.setFilmActive(false)
                    it.onPause()
                }
                else -> Unit
            }
        }
        lifecycle.addObserver(observer)
        onDispose {
            lifecycle.removeObserver(observer)
        }
    }
}

// A per-view pause, never pauseTimers(), which would pause unrelated WebViews.
private fun WebView.setFilmActive(active: Boolean) {
    evaluateJavascript(
        "window.__grapmailHostActive=$active; if(window.GrapMail3D) window.GrapMail3D.setHostActive($active);",
        null,
    )
}

private const val ASSET_BASE = "file:///android_asset/"

/** "Remove animations": every CSS animation and transition off, end states shown. */
private const val STILL_STYLE =
    "<style id=\"native-host-still\">*,*::before,*::after{animation:none!important;transition:none!important;scroll-behavior:auto!important}</style>"

/** The welcome tour's start call, and its reduced-motion replacement (no tour, same error path). */
private const val TOUR_START = "autoStory().catch("
private const val TOUR_SKIPPED = "Promise.resolve().catch("
