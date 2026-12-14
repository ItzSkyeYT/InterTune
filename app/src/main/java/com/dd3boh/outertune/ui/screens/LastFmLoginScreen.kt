package com.dd3boh.outertune.ui.screens

import android.annotation.SuppressLint
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.runtime.Composable
import androidx.compose.material3.Text
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.platform.LocalContext
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.Alignment
import androidx.compose.ui.viewinterop.AndroidView
import androidx.navigation.NavController
import com.dd3boh.outertune.LocalPlayerAwareWindowInsets
import com.dd3boh.outertune.R
import com.dd3boh.outertune.LocalScrobbler
import com.dd3boh.outertune.ui.component.FloatingTopBar
import com.dd3boh.outertune.ui.component.NoWebViewNote
import com.dd3boh.outertune.ui.utils.WebPages
import com.dd3boh.outertune.utils.ErrorText
import com.dd3boh.outertune.utils.AppLanguage
import com.dd3boh.outertune.utils.LastFmEnd
import com.dd3boh.outertune.utils.PageFilter
import com.dd3boh.outertune.utils.WebViewCheck
import kotlinx.coroutines.launch
import android.os.Build
import android.webkit.RenderProcessGoneDetail
import androidx.annotation.RequiresApi
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import com.dd3boh.outertune.ui.component.SignInPageStoppedNote

/**
 * Last.fm login, in the app rather than in a browser.
 *
 * Same shape as [LoginScreen]: a WebView showing the service's own page, so the password is typed
 * into Last.fm and never into InterTune, and the user never leaves the app. The difference is what
 * comes back. YouTube leaves a cookie to read; Last.fm instead redirects once the user approves,
 * and the token InterTune already holds becomes valid at that moment.
 *
 * So there is nothing to scrape. The screen watches for the redirect away from the approval page,
 * exchanges the token for a session key, and closes itself. If the user backs out instead, nothing
 * was stored and the token expires on its own.
 */
@SuppressLint("SetJavaScriptEnabled")
@Composable
fun LastFmLoginScreen(
    navController: NavController,
) {
    val scrobbler = LocalScrobbler.current
    val scope = rememberCoroutineScope()
    var token by remember { mutableStateOf<String?>(null) }
    var authorizeUrl by remember { mutableStateOf<String?>(null) }
    var finishing by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    // Last.fm closed by the time the login failed (LastFmEnd): the refusal of the key was the
    // reason, and the card's own words say it better than Last.fm's.
    var closed by remember { mutableStateOf(false) }
    // The page's own process stopped (#401, WebViewCheck.signInPageGone): said, with the page again on a tap. A new
    // attempt makes a new web view; the token is still good, since Last.fm takes it only once it is approved.
    var pageStopped by remember { mutableStateOf(false) }
    var attempt by remember { mutableIntStateOf(0) }

    // Ask for the token before showing anything, since the page to load is built from it.
    LaunchedEffect(Unit) {
        scrobbler.beginLogin()
            .onSuccess { (t, url) ->
                token = t
                authorizeUrl = url
            }
            .onFailure {
                closed = LastFmEnd.closed()
                error = ErrorText.withoutAddresses(it.message ?: "")
            }
    }

    val message = error
    val url = authorizeUrl
    // Last.fm's page is a web view too, which threw on a phone whose web view cannot start (#221).
    val context = LocalContext.current
    val webViewWorks = remember { WebViewCheck.works(context) }
    if (!webViewWorks) {
        Box(
            modifier = Modifier
                .windowInsetsPadding(LocalPlayerAwareWindowInsets.current)
                .fillMaxSize(),
        ) {
            NoWebViewNote()
        }
    } else if (message != null) {
        // Closing the screen without a word was the old behaviour, and it made a rejected API key
        // look like a dead button. Say what happened instead.
        Box(
            modifier = Modifier
                .windowInsetsPadding(LocalPlayerAwareWindowInsets.current)
                .fillMaxSize()
                .padding(24.dp),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                text = if (closed) stringResource(R.string.lastfm_ended_description)
                else stringResource(R.string.lastfm_login_failed, message),
                textAlign = TextAlign.Center,
            )
        }
    } else if (pageStopped) {
        Box(
            modifier = Modifier
                .windowInsetsPadding(LocalPlayerAwareWindowInsets.current)
                .fillMaxSize(),
            contentAlignment = Alignment.Center,
        ) {
            SignInPageStoppedNote(onRetry = {
                pageStopped = false
                attempt++
            })
        }
    } else if (url != null) key(attempt) {
        // Under Liquid glass a web page drawn into a layer ends the app (WebPages).
        WebPages.Page {
            AndroidView(
                modifier = Modifier
                    .windowInsetsPadding(LocalPlayerAwareWindowInsets.current)
                    .fillMaxSize(),
                factory = { context ->
                    WebView(context).apply {
                        // Before Android 13 the first WebView of the process puts the app's words back
                        // in the phone's language.
                        AppLanguage.afterWebView(context)
                        webViewClient = object : WebViewClient() {
                            // last.fm's page loads last.fm alone: its ad networks were counted as
                            // InterTune's trackers (PageFilter, 22 Nov 2026).
                            override fun shouldInterceptRequest(view: WebView, request: WebResourceRequest): WebResourceResponse? =
                                PageFilter.forLastFm(request)

                            @RequiresApi(Build.VERSION_CODES.O)
                            override fun onRenderProcessGone(view: WebView, detail: RenderProcessGoneDetail): Boolean =
                                WebViewCheck.signInPageGone(view) { pageStopped = true }

                            override fun onPageFinished(view: WebView, pageUrl: String?) {
                                if (finishing) return
                                val t = token ?: return
                                // Do not try to read approval out of the URL. Last.fm shows "Application
                                // authenticated" on the same /api/auth address rather than redirecting,
                                // so watching for a redirect waits forever and the screen just sits
                                // there.
                                //
                                // Ask instead. auth.getSession answers with a session once the user has
                                // approved and an error until then, so attempting it on each page load
                                // costs one cheap request and needs no guesswork. An unapproved token is
                                // not consumed by the attempt, so retrying is safe.
                                scope.launch {
                                    scrobbler.completeLogin(t)
                                        .onSuccess {
                                            finishing = true
                                            navController.navigateUp()
                                        }
                                }
                            }
                        }
                        settings.apply {
                            javaScriptEnabled = true
                            setSupportZoom(true)
                            builtInZoomControls = true
                            displayZoomControls = false
                        }
                        loadUrl(url)
                    }
                }
            )
        }
    }

    // Drawn after the branch rather than inside it. The three states here are an error, a blank
    // wait for the token, and the page itself, and the first two used to return early, so the
    // screen could sit with nothing on it and no way off but the system gesture.
    FloatingTopBar(title = stringResource(R.string.lastfm_login_title), navController = navController)
}
