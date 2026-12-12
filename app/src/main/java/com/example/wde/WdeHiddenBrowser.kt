package com.example.wde

import android.annotation.SuppressLint
import android.content.Context
import android.view.View
import android.webkit.WebView
import android.webkit.WebViewClient
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.delay
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import org.json.JSONTokener
import org.jsoup.Jsoup
import org.jsoup.nodes.Document
import kotlin.coroutines.resume

/**
 * WebView ẩn cho các trang chỉ hiện mục lục/nội dung sau khi chạy JavaScript.
 * Chỉ dùng khi Jsoup đã tải được trang nhưng HTML không có dữ liệu.
 */
class WdeHiddenBrowser(private val context: Context) {

    private var webView: WebView? = null

    @SuppressLint("SetJavaScriptEnabled")
    private fun view(): WebView = webView ?: WebView(context.applicationContext).also { v ->
        v.settings.javaScriptEnabled = true
        v.settings.domStorageEnabled = true
        v.settings.blockNetworkImage = true
        v.webViewClient = WebViewClient()
        // Cho trang một khung hình giả để script "cuộn tới đâu tải tới đó" vẫn chạy
        v.measure(
            View.MeasureSpec.makeMeasureSpec(1080, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(1920, View.MeasureSpec.EXACTLY)
        )
        v.layout(0, 0, 1080, 1920)
        webView = v
    }

    suspend fun load(url: String): Document = withContext(Dispatchers.Main) {
        val v = view()
        v.stopLoading()
        v.loadUrl("about:blank")
        delay(150)
        v.loadUrl(url)
        waitUntilStable()
        snapshot(url)
    }

    /** Bấm nút sang trang của mục lục (phân trang bằng script). Trả về null nếu không còn trang. */
    suspend fun nextTocPage(url: String): Document? = withContext(Dispatchers.Main) {
        if (evaluate(CLICK_NEXT_PAGE) != true) return@withContext null
        delay(600)
        waitUntilStable()
        snapshot(url)
    }

    suspend fun close() = withContext(Dispatchers.Main + NonCancellable) {
        webView?.destroy()
        webView = null
    }

    /** Đợi đến khi số link và lượng chữ không đổi nữa (tối đa ~20 giây). */
    private suspend fun waitUntilStable() {
        var last = ""
        var same = 0
        repeat(40) { round ->
            delay(500)
            val now = evaluate(PAGE_SIGNATURE) as? String ?: ""
            same = if (now.isNotBlank() && now == last) same + 1 else 0
            last = now
            if (round >= 5 && same >= 3) return
        }
    }

    private suspend fun snapshot(url: String): Document {
        val html = evaluate("document.documentElement.outerHTML") as? String ?: ""
        val base = webView?.url?.takeIf { it.startsWith("http") } ?: url
        return Jsoup.parse(html, base)
    }

    private suspend fun evaluate(script: String): Any? = suspendCancellableCoroutine { cont ->
        val v = webView
        if (v == null) {
            cont.resume(null)
        } else {
            v.evaluateJavascript(script) { raw ->
                if (cont.isActive) cont.resume(runCatching { JSONTokener(raw).nextValue() }.getOrNull())
            }
        }
    }

    private companion object {
        const val PAGE_SIGNATURE =
            "(function(){if(location.href==='about:blank')return '';window.scrollTo(0,document.body?document.body.scrollHeight:0);" +
                "var a=document.querySelectorAll('a[href]');" +
                "return document.readyState+'|'+a.length+'|'+(document.body?document.body.innerText.length:0)" +
                "+'|'+Array.prototype.slice.call(a,-60).map(function(x){return x.getAttribute('href')}).join()})()"

        const val CLICK_NEXT_PAGE =
            "(function(){var boxes=document.querySelectorAll('.pagination,[class*=paginat],[class*=page-nav],[class*=paging]');" +
                "var words=['>','»','›','sau','tiếp','trang sau','trang tiếp','next'];" +
                "function off(e){return !e||e.disabled||/disabled/.test((e.className||'')+' '+((e.parentElement||{}).className||''))}" +
                "for(var i=0;i<boxes.length;i++){var b=boxes[i];" +
                "var t=b.querySelector('li.active + li a, li.active + li button, .active + a, .active + button, a[rel=next], [aria-label=Next], [aria-label=\"Trang sau\"]');" +
                "if(!off(t)){t.click();return true}" +
                "var all=b.querySelectorAll('a,button');for(var j=0;j<all.length;j++){" +
                "var label=(all[j].textContent||'').trim().toLowerCase();" +
                "if(words.indexOf(label)>=0&&!off(all[j])){all[j].click();return true}}}" +
                "return false})()"
    }
}
