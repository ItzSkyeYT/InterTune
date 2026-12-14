/*
 * Copyright (C) 2026 InterTune
 *
 * SPDX-License-Identifier: GPL-3.0
 */

package com.dd3boh.outertune.ui.screens

import android.annotation.SuppressLint
import android.os.Build
import android.os.SystemClock
import android.view.View
import android.view.ViewGroup
import android.webkit.RenderProcessGoneDetail
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.annotation.RequiresApi
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.navigation.NavController
import com.dd3boh.outertune.LocalPlayerAwareWindowInsets
import com.dd3boh.outertune.R
import com.dd3boh.outertune.discord.DiscordLoginPage
import com.dd3boh.outertune.discord.DiscordPageData
import com.dd3boh.outertune.ui.component.FloatingTopBar
import com.dd3boh.outertune.ui.component.NoWebViewNote
import com.dd3boh.outertune.ui.component.ScreenBackHandler
import com.dd3boh.outertune.ui.component.SignInPageStoppedNote
import com.dd3boh.outertune.ui.screens.settings.fragments.DiscordViewModel
import com.dd3boh.outertune.ui.utils.WebPages
import com.dd3boh.outertune.utils.AppLanguage
import com.dd3boh.outertune.utils.PageFilter
import com.dd3boh.outertune.utils.WebViewCheck
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlin.coroutines.resume

/** Where the sign-in page is. */
private enum class DiscordStep {
    /** Discord's page, as Discord serves it. */
    PAGE,

    /** Discord's app has come up: the sign-in is being read and kept. */
    SIGNING_IN,

    /** The page did not hand the sign-in over, or Discord did not take it: said, with Retry. */
    FAILED,

    /** The page's own process stopped (#401, WebViewCheck.signInPageGone): said, with the page again on a tap. */
    STOPPED,
}

/**
 * Sign in to Discord (Unreleased.DISCORD_PRESENCE, route discord_login): Discord's own page in a web view, the way Kizzy
 * does it, with the address bar of the YouTube sign-in (LoginAddressBar) over it. The password, the code and any captcha
 * are Discord's; InterTune reads nothing typed there.
 *
 * Once the page shows Discord's app it hides behind "Signing in…": the sign-in Discord's page keeps is read out of the
 * page (DiscordLoginPage.READ_SCRIPT, every half second for ten), Discord is asked whose it is, and it is kept, sealed
 * (DiscordAccount), and the page goes back by itself. A page that does not hand it over says so, with Retry.
 *
 * Only Discord's hosts load (PageFilter.forDiscord) and links off Discord open nothing. The page gets no JavaScript
 * interface, so nothing on it can call the app. The web view's cookies and its web storage, local storage included, where
 * Discord's page keeps the sign-in, are cleared before the page opens and as it closes (DiscordPageData): the sign-in is
 * kept in one place only, sealed.
 */
@SuppressLint("SetJavaScriptEnabled")
@Composable
fun DiscordLoginScreen(navController: NavController) {
    val context = LocalContext.current
    // A phone whose web view cannot start says so, with the fix, as the other sign-in pages do (#221).
    val webViewWorks = remember { WebViewCheck.works(context) }
    if (!webViewWorks) {
        Box(
            modifier = Modifier
                .windowInsetsPadding(LocalPlayerAwareWindowInsets.current)
                .fillMaxSize(),
        ) {
            NoWebViewNote()
        }
        FloatingTopBar(title = stringResource(R.string.grp_discord), navController = navController)
        return
    }

    val model: DiscordViewModel = hiltViewModel()
    val scope = rememberCoroutineScope()
    var webView by remember { mutableStateOf<WebView?>(null) }
    var canGoBack by remember { mutableStateOf(false) }
    // The page showing, for the address bar: null until one has arrived, so nothing is vouched for before.
    var currentUrl by remember { mutableStateOf<String?>(null) }
    var step by remember { mutableStateOf(DiscordStep.PAGE) }
    // Each Retry gets a page of its own, opened signed out again.
    var visit by remember { mutableIntStateOf(0) }
    var left by remember { mutableStateOf(false) }

    fun leave() {
        if (left) return
        left = true
        navController.navigateUp()
    }

    // Discord's app is showing: the sign-in is read out of the page, asked whose it is and kept.
    fun signIn(view: WebView) {
        if (step != DiscordStep.PAGE) return
        step = DiscordStep.SIGNING_IN
        scope.launch {
            val token = askPage(view)
            val kept = token != null && model.keep(token).isSuccess
            if (kept) leave() else step = DiscordStep.FAILED
        }
    }

    Column(
        modifier = Modifier
            .windowInsetsPadding(LocalPlayerAwareWindowInsets.current)
            .fillMaxSize(),
    ) {
        LoginAddressBar(currentUrl, reassurance = stringResource(R.string.discord_login_reassurance))
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f),
        ) {
            key(visit) {
                // Under Liquid glass a web page drawn into a layer ends the app (WebPages).
                WebPages.Page {
                    AndroidView(
                        modifier = Modifier.fillMaxSize(),
                        factory = { context ->
                            WebView(context).apply {
                                // Before Android 13 the first WebView of the process puts the app's words back in the
                                // phone's language.
                                AppLanguage.afterWebView(context)
                                // Filling its place by its own word as well: a web view left at wrap_content, as Compose
                                // leaves it, lays a page out with no height of its own to take a share of, and Discord's
                                // page, all in shares of it, was there and white (14 Dec 2026).
                                layoutParams = ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
                                webViewClient = object : WebViewClient() {
                                    // Discord's hosts and its two checks, nothing else (PageFilter).
                                    override fun shouldInterceptRequest(view: WebView, request: WebResourceRequest): WebResourceResponse? =
                                        PageFilter.forDiscord(request)

                                    // The page's process gone (a crash, or Android ending it for memory) would end the
                                    // whole app without this answer (#401): the page is dropped and the screen says so.
                                    @RequiresApi(Build.VERSION_CODES.O)
                                    override fun onRenderProcessGone(view: WebView, detail: RenderProcessGoneDetail): Boolean =
                                        WebViewCheck.signInPageGone(view) {
                                            if (webView === view) webView = null
                                            canGoBack = false
                                            step = DiscordStep.STOPPED
                                        }

                                    // A link off Discord opens nothing: this page is for signing in.
                                    override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean =
                                        request.isForMainFrame && !DiscordLoginPage.isDiscordPage(request.url.toString())

                                    // Discord's page moves between its steps without loading a new page; those steps come
                                    // here as the history changes, and so does its app once signed in.
                                    override fun doUpdateVisitedHistory(view: WebView, url: String?, isReload: Boolean) {
                                        if (view !== webView) return
                                        if (url != null) currentUrl = url
                                        canGoBack = view.canGoBack()
                                        if (DiscordLoginPage.signedInPage(url)) signIn(view)
                                    }

                                    override fun onPageFinished(view: WebView, url: String?) {
                                        if (view !== webView) return
                                        view.url?.let { currentUrl = it }
                                        canGoBack = view.canGoBack()
                                        if (DiscordLoginPage.signedInPage(view.url)) signIn(view)
                                    }
                                }
                                settings.apply {
                                    javaScriptEnabled = true
                                    // Discord's page keeps its state, the sign-in among it, in its storage.
                                    domStorageEnabled = true
                                    // Motorola's web view's own agent breaks Discord's sign-in (Kizzy #345).
                                    if (Build.MANUFACTURER.equals("motorola", ignoreCase = true)) {
                                        userAgentString = DiscordLoginPage.plainChrome(userAgentString)
                                    }
                                }
                                // So a password manager offers to fill Discord's sign-in.
                                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                                    importantForAutofill = View.IMPORTANT_FOR_AUTOFILL_YES
                                }
                                webView = this
                                canGoBack = false
                                currentUrl = null
                                // Opened signed out, whatever an earlier visit left: the page is loaded once the cookies
                                // have gone and the web storage, where Discord's page keeps the sign-in, is cleared, or it
                                // would come up with an old sign-in (DiscordPageData).
                                val page = this
                                DiscordPageData.clear {
                                    if (webView === page) loadUrl(DiscordLoginPage.ADDRESS)
                                }
                            }
                        },
                        // Under "Signing in…" the page is not there to be read out.
                        update = { view ->
                            view.importantForAccessibility = if (step == DiscordStep.PAGE) {
                                View.IMPORTANT_FOR_ACCESSIBILITY_AUTO
                            } else View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS
                        },
                        // Closed, and what Discord's page left cleared: the sign-in is kept sealed, nowhere else.
                        onRelease = { view ->
                            if (webView === view) webView = null
                            view.destroy()
                            DiscordPageData.clear()
                        },
                    )
                }
            }
            when (step) {
                DiscordStep.PAGE -> Unit
                DiscordStep.SIGNING_IN -> DiscordSigningIn()
                DiscordStep.FAILED -> DiscordSignInFailed(onRetry = {
                    step = DiscordStep.PAGE
                    visit++
                })
                // A new visit makes a new page, opened signed out again, as Retry does.
                DiscordStep.STOPPED -> Surface(
                    color = MaterialTheme.colorScheme.surface,
                    modifier = Modifier.fillMaxSize(),
                ) {
                    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        SignInPageStoppedNote(onRetry = {
                            step = DiscordStep.PAGE
                            visit++
                        })
                    }
                }
            }
        }
    }

    FloatingTopBar(title = stringResource(R.string.grp_discord), navController = navController)

    // Back walks back through Discord's page, then leaves; with the player open over the page, Back is the player's.
    ScreenBackHandler(enabled = canGoBack && step == DiscordStep.PAGE) {
        val view = webView
        if (view != null && view.canGoBack()) view.goBack() else navController.navigateUp()
    }
}

/**
 * Asks [view] for the sign-in Discord's page keeps, every [DiscordLoginPage.ASK_EVERY_MS] for [DiscordLoginPage.ASK_FOR_MS]:
 * Discord may still be storing it as its app first shows. Null when it never came.
 */
private suspend fun askPage(view: WebView): String? {
    val until = SystemClock.elapsedRealtime() + DiscordLoginPage.ASK_FOR_MS
    while (SystemClock.elapsedRealtime() < until) {
        val answer = suspendCancellableCoroutine<String?> { asked ->
            view.evaluateJavascript(DiscordLoginPage.READ_SCRIPT) { if (asked.isActive) asked.resume(it) }
        }
        DiscordLoginPage.tokenFrom(answer)?.let { return it }
        delay(DiscordLoginPage.ASK_EVERY_MS)
    }
    return null
}

/** Over Discord's app once it shows: the sign-in is on its way, and the page goes back by itself. */
@Composable
private fun DiscordSigningIn() {
    Surface(
        color = MaterialTheme.colorScheme.surface,
        modifier = Modifier.fillMaxSize(),
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
            modifier = Modifier
                .padding(32.dp)
                .semantics(mergeDescendants = true) { liveRegion = LiveRegionMode.Polite },
        ) {
            CircularProgressIndicator(modifier = Modifier.size(40.dp))
            Spacer(Modifier.height(16.dp))
            Text(
                text = stringResource(R.string.discord_signing_in),
                style = MaterialTheme.typography.titleLarge,
                textAlign = TextAlign.Center,
            )
        }
    }
}

/** Discord's page did not hand the sign-in over, or Discord did not take it: why, in a line, and Retry. */
@Composable
private fun DiscordSignInFailed(onRetry: () -> Unit) {
    Surface(
        color = MaterialTheme.colorScheme.surface,
        modifier = Modifier.fillMaxSize(),
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
            modifier = Modifier.padding(32.dp),
        ) {
            Icon(
                imageVector = Icons.Rounded.ErrorOutline,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.error,
                modifier = Modifier.size(48.dp),
            )
            Spacer(Modifier.height(16.dp))
            Text(
                text = stringResource(R.string.discord_sign_in_failed),
                style = MaterialTheme.typography.titleLarge,
                textAlign = TextAlign.Center,
                modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
            )
            Spacer(Modifier.height(8.dp))
            Text(
                text = stringResource(R.string.discord_sign_in_failed_body),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
            )
            Spacer(Modifier.height(24.dp))
            Button(onClick = onRetry) {
                Text(stringResource(R.string.retry))
            }
        }
    }
}
