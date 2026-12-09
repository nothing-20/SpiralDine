package com.spiralworld.spiraldine.ui.screens

import android.annotation.SuppressLint
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.webkit.JavascriptInterface
import android.webkit.WebChromeClient
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.NotificationsActive
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.SportsEsports
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import com.google.firebase.auth.FirebaseAuth
import com.spiralworld.spiraldine.data.repository.FirebaseConfig
import com.spiralworld.spiraldine.theme.CardBorder
import com.spiralworld.spiraldine.theme.DeepGreen
import com.spiralworld.spiraldine.theme.LightGreen
import com.spiralworld.spiraldine.theme.PrimaryGreen
import com.spiralworld.spiraldine.theme.SurfaceWhite
import com.spiralworld.spiraldine.theme.TextPrimary
import com.spiralworld.spiraldine.theme.TextSecondary
import com.spiralworld.spiraldine.theme.WarmBackground
import java.net.URI
import java.net.URLEncoder
import java.util.concurrent.atomic.AtomicReference

data class PlayZoneLaunchRequest(
    val tenantId: String,
    val restaurantName: String,
    val tableNumber: String? = null,
    val roomCode: String? = null
)

object PlayZoneUrlBuilder {
    const val DEFAULT_BASE_URL = "https://dine.spiralworld.in"
    private val TRUSTED_HOSTS = setOf(
        "dine.spiralworld.in",
        "spiral-dine.vercel.app"
    )

    fun isTrustedPlayZoneHost(url: String?): Boolean {
        if (url.isNullOrBlank()) return false
        return try {
            val uri = URI(url.trim())
            val scheme = uri.scheme?.lowercase() ?: return false
            val host = uri.host?.lowercase() ?: return false
            (scheme == "https" || scheme == "http") &&
                (TRUSTED_HOSTS.contains(host) || host.endsWith(".spiralworld.in"))
        } catch (_: Exception) {
            false
        }
    }

    fun buildEmbedUrl(
        tenantId: String,
        tableNumber: String? = null,
        roomCode: String? = null,
        activeOrderStatus: String? = null,
        baseUrl: String = DEFAULT_BASE_URL
    ): String {
        val cleanBase = baseUrl.trimEnd('/')
        val encodedTenant = URLEncoder.encode(tenantId.trim(), "UTF-8")
        val params = mutableListOf("embed=1")
        if (!tableNumber.isNullOrBlank()) {
            params += "table=${URLEncoder.encode(tableNumber.trim(), "UTF-8")}"
        }
        if (!roomCode.isNullOrBlank()) {
            params += "room=${URLEncoder.encode(roomCode.trim().uppercase(), "UTF-8")}"
        }
        if (!activeOrderStatus.isNullOrBlank()) {
            params += "orderStatus=${URLEncoder.encode(activeOrderStatus.trim().uppercase(), "UTF-8")}"
        }
        return "$cleanBase/customer/restaurant/$encodedTenant/play-zone?${params.joinToString("&")}"
    }
}

private class SpiralDineAndroidBridge(
    private val context: Context,
    private val tokenRef: AtomicReference<String>,
    private val displayNameRef: AtomicReference<String>,
    private val orderStatusRef: AtomicReference<String>,
    private val onRefreshTokenRequested: () -> Unit,
    private val onViewOrderCallback: () -> Unit,
    private val onCloseCallback: () -> Unit
) {
    private val mainHandler = Handler(Looper.getMainLooper())

    @JavascriptInterface
    fun getAuthToken(): String = tokenRef.get() ?: ""

    @JavascriptInterface
    fun requestTokenRefresh() {
        mainHandler.post { onRefreshTokenRequested() }
    }

    @JavascriptInterface
    fun getDisplayName(): String = displayNameRef.get() ?: ""

    @JavascriptInterface
    fun getActiveOrderStatus(): String = orderStatusRef.get() ?: ""

    @JavascriptInterface
    fun onViewOrder() {
        mainHandler.post { onViewOrderCallback() }
    }

    @JavascriptInterface
    fun closePlayZone() {
        mainHandler.post { onCloseCallback() }
    }

    @JavascriptInterface
    fun copyText(text: String?, label: String?) {
        val clean = text.orEmpty()
        if (clean.isBlank()) return
        mainHandler.post {
            val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
            clipboard?.setPrimaryClip(ClipData.newPlainText(label ?: "SpiralDine", clean))
            Toast.makeText(context, if (label.isNullOrBlank()) "Copied!" else "$label copied!", Toast.LENGTH_SHORT).show()
        }
    }

    @JavascriptInterface
    fun openExternalUrl(url: String?) {
        val clean = url?.trim().orEmpty()
        if (!clean.startsWith("https://", ignoreCase = true) && !clean.startsWith("http://", ignoreCase = true)) {
            return
        }
        mainHandler.post {
            try {
                context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(clean)))
            } catch (_: Exception) {
                Toast.makeText(context, "Could not open external link.", Toast.LENGTH_SHORT).show()
            }
        }
    }
}

@SuppressLint("SetJavaScriptEnabled")
@Composable
fun PlayZoneWebViewScreen(
    request: PlayZoneLaunchRequest,
    customerDisplayName: String?,
    activeOrderStatus: String?,
    onViewOrder: () -> Unit,
    onClose: () -> Unit
) {
    val context = LocalContext.current
    val tokenRef = remember { AtomicReference("") }
    val displayNameRef = remember { AtomicReference(customerDisplayName.orEmpty()) }
    val orderStatusRef = remember { AtomicReference(activeOrderStatus.orEmpty()) }

    var webViewInstance by remember { mutableStateOf<WebView?>(null) }
    var isLoading by remember { mutableStateOf(true) }
    var hasLoadError by remember { mutableStateOf(false) }

    val initialUrl = remember(request.tenantId, request.tableNumber, request.roomCode) {
        PlayZoneUrlBuilder.buildEmbedUrl(
            tenantId = request.tenantId,
            tableNumber = request.tableNumber,
            roomCode = request.roomCode,
            activeOrderStatus = activeOrderStatus
        )
    }

    fun pushJsTokenUpdate(token: String) {
        val wv = webViewInstance ?: return
        val escapedToken = token.replace("\\", "\\\\").replace("'", "\\'")
        val escapedName = displayNameRef.get().replace("\\", "\\\\").replace("'", "\\'")
        wv.post {
            wv.evaluateJavascript(
                "window.__spiraldineOnAuthToken && window.__spiraldineOnAuthToken('$escapedToken', '$escapedName');",
                null
            )
        }
    }

    fun refreshFirebaseIdToken(forceRefresh: Boolean = false) {
        try {
            val currentUser = FirebaseConfig.auth.currentUser ?: return
            currentUser.getIdToken(forceRefresh)
                .addOnSuccessListener { result ->
                    val token = result.token.orEmpty()
                    if (token.isNotBlank()) {
                        tokenRef.set(token)
                        pushJsTokenUpdate(token)
                    }
                }
        } catch (_: Exception) {
            // Silently tolerate token refresh failures; games continue smoothly offline/locally
        }
    }

    // Keep native Firebase ID token cached and synced to WebView
    LaunchedEffect(Unit) {
        refreshFirebaseIdToken(forceRefresh = false)
    }

    DisposableEffect(Unit) {
        val listener = FirebaseAuth.IdTokenListener { firebaseAuth ->
            firebaseAuth.currentUser?.getIdToken(false)?.addOnSuccessListener { result ->
                val tok = result.token.orEmpty()
                if (tok.isNotBlank()) {
                    tokenRef.set(tok)
                    pushJsTokenUpdate(tok)
                }
            }
        }
        try {
            FirebaseConfig.auth.addIdTokenListener(listener)
        } catch (_: Exception) {
        }
        onDispose {
            try {
                FirebaseConfig.auth.removeIdTokenListener(listener)
            } catch (_: Exception) {
            }
        }
    }

    // Keep display name & active order status synced into WebView dynamically
    LaunchedEffect(customerDisplayName) {
        displayNameRef.set(customerDisplayName.orEmpty())
    }

    LaunchedEffect(activeOrderStatus, webViewInstance) {
        val status = activeOrderStatus.orEmpty()
        orderStatusRef.set(status)
        val wv = webViewInstance ?: return@LaunchedEffect
        val escaped = status.replace("\\", "\\\\").replace("'", "\\'")
        wv.post {
            wv.evaluateJavascript(
                "window.__spiraldineSetOrderStatus && window.__spiraldineSetOrderStatus('$escaped');",
                null
            )
        }
    }

    BackHandler(enabled = true) {
        val wv = webViewInstance
        if (wv != null && wv.canGoBack()) {
            wv.goBack()
        } else {
            onClose()
        }
    }

    val normalizedStatus = activeOrderStatus?.trim()?.uppercase().orEmpty()
    val isOrderReady = normalizedStatus in setOf("READY", "SERVED", "READY_FOR_PICKUP")

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(WarmBackground)
            .statusBarsPadding()
            .navigationBarsPadding()
    ) {
        // Native Top Bar
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(SurfaceWhite)
                .border(0.5.dp, CardBorder)
                .padding(horizontal = 14.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier.weight(1f)
            ) {
                Box(
                    modifier = Modifier
                        .size(36.dp)
                        .clip(CircleShape)
                        .background(WarmBackground)
                        .border(1.dp, CardBorder, CircleShape)
                        .clickable {
                            val wv = webViewInstance
                            if (wv != null && wv.canGoBack()) {
                                wv.goBack()
                            } else {
                                onClose()
                            }
                        },
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Default.ArrowBack,
                        contentDescription = "Back",
                        tint = TextPrimary,
                        modifier = Modifier.size(18.dp)
                    )
                }

                Column(modifier = Modifier.weight(1f)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.SportsEsports,
                            contentDescription = null,
                            tint = PrimaryGreen,
                            modifier = Modifier.size(15.dp)
                        )
                        Text(
                            text = "SpiralDine Play Zone",
                            fontSize = 14.sp,
                            fontWeight = FontWeight.ExtraBold,
                            color = TextPrimary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    Text(
                        text = buildString {
                            append(request.restaurantName.ifBlank { "Restaurant Lounge" })
                            if (!request.tableNumber.isNullOrBlank()) {
                                append(" · Table #${request.tableNumber}")
                            }
                        },
                        fontSize = 11.sp,
                        color = TextSecondary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(10.dp))
                    .background(WarmBackground)
                    .border(1.dp, CardBorder, RoundedCornerShape(10.dp))
                    .clickable {
                        hasLoadError = false
                        isLoading = true
                        webViewInstance?.reload()
                    }
                    .padding(horizontal = 10.dp, vertical = 6.dp)
            ) {
                Icon(
                    imageVector = Icons.Default.Refresh,
                    contentDescription = "Reload Play Zone",
                    tint = TextPrimary,
                    modifier = Modifier.size(16.dp)
                )
            }
        }

        // Native High-Visibility Order Ready Banner (guarantees customer sees READY even across games)
        if (isOrderReady) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(LightGreen)
                    .border(0.5.dp, Color(0xFF86EFAC))
                    .padding(horizontal = 14.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(
                        imageVector = Icons.Default.NotificationsActive,
                        contentDescription = null,
                        tint = PrimaryGreen,
                        modifier = Modifier.size(18.dp)
                    )
                    Text(
                        text = if (normalizedStatus == "SERVED") {
                            "Your order is served at Table #${request.tableNumber ?: ""}!"
                        } else {
                            "Your food from ${request.restaurantName} is READY!"
                        },
                        fontSize = 12.sp,
                        fontWeight = FontWeight.ExtraBold,
                        color = DeepGreen
                    )
                }
                Spacer(modifier = Modifier.width(8.dp))
                Button(
                    onClick = onViewOrder,
                    shape = RoundedCornerShape(8.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = PrimaryGreen),
                    modifier = Modifier.height(32.dp)
                ) {
                    Text(
                        text = "View Order",
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold
                    )
                }
            }
        }

        // WebView Viewport + Loading / Error States
        Box(modifier = Modifier.fillMaxSize()) {
            AndroidView(
                modifier = Modifier.fillMaxSize(),
                factory = { ctx ->
                    WebView(ctx).apply {
                        settings.javaScriptEnabled = true
                        settings.domStorageEnabled = true
                        settings.databaseEnabled = true
                        settings.loadsImagesAutomatically = true
                        settings.mixedContentMode = WebSettings.MIXED_CONTENT_NEVER_ALLOW
                        settings.useWideViewPort = true
                        settings.loadWithOverviewMode = true
                        settings.setSupportZoom(false)

                        addJavascriptInterface(
                            SpiralDineAndroidBridge(
                                context = ctx,
                                tokenRef = tokenRef,
                                displayNameRef = displayNameRef,
                                orderStatusRef = orderStatusRef,
                                onRefreshTokenRequested = { refreshFirebaseIdToken(forceRefresh = true) },
                                onViewOrderCallback = onViewOrder,
                                onCloseCallback = onClose
                            ),
                            "SpiralDineAndroid"
                        )

                        webChromeClient = WebChromeClient()
                        webViewClient = object : WebViewClient() {
                            override fun onPageStarted(view: WebView?, url: String?, favicon: Bitmap?) {
                                hasLoadError = false
                                isLoading = true
                            }

                            override fun onPageFinished(view: WebView?, url: String?) {
                                isLoading = false
                                val tok = tokenRef.get()
                                if (tok.isNotBlank()) {
                                    pushJsTokenUpdate(tok)
                                }
                                val status = orderStatusRef.get()
                                if (status.isNotBlank()) {
                                    val escaped = status.replace("\\", "\\\\").replace("'", "\\'")
                                    view?.evaluateJavascript(
                                        "window.__spiraldineSetOrderStatus && window.__spiraldineSetOrderStatus('$escaped');",
                                        null
                                    )
                                }
                            }

                            override fun onReceivedError(
                                view: WebView?,
                                request: WebResourceRequest?,
                                error: WebResourceError?
                            ) {
                                if (request?.isForMainFrame == true) {
                                    isLoading = false
                                    hasLoadError = true
                                }
                            }

                            override fun shouldOverrideUrlLoading(
                                view: WebView?,
                                request: WebResourceRequest?
                            ): Boolean {
                                val targetUrl = request?.url?.toString() ?: return false
                                if (PlayZoneUrlBuilder.isTrustedPlayZoneHost(targetUrl)) {
                                    return false
                                }
                                if (targetUrl.startsWith("https://", ignoreCase = true) ||
                                    targetUrl.startsWith("http://", ignoreCase = true)
                                ) {
                                    try {
                                        ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(targetUrl)))
                                    } catch (_: Exception) {
                                    }
                                    return true
                                }
                                return true
                            }
                        }

                        webViewInstance = this
                        loadUrl(initialUrl)
                    }
                },
                onRelease = { view ->
                    view.removeJavascriptInterface("SpiralDineAndroid")
                    view.stopLoading()
                    view.destroy()
                }
            )

            if (isLoading && !hasLoadError) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(WarmBackground.copy(alpha = 0.85f)),
                    contentAlignment = Alignment.Center
                ) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        CircularProgressIndicator(color = PrimaryGreen)
                        Text(
                            text = "Loading Play Zone...",
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Bold,
                            color = TextPrimary
                        )
                    }
                }
            }

            if (hasLoadError) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(WarmBackground)
                        .padding(24.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Text(
                            text = "Unable to load Play Zone right now",
                            fontSize = 15.sp,
                            fontWeight = FontWeight.ExtraBold,
                            color = TextPrimary
                        )
                        Text(
                            text = "Check your internet or Wi-Fi connection and tap Retry.",
                            fontSize = 12.sp,
                            color = TextSecondary
                        )
                        Spacer(modifier = Modifier.height(4.dp))
                        Button(
                            onClick = {
                                hasLoadError = false
                                isLoading = true
                                webViewInstance?.loadUrl(initialUrl)
                            },
                            colors = ButtonDefaults.buttonColors(containerColor = PrimaryGreen),
                            shape = RoundedCornerShape(12.dp)
                        ) {
                            Text("Retry", fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }
        }
    }
}
