package com.example.wde

import android.util.Log
import android.webkit.WebView
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import kotlin.math.abs

/**
 * Bộ trích xuất dòng văn bản kèm tọa độ thật trên khung nhìn WebView (`Range.getClientRects()`)
 * dùng làm lớp dự phòng chính xác theo tọa độ cho chế độ "Nghe web" (Roll & Vuốt ngang):
 * - Chỉ kích hoạt khi ML Kit Vision OCR trả về rỗng/quá ít chữ (ví dụ lỗi bề mặt GPU/PixelCopy,
 *   thiết bị chưa sẵn mô hình ML Kit, hoặc WebView đang chạy nền khi người dùng bấm "Nghe ẩn").
 * - Xuất ra đúng `List<WdeOcrBlock>` theo hệ tọa độ pixel của WebView để toàn bộ luật cắt 3 phần
 *   (Trên/Giữa/Dưới), `headerCutY`, khử trùng gối đầu và lưu tọa độ nút chuyển chương hoạt động đồng nhất.
 */
internal object WdeDomOcrBlockExtractor {

    private const val TAG = "WdeDomOcrBlockExtractor"

    private const val EXTRACT_VISIBLE_VIEWPORT_LINE_BLOCKS_JS = """
        (function() {
            try {
                var vw = Math.max(1, window.innerWidth || document.documentElement.clientWidth || 1);
                var vh = Math.max(1, window.innerHeight || document.documentElement.clientHeight || 1);
                var rawFragments = [];
                var skipTags = { SCRIPT:1, STYLE:1, NOSCRIPT:1, TEMPLATE:1, SVG:1, PATH:1, META:1, LINK:1, HEAD:1, TITLE:1 };

                function isElementVisible(el) {
                    if (!el || el.nodeType !== 1) return false;
                    if (skipTags[el.tagName]) return false;
                    if (el.getAttribute && el.getAttribute('aria-hidden') === 'true') return false;
                    var st = window.getComputedStyle(el);
                    if (!st) return true;
                    if (st.display === 'none' || st.visibility === 'hidden' || parseFloat(st.opacity || '1') < 0.05) return false;
                    return true;
                }

                function collectFromDoc(doc, offsetX, offsetY) {
                    if (!doc || !doc.body) return;
                    var walker = doc.createTreeWalker(doc.body, NodeFilter.SHOW_TEXT, null, false);
                    var node;
                    var range = doc.createRange();
                    var count = 0;
                    while ((node = walker.nextNode()) && count < 1800) {
                        var rawVal = node.nodeValue;
                        if (!rawVal || !rawVal.trim()) continue;
                        var parent = node.parentElement;
                        if (!isElementVisible(parent)) continue;
                        count++;

                        var text = rawVal.replace(/\s+/g, ' ').trim();
                        if (!text) continue;

                        try {
                            range.selectNodeContents(node);
                            var rects = range.getClientRects();
                            if (!rects || rects.length === 0) continue;

                            if (rects.length === 1) {
                                var r = rects[0];
                                var left = r.left + offsetX;
                                var top = r.top + offsetY;
                                var right = r.right + offsetX;
                                var bottom = r.bottom + offsetY;
                                if (bottom <= 2 || top >= vh - 2 || right <= 0 || left >= vw) continue;
                                if ((bottom - top) < 4 || (right - left) < 2) continue;
                                rawFragments.push({
                                    t: text,
                                    l: Math.max(0, left),
                                    tp: Math.max(0, top),
                                    r: Math.min(vw, right),
                                    b: Math.min(vh, bottom)
                                });
                            } else {
                                // Phân chia nội dung của text node dài theo từng dòng hiển thị thật trên màn hình
                                var len = rawVal.length;
                                var lineStart = 0;
                                var prevTop = null;
                                var curRect = null;
                                var probe = doc.createRange();

                                function pushSlice(sIdx, eIdx, rectObj) {
                                    if (!rectObj || eIdx <= sIdx) return;
                                    var piece = rawVal.slice(sIdx, eIdx).replace(/\s+/g, ' ').trim();
                                    if (!piece) return;
                                    var l = rectObj.left + offsetX;
                                    var tp = rectObj.top + offsetY;
                                    var r = rectObj.right + offsetX;
                                    var b = rectObj.bottom + offsetY;
                                    if (b <= 2 || tp >= vh - 2 || r <= 0 || l >= vw) return;
                                    rawFragments.push({
                                        t: piece,
                                        l: Math.max(0, l),
                                        tp: Math.max(0, tp),
                                        r: Math.min(vw, r),
                                        b: Math.min(vh, b)
                                    });
                                }

                                // Nếu tổng số ký tự quá lớn, gom theo boundingClientRect của từng clientRect ước lượng
                                if (len > 420) {
                                    var visibleRects = [];
                                    for (var ri = 0; ri < rects.length; ri++) {
                                        var rr = rects[ri];
                                        var rTop = rr.top + offsetY;
                                        var rBot = rr.bottom + offsetY;
                                        if (rBot > 2 && rTop < vh - 2 && (rBot - rTop) >= 4) {
                                            visibleRects.push(rr);
                                        }
                                    }
                                    if (visibleRects.length > 0) {
                                        var totalChars = text.length;
                                        var totalRects = Math.max(1, rects.length);
                                        var firstVisibleIdx = 0;
                                        for (var fi = 0; fi < rects.length; fi++) {
                                            if (rects[fi].bottom + offsetY > 2) { firstVisibleIdx = fi; break; }
                                        }
                                        var lastVisibleIdx = rects.length - 1;
                                        for (var li = rects.length - 1; li >= 0; li--) {
                                            if (rects[li].top + offsetY < vh - 2) { lastVisibleIdx = li; break; }
                                        }
                                        var sliceStart = Math.floor((firstVisibleIdx / totalRects) * totalChars);
                                        var sliceEnd = Math.min(totalChars, Math.ceil(((lastVisibleIdx + 1) / totalRects) * totalChars));
                                        var visibleText = text.slice(sliceStart, sliceEnd).trim();
                                        if (visibleText) {
                                            var perLine = Math.max(1, Math.ceil(visibleText.length / visibleRects.length));
                                            var cursor = 0;
                                            for (var vi = 0; vi < visibleRects.length && cursor < visibleText.length; vi++) {
                                                var vr = visibleRects[vi];
                                                var endPos = (vi === visibleRects.length - 1) ? visibleText.length : Math.min(visibleText.length, cursor + perLine);
                                                if (endPos < visibleText.length) {
                                                    var sp = visibleText.lastIndexOf(' ', endPos + 6);
                                                    if (sp > cursor + 8) endPos = sp;
                                                }
                                                var seg = visibleText.slice(cursor, endPos).trim();
                                                cursor = endPos;
                                                if (seg) {
                                                    rawFragments.push({
                                                        t: seg,
                                                        l: Math.max(0, vr.left + offsetX),
                                                        tp: Math.max(0, vr.top + offsetY),
                                                        r: Math.min(vw, vr.right + offsetX),
                                                        b: Math.min(vh, vr.bottom + offsetY)
                                                    });
                                                }
                                            }
                                        }
                                    }
                                } else {
                                    // Tách chính xác theo từng từ/dòng khi text node <= 420 ký tự
                                    var wordRegex = /\S+/g;
                                    var match;
                                    var lastEnd = 0;
                                    while ((match = wordRegex.exec(rawVal)) !== null) {
                                        var wStart = match.index;
                                        var wEnd = wStart + match[0].length;
                                        probe.setStart(node, wStart);
                                        probe.setEnd(node, wEnd);
                                        var wr = probe.getBoundingClientRect();
                                        if (!wr || (wr.bottom - wr.top) < 3) continue;
                                        if (prevTop === null) {
                                            prevTop = wr.top;
                                            lineStart = wStart;
                                            curRect = { left: wr.left, top: wr.top, right: wr.right, bottom: wr.bottom };
                                        } else if (Math.abs(wr.top - prevTop) > Math.max(6, (wr.bottom - wr.top) * 0.45)) {
                                            pushSlice(lineStart, lastEnd, curRect);
                                            prevTop = wr.top;
                                            lineStart = wStart;
                                            curRect = { left: wr.left, top: wr.top, right: wr.right, bottom: wr.bottom };
                                        } else {
                                            curRect.left = Math.min(curRect.left, wr.left);
                                            curRect.top = Math.min(curRect.top, wr.top);
                                            curRect.right = Math.max(curRect.right, wr.right);
                                            curRect.bottom = Math.max(curRect.bottom, wr.bottom);
                                        }
                                        lastEnd = wEnd;
                                    }
                                    if (curRect && lastEnd > lineStart) {
                                        pushSlice(lineStart, lastEnd, curRect);
                                    }
                                }
                            }
                        } catch (eRange) {}
                    }

                    // Quét thêm same-origin iframe nếu có (ví dụ trình đọc EPUB/web nhúng iframe)
                    try {
                        var iframes = doc.querySelectorAll('iframe');
                        for (var f = 0; f < Math.min(iframes.length, 4); f++) {
                            var ifr = iframes[f];
                            if (!isElementVisible(ifr)) continue;
                            var ir = ifr.getBoundingClientRect();
                            if (ir.bottom <= 0 || ir.top >= vh || ir.width < 120 || ir.height < 120) continue;
                            try {
                                var idoc = ifr.contentDocument || (ifr.contentWindow && ifr.contentWindow.document);
                                if (idoc && idoc.body) {
                                    collectFromDoc(idoc, offsetX + ir.left, offsetY + ir.top);
                                }
                            } catch (eCross) {}
                        }
                    } catch (eIf) {}
                }

                collectFromDoc(document, 0, 0);

                // Sắp xếp từ trên xuống dưới, trái sang phải
                rawFragments.sort(function(a, b) {
                    if (Math.abs(a.tp - b.tp) > 6) return a.tp - b.tp;
                    return a.l - b.l;
                });

                // Gộp các mảnh inline nằm trên cùng 1 hàng ngang (ví dụ thẻ <span>, <em>, <b>, <a> cùng dòng)
                var merged = [];
                for (var i = 0; i < rawFragments.length; i++) {
                    var f = rawFragments[i];
                    if (merged.length === 0) {
                        merged.push(f);
                        continue;
                    }
                    var prev = merged[merged.length - 1];
                    var prevH = Math.max(8, prev.b - prev.tp);
                    var fH = Math.max(8, f.b - f.tp);
                    var sameRow = Math.abs(f.tp - prev.tp) <= Math.max(6, Math.min(prevH, fH) * 0.45);
                    var horizGap = f.l - prev.r;
                    // Giữ tách biệt các nút điều hướng đặt xa nhau trên cùng 1 hàng (ví dụ "Chương trước" ... "Chương sau")
                    if (sameRow && horizGap >= -8 && horizGap <= vw * 0.14) {
                        prev.t = (prev.t + ' ' + f.t).replace(/\s+/g, ' ').trim();
                        prev.l = Math.min(prev.l, f.l);
                        prev.tp = Math.min(prev.tp, f.tp);
                        prev.r = Math.max(prev.r, f.r);
                        prev.b = Math.max(prev.b, f.b);
                    } else {
                        merged.push(f);
                    }
                }

                return JSON.stringify({
                    vw: vw,
                    vh: vh,
                    blocks: merged
                });
            } catch (err) {
                return JSON.stringify({ vw: 1, vh: 1, blocks: [] });
            }
        })();
    """

    /**
     * Trích xuất các dòng chữ đang hiển thị trong viewport hiện tại của WebView
     * và quy đổi tọa độ về đúng hệ tọa độ pixel `(viewportWidthPx, viewportHeightPx)`.
     */
    suspend fun extractVisibleViewportBlocks(
        webView: WebView,
        viewportWidthPx: Float,
        viewportHeightPx: Float
    ): List<WdeOcrBlock> = withContext(Dispatchers.Main) {
        val raw = WdePageTurnController.evaluateJsSuspend(
            webView = webView,
            script = EXTRACT_VISIBLE_VIEWPORT_LINE_BLOCKS_JS,
            timeoutMs = 2_400L
        )
        val obj = WdePageTurnController.parseJsonObject(raw) ?: return@withContext emptyList()
        val cssVw = obj.optDouble("vw", 0.0).toFloat().coerceAtLeast(1f)
        val cssVh = obj.optDouble("vh", 0.0).toFloat().coerceAtLeast(1f)
        val scaleX = if (viewportWidthPx > 1f) viewportWidthPx / cssVw else 1f
        val scaleY = if (viewportHeightPx > 1f) viewportHeightPx / cssVh else 1f

        val arr: JSONArray = obj.optJSONArray("blocks") ?: return@withContext emptyList()
        val out = ArrayList<WdeOcrBlock>(arr.length())
        for (i in 0 until arr.length()) {
            val item = arr.optJSONObject(i) ?: continue
            val text = item.optString("t").replace(Regex("\\s+"), " ").trim()
            if (text.isEmpty()) continue
            val l = (item.optDouble("l", 0.0).toFloat() * scaleX).coerceAtLeast(0f)
            val t = (item.optDouble("tp", 0.0).toFloat() * scaleY).coerceAtLeast(0f)
            val r = (item.optDouble("r", 0.0).toFloat() * scaleX).coerceAtLeast(l + 1f)
            val b = (item.optDouble("b", 0.0).toFloat() * scaleY).coerceAtLeast(t + 1f)
            out.add(
                WdeOcrBlock(
                    text = text,
                    rect = WdeOcrRect(left = l, top = t, right = r, bottom = b)
                )
            )
        }
        Log.d(TAG, "DOM visible block fallback extracted ${out.size} line blocks (${out.sumOf { it.text.length }} chars)")
        out.sortedWith(compareBy<WdeOcrBlock> { it.rect.top }.thenBy { it.rect.left })
    }

    /**
     * Dựng chữ ký đơn giản từ danh sách block để phát hiện trang đứng im khi WebView chạy nền ("Nghe ẩn")
     * không có ảnh bitmap từ PixelCopy.
     */
    fun isBlockListStatic(prev: List<WdeOcrBlock>, cur: List<WdeOcrBlock>): Boolean {
        if (prev.isEmpty() || cur.isEmpty()) return prev.isEmpty() && cur.isEmpty()
        val a = prev.joinToString("|") { WdeRollChapterAssembler.normalizeForCompare(it.text) }.take(500)
        val b = cur.joinToString("|") { WdeRollChapterAssembler.normalizeForCompare(it.text) }.take(500)
        if (a == b) return true
        val minLen = minOf(a.length, b.length)
        val maxLen = maxOf(a.length, b.length)
        if (maxLen == 0 || minLen.toFloat() / maxLen.toFloat() < 0.88f) return false
        var same = 0
        for (i in 0 until minLen) {
            if (a[i] == b[i]) same++
        }
        return same.toFloat() / maxLen.toFloat() >= 0.90f && abs(prev.size - cur.size) <= 1
    }
}
