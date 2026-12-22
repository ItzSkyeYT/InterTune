package com.dd3boh.outertune.utils.potoken

import android.content.Context
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.util.Log
import android.webkit.ConsoleMessage
import android.webkit.JavascriptInterface
import android.webkit.RenderProcessGoneDetail
import android.webkit.WebChromeClient
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.annotation.MainThread
import androidx.annotation.RequiresApi
import androidx.collection.ArrayMap
import androidx.webkit.UserAgentMetadata
import androidx.webkit.WebSettingsCompat
import androidx.webkit.WebViewFeature
import com.dd3boh.outertune.BuildConfig
import com.dd3boh.outertune.utils.AppLanguage
import com.zionhuang.innertube.YouTube
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import okhttp3.Headers.Companion.toHeaders
import okhttp3.OkHttpClient
import okhttp3.RequestBody.Companion.toRequestBody
import java.time.Instant
import java.time.temporal.ChronoUnit
import java.util.Collections
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.coroutines.Continuation
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

class PoTokenWebView private constructor(
    context: Context,
    // to be used exactly once only during initialization!
    private val continuation: Continuation<PoTokenWebView>,
) {
    private val webView = WebView(context)

    /**
     * The name the page goes by, and the requests made for it: the browser it really is, not which phone this is
     * ([shortName]). BotGuard looks at the browser it runs in. Under the name of Chrome on Windows, as up to 0.13.6, many of
     * these pages made tokens that YouTube refuses, for the half day a page is kept: until then no song that only the web
     * player has would play (#484).
     */
    private val userAgent: String = shortName(webView.settings.userAgentString)
    private val scope = MainScope()
    private val poTokenContinuations =
        Collections.synchronizedMap(ArrayMap<String, Continuation<String>>())
    private val exceptionHandler = CoroutineExceptionHandler { _, t ->
        onInitializationErrorCloseAndCancel(t)
    }
    private lateinit var expirationInstant: Instant

    /** The WebView's own thread. Errors arrive on others, and the WebView may be touched on this one only. */
    private val mainThread = Handler(Looper.getMainLooper())

    /**
     * Whether [continuation] has been given its one answer. A continuation resumed twice throws,
     * and an uncaught error in the page after initialization did resume it a second time, on the
     * main thread.
     */
    private val initializationAnswered = AtomicBoolean(false)

    /** Set by [close]. A closed WebView makes no tokens and never calls back. */
    @Volatile
    private var closed = false

    /** Gives the page its [userAgent], and leaves the phone's model and Android version out of what it can ask the browser too. */
    private fun takeName(settings: WebSettings) {
        val told = if (!WebViewFeature.isFeatureSupported(WebViewFeature.USER_AGENT_METADATA)) null
        else runCatching { WebSettingsCompat.getUserAgentMetadata(settings) }.getOrNull()
        settings.userAgentString = userAgent
        if (told == null) return
        runCatching {
            WebSettingsCompat.setUserAgentMetadata(settings, UserAgentMetadata.Builder(told).setModel("").setPlatformVersion("").build())
        }.onFailure { Log.w(TAG, "The token page keeps only its name", it) }
    }

    //region Initialization
    init {
        // Before Android 13 the first WebView of the process puts the app's words back in the phone's language.
        AppLanguage.afterWebView(context)
        val webViewSettings = webView.settings
        //noinspection SetJavaScriptEnabled we want to use JavaScript!
        webViewSettings.javaScriptEnabled = true
//        webViewSettings.safeBrowsingEnabled = false // sdk24 support
        if (WebViewFeature.isFeatureSupported(WebViewFeature.SAFE_BROWSING_ENABLE)) {
            WebSettingsCompat.setSafeBrowsingEnabled(webViewSettings, false)
        }
        takeName(webViewSettings)
        webViewSettings.blockNetworkLoads = true // the WebView does not need internet access

        // so that we can run async functions and get back the result
        webView.addJavascriptInterface(this, JS_INTERFACE)

        webView.webChromeClient = object : WebChromeClient() {
            override fun onConsoleMessage(m: ConsoleMessage): Boolean {
                if (m.message().contains("Uncaught")) {
                    // There should not be any uncaught errors while executing the code, because
                    // everything that can fail is guarded by try-catch. Therefore, this likely
                    // indicates that there was a syntax error in the code, i.e. the WebView only
                    // supports a really old version of JS.

                    val fmt = "\"${m.message()}\", source: ${m.sourceId()} (${m.lineNumber()})"
                    val exception = BadWebViewException(fmt)
                    Log.e(TAG, "This WebView implementation is broken: $fmt")

                    onInitializationErrorCloseAndCancel(exception)
                    popAllPoTokenContinuations().forEach { (_, cont) -> cont.resumeWithException(exception) }
                }
                return super.onConsoleMessage(m)
            }
        }

        // Without this Android ends the whole app when the page's renderer process dies, and the
        // player with it. Nothing has been seen to kill it, but this WebView is kept for hours
        // under a music service. It is of no use afterwards: it is closed, whoever waits on it
        // is told, and the next token gets a new one (see isExpired).
        webView.webViewClient = object : WebViewClient() {
            @RequiresApi(Build.VERSION_CODES.O)
            override fun onRenderProcessGone(view: WebView, detail: RenderProcessGoneDetail): Boolean {
                val gone = PoTokenException("The WebView's renderer process is gone")
                Log.e(TAG, "The renderer process of the po token page is gone")
                onInitializationErrorCloseAndCancel(gone)
                popAllPoTokenContinuations().forEach { (_, cont) -> cont.resumeWithException(gone) }
                return true
            }
        }
    }

    /**
     * Must be called right after instantiating [PoTokenWebView] to perform the actual
     * initialization. This will asynchronously go through all the steps needed to load BotGuard,
     * run it, and obtain an `integrityToken`.
     */
    private fun loadHtmlAndObtainBotguard() {
        Log.d(TAG, "loadHtmlAndObtainBotguard() called")

        scope.launch(exceptionHandler) {
            val html = withContext(Dispatchers.IO) {
                webView.context.assets.open("po_token.html").bufferedReader().use { it.readText() }
            }

            // Where the WebView's own camera lookup would take the app down (an Echo Show 5, #263), the page has no
            // cameras to look for. Everywhere else it is the page as it always was.
            val page = if (withContext(Dispatchers.IO) { CameraLookup.breaks(webView.context) }) PoTokenPage.withoutCameras(html) else html
            // calls downloadAndRunBotguard() when the page has finished loading
            val data = page.replaceFirst("</script>", "\n$JS_INTERFACE.downloadAndRunBotguard()</script>")
            webView.loadDataWithBaseURL("https://www.youtube.com", data, "text/html", "utf-8", null)
        }
    }

    /**
     * Called during initialization by the JavaScript snippet appended to the HTML page content in
     * [loadHtmlAndObtainBotguard] after the WebView content has been loaded.
     */
    @JavascriptInterface
    fun downloadAndRunBotguard() {
        Log.d(TAG, "downloadAndRunBotguard() called")

        makeBotguardServiceRequest(
            "https://www.youtube.com/api/jnn/v1/Create",
            "[ \"$REQUEST_KEY\" ]",
        ) { responseBody ->
            val parsedChallengeData = parseChallengeData(responseBody)
            webView.evaluateJavascript(
                """try {
                    data = $parsedChallengeData
                    runBotGuard(data).then(function (result) {
                        this.webPoSignalOutput = result.webPoSignalOutput
                        $JS_INTERFACE.onRunBotguardResult(result.botguardResponse)
                    }, function (error) {
                        $JS_INTERFACE.onJsInitializationError(error + "\n" + error.stack)
                    })
                } catch (error) {
                    $JS_INTERFACE.onJsInitializationError(error + "\n" + error.stack)
                }""",
                null
            )
        }
    }

    /**
     * Called during initialization by the JavaScript snippets from either
     * [downloadAndRunBotguard] or [onRunBotguardResult].
     */
    @JavascriptInterface
    fun onJsInitializationError(error: String) {
        if (BuildConfig.DEBUG) {
            Log.e(TAG, "Initialization error from JavaScript: $error")
        }
        onInitializationErrorCloseAndCancel(buildExceptionForJsError(error))
    }

    /**
     * Called during initialization by the JavaScript snippet from [downloadAndRunBotguard] after
     * obtaining the BotGuard execution output [botguardResponse].
     */
    @JavascriptInterface
    fun onRunBotguardResult(botguardResponse: String) {
        // What BotGuard answers, the identifier a token is made for and the tokens are logged by
        // their length only. The identifier is the visitorData or the account's dataSyncId, and
        // logcat gets pasted into issues as it is.
        Log.d(TAG, "botguardResponse: ${botguardResponse.length} characters")
        makeBotguardServiceRequest(
            "https://www.youtube.com/api/jnn/v1/GenerateIT",
            "[ \"$REQUEST_KEY\", \"$botguardResponse\" ]",
        ) { responseBody ->
            Log.d(TAG, "GenerateIT response: ${responseBody.length} characters")
            val (integrityToken, expirationTimeInSeconds) = parseIntegrityTokenData(responseBody)

            // leave 10 minutes of margin just to be sure
            expirationInstant = Instant.now().plusSeconds(expirationTimeInSeconds).minus(10, ChronoUnit.MINUTES)

            webView.evaluateJavascript("this.integrityToken = $integrityToken") {
                Log.d(TAG, "initialization finished, expiration=${expirationTimeInSeconds}s")
                if (initializationAnswered.compareAndSet(false, true)) continuation.resume(this)
            }
        }
    }
    //endregion

    //region Obtaining poTokens
    suspend fun generatePoToken(identifier: String): String {
        return withContext(Dispatchers.Main) {
            suspendCancellableCoroutine { cont ->
                Log.d(TAG, "generatePoToken() called with an identifier of ${identifier.length} characters")
                addPoTokenEmitter(identifier, cont)
                webView.evaluateJavascript(
                    """try {
                        identifier = "$identifier"
                        u8Identifier = ${stringToU8(identifier)}
                        poTokenU8 = obtainPoToken(webPoSignalOutput, integrityToken, u8Identifier)
                        poTokenU8String = poTokenU8.join(",")
                        $JS_INTERFACE.onObtainPoTokenResult(identifier, poTokenU8String)
                    } catch (error) {
                        $JS_INTERFACE.onObtainPoTokenError(identifier, error + "\n" + error.stack)
                    }""",
                    null
                )
            }
        }
    }

    /**
     * Called by the JavaScript snippet from [generatePoToken] when an error occurs in calling the
     * JavaScript `obtainPoToken()` function.
     */
    @JavascriptInterface
    fun onObtainPoTokenError(identifier: String, error: String) {
        if (BuildConfig.DEBUG) {
            Log.e(TAG, "obtainPoToken error from JavaScript: $error")
        }
        popPoTokenContinuation(identifier)?.resumeWithException(buildExceptionForJsError(error))
    }

    /**
     * Called by the JavaScript snippet from [generatePoToken] with the original identifier and the
     * result of the JavaScript `obtainPoToken()` function.
     */
    @JavascriptInterface
    fun onObtainPoTokenResult(identifier: String, poTokenU8: String) {
        Log.d(TAG, "Generated poToken (before decoding): identifier of ${identifier.length} characters, poTokenU8 of ${poTokenU8.length}")
        val poToken = try {
            u8ToBase64(poTokenU8)
        } catch (t: Throwable) {
            popPoTokenContinuation(identifier)?.resumeWithException(t)
            return
        }

        Log.d(TAG, "Generated poToken: identifier of ${identifier.length} characters, poToken of ${poToken.length}")
        popPoTokenContinuation(identifier)?.resume(poToken)
    }

    /** Past its time, or closed: either way the next token needs a new one. */
    val isExpired: Boolean
        get() = closed || Instant.now().isAfter(expirationInstant)
    //endregion

    //region Handling multiple emitters
    /**
     * Adds the ([identifier], [continuation]) pair to the [poTokenContinuations] list. This makes
     * it so that multiple poToken requests can be generated in parallel, and the results will be
     * notified to the right continuations.
     */
    private fun addPoTokenEmitter(identifier: String, continuation: Continuation<String>) {
        poTokenContinuations[identifier] = continuation
    }

    /**
     * Extracts and removes from the [poTokenContinuations] list a [Continuation] based on its
     * [identifier]. The continuation is supposed to be used immediately after to either signal a
     * success or an error.
     */
    private fun popPoTokenContinuation(identifier: String): Continuation<String>? {
        return poTokenContinuations.remove(identifier)
    }

    /**
     * Clears [poTokenContinuations] and returns its previous contents. The continuations are supposed
     * to be used immediately after to either signal a success or an error.
     */
    private fun popAllPoTokenContinuations(): Map<String, Continuation<String>> {
        val result = poTokenContinuations.toMap()
        poTokenContinuations.clear()
        return result
    }
    //endregion

    //region Utils
    /**
     * Makes a POST request to [url] with the given [data] by setting the correct headers. Calls
     * [onInitializationErrorCloseAndCancel] in case of any network errors and also if the response
     * does not have HTTP code 200, therefore this is supposed to be used only during
     * initialization. Calls [handleResponseBody] with the response body if the response is
     * successful. The request is performed in the background and a disposable is added to
     * [disposables].
     */
    private fun makeBotguardServiceRequest(
        url: String,
        data: String,
        handleResponseBody: (String) -> Unit,
    ) {
        scope.launch(exceptionHandler) {
            val requestBuilder = okhttp3.Request.Builder()
                .post(data.toRequestBody())
                .headers(mapOf(
                    "User-Agent" to userAgent,
                    "Accept" to "application/json",
                    "Content-Type" to "application/json+protobuf",
                    "x-goog-api-key" to GOOGLE_API_KEY,
                    "x-user-agent" to "grpc-web-javascript/0.1",
                ).toHeaders())
                .url(url)
            val response = withContext(Dispatchers.IO) {
                httpClient.newCall(requestBuilder.build()).execute()
            }
            val httpCode = response.code
            if (httpCode != 200) {
                onInitializationErrorCloseAndCancel(PoTokenException("Invalid response code: $httpCode"))
            } else {
                val body = withContext(Dispatchers.IO) {
                    response.body!!.string()
                }
                handleResponseBody(body)
            }
        }
    }

    /**
     * Handles any error happening during initialization, releasing resources and sending the error
     * to [continuation].
     */
    private fun onInitializationErrorCloseAndCancel(error: Throwable) {
        // On the WebView's thread, whichever thread the error came in on. BotGuard's own errors
        // arrive on the page's JavaScript thread, where close() throws at its first call to the
        // WebView: the caller was then never told, and waited out its whole time limit.
        mainThread.post {
            close()
            if (initializationAnswered.compareAndSet(false, true)) continuation.resumeWithException(error)
        }
    }

    /**
     * Releases all [webView] resources.
     */
    @MainThread
    fun close() {
        if (closed) return
        closed = true
        scope.cancel()

        webView.clearHistory()
        // clears RAM cache and disk cache (globally for all WebViews)
        webView.clearCache(true)

        // ensures that the WebView isn't doing anything when destroying it
        webView.loadUrl("about:blank")

        webView.onPause()
        webView.removeAllViews()
        webView.destroy()
    }
    //endregion

    companion object {
        private const val TAG = "PoTokenWebView"
        private const val GOOGLE_API_KEY = "AIzaSyDyT5W0Jh49F30Pqqtyfdf7pDLFKLJoAnw"
        private const val REQUEST_KEY = "O43z0dpjhgX20SCx4KAo"
        private const val JS_INTERFACE = "PoTokenWebView"

        /** From this version on Chrome itself says Android 10 and no model, whatever phone it is on. */
        private const val SHORT_SINCE = 110

        /**
         * A WebView's [own] user agent said as Chrome says its own, with the letter K where the phone's model and build stand.
         * One that names no Chrome is left as it is, made fit for a header: a model can have letters in it that OkHttp refuses.
         */
        internal fun shortName(own: String): String {
            val chrome = Regex("""Chrome/(\d+)""").find(own)?.groupValues?.get(1)?.toIntOrNull()
                ?: return own.map { if (it in ' '..'~') it else '?' }.joinToString("")
            val android = if (chrome >= SHORT_SINCE) "10" else Regex("""Android ([\d.]+)""").find(own)?.groupValues?.get(1) ?: "10"
            val mobile = if ("Mobile Safari/" in own) "Mobile " else ""
            return "Mozilla/5.0 (Linux; Android $android; K; wv) AppleWebKit/537.36 (KHTML, like Gecko) Version/4.0 " +
                "Chrome/$chrome.0.0.0 ${mobile}Safari/537.36"
        }

        private val httpClient = OkHttpClient.Builder()
            .proxy(YouTube.proxy)
            .build()

        suspend fun getNewPoTokenGenerator(context: Context): PoTokenWebView {
            return withContext(Dispatchers.Main) {
                suspendCancellableCoroutine { cont ->
                    val potWv = PoTokenWebView(context, cont)
                    // Given up on before it was ready, by the time limit: nobody else holds it
                    // yet, so it is closed here and not left running.
                    cont.invokeOnCancellation { potWv.mainThread.post { potWv.close() } }
                    potWv.loadHtmlAndObtainBotguard()
                }
            }
        }
    }
}
