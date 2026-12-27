package com.example.ui.components

import android.annotation.SuppressLint
import android.app.DownloadManager
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.net.Uri
import android.os.Environment
import android.util.Base64
import android.webkit.DownloadListener
import android.webkit.JavascriptInterface
import android.webkit.MimeTypeMap
import android.webkit.SslErrorHandler
import android.webkit.URLUtil
import android.webkit.ValueCallback
import android.webkit.WebChromeClient
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AttachFile
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.VideoFile
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.core.content.FileProvider
import com.example.data.ApiDownloadConfigStore
import com.example.data.MediaKind
import com.example.data.PendingMediaPayload
import com.example.media.MediaEditEngine
import com.example.ui.theme.CrimsonBright
import com.example.ui.theme.CrimsonContainer
import com.example.ui.theme.EmeraldBright
import com.example.ui.theme.EmeraldContainer
import com.example.ui.theme.EmeraldPrimary
import com.example.ui.theme.GoldBright
import com.example.ui.theme.GoldPrimary
import com.example.ui.theme.IvoryText
import com.example.ui.theme.MutedGoldText
import com.example.ui.theme.OnGoldDark
import com.example.ui.theme.RoyalSurface
import com.example.ui.theme.RoyalSurfaceBorder
import kotlinx.coroutines.launch
import org.json.JSONObject
import java.io.File
import java.util.Locale

private const val MAX_INLINE_DATA_URL_BYTES = 45 * 1024 * 1024L

private sealed class HubDownloadBanner {
    data object Idle : HubDownloadBanner()
    data class Info(val message: String) : HubDownloadBanner()
    data class Saved(val message: String) : HubDownloadBanner()
    data class Error(val message: String) : HubDownloadBanner()
}

@SuppressLint("SetJavaScriptEnabled")
@Composable
fun ApiDownloadSheet(
    apiUrl: String,
    payload: PendingMediaPayload?,
    onDismiss: () -> Unit,
    onFallbackDirectSave: (() -> Unit)? = null,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    val normalizedApiUrl = remember(apiUrl) {
        if (ApiDownloadConfigStore.isValidHttpsUrl(apiUrl)) apiUrl else ApiDownloadConfigStore.DEFAULT_API_URL
    }
    val allowedHost = remember(normalizedApiUrl) {
        Uri.parse(normalizedApiUrl).host?.lowercase(Locale.ROOT).orEmpty()
    }

    var pageProgress by remember { mutableIntStateOf(0) }
    var isLoading by remember { mutableStateOf(true) }
    var pageError by remember { mutableStateOf<String?>(null) }
    var downloadBanner by remember { mutableStateOf<HubDownloadBanner>(HubDownloadBanner.Idle) }
    var isSavingDirect by remember { mutableStateOf(false) }

    var pendingFileCallback by remember { mutableStateOf<ValueCallback<Array<Uri>>?>(null) }
    var showAttachChoiceDialog by remember { mutableStateOf(false) }
    var webViewRef by remember { mutableStateOf<WebView?>(null) }
    var currentLoadedHost by remember { mutableStateOf(allowedHost) }

    val fallbackFilePicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument(),
    ) { uri ->
        val callback = pendingFileCallback
        pendingFileCallback = null
        if (callback != null) {
            callback.onReceiveValue(if (uri != null) arrayOf(uri) else null)
        }
    }

    fun resolveProviderUri(file: File): Uri {
        return FileProvider.getUriForFile(
            context,
            "${context.packageName}.fileprovider",
            file,
        )
    }

    fun sharePayloadExternally(media: PendingMediaPayload) {
        try {
            val uri = resolveProviderUri(media.cacheFile)
            val intent = Intent(Intent.ACTION_SEND).apply {
                type = media.mimeType
                putExtra(Intent.EXTRA_STREAM, uri)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            context.startActivity(Intent.createChooser(intent, "এডিট করা ফাইল পাঠান"))
        } catch (_: Exception) {
            downloadBanner = HubDownloadBanner.Error("ফাইল শেয়ার করা যায়নি।")
        }
    }

    fun saveDataUrlPayload(dataUrl: String, rawFileName: String, rawMime: String) {
        scope.launch {
            try {
                if (!dataUrl.startsWith("data:", ignoreCase = true)) return@launch
                val commaIdx = dataUrl.indexOf(',')
                if (commaIdx <= 5) {
                    downloadBanner = HubDownloadBanner.Error("অকার্যকর ডাউনলোড ডেটা পাওয়া গেছে।")
                    return@launch
                }
                val header = dataUrl.substring(5, commaIdx)
                val mime = rawMime.ifBlank {
                    header.substringBefore(';').ifBlank { payload?.mimeType ?: "application/octet-stream" }
                }
                val base64Part = dataUrl.substring(commaIdx + 1)
                val estimatedBytes = (base64Part.length * 3L) / 4L
                if (estimatedBytes > MAX_INLINE_DATA_URL_BYTES) {
                    downloadBanner = HubDownloadBanner.Error("ফাইলটি খুব বড় (৪৫ MB সীমা অতিক্রম করেছে)।")
                    return@launch
                }
                val bytes = Base64.decode(base64Part, Base64.DEFAULT)
                val safeName = MediaEditEngine.sanitizeDownloadFileName(
                    rawFileName.ifBlank { payload?.displayName ?: "TAMIM_AI_${System.currentTimeMillis()}" },
                    mime,
                )
                downloadBanner = HubDownloadBanner.Info("ফাইল গ্যালারিতে সেভ হচ্ছে...")
                MediaEditEngine.saveBytesToGallery(context.applicationContext, bytes, safeName, mime)
                    .onSuccess {
                        downloadBanner = HubDownloadBanner.Saved("ডাউনলোড সম্পন্ন! ($safeName)")
                    }
                    .onFailure { err ->
                        downloadBanner = HubDownloadBanner.Error(err.localizedMessage ?: "সেভ করতে ব্যর্থ।")
                    }
            } catch (_: Exception) {
                downloadBanner = HubDownloadBanner.Error("ডাউনলোড ডেটা ডিকোড করা যায়নি।")
            }
        }
    }

    fun enqueueHttpsDownload(url: String, contentDisposition: String?, mimeType: String?) {
        try {
            val uri = Uri.parse(url)
            if (!uri.scheme.equals("https", ignoreCase = true)) {
                downloadBanner = HubDownloadBanner.Error("নিরাপত্তার জন্য শুধু https:// ডাউনলোড অনুমোদিত।")
                return
            }
            val guessedMime = mimeType?.takeIf { it.isNotBlank() }
                ?: MimeTypeMap.getFileExtensionFromUrl(url)?.let {
                    MimeTypeMap.getSingleton().getMimeTypeFromExtension(it.lowercase(Locale.ROOT))
                }
                ?: payload?.mimeType
                ?: "application/octet-stream"
            val guessedName = URLUtil.guessFileName(url, contentDisposition, guessedMime)
            val safeName = MediaEditEngine.sanitizeDownloadFileName(guessedName, guessedMime)

            val request = DownloadManager.Request(uri).apply {
                setMimeType(guessedMime)
                setTitle(safeName)
                setDescription("Tamim Auto Edit AI API Download")
                setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED)
                setDestinationInExternalPublicDir(
                    Environment.DIRECTORY_DOWNLOADS,
                    "TamimAutoEditAI/$safeName",
                )
            }
            val dm = context.getSystemService(Context.DOWNLOAD_SERVICE) as DownloadManager
            dm.enqueue(request)
            downloadBanner = HubDownloadBanner.Saved("ডাউনলোড শুরু হয়েছে! নোটিফিকেশন বার দেখুন ($safeName)")
        } catch (e: Exception) {
            downloadBanner = HubDownloadBanner.Error("ডাউনলোড শুরু করা যায়নি: ${e.localizedMessage ?: "Error"}")
        }
    }

    fun handleDirectSave() {
        val media = payload ?: return
        if (isSavingDirect) return
        isSavingDirect = true
        downloadBanner = HubDownloadBanner.Info("ফোনে সেভ হচ্ছে...")
        scope.launch {
            MediaEditEngine.copyFileToGallery(
                context = context.applicationContext,
                sourceFile = media.cacheFile,
                displayName = media.displayName,
                mimeType = media.mimeType,
            ).onSuccess {
                val folder = if (media.kind == MediaKind.PHOTO) "Pictures/TamimAutoEditAI" else "Movies/TamimAutoEditAI"
                downloadBanner = HubDownloadBanner.Saved("সরাসরি গ্যালারিতে সেভ হয়েছে! ($folder)")
                onFallbackDirectSave?.invoke()
            }.onFailure { err ->
                downloadBanner = HubDownloadBanner.Error(err.localizedMessage ?: "ফোনে সেভ ব্যর্থ হয়েছে।")
            }
            isSavingDirect = false
        }
    }

    DisposableEffect(Unit) {
        onDispose {
            pendingFileCallback?.onReceiveValue(null)
            pendingFileCallback = null
            webViewRef?.let { wv ->
                try {
                    wv.stopLoading()
                    wv.removeJavascriptInterface("TamimApiBridge")
                    wv.loadUrl("about:blank")
                    wv.destroy()
                } catch (_: Exception) {
                }
            }
            webViewRef = null
        }
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false),
    ) {
        BackHandler(onBack = onDismiss)

        Column(
            modifier = Modifier
                .fillMaxSize()
                .background(Color(0xFF0A110E))
                .windowInsetsPadding(WindowInsets.safeDrawing),
        ) {
            // Top bar
            Surface(
                color = Color(0xFF0D1713),
                border = BorderStroke(0.5.dp, RoyalSurfaceBorder),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 8.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Download,
                            contentDescription = null,
                            tint = GoldBright,
                            modifier = Modifier
                                .padding(start = 8.dp)
                                .size(22.dp),
                        )
                        Spacer(Modifier.width(10.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "API Auto-Download Hub",
                                maxLines = 1,
                                softWrap = false,
                                overflow = TextOverflow.Ellipsis,
                                style = MaterialTheme.typography.titleSmall.copy(
                                    color = GoldBright,
                                    fontWeight = FontWeight.Bold,
                                ),
                            )
                            Text(
                                text = allowedHost.ifBlank { "tamimvhzh-cmd.github.io" },
                                maxLines = 1,
                                softWrap = false,
                                overflow = TextOverflow.Ellipsis,
                                style = MaterialTheme.typography.labelSmall,
                                color = EmeraldBright,
                            )
                        }
                        IconButton(
                            onClick = {
                                pageError = null
                                isLoading = true
                                downloadBanner = HubDownloadBanner.Idle
                                webViewRef?.loadUrl(normalizedApiUrl)
                            },
                            modifier = Modifier.testTag("api_sheet_reload_button"),
                        ) {
                            Icon(Icons.Rounded.Refresh, contentDescription = "Reload API page", tint = GoldBright)
                        }
                        IconButton(
                            onClick = onDismiss,
                            modifier = Modifier.testTag("api_sheet_close_button"),
                        ) {
                            Icon(Icons.Rounded.Close, contentDescription = "Close", tint = IvoryText)
                        }
                    }

                    if (isLoading && pageError == null) {
                        LinearProgressIndicator(
                            progress = { (pageProgress / 100f).coerceIn(0.08f, 1f) },
                            color = GoldBright,
                            trackColor = Color(0xFF0A1410),
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(3.dp),
                        )
                    }
                }
            }

            // Ready edited file strip
            if (payload != null) {
                Surface(
                    color = RoyalSurface,
                    border = BorderStroke(1.dp, GoldPrimary.copy(alpha = 0.45f)),
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 8.dp),
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(
                            imageVector = if (payload.kind == MediaKind.PHOTO) Icons.Rounded.Image else Icons.Rounded.VideoFile,
                            contentDescription = null,
                            tint = EmeraldBright,
                            modifier = Modifier.size(28.dp),
                        )
                        Spacer(Modifier.width(10.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = payload.displayName,
                                maxLines = 1,
                                softWrap = false,
                                overflow = TextOverflow.Ellipsis,
                                style = MaterialTheme.typography.labelMedium,
                                color = IvoryText,
                            )
                            Text(
                                text = "${if (payload.kind == MediaKind.PHOTO) "Edited HD Photo" else "Edited Cinema MP4"} • ${formatBytesHuman(payload.sizeBytes)}",
                                style = MaterialTheme.typography.labelSmall,
                                color = MutedGoldText,
                            )
                        }
                        IconButton(
                            onClick = { sharePayloadExternally(payload) },
                            modifier = Modifier.testTag("api_sheet_share_button"),
                        ) {
                            Icon(Icons.Rounded.Share, contentDescription = "Share edited file", tint = GoldBright)
                        }
                    }
                }
            }

            // Download status banner
            when (val banner = downloadBanner) {
                is HubDownloadBanner.Info -> {
                    Surface(
                        color = RoyalSurface,
                        border = BorderStroke(1.dp, GoldPrimary),
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 4.dp),
                        shape = RoundedCornerShape(12.dp),
                    ) {
                        Row(
                            modifier = Modifier.padding(10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            CircularProgressIndicator(Modifier.size(16.dp), GoldBright, strokeWidth = 2.dp)
                            Spacer(Modifier.width(8.dp))
                            Text(banner.message, style = MaterialTheme.typography.bodySmall, color = GoldBright)
                        }
                    }
                }

                is HubDownloadBanner.Saved -> {
                    Surface(
                        color = EmeraldContainer,
                        border = BorderStroke(1.dp, EmeraldBright),
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 4.dp),
                        shape = RoundedCornerShape(12.dp),
                    ) {
                        Row(
                            modifier = Modifier.padding(10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Icon(Icons.Rounded.CheckCircle, contentDescription = null, tint = EmeraldBright, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(8.dp))
                            Text(banner.message, style = MaterialTheme.typography.bodySmall, color = Color(0xFFD6FFEB))
                        }
                    }
                }

                is HubDownloadBanner.Error -> {
                    Surface(
                        color = CrimsonContainer,
                        border = BorderStroke(1.dp, CrimsonBright),
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 4.dp),
                        shape = RoundedCornerShape(12.dp),
                    ) {
                        Row(
                            modifier = Modifier.padding(10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Icon(Icons.Rounded.ErrorOutline, contentDescription = null, tint = CrimsonBright, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(8.dp))
                            Text(banner.message, style = MaterialTheme.typography.bodySmall, color = Color(0xFFFFD8DF))
                        }
                    }
                }

                HubDownloadBanner.Idle -> Unit
            }

            // Main WebView or graceful error recovery card
            Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
                AndroidView(
                    factory = { ctx ->
                        WebView(ctx).apply {
                            setBackgroundColor(android.graphics.Color.parseColor("#0A110E"))
                            settings.javaScriptEnabled = true
                            settings.domStorageEnabled = true
                            settings.allowFileAccess = false
                            settings.allowContentAccess = false
                            settings.mixedContentMode = WebSettings.MIXED_CONTENT_NEVER_ALLOW
                            settings.javaScriptCanOpenWindowsAutomatically = false
                            settings.setSupportMultipleWindows(false)
                            settings.cacheMode = WebSettings.LOAD_DEFAULT

                            addJavascriptInterface(
                                object {
                                    @JavascriptInterface
                                    fun saveDataUrl(dataUrl: String, fileName: String, mimeType: String) {
                                        // Only accept calls originating from the configured HTTPS API host
                                        if (allowedHost.isNotBlank() && currentLoadedHost == allowedHost) {
                                            saveDataUrlPayload(dataUrl, fileName, mimeType)
                                        }
                                    }
                                },
                                "TamimApiBridge",
                            )

                            setDownloadListener(
                                DownloadListener { url, _, contentDisposition, mimeType, _ ->
                                    when {
                                        url.startsWith("https://", ignoreCase = true) -> {
                                            enqueueHttpsDownload(url, contentDisposition, mimeType)
                                        }

                                        url.startsWith("data:", ignoreCase = true) -> {
                                            saveDataUrlPayload(
                                                dataUrl = url,
                                                rawFileName = payload?.displayName.orEmpty(),
                                                rawMime = mimeType.orEmpty(),
                                            )
                                        }

                                        url.startsWith("blob:", ignoreCase = true) -> {
                                            if (currentLoadedHost == allowedHost) {
                                                val safeBlobLiteral = JSONObject.quote(url)
                                                val safeNameLiteral = JSONObject.quote(payload?.displayName ?: "TAMIM_AI_FILE")
                                                val safeMimeLiteral = JSONObject.quote(mimeType ?: payload?.mimeType ?: "")
                                                evaluateJavascript(
                                                    """
                                                    (function(){
                                                      fetch($safeBlobLiteral)
                                                        .then(function(r){ return r.blob(); })
                                                        .then(function(b){
                                                          var fr = new FileReader();
                                                          fr.onloadend = function(){
                                                            if (window.TamimApiBridge && fr.result) {
                                                              window.TamimApiBridge.saveDataUrl(fr.result, $safeNameLiteral, b.type || $safeMimeLiteral);
                                                            }
                                                          };
                                                          fr.readAsDataURL(b);
                                                        })
                                                        .catch(function(){});
                                                    })();
                                                    """.trimIndent(),
                                                    null,
                                                )
                                            }
                                        }

                                        else -> {
                                            downloadBanner = HubDownloadBanner.Error("অননুমোদিত ডাউনলোড লিংক ব্লক করা হয়েছে।")
                                        }
                                    }
                                },
                            )

                            webChromeClient = object : WebChromeClient() {
                                override fun onProgressChanged(view: WebView?, newProgress: Int) {
                                    pageProgress = newProgress
                                }

                                override fun onShowFileChooser(
                                    webView: WebView?,
                                    filePathCallback: ValueCallback<Array<Uri>>?,
                                    fileChooserParams: FileChooserParams?,
                                ): Boolean {
                                    pendingFileCallback?.onReceiveValue(null)
                                    pendingFileCallback = filePathCallback
                                    if (payload != null) {
                                        showAttachChoiceDialog = true
                                    } else {
                                        val mime = fileChooserParams?.acceptTypes
                                            ?.firstOrNull { it.isNotBlank() }
                                            ?: "*/*"
                                        fallbackFilePicker.launch(arrayOf(mime))
                                    }
                                    return true
                                }
                            }

                            webViewClient = object : WebViewClient() {
                                override fun shouldOverrideUrlLoading(
                                    view: WebView?,
                                    request: WebResourceRequest?,
                                ): Boolean {
                                    val targetUri = request?.url ?: return true
                                    val scheme = targetUri.scheme?.lowercase(Locale.ROOT).orEmpty()
                                    // Strictly keep WebView navigation on HTTPS only
                                    return scheme != "https"
                                }

                                override fun onPageStarted(view: WebView?, url: String?, favicon: Bitmap?) {
                                    isLoading = true
                                    pageError = null
                                    currentLoadedHost = url?.let { Uri.parse(it).host?.lowercase(Locale.ROOT) }.orEmpty()
                                }

                                override fun onPageFinished(view: WebView?, url: String?) {
                                    isLoading = false
                                    val host = url?.let { Uri.parse(it).host?.lowercase(Locale.ROOT) }.orEmpty()
                                    currentLoadedHost = host
                                    // Inject origin-scoped blob/data anchor click interceptor strictly on configured API host
                                    if (allowedHost.isNotBlank() && host == allowedHost && view != null) {
                                        view.evaluateJavascript(BLOB_INTERCEPTOR_JS, null)
                                    }
                                }

                                override fun onReceivedError(
                                    view: WebView?,
                                    request: WebResourceRequest?,
                                    error: WebResourceError?,
                                ) {
                                    if (request?.isForMainFrame == true) {
                                        isLoading = false
                                        pageError = "API পেজটি লোড হয়নি (${error?.description ?: "Network error"})। ইন্টারনেট বা API লিংক চেক করুন।"
                                    }
                                }

                                override fun onReceivedHttpError(
                                    view: WebView?,
                                    request: WebResourceRequest?,
                                    errorResponse: WebResourceResponse?,
                                ) {
                                    if (request?.isForMainFrame == true) {
                                        val code = errorResponse?.statusCode ?: 0
                                        if (code >= 400) {
                                            isLoading = false
                                            pageError = "API পেজটি পাওয়া যায়নি (HTTP $code)। GitHub Pages-এ api.html লাইভ আছে কি না চেক করুন।"
                                        }
                                    }
                                }

                                override fun onReceivedSslError(
                                    view: WebView?,
                                    handler: SslErrorHandler?,
                                    error: android.net.http.SslError?,
                                ) {
                                    handler?.cancel()
                                    isLoading = false
                                    pageError = "নিরাপদ HTTPS সংযোগ যাচাই ব্যর্থ হয়েছে (SSL Error)।"
                                }
                            }

                            webViewRef = this
                            loadUrl(normalizedApiUrl)
                        }
                    },
                    modifier = Modifier.fillMaxSize(),
                )

                // Friendly error overlay with Retry & Emergency Direct Save fallback
                pageError?.let { errText ->
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(Color(0xEB0A110E))
                            .padding(20.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Surface(
                            shape = RoundedCornerShape(20.dp),
                            color = RoyalSurface,
                            border = BorderStroke(1.2.dp, CrimsonBright.copy(alpha = 0.8f)),
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Column(
                                modifier = Modifier.padding(20.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(12.dp),
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.ErrorOutline,
                                    contentDescription = null,
                                    tint = CrimsonBright,
                                    modifier = Modifier.size(44.dp),
                                )
                                Text(
                                    text = "API পেজ চালু হয়নি",
                                    style = MaterialTheme.typography.titleMedium,
                                    color = GoldBright,
                                    fontWeight = FontWeight.Bold,
                                )
                                Text(
                                    text = errText,
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = IvoryText,
                                )
                                Button(
                                    onClick = {
                                        pageError = null
                                        isLoading = true
                                        webViewRef?.loadUrl(normalizedApiUrl)
                                    },
                                    colors = ButtonDefaults.buttonColors(
                                        containerColor = GoldPrimary,
                                        contentColor = OnGoldDark,
                                    ),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(48.dp)
                                        .testTag("api_sheet_retry_button"),
                                ) {
                                    Icon(Icons.Rounded.Refresh, contentDescription = null, modifier = Modifier.size(18.dp))
                                    Spacer(Modifier.width(8.dp))
                                    Text("পুনরায় চেষ্টা করুন (Retry)")
                                }
                                if (payload != null) {
                                    OutlinedButton(
                                        onClick = { handleDirectSave() },
                                        enabled = !isSavingDirect,
                                        border = BorderStroke(1.dp, EmeraldBright),
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .height(48.dp)
                                            .testTag("api_sheet_fallback_save_button"),
                                    ) {
                                        Icon(Icons.Rounded.Download, contentDescription = null, tint = EmeraldBright, modifier = Modifier.size(18.dp))
                                        Spacer(Modifier.width(8.dp))
                                        Text(
                                            text = if (isSavingDirect) "সেভ হচ্ছে..." else "সরাসরি ফোনে সেভ করুন",
                                            color = EmeraldBright,
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }

            // Bottom quick action bar when an edited file is waiting
            if (payload != null && pageError == null) {
                Surface(
                    color = Color(0xFF0D1713),
                    border = BorderStroke(0.5.dp, RoyalSurfaceBorder),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 8.dp),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        OutlinedButton(
                            onClick = { handleDirectSave() },
                            enabled = !isSavingDirect,
                            border = BorderStroke(1.dp, EmeraldBright.copy(alpha = 0.7f)),
                            modifier = Modifier
                                .weight(1f)
                                .height(48.dp)
                                .testTag("api_sheet_bottom_direct_save_button"),
                        ) {
                            Icon(Icons.Rounded.Download, contentDescription = null, tint = EmeraldBright, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text(
                                text = "Direct Save",
                                color = EmeraldBright,
                                maxLines = 1,
                                softWrap = false,
                            )
                        }
                        Button(
                            onClick = onDismiss,
                            colors = ButtonDefaults.buttonColors(
                                containerColor = EmeraldPrimary,
                                contentColor = IvoryText,
                            ),
                            modifier = Modifier
                                .weight(1f)
                                .height(48.dp)
                                .testTag("api_sheet_done_button"),
                        ) {
                            Text("Done", maxLines = 1, softWrap = false)
                        }
                    }
                }
            }
        }
    }

    if (showAttachChoiceDialog && payload != null) {
        AlertDialog(
            onDismissRequest = {
                showAttachChoiceDialog = false
                pendingFileCallback?.onReceiveValue(null)
                pendingFileCallback = null
            },
            containerColor = RoyalSurface,
            title = { Text("ফাইল সংযুক্ত করুন", color = GoldBright) },
            text = {
                Text(
                    "এখনই এডিট করা ফাইলটি (${payload.displayName}) API পেজে পাঠাতে চান, নাকি অন্য ফাইল বাছাই করবেন?",
                    color = IvoryText,
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        showAttachChoiceDialog = false
                        val cb = pendingFileCallback
                        pendingFileCallback = null
                        if (cb != null) {
                            try {
                                cb.onReceiveValue(arrayOf(resolveProviderUri(payload.cacheFile)))
                            } catch (_: Exception) {
                                cb.onReceiveValue(null)
                                downloadBanner = HubDownloadBanner.Error("ফাইল সংযুক্ত করা যায়নি।")
                            }
                        }
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = GoldPrimary, contentColor = OnGoldDark),
                    modifier = Modifier.testTag("api_attach_edited_file_button"),
                ) {
                    Icon(Icons.Rounded.AttachFile, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("এডিট করা ফাইল দিন")
                }
            },
            dismissButton = {
                TextButton(
                    onClick = {
                        showAttachChoiceDialog = false
                        fallbackFilePicker.launch(arrayOf(payload.mimeType))
                    },
                    modifier = Modifier.testTag("api_attach_other_file_button"),
                ) {
                    Text("অন্য ফাইল", color = EmeraldBright)
                }
            },
        )
    }
}

private fun formatBytesHuman(bytes: Long): String {
    if (bytes < 1024L) return "$bytes B"
    val kb = bytes / 1024.0
    if (kb < 1024.0) return String.format(Locale.US, "%.1f KB", kb)
    return String.format(Locale.US, "%.2f MB", kb / 1024.0)
}

private val BLOB_INTERCEPTOR_JS = """
    (function() {
      if (window.__tamimDownloadHooked) return;
      window.__tamimDownloadHooked = true;
      document.addEventListener('click', function(ev) {
        var el = ev.target;
        while (el && el.tagName !== 'A') el = el.parentElement;
        if (!el || !el.href) return;
        var href = el.href;
        var name = el.getAttribute('download') || 'TAMIM_AI_FILE';
        if (href.indexOf('data:') === 0) {
          ev.preventDefault();
          if (window.TamimApiBridge) window.TamimApiBridge.saveDataUrl(href, name, '');
        } else if (href.indexOf('blob:') === 0) {
          ev.preventDefault();
          fetch(href).then(function(r){ return r.blob(); }).then(function(b){
            var fr = new FileReader();
            fr.onloadend = function() {
              if (window.TamimApiBridge && fr.result) {
                window.TamimApiBridge.saveDataUrl(fr.result, name, b.type || '');
              }
            };
            fr.readAsDataURL(b);
          }).catch(function(){});
        }
      }, true);
    })();
""".trimIndent()
