package com.example.ui.components

import android.annotation.SuppressLint
import android.content.Context
import android.view.MotionEvent
import android.view.ViewGroup
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.ZoomIn
import androidx.compose.material.icons.filled.ZoomOut
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView

/** নোট/PDF প্যানেলের Calculator আইকনে এই পেজটি খোলে */
const val CALCULATOR_URL = "https://fayzalad.github.io/casio-calces-calculator/"

/**
 * ক্যালকুলেটর WebView তৈরি + আগে থেকেই লোড (pre-warm)।
 *
 * দ্রুত লোডের কৌশল:
 *  1. প্লেয়ার খোলার ১-২ সেকেন্ড পর ব্যাকগ্রাউন্ডে (স্ক্রিনে না এনে) পেজ লোড শুরু হয় —
 *     ইউজার আইকনে ক্লিক করার আগেই পেজ রেডি;
 *  2. LOAD_CACHE_ELSE_NETWORK: একবার লোড হলে পরের বার ক্যাশ থেকে সাথে সাথে (নেট না থাকলেও) আসে;
 *  3. একই WebView অবজেক্ট পুনর্ব্যবহার — PDF ↔ ক্যালকুলেটর বদলালে আবার লোড হয় না।
 *
 * Zoom: WebView এর নিজস্ব ২-আঙুলের pinch zoom (ধারালো থাকে)। পেজ user-scalable=no দিলেও
 * onPageFinished এ viewport মেটা বদলে zoom চালু করা হয়।
 */
@SuppressLint("SetJavaScriptEnabled", "ClickableViewAccessibility")
fun createCalculatorWebView(context: Context): WebView {
    return WebView(context).apply {
        layoutParams = ViewGroup.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.MATCH_PARENT
        )
        setBackgroundColor(android.graphics.Color.BLACK)
        overScrollMode = android.view.View.OVER_SCROLL_NEVER
        settings.apply {
            javaScriptEnabled = true
            domStorageEnabled = true
            cacheMode = WebSettings.LOAD_CACHE_ELSE_NETWORK
            useWideViewPort = true
            loadWithOverviewMode = true
            setSupportZoom(true)
            builtInZoomControls = true      // pinch zoom চালু
            displayZoomControls = false     // স্ক্রিনের +/- বাটন লুকানো
        }
        // শুধু ২-আঙুলের pinch এর সময় প্যারেন্ট ইন্টারসেপ্ট বন্ধ; এক আঙুলে উপর-নিচে স্ক্রল প্যানেল নিজেই করে
        setOnTouchListener { v, event ->
            when (event.actionMasked) {
                MotionEvent.ACTION_POINTER_DOWN ->
                    v.parent?.requestDisallowInterceptTouchEvent(true)
                MotionEvent.ACTION_DOWN ->
                    v.parent?.requestDisallowInterceptTouchEvent(event.pointerCount > 1)
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL ->
                    v.parent?.requestDisallowInterceptTouchEvent(false)
            }
            false
        }
        webViewClient = object : WebViewClient() {
            override fun onPageFinished(view: WebView?, url: String?) {
                super.onPageFinished(view, url)
                view?.evaluateJavascript(
                    """
                    (function(){
                      var c='width=device-width, initial-scale=1.0, minimum-scale=0.5, maximum-scale=5.0, user-scalable=yes';
                      var m=document.querySelector('meta[name=viewport]');
                      if(m){ m.setAttribute('content', c); }
                      else { m=document.createElement('meta'); m.name='viewport'; m.content=c; document.head.appendChild(m); }
                      var st=document.getElementById('__fixscroll');
                      if(!st){ st=document.createElement('style'); st.id='__fixscroll';
                        st.textContent='html,body{overflow:auto !important;-webkit-overflow-scrolling:touch;}';
                        document.head.appendChild(st); }
                    })();
                    """.trimIndent(),
                    null
                )
            }
        }
        loadUrl(CALCULATOR_URL)
    }
}

/**
 * ছোট প্যানেলে ক্যালকুলেটর (PDF প্যানেলের মতোই কার্ড) —
 * হেডার: [CALCULATOR] [−] [+] ............ [PDF] [✕]
 */
@Composable
fun CalculatorPanel(
    webView: WebView?,
    onBackToDocs: (() -> Unit)?,
    onClose: () -> Unit,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(16.dp))
            .border(1.dp, Color(0xFF1E293B), RoundedCornerShape(16.dp))
            .background(Color(0xFF0B1120))
            .padding(10.dp)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(bottom = 6.dp),
            horizontalArrangement = androidx.compose.foundation.layout.Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Surface(
                    shape = RoundedCornerShape(8.dp),
                    color = Color(0xFF22C55E).copy(alpha = 0.2f),
                    modifier = Modifier.padding(end = 6.dp)
                ) {
                    Text(
                        text = "CALCULATOR",
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Bold,
                        color = Color(0xFF4ADE80),
                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                    )
                }
                IconButton(onClick = { webView?.zoomOut() }, modifier = Modifier.size(28.dp)) {
                    Icon(Icons.Default.ZoomOut, "Zoom Out", tint = Color.White, modifier = Modifier.size(16.dp))
                }
                IconButton(onClick = { webView?.zoomIn() }, modifier = Modifier.size(28.dp)) {
                    Icon(Icons.Default.ZoomIn, "Zoom In", tint = Color.White, modifier = Modifier.size(16.dp))
                }
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (onBackToDocs != null) {
                    IconButton(onClick = onBackToDocs, modifier = Modifier.size(28.dp)) {
                        Icon(Icons.Default.Description, "PDF / Notes", tint = Color(0xFF38BDF8), modifier = Modifier.size(17.dp))
                    }
                }
                IconButton(onClick = onClose, modifier = Modifier.size(28.dp)) {
                    Icon(Icons.Default.Close, "Close", tint = Color.White, modifier = Modifier.size(16.dp))
                }
            }
        }

        androidx.compose.foundation.layout.BoxWithConstraints(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f)
                .clip(RoundedCornerShape(8.dp))
                .background(Color.Black)
        ) {
            if (webView == null) {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator(color = Color(0xFF4ADE80), strokeWidth = 2.dp, modifier = Modifier.size(28.dp))
                }
            } else {
                // ক্যালকুলেটরের বাটনগুলো চাপা পড়ত কারণ প্যানেল ছোট/চওড়া হলে পেজ কম উচ্চতায় ঠেসে যেত।
                // সমাধান: WebView কে পর্যাপ্ত লম্বা (প্রস্থের ~২.৫ গুণ, কমপক্ষে প্যানেলের উচ্চতা) করা হয়েছে
                // এবং ভেতরে উপর-নিচে স্ক্রল চালু; পাশাপাশি zoom +/- ও pinch আগের মতোই কাজ করে।
                val panelH = maxHeight
                val tallH = maxOf(panelH, maxWidth * 2.5f)
                androidx.compose.foundation.layout.Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .verticalScroll(androidx.compose.foundation.rememberScrollState())
                ) {
                    AndroidView(
                        factory = {
                            // একই WebView আগের প্যারেন্ট থেকে খুলে এখানে বসানো
                            (webView.parent as? ViewGroup)?.removeView(webView)
                            webView
                        },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(tallH)
                    )
                }
            }
        }
    }
}
