package com.example.wde

/**
 * Bộ công cụ JavaScript thông minh tiêm vào WebView gốc thông qua `evaluateJavascript`:
 * 1. `SCROLL_TO_BOTTOM_STEP_JS`: Lướt xuống cuối trang từng bước để kích hoạt tải lười (lazy-load)
 *    nội dung truyện và làm hiện thanh/nút chuyển chương ở chân trang.
 * 2. `ANALYZE_AND_EXTRACT_JS`:
 *    - Phát hiện sự cố cản trở (Captcha / Cloudflare / Popup quảng cáo che màn hình / "Bỏ qua quảng cáo").
 *    - Trích xuất tên truyện, tiêu đề chương và khối nội dung chính.
 *    - Quét toàn bộ trang qua 5 tầng thông minh để tìm chỗ chuyển chương/chuyển trang:
 *      (1) Bộ chọn chuyên dụng & `rel="next"`,
 *      (2) Chấm điểm toàn bộ phần tử bấm được (chữ, biểu tượng mũi tên, SVG, vị trí cuối trang & cụm nút cạnh "Chương trước"),
 *      (3) Thanh phân trang số (Trang N -> N+1),
 *      (4) Hộp chọn danh sách chương `<select>` (chương kế tiếp),
 *      (5) Quét toàn bộ liên kết & script trên trang theo quy luật số chương/trang +1 (`chuong-N` -> `chuong-(N+1)`).
 *    - Kiểm tra an toàn vùng cạnh phải màn hình (`rightEdgeSafe`) để sẵn sàng chạm lật trang nếu trang dùng cơ chế chạm cạnh phải.
 * 3. `CLICK_NEXT_CHAPTER_JS`: Kích hoạt nút chuyển chương hoặc đổi `<select>` danh sách chương.
 * 4. `TAP_RIGHT_EDGE_JS` & `PRESS_ARROW_RIGHT_JS`: Dự phòng chạm cạnh phải màn hình & phím mũi tên phải.
 */
object WdeDomExtractorJs {

    /**
     * Lướt mượt theo tỷ lệ chiều cao trang (ratio từ 0.0 đến 1.0), hỗ trợ cả `window` và khung cuộn nội bộ.
     */
    fun scrollToFractionJs(ratio: Float): String {
        val clamped = ratio.coerceIn(0f, 1f)
        return """
            (function() {
              try {
                var r = $clamped;
                var se = document.scrollingElement || document.documentElement || document.body;
                var docH = Math.max(
                  se ? se.scrollHeight : 0,
                  document.body ? document.body.scrollHeight : 0,
                  document.documentElement ? document.documentElement.scrollHeight : 0
                );
                var vh = window.innerHeight || 640;
                if (docH > vh + 20) {
                  var targetY = Math.max(0, Math.round((docH - vh) * r));
                  window.scrollTo(0, targetY);
                  if (se) se.scrollTop = targetY;
                }
                // Luôn kiểm tra thêm khung cuộn nội bộ (overflow-y: auto/scroll) vì nhiều web đọc sách đặt nội dung & nút chuyển chương trong <div> cuộn riêng
                var boxes = document.querySelectorAll('main, article, div, section');
                var bestBox = null;
                var bestOverflow = 0;
                for (var i = 0; i < boxes.length; i++) {
                  var el = boxes[i];
                  var ov = el.scrollHeight - el.clientHeight;
                  if (ov > 80 && el.clientHeight >= 180 && ov > bestOverflow) {
                    var st = window.getComputedStyle(el);
                    if (st && (st.overflowY === 'auto' || st.overflowY === 'scroll' || st.overflowY === 'overlay')) {
                      bestOverflow = ov;
                      bestBox = el;
                    }
                  }
                }
                if (bestBox) {
                  bestBox.scrollTop = Math.round(bestOverflow * r);
                }
                return 'OK';
              } catch (e) {
                return 'ERR';
              }
            })();
        """.trimIndent()
    }

    /**
     * Tự động đóng hoặc ẩn nhẹ các popup/banner/lớp phủ quảng cáo mềm che màn hình
     * (tuyệt đối không chạm vào khung Captcha/Cloudflare hoặc khối chứa nội dung truyện).
     */
    val DISMISS_SOFT_ADS_JS: String = """
        (function() {
          try {
            var doc = document;
            var body = doc.body;
            if (!body) return 'NO_BODY';
            var dismissed = 0;
            var vw = window.innerWidth || 360;
            var vh = window.innerHeight || 640;

            var captchaRegex = /recaptcha|hcaptcha|turnstile|cloudflare|cf-challenge|challenge-form/i;
            var adTokenRegex = /(?:^|[\s_\-])(ad|ads|advert|adsense|adbox|adbanner|adslot|adwrap|popup|popunder|modal|overlay|interstitial|promo|banner|quangcao|sponsor|float-ad|floating-ad|sticky-ad|backdrop)(?:$|[\s_\-])/i;
            var closeTextRegex = /^(?:x|×|✕|✖|đóng|tắt|bỏ qua|bỏ qua quảng cáo|đóng quảng cáo|tắt quảng cáo|skip|skip ad|skip ads|close|close ad|dismiss)$/i;

            function hasStoryContainer(el) {
              if (!el || !el.querySelector) return false;
              if (el.querySelector('#chapter-c, #chapter-content, .chapter-c, .chapter-content, #vung_doc, .reading-content, .nh-read__content, article, main')) {
                return true;
              }
              return false;
            }

            // 1. Click safe close/skip buttons inside fixed/modal/ad wrappers
            var closeCandidates = doc.querySelectorAll(
              'button, a, span[role="button"], div[role="button"], .close, .btn-close, .close-btn, .modal-close, .popup-close, .ad-close, .skip-ad, [id*="skip-ad"], [class*="skip-ad"], [class*="close-ad"], [aria-label*="close" i], [aria-label*="đóng" i]'
            );
            for (var i = 0; i < closeCandidates.length; i++) {
              var btn = closeCandidates[i];
              if (!btn || btn.id === 'wde-paper-backdrop') continue;
              var st = window.getComputedStyle(btn);
              if (!st || st.display === 'none' || st.visibility === 'hidden' || parseFloat(st.opacity || '1') < 0.05) continue;
              var r = btn.getBoundingClientRect();
              if (r.width < 6 || r.height < 6 || r.width > vw * 0.7 || r.height > 120) continue;

              var txt = (btn.innerText || btn.textContent || '').trim();
              var meta = ((btn.id || '') + ' ' + (typeof btn.className === 'string' ? btn.className : '') + ' ' + (btn.getAttribute('aria-label') || '')).toLowerCase();
              if (captchaRegex.test(meta)) continue;

              // Only click if button itself or an ancestor is an overlay/popup/ad container
              var inOverlayOrAd = adTokenRegex.test(meta) || /skip-ad|close-ad|ad-close|popup-close|modal-close/.test(meta);
              var anc = btn.parentElement;
              for (var d = 0; d < 5 && anc && !inOverlayOrAd; d++) {
                var aMeta = ((anc.id || '') + ' ' + (typeof anc.className === 'string' ? anc.className : '')).toLowerCase();
                var aSt = window.getComputedStyle(anc);
                if (adTokenRegex.test(aMeta) || (aSt && (aSt.position === 'fixed' || aSt.position === 'sticky') && parseInt(aSt.zIndex || '0', 10) >= 50)) {
                  inOverlayOrAd = true;
                }
                anc = anc.parentElement;
              }
              if (!inOverlayOrAd) continue;

              var isCloseAction = closeTextRegex.test(txt) ||
                txt.toLowerCase().indexOf('bỏ qua quảng cáo') !== -1 ||
                txt.toLowerCase().indexOf('đóng quảng cáo') !== -1 ||
                txt.toLowerCase().indexOf('skip ad') !== -1 ||
                /close-ad|ad-close|popup-close|modal-close|skip-ad/.test(meta);
              if (isCloseAction) {
                try { btn.click(); dismissed++; } catch (e) {}
              }
            }

            // 2. Hide fixed/sticky/absolute ad overlays, popunders & ad iframes that block taps
            var nodes = doc.querySelectorAll('div, section, aside, iframe, ins');
            for (var n = 0; n < nodes.length; n++) {
              var el = nodes[n];
              if (!el || el === body || el.id === 'wde-paper-backdrop' || el.id === 'wde-web-reader-style') continue;
              var elSt = window.getComputedStyle(el);
              if (!elSt || elSt.display === 'none' || elSt.visibility === 'hidden') continue;
              var pos = elSt.position;
              if (pos !== 'fixed' && pos !== 'sticky' && pos !== 'absolute') continue;
              var z = parseInt(elSt.zIndex || '0', 10);
              if (isNaN(z) || z < 100) continue;

              var idCls = ((el.id || '') + ' ' + (typeof el.className === 'string' ? el.className : '') + ' ' + (el.getAttribute('src') || '')).toLowerCase();
              if (captchaRegex.test(idCls)) continue;
              if (hasStoryContainer(el)) continue;
              // Tuyệt đối không ẩn lớp chạm lật trang / vùng điều hướng đọc sách trong suốt của web đọc truyện
              var readerTapZoneRegex = /reader|chapter|chap|book|page|pager|turn|tap|touch|swiper|slide|carousel|viewer|epub|novel|story|next|prev|nav|click[-_]?zone|content/i;
              if (readerTapZoneRegex.test(idCls) && !adTokenRegex.test(idCls)) continue;

              var rect = el.getBoundingClientRect();
              var areaRatio = (rect.width * rect.height) / Math.max(1, vw * vh);
              var elText = (el.innerText || '').trim();
              // Never hide real long story text containers
              if (elText.length > 450 && el.tagName.toLowerCase() !== 'iframe') continue;

              // Chỉ ẩn các thẻ quảng cáo rõ ràng (iframe, ins, hoặc class/id quảng cáo/popup/popunder)
              // KHÔNG tự ý ẩn các div trong suốt chung chung vì rất nhiều web đọc sách dùng div trong suốt để bắt thao tác chạm cạnh phải lật trang!
              var isAdOverlay =
                (el.tagName.toLowerCase() === 'iframe' && areaRatio >= 0.25) ||
                (el.tagName.toLowerCase() === 'ins' && areaRatio >= 0.15) ||
                (adTokenRegex.test(idCls) && areaRatio >= 0.25);

              if (isAdOverlay) {
                el.style.setProperty('display', 'none', 'important');
                el.style.setProperty('pointer-events', 'none', 'important');
                el.style.setProperty('visibility', 'hidden', 'important');
                dismissed++;
              }
            }

            if (dismissed > 0) {
              try {
                if (doc.documentElement) doc.documentElement.style.overflow = 'auto';
                if (body) body.style.overflow = 'auto';
              } catch (e) {}
            }
            return 'DISMISSED:' + dismissed;
          } catch (e) {
            return 'ERR';
          }
        })();
    """.trimIndent()

    val ANALYZE_AND_EXTRACT_JS: String = """
        (function() {
          try {
            var doc = document;
            var body = doc.body;
            var curUrl = window.location.href || '';
            var docTitle = (doc.title || '').trim();
            if (!body) {
              return JSON.stringify({
                ok: false,
                isSoftAd: true,
                obstacle: 'Trang chưa tải xong nội dung.',
                url: curUrl
              });
            }

            // 1. Detect genuine Captcha / Cloudflare / Bot Verification obstacles
            var lowerTitle = docTitle.toLowerCase();
            var fullBodyText = (body.innerText || '').trim();
            var bodyTextSample = fullBodyText.slice(0, 1800).toLowerCase();
            var hasCaptchaIframe = !!doc.querySelector(
              'iframe[src*="recaptcha"], iframe[src*="hcaptcha"], iframe[src*="turnstile"], iframe[src*="cloudflare"], .g-recaptcha, .h-captcha, #cf-challenge-running, #challenge-running, #challenge-form, .cf-browser-verification'
            );
            var isCloudflareTitle =
              lowerTitle.indexOf('just a moment') !== -1 ||
              lowerTitle.indexOf('attention required') !== -1 ||
              (lowerTitle.indexOf('access denied') !== -1 && fullBodyText.length < 1500);
            var isCloudflareBody =
              fullBodyText.length < 1400 && (
                bodyTextSample.indexOf('verify you are human') !== -1 ||
                bodyTextSample.indexOf('checking your browser') !== -1 ||
                bodyTextSample.indexOf('xác minh bạn là con người') !== -1 ||
                bodyTextSample.indexOf('chứng minh bạn không phải robot') !== -1
              );

            if (hasCaptchaIframe || isCloudflareTitle || isCloudflareBody) {
              return JSON.stringify({
                ok: false,
                isSoftAd: false,
                obstacle: 'Trang yêu cầu xác minh Captcha hoặc bảo mật trình duyệt.',
                url: curUrl,
                pageTitle: docTitle
              });
            }

            function isVisible(el) {
              if (!el) return false;
              if (el.id === 'wde-paper-backdrop' || el.id === 'wde-web-reader-style') return false;
              var style = window.getComputedStyle(el);
              if (!style || style.display === 'none' || style.visibility === 'hidden' || parseFloat(style.opacity || '1') < 0.08) {
                return false;
              }
              var r = el.getBoundingClientRect();
              return r.width >= 2 && r.height >= 2;
            }

            var vw = window.innerWidth || 360;
            var vh = window.innerHeight || 640;

            // 2. Inspect soft Ad Overlays / Skip-Ad buttons (do NOT abort yet — extract story content first!)
            var softObstacleReason = '';
            var skipAdKeywords = [
              'bỏ qua quảng cáo', 'skip ad', 'skip ads', 'đóng quảng cáo',
              'close ad', 'bỏ qua sau', 'quảng cáo kết thúc'
            ];
            var interactiveEls = doc.querySelectorAll('a, button, div[role="button"], span[role="button"], .skip-ad, [id*="skip-ad"], [class*="skip-ad"]');
            for (var i = 0; i < interactiveEls.length; i++) {
              var el = interactiveEls[i];
              if (!isVisible(el)) continue;
              var txt = (el.innerText || el.textContent || '').trim().toLowerCase();
              if (txt.length > 0 && txt.length <= 45) {
                for (var k = 0; k < skipAdKeywords.length; k++) {
                  if (txt.indexOf(skipAdKeywords[k]) !== -1) {
                    softObstacleReason = 'Phát hiện màn hình quảng cáo ("' + txt + '") đang che nội dung.';
                    break;
                  }
                }
              }
              if (softObstacleReason) break;
            }

            if (!softObstacleReason) {
              var adTokenRegex = /(?:^|[\s_\-])(ad|ads|advert|adsense|adbox|adbanner|popup|popunder|modal|overlay|interstitial|promo|banner|quangcao|sponsor|paywall)(?:$|[\s_\-])/i;
              var fixedNodes = doc.querySelectorAll('div, section, aside, iframe');
              for (var f = 0; f < fixedNodes.length; f++) {
                var fn = fixedNodes[f];
                if (fn.id === 'wde-paper-backdrop') continue;
                var st = window.getComputedStyle(fn);
                if (!st || (st.position !== 'fixed' && st.position !== 'sticky')) continue;
                var z = parseInt(st.zIndex || '0', 10);
                if (isNaN(z) || z < 900) continue;
                if (!isVisible(fn)) continue;
                var rect = fn.getBoundingClientRect();
                var areaRatio = (rect.width * rect.height) / Math.max(1, vw * vh);
                if (areaRatio >= 0.55) {
                  var idCls = ((fn.id || '') + ' ' + (typeof fn.className === 'string' ? fn.className : '')).toLowerCase();
                  var fnText = (fn.innerText || '').trim().toLowerCase();
                  // Skip if this fixed container actually wraps the main story content itself
                  if (fnText.length > 600 && fn.tagName.toLowerCase() !== 'iframe') continue;
                  var looksLikeAdOrGate =
                    adTokenRegex.test(idCls) ||
                    fnText.indexOf('quảng cáo') !== -1 ||
                    fnText.indexOf('bỏ qua quảng cáo') !== -1 ||
                    fnText.indexOf('đăng nhập để tiếp tục') !== -1 ||
                    fn.tagName.toLowerCase() === 'iframe';
                  if (looksLikeAdOrGate) {
                    softObstacleReason = 'Phát hiện popup quảng cáo hoặc lớp phủ che toàn màn hình.';
                    break;
                  }
                }
              }
            }

            // 3. Extract Book Title
            var bookTitle = '';
            var bookSelectors = [
              'a.truyen-title', '.truyen-title', '.book-title', '.novel-title', '.story-title',
              '.breadcrumb li:nth-child(2) a', '.breadcrumbs a:nth-of-type(2)',
              'meta[property="og:site_name"]'
            ];
            for (var b = 0; b < bookSelectors.length; b++) {
              var bEl = doc.querySelector(bookSelectors[b]);
              if (bEl) {
                var bt = (bEl.getAttribute('content') || bEl.innerText || bEl.textContent || '').trim();
                if (bt.length >= 2 && bt.length <= 120) {
                  bookTitle = bt;
                  break;
                }
              }
            }
            if (!bookTitle) {
              bookTitle = docTitle;
            }

            // 4. Extract Chapter Title
            var chapterTitle = '';
            var chapTitleSelectors = [
              '.chapter-title', 'a.chapter-title', 'h1.chapter-title', 'h2.chapter-title',
              '.chap-title', '#chapter-title', '[class*="chapter-title"]', '[class*="chap-title"]',
              '[class*="chapter_title"]', 'h1', 'h2'
            ];
            for (var ct = 0; ct < chapTitleSelectors.length; ct++) {
              var cEl = doc.querySelector(chapTitleSelectors[ct]);
              if (cEl && isVisible(cEl)) {
                var cTxt = (cEl.innerText || cEl.textContent || '').trim();
                if (cTxt.length >= 2 && cTxt.length <= 180) {
                  chapterTitle = cTxt;
                  break;
                }
              }
            }
            if (!chapterTitle) {
              chapterTitle = docTitle;
            }

            // 5. Find Main Story Content Container
            var contentSelectors = [
              '#chapter-c', '#chapter-content', '.chapter-c', '.chapter-content', '.chapter-body',
              '#vung_doc', '#content_chap', '#chapter_content', '#js-truyenkk-read-content',
              '.reading-content', '.chapter-text', '.text-left.chapter-c', '.box-chap',
              '.nh-read__content', '#article', '.entry-content', '.post-content', '.story-content',
              '[id*="chapter"][id*="content"]', '[class*="chapter"][class*="content"]',
              '[id*="chap"][id*="content"]', '[class*="chap"][class*="content"]',
              'article', 'main'
            ];

            var bestContainer = null;
            for (var cs = 0; cs < contentSelectors.length; cs++) {
              var candidate = doc.querySelector(contentSelectors[cs]);
              if (candidate && isVisible(candidate)) {
                var cLen = (candidate.innerText || '').trim().length;
                if (cLen >= 160) {
                  bestContainer = candidate;
                  break;
                }
              }
            }

            // Fallback Readability-style scoring across <div>, <article>, <section>
            if (!bestContainer) {
              var blocks = doc.querySelectorAll('div, article, section');
              var bestScore = 0;
              var badPattern = /comment|sidebar|footer|header|nav|menu|popup|modal|ads|advert|banner|related|recommend|breadcrumb|social|share|login/i;
              for (var bi = 0; bi < blocks.length; bi++) {
                var blk = blocks[bi];
                if (!isVisible(blk)) continue;
                var metaStr = (blk.id || '') + ' ' + (blk.className || '');
                if (badPattern.test(metaStr)) continue;
                var rawTxt = (blk.innerText || '').trim();
                if (rawTxt.length < 180) continue;
                var links = blk.querySelectorAll('a');
                var linkLen = 0;
                for (var li = 0; li < links.length; li++) {
                  linkLen += (links[li].innerText || '').trim().length;
                }
                var linkRatio = linkLen / Math.max(1, rawTxt.length);
                if (linkRatio > 0.35) continue;
                var pCount = blk.querySelectorAll('p, br').length;
                var score = rawTxt.length * (1 - linkRatio) + pCount * 45;
                var childDivs = blk.querySelectorAll('div').length;
                if (childDivs > 35) score *= 0.65;
                if (score > bestScore) {
                  bestScore = score;
                  bestContainer = blk;
                }
              }
            }

            var contentHtml = '';
            var fallbackParagraphs = [];
            var detectedHeadings = [];
            if (bestContainer) {
              // Tự động đo cỡ chữ thân bài và phát hiện các mục đề chữ to (h1..h4, fontSize >= 1.22x, chữ đậm nổi bật)
              var markedLiveHeadings = [];
              try {
                var bodyFontSizes = [];
                var sampleNodes = bestContainer.querySelectorAll('p, div');
                for (var si = 0; si < sampleNodes.length && bodyFontSizes.length < 40; si++) {
                  var sn = sampleNodes[si];
                  if (!isVisible(sn)) continue;
                  var sTxt = (sn.innerText || '').trim();
                  if (sTxt.length >= 45 && sTxt.length <= 1200 && sn.querySelectorAll('p, div').length === 0) {
                    var sFs = parseFloat(window.getComputedStyle(sn).fontSize || '0');
                    if (sFs >= 10 && sFs <= 36) bodyFontSizes.push(sFs);
                  }
                }
                bodyFontSizes.sort(function(a, b) { return a - b; });
                var medianBodyFs = bodyFontSizes.length > 0
                  ? bodyFontSizes[Math.floor(bodyFontSizes.length / 2)]
                  : (parseFloat(window.getComputedStyle(bestContainer).fontSize || '16') || 16);

                var seenHeadings = {};
                var headingNodes = bestContainer.querySelectorAll('h1, h2, h3, h4, p, div, strong, b, span, header');
                for (var hi = 0; hi < headingNodes.length && detectedHeadings.length < 40; hi++) {
                  var hn = headingNodes[hi];
                  if (!isVisible(hn)) continue;
                  var hTag = (hn.tagName || '').toLowerCase();
                  if ((hTag === 'div' || hTag === 'header') && hn.querySelectorAll('p, div, h1, h2, h3, h4').length > 1) continue;
                  var hTxt = (hn.innerText || hn.textContent || '').replace(/\s+/g, ' ').trim();
                  if (hTxt.length < 2 || hTxt.length > 130) continue;
                  var hSt = window.getComputedStyle(hn);
                  if (!hSt) continue;
                  var hFs = parseFloat(hSt.fontSize || '0') || 0;
                  var hWeightNum = parseInt(hSt.fontWeight || '400', 10);
                  var isBold = (!isNaN(hWeightNum) && hWeightNum >= 600) || hSt.fontWeight === 'bold' || hTag === 'strong' || hTag === 'b';
                  var isCentered = hSt.textAlign === 'center';

                  var isBigHeading =
                    (hTag === 'h1' || hTag === 'h2' || hTag === 'h3' || hTag === 'h4') ||
                    (hFs >= medianBodyFs * 1.22 && hFs >= 17) ||
                    (hFs >= medianBodyFs * 1.12 && isBold && hTxt.length <= 90) ||
                    (isBold && isCentered && hTxt.length <= 85 && hFs >= medianBodyFs * 1.02);

                  if (isBigHeading) {
                    var hKey = hTxt.toLowerCase();
                    if (!seenHeadings[hKey]) {
                      seenHeadings[hKey] = true;
                      detectedHeadings.push(hTxt);
                      try {
                        hn.setAttribute('data-wde-heading', '1');
                        markedLiveHeadings.push(hn);
                      } catch (e) {}
                    }
                  }
                }
              } catch (e) {}

              var clone = bestContainer.cloneNode(true);
              for (var mh = 0; mh < markedLiveHeadings.length; mh++) {
                try { markedLiveHeadings[mh].removeAttribute('data-wde-heading'); } catch (e) {}
              }
              var junkNodes = clone.querySelectorAll(
                'script, style, noscript, iframe, ins, form, button, input, select, nav, header, footer, aside, svg, canvas, [hidden], [aria-hidden="true"], .ads, .ad, .advert, .banner, .quangcao, .comment, .comments, .chapter-nav, .navigation, .pagination, .share, .social, .rating, .report'
              );
              for (var j = 0; j < junkNodes.length; j++) {
                if (junkNodes[j].parentNode) junkNodes[j].parentNode.removeChild(junkNodes[j]);
              }
              contentHtml = clone.innerHTML || '';
              var plainLines = (bestContainer.innerText || '').split(/\n+/);
              for (var pl = 0; pl < plainLines.length; pl++) {
                var line = plainLines[pl].trim();
                if (line.length > 0) fallbackParagraphs.push(line);
              }
            }

            // =================================================================
            // 6. MULTI-LAYER SMART FULL-PAGE NEXT-CHAPTER / NEXT-PAGE DISCOVERY
            // =================================================================
            var oldMarked = doc.querySelectorAll('[data-wde-next], [data-wde-next-select]');
            for (var om = 0; om < oldMarked.length; om++) {
              oldMarked[om].removeAttribute('data-wde-next');
              oldMarked[om].removeAttribute('data-wde-next-select');
            }

            var nextHref = '';
            var nextLabel = '';
            var nextElement = null;
            var nextSelectEl = null;
            var nextSelectIndex = -1;
            var nextDisabled = false;
            var nextStrategy = 'none';

            var curHost = '';
            try { curHost = (new URL(curUrl)).hostname.toLowerCase(); } catch (e) {}

            function isElementDisabled(el) {
              if (!el) return true;
              if (el.disabled) return true;
              var cls = (typeof el.className === 'string' ? el.className : '').toLowerCase();
              if (/\b(disabled|btn-disabled|is-disabled|inactive|no-next|cursor-not-allowed)\b/.test(cls)) return true;
              var parentCls = (el.parentElement && typeof el.parentElement.className === 'string') ? el.parentElement.className.toLowerCase() : '';
              if (/\bdisabled\b/.test(parentCls)) return true;
              if ((el.getAttribute('aria-disabled') || '').toLowerCase() === 'true') return true;
              return false;
            }

            function resolveHref(el) {
              if (!el) return '';
              var raw = el.getAttribute('href') || el.getAttribute('data-href') || el.getAttribute('data-url') || el.getAttribute('data-next') || el.getAttribute('data-link') || '';
              raw = raw.trim();
              if (!raw || raw === '#' || raw.toLowerCase().indexOf('javascript:') === 0 || raw.toLowerCase().indexOf('mailto:') === 0) return '';
              try {
                var resolved = new URL(raw, curUrl).href;
                if (resolved === curUrl || resolved.split('#')[0] === curUrl.split('#')[0]) return '';
                return resolved;
              } catch (e) {
                return '';
              }
            }

            function isSameHost(urlStr) {
              if (!urlStr || !curHost) return true;
              try {
                return (new URL(urlStr)).hostname.toLowerCase() === curHost;
              } catch (e) {
                return false;
              }
            }

            function getElementIconSignal(el) {
              var bits = [];
              bits.push((el.id || '') + ' ' + (el.className || '') + ' ' + (el.getAttribute('aria-label') || '') + ' ' + (el.getAttribute('title') || '') + ' ' + (el.getAttribute('data-action') || '') + ' ' + (el.getAttribute('onclick') || ''));
              var icons = el.querySelectorAll('i, span, svg, img');
              for (var ic = 0; ic < icons.length && ic < 4; ic++) {
                var node = icons[ic];
                bits.push((node.className && typeof node.className === 'string' ? node.className : '') + ' ' + (node.getAttribute('alt') || '') + ' ' + (node.getAttribute('title') || '') + ' ' + (node.getAttribute('aria-label') || '') + ' ' + (node.getAttribute('data-icon') || ''));
              }
              return bits.join(' ').toLowerCase();
            }

            var docTotalH = Math.max(
              doc.body ? doc.body.scrollHeight : 1,
              doc.documentElement ? doc.documentElement.scrollHeight : 1,
              vh
            );
            var scrollOffsetY = window.pageYOffset || doc.documentElement.scrollTop || 0;

            function getPageVerticalRatio(el) {
              try {
                var r = el.getBoundingClientRect();
                return (r.top + scrollOffsetY) / Math.max(1, docTotalH);
              } catch (e) {
                return 0.5;
              }
            }

            function hasPrevOrTocSibling(el) {
              var parent = el.parentElement;
              for (var depth = 0; depth < 2 && parent; depth++) {
                var pText = (parent.innerText || '').toLowerCase();
                if (/chương\s*trước|trang\s*trước|tập\s*trước|prev|previous|mục\s*lục|danh\s*sách\s*chương/.test(pText)) {
                  return true;
                }
                parent = parent.parentElement;
              }
              return false;
            }

            function isInsideExcludedChrome(el) {
              if (!el || !el.closest) return false;
              return !!el.closest('header, nav, aside, [role="banner"], [role="navigation"], [role="complementary"]');
            }

            function hasStrictNextChapterWords(visibleTxt, curNum) {
              if (!visibleTxt) return false;
              var lowTxt = visibleTxt.toLowerCase();
              if (/(chương\s*sau|chuong\s*sau|chương\s*tiếp(?:\s*theo)?|chuong\s*tiep(?:\s*theo)?|chương\s*kế(?:\s*tiếp)?|chuong\s*ke(?:\s*tiep)?|tiếp\s*theo|tiep\s*theo|trang\s*sau|trang\s*tiếp|trang\s*tiep|next\s*chapter|next\s*page|\bnext\b|chap\s*sau|chap\s*tiếp|chap\s*tiep|tập\s*sau|tập\s*tiếp|phần\s*sau|phần\s*tiếp|đọc\s*tiếp|xem\s*tiếp)/i.test(lowTxt)) {
                return true;
              }
              if (curNum > 0) {
                var numM = lowTxt.match(/(?:chương|chuong|chapter|chap|hồi|hoi|tập|tap|trang|page)\s*[:.#\-_]?\s*(\d{1,5})/i);
                if (numM && parseInt(numM[1], 10) === curNum + 1) return true;
              }
              return false;
            }

            function isIconOnlyButtonWithoutNextText(el, visibleTxt, curNum) {
              var hasSvgOrImg = !!(el && el.querySelector && el.querySelector('svg, img'));
              var hasLettersOrDigits = /[\p{L}\d]/u.test(visibleTxt || '');
              if (hasSvgOrImg && !hasStrictNextChapterWords(visibleTxt, curNum)) return true;
              if (!hasLettersOrDigits && !hasStrictNextChapterWords(visibleTxt, curNum)) return true;
              return false;
            }

            var curChapNumForSelectors = -1;
            var curChapSelMatch = (chapterTitle + ' ' + docTitle + ' ' + curUrl).match(/(?:chương|chuong|chapter|chap|hồi|hoi|tập|tap|trang|page)[\s:\-_\/=]*(\d+)/i);
            if (curChapSelMatch) {
              curChapNumForSelectors = parseInt(curChapSelMatch[1], 10);
            }

            // --- Strategy 1: Explicit known Next-Chapter selectors (preferring bottom-most visible one, excluding header/nav/aside & icon-only SVG/IMG) ---
            var nextSelectors = [
              'a#next_chap', 'a#next-chap', 'a#nextChap', 'a#btn-next', 'a#next_chapter', 'a#next-chapter',
              'a.next-chap', 'a.btn-next', 'a.chap-next', 'a.next_chap', 'a.next-chapter', 'a.next_page', 'a[rel="next"]',
              'button#next_chap', 'button#next-chap', 'button#next_chapter', 'button.next-chap', 'button.btn-next', 'button.next-chapter',
              '[data-action*="next" i]', '[data-dir="next"]', '[data-nav="next"]', '[data-testid*="next" i]',
              'a[id*="next"][id*="chap"]', 'a[class*="next"][class*="chap"]',
              'a[id*="next"][id*="chapter"]', 'a[class*="next"][class*="chapter"]',
              'button[id*="next"][id*="chap"]', 'button[class*="next"][class*="chap"]',
              '[class*="next-chap"]', '[class*="chap-next"]', '[class*="chapter-next"]', '[class*="next-chapter"]',
              'a[title*="Chương tiếp" i]', 'a[title*="Chương sau" i]', 'a[title*="Trang tiếp" i]', 'a[title*="Trang sau" i]', 'a[title*="Next" i]',
              'button[title*="Chương tiếp" i]', 'button[title*="Chương sau" i]', 'button[title*="Next" i]',
              'button[aria-label*="next" i]', 'a[aria-label*="next" i]',
              'button[aria-label*="chương sau" i]', 'a[aria-label*="chương sau" i]',
              'button[aria-label*="chương tiếp" i]', 'a[aria-label*="chương tiếp" i]'
            ];
            var selectorCandidates = [];
            for (var ns = 0; ns < nextSelectors.length; ns++) {
              var matchedNodes = doc.querySelectorAll(nextSelectors[ns]);
              for (var mn = 0; mn < matchedNodes.length; mn++) {
                var nEl = matchedNodes[mn];
                if (isInsideExcludedChrome(nEl)) continue;
                var nVisibleText = (nEl.innerText || nEl.textContent || '').replace(/\s+/g, ' ').trim();
                if (isIconOnlyButtonWithoutNextText(nEl, nVisibleText, curChapNumForSelectors)) continue;
                if (isElementDisabled(nEl)) {
                  if (isVisible(nEl)) nextDisabled = true;
                  continue;
                }
                var nHref = resolveHref(nEl);
                if (nHref && !isSameHost(nHref)) continue;
                var yRatio = getPageVerticalRatio(nEl);
                var visBonus = isVisible(nEl) ? 50 : 0;
                selectorCandidates.push({
                  el: nEl,
                  href: nHref,
                  score: 200 + visBonus + Math.round(yRatio * 30) + (hasPrevOrTocSibling(nEl) ? 30 : 0) + (nHref ? 20 : 0),
                  label: (nVisibleText || 'Chương tiếp').trim()
                });
              }
            }
            if (selectorCandidates.length > 0) {
              selectorCandidates.sort(function(a, b) { return b.score - a.score; });
              nextElement = selectorCandidates[0].el;
              nextHref = selectorCandidates[0].href;
              nextLabel = selectorCandidates[0].label;
              nextStrategy = 'selector';
            }

            // --- Strategy 2: Deep Full-Page & Bottom Footer Clickable Scan ("chương", "next", "trang", SPA buttons) ---
            if (!nextElement) {
              var prevReject = /chương\s*trước|chuong\s*truoc|trang\s*trước|trang\s*truoc|trang\s*chủ|trang\s*chu|trang\s*đầu|tập\s*trước|phần\s*trước|chap\s*trước|prev|previous|quay\s*lại|trở\s*lại|back|mục\s*lục|danh\s*sách|báo\s*lỗi|bình\s*luận|comment|đăng\s*nhập|đăng\s*ký|chia\s*sẻ|share|quảng\s*cáo|sponsor|tải\s*app|theo\s*dõi|đánh\s*giá|thông\s*tin|giới\s*thiệu|home/i;
              var exactNextPhrases = [
                'chương tiếp theo', 'chương tiếp', 'chương sau', 'sang chương', 'chương kế tiếp', 'chương kế',
                'chuong tiep theo', 'chuong tiep', 'chuong sau', 'sang chuong', 'chuong ke',
                'đọc chương tiếp', 'đọc chương sau', 'chap tiếp', 'chap sau', 'ch. sau', 'ch. tiếp',
                'chuyển chương', 'tập tiếp theo', 'tập tiếp', 'tập sau', 'phần tiếp theo', 'phần sau',
                'trang tiếp theo', 'trang tiếp', 'trang sau', 'sang trang', 'trang kế',
                'trang tiep theo', 'trang tiep', 'trang sau', 'sang trang',
                'tiếp theo', 'kế tiếp', 'đọc tiếp', 'xem tiếp',
                'next chapter', 'next page', 'next ep', 'next', 'sau', 'tiếp', 'tiep'
              ];
              var arrowPhrases = ['→', '»', '›', '>>', '>', '▶', '❯', 'next →', 'next »', 'tiếp →', 'sau →', 'chương sau →', 'trang sau →', 'tiếp »', 'sau »'];
              var iconRightRegex = /arrow[-_]?right|chevron[-_]?right|angle[-_]?right|caret[-_]?right|navigate[-_]?next|icon[-_]?next|fa-next|fa-forward|btn-next|chap-next|page-next/;
              var iconRejectRegex = /(?:^|[\s_\-])(prev|left|back|comment|share|report|ad|ads|advert|banner|promo|home)(?:$|[\s_\-])/;

              // Trích số chương / số trang hiện tại để nhận diện nút kiểu "Chương N+1" hoặc "Trang N+1" ở cuối trang
              var curNumFromPage = -1;
              var curNumMatch = (chapterTitle + ' ' + docTitle + ' ' + curUrl).match(/(?:chương|chuong|chapter|chap|trang|page)[\s:\-_\/=]*(\d+)/i);
              if (curNumMatch) {
                curNumFromPage = parseInt(curNumMatch[1], 10);
              }

              // Gom cả thẻ bấm chuẩn lẫn thẻ div/span/li trong thanh điều hướng cuối trang (SPA React/Vue không có onclick inline)
              var candidateSet = [];
              var seenNodes = typeof Set === 'function' ? new Set() : null;
              function pushCandidate(node) {
                if (!node || node.nodeType !== 1) return;
                if (seenNodes) {
                  if (seenNodes.has(node)) return;
                  seenNodes.add(node);
                }
                candidateSet.push(node);
              }

              var baseClickable = doc.querySelectorAll('a, button, [role="button"], [tabindex], [onclick], input[type="button"], input[type="submit"], .btn, [class*="next"], [class*="chap"], [class*="page"], [class*="nav"] > *, footer a, footer button, footer div, footer span, footer li');
              for (var bi = 0; bi < baseClickable.length; bi++) {
                pushCandidate(baseClickable[bi]);
              }
              // Bổ sung các thẻ div/span/li lá có chữ ngắn chứa "chương", "next", "trang", "sau", "tiếp" ở nửa dưới trang
              var extraLeaves = doc.querySelectorAll('div, span, li');
              for (var ei = 0; ei < extraLeaves.length; ei++) {
                var elNode = extraLeaves[ei];
                if (elNode.children && elNode.children.length > 2) continue;
                var quickTxt = (elNode.textContent || '').replace(/\s+/g, ' ').trim();
                if (!quickTxt || quickTxt.length > 36) continue;
                if (/chương|chuong|next|trang|sau|tiếp|tiep|chap|»|→/i.test(quickTxt)) {
                  pushCandidate(elNode);
                }
              }

              var bestNextScore = 0;
              for (var ci = 0; ci < candidateSet.length; ci++) {
                var c = candidateSet[ci];
                if (!isVisible(c)) continue;
                if (isInsideExcludedChrome(c)) continue;
                var rawLabel = (c.innerText || c.textContent || '').replace(/\s+/g, ' ').trim();
                var low = rawLabel.toLowerCase();
                var iconSig = getElementIconSignal(c);

                if (!rawLabel || rawLabel.length > 48) continue;
                if (isIconOnlyButtonWithoutNextText(c, rawLabel, curNumFromPage)) continue;
                if (low && prevReject.test(low)) continue;
                if (iconRejectRegex.test(iconSig) && !/next|sau|tiếp|tiep|kế/.test(low)) continue;

                // Với thẻ div/span/li không phải a/button, yêu cầu phải có tín hiệu bấm được hoặc nằm trong thanh điều hướng/nửa dưới trang
                var cTag = (c.tagName || '').toLowerCase();
                var isNativeInteractive = (cTag === 'a' || cTag === 'button' || cTag === 'input' || c.getAttribute('role') === 'button' || !!c.getAttribute('onclick') || c.hasAttribute('tabindex'));
                var vertRatio = getPageVerticalRatio(c);
                var inNavOrFooter = !!(c.closest && c.closest('footer, [class*="footer"], [class*="bottom"], [class*="pag"], [class*="chap"], [class*="ctrl"], [class*="action"]'));
                if (!isNativeInteractive) {
                  var looksClickable = inNavOrFooter || hasPrevOrTocSibling(c);
                  if (!looksClickable) {
                    try {
                      var cst = window.getComputedStyle(c);
                      if (cst && cst.cursor === 'pointer') looksClickable = true;
                    } catch (e) {}
                  }
                  if (!looksClickable) continue;
                }

                var sc = 0;
                if (low) {
                  for (var ep = 0; ep < exactNextPhrases.length; ep++) {
                    var phrase = exactNextPhrases[ep];
                    if (low === phrase) {
                      sc = 155 - ep;
                      break;
                    } else if (low.indexOf(phrase) !== -1 && low.length <= phrase.length + 18) {
                      sc = Math.max(sc, 114 - ep);
                    }
                  }
                  // Khớp nút dạng "Chương <N+1>" / "Trang <N+1>" ở cuối trang
                  if (sc === 0 && curNumFromPage > 0) {
                    var btnNumMatch = low.match(/(?:chương|chuong|chapter|chap|trang|page)\s*[:#\-]?\s*(\d+)/i);
                    if (btnNumMatch && parseInt(btnNumMatch[1], 10) === curNumFromPage + 1) {
                      sc = 122;
                    }
                  }
                  // Nút ở cuối trang chứa chữ "chương" hoặc "trang" nằm cạnh nút trước/mục lục hoặc bên phải thanh chân trang
                  if (sc === 0 && (inNavOrFooter || vertRatio >= 0.62) && /(?:chương|chuong|trang|next)/i.test(low)) {
                    var bRect = c.getBoundingClientRect ? c.getBoundingClientRect() : null;
                    var onRightHalf = !!(bRect && vw > 0 && (bRect.left + bRect.width / 2) >= vw * 0.52);
                    if (hasPrevOrTocSibling(c) && onRightHalf) {
                      sc = 92;
                    } else if (onRightHalf && low.length <= 20) {
                      sc = 78;
                    }
                  }
                }

                if (sc === 0) continue;

                var clickTarget = (c.closest && c.closest('a, button, [role="button"]')) || c;
                if (isInsideExcludedChrome(clickTarget)) continue;
                if (isIconOnlyButtonWithoutNextText(clickTarget, (clickTarget.innerText || clickTarget.textContent || '').replace(/\s+/g, ' ').trim(), curNumFromPage)) continue;
                if (isElementDisabled(clickTarget)) {
                  if (sc >= 95) nextDisabled = true;
                  continue;
                }

                var candHref = resolveHref(clickTarget);
                if (candHref && !isSameHost(candHref)) continue;

                if (/next|sau|tiep|chap|page/.test(iconSig)) sc += 25;
                if (candHref) sc += 22;
                if (hasPrevOrTocSibling(clickTarget)) sc += 58;
                if (inNavOrFooter) sc += 18;
                if (vertRatio >= 0.50) sc += Math.round(vertRatio * 34);

                if (sc > bestNextScore) {
                  bestNextScore = sc;
                  nextElement = clickTarget;
                  nextHref = candHref;
                  nextLabel = rawLabel || 'Trang tiếp';
                  nextStrategy = 'full_page_score';
                }
              }
            }

            // --- Strategy 3: Numeric Pagination Bar Detection (Active page N -> Page N+1) ---
            if (!nextElement && !nextHref) {
              var pagContainers = doc.querySelectorAll('.pagination, .paging, .page-nav, .pages, .page-numbers, nav[aria-label*="page" i], ul[class*="page"]');
              for (var pc = 0; pc < pagContainers.length && !nextElement; pc++) {
                var pBox = pagContainers[pc];
                if (!isVisible(pBox)) continue;
                var activeEl = pBox.querySelector('.active, .current, [aria-current="page"], strong, span.page-numbers.current');
                if (!activeEl) continue;
                var activeNum = parseInt((activeEl.innerText || '').trim(), 10);
                if (isNaN(activeNum)) continue;
                var targetNumStr = String(activeNum + 1);
                var pageLinks = pBox.querySelectorAll('a, button');
                for (var plIdx = 0; plIdx < pageLinks.length; plIdx++) {
                  var plEl = pageLinks[plIdx];
                  if (!isVisible(plEl) || isElementDisabled(plEl)) continue;
                  if ((plEl.innerText || '').trim() === targetNumStr) {
                    var ph = resolveHref(plEl);
                    if (!ph || isSameHost(ph)) {
                      nextElement = plEl;
                      nextHref = ph;
                      nextLabel = 'Trang ' + targetNumStr;
                      nextStrategy = 'pagination';
                      break;
                    }
                  }
                }
              }
            }

            // --- Strategy 4: Chapter Selector <select> Dropdown Auto-Advance ---
            if (!nextElement && !nextHref) {
              var selects = doc.querySelectorAll('select');
              for (var si = 0; si < selects.length; si++) {
                var sel = selects[si];
                if (!sel.options || sel.options.length < 3) continue;
                var selMeta = ((sel.id || '') + ' ' + (sel.name || '') + ' ' + (sel.className || '')).toLowerCase();
                var sampleOptText = ((sel.options[0].text || '') + ' ' + (sel.options[1].text || '')).toLowerCase();
                var isChapterSelect =
                  /chap|chuong|chapter|toc|episode|page/.test(selMeta) ||
                  /chương|chuong|chap|hồi|tập|trang\s*\d/.test(sampleOptText);
                if (!isChapterSelect) continue;

                var idx = sel.selectedIndex;
                if (idx < 0) continue;

                // Determine ascending vs descending order from first & last option numbers
                function extractFirstNum(str) {
                  var m = (str || '').match(/\d+/);
                  return m ? parseInt(m[0], 10) : -1;
                }
                var firstN = extractFirstNum(sel.options[0].text);
                var lastN = extractFirstNum(sel.options[sel.options.length - 1].text);
                var isDescending = (firstN > 0 && lastN > 0 && firstN > lastN);
                var targetIdx = isDescending ? (idx - 1) : (idx + 1);

                if (targetIdx >= 0 && targetIdx < sel.options.length) {
                  var opt = sel.options[targetIdx];
                  var optVal = (opt.value || '').trim();
                  if (optVal && (/^https?:\/\//i.test(optVal) || optVal.indexOf('/') === 0)) {
                    try {
                      var resolvedOptUrl = new URL(optVal, curUrl).href;
                      if (resolvedOptUrl !== curUrl && isSameHost(resolvedOptUrl)) {
                        nextHref = resolvedOptUrl;
                      }
                    } catch (e) {}
                  }
                  nextSelectEl = sel;
                  nextSelectIndex = targetIdx;
                  nextLabel = (opt.text || 'Chương tiếp').trim();
                  nextStrategy = 'select_dropdown';
                  break;
                } else {
                  nextDisabled = true;
                }
              }
            }

            // --- Strategy 5: Full-Page URL Pattern (+1) & Inline Script Next-URL Discovery ---
            if (!nextElement && !nextHref && !nextSelectEl) {
              // 5a. <link rel="next">
              var linkNext = doc.querySelector('link[rel="next"]');
              if (linkNext) {
                var lh = resolveHref(linkNext);
                if (lh && isSameHost(lh)) {
                  nextHref = lh;
                  nextLabel = 'Trang tiếp';
                  nextStrategy = 'link_rel_next';
                }
              }
            }

            if (!nextElement && !nextHref && !nextSelectEl) {
              // 5b. Scan EVERY <a> on the entire page matching current URL's chapter/page number + 1
              var urlNumRegex = /(chuong|chapter|chap|hoi|tap|trang|page|p|c)([\-_\/=]?)(\d+)/i;
              var curMatch = curUrl.match(urlNumRegex);
              if (curMatch) {
                var prefixKey = curMatch[1].toLowerCase();
                var curNum = parseInt(curMatch[3], 10);
                var targetNextNum = curNum + 1;
                var allAnchors = doc.querySelectorAll('a[href]');
                for (var ai = 0; ai < allAnchors.length; ai++) {
                  var aEl = allAnchors[ai];
                  var aHref = resolveHref(aEl);
                  if (!aHref || !isSameHost(aHref)) continue;
                  var am = aHref.match(urlNumRegex);
                  if (am && am[1].toLowerCase() === prefixKey && parseInt(am[3], 10) === targetNextNum) {
                    nextElement = aEl;
                    nextHref = aHref;
                    nextLabel = (aEl.innerText || ('Chương ' + targetNextNum)).trim().slice(0, 40);
                    nextStrategy = 'url_increment';
                    break;
                  }
                }
              }
            }

            if (!nextElement && !nextHref && !nextSelectEl) {
              // 5c. Scan inline scripts for JSON or JS variable next-chapter URL fields
              var scripts = doc.querySelectorAll('script:not([src])');
              var scriptNextRegex = /(?:"(?:nextChapterUrl|next_chapter_url|next_url|nextUrl|nextPageUrl|urlNext|next_chap|nextChapter|chapterNext)"\s*:\s*"([^"]+)"|\b(?:next_chap|nextUrl|urlNext|nextChapterUrl|next_chapter_url)\s*=\s*['"]([^'"]+)['"])/i;
              for (var sci = 0; sci < scripts.length; sci++) {
                var scTxt = scripts[sci].textContent || '';
                if (scTxt.length > 90000) continue;
                var sm = scTxt.match(scriptNextRegex);
                var rawScUrl = sm ? (sm[1] || sm[2] || '') : '';
                if (rawScUrl) {
                  var unescaped = rawScUrl.replace(/\\\//g, '/').trim();
                  try {
                    var resScUrl = new URL(unescaped, curUrl).href;
                    if (resScUrl !== curUrl && isSameHost(resScUrl)) {
                      nextHref = resScUrl;
                      nextLabel = 'Chương tiếp';
                      nextStrategy = 'script_json';
                      break;
                    }
                  } catch (e) {}
                }
              }
            }

            if (nextElement) {
              nextElement.setAttribute('data-wde-next', '1');
            }
            if (nextSelectEl) {
              nextSelectEl.setAttribute('data-wde-next-select', String(nextSelectIndex));
            }

            // 7. Check whether the right edge of the viewport is safe for a tap-to-turn fallback
            var rightEdgeSafe = false;
            try {
              var rx = Math.round(vw * 0.90);
              var ry = Math.round(vh * 0.50);
              var edgeEl = doc.elementFromPoint(rx, ry);
              if (edgeEl) {
                var edgeTag = (edgeEl.tagName || '').toLowerCase();
                var edgeMeta = ((edgeEl.id || '') + ' ' + (typeof edgeEl.className === 'string' ? edgeEl.className : '')).toLowerCase();
                var edgeAnchor = edgeEl.closest ? edgeEl.closest('a') : null;
                var edgeHref = edgeAnchor ? resolveHref(edgeAnchor) : '';
                var isAdEdge = edgeTag === 'iframe' || adTokenRegex.test(edgeMeta);
                var isExternalLink = !!(edgeHref && !isSameHost(edgeHref));
                rightEdgeSafe = !isAdEdge && !isExternalLink;
              } else {
                rightEdgeSafe = true;
              }
            } catch (e) {
              rightEdgeSafe = true;
            }

            var extractedTextLen = 0;
            for (var fl = 0; fl < fallbackParagraphs.length; fl++) {
              extractedTextLen += fallbackParagraphs[fl].length;
            }
            // Only fail with soft-ad obstacle when NO readable story content was extracted!
            if (softObstacleReason && extractedTextLen < 120) {
              return JSON.stringify({
                ok: false,
                isSoftAd: true,
                obstacle: softObstacleReason,
                url: curUrl,
                pageTitle: docTitle
              });
            }

            return JSON.stringify({
              ok: true,
              isSoftAd: false,
              hasSoftOverlay: !!softObstacleReason,
              softObstacleReason: softObstacleReason,
              obstacle: '',
              url: curUrl,
              pageTitle: docTitle,
              bookTitle: bookTitle,
              chapterTitle: chapterTitle,
              contentHtml: contentHtml,
              fallbackParagraphs: fallbackParagraphs,
              detectedHeadings: detectedHeadings,
              hasNextElement: !!nextElement,
              hasNextSelect: !!nextSelectEl,
              nextSelectIndex: nextSelectIndex,
              nextHref: nextHref,
              nextLabel: nextLabel,
              nextStrategy: nextStrategy,
              nextDisabled: nextDisabled,
              rightEdgeSafe: rightEdgeSafe
            });
          } catch (err) {
            return JSON.stringify({
              ok: false,
              obstacle: 'Lỗi phân tích trang web: ' + (err && err.message ? err.message : String(err)),
              url: window.location.href || ''
            });
          }
        })();
    """.trimIndent()

    val CLICK_NEXT_CHAPTER_JS: String = """
        (function() {
          try {
            var vw = window.innerWidth || 360;
            var vh = window.innerHeight || 640;
            var el = document.querySelector('[data-wde-next="1"]');
            if (el) {
              try { el.scrollIntoView({ behavior: 'instant', block: 'center', inline: 'center' }); } catch (e) {}
              var rect = el.getBoundingClientRect ? el.getBoundingClientRect() : null;
              var rectRelX = (rect && rect.width > 0 && vw > 0)
                ? Math.max(0.02, Math.min(0.98, (rect.left + rect.width / 2) / vw))
                : -1;
              var rectRelY = (rect && rect.height > 0 && vh > 0)
                ? Math.max(0.02, Math.min(0.98, (rect.top + rect.height / 2) / vh))
                : -1;
              var href = '';
              if (el.tagName && el.tagName.toLowerCase() === 'a') {
                href = el.href || '';
              } else {
                var childA = el.querySelector && el.querySelector('a[href]');
                if (childA) href = childA.href || '';
              }
              if (href && (href.indexOf('javascript:') === 0 || href === window.location.href || href === window.location.href + '#')) {
                href = '';
              }
              var cx = rect ? Math.round(rect.left + rect.width / 2) : Math.round(vw * 0.5);
              var cy = rect ? Math.round(rect.top + rect.height / 2) : Math.round(vh * 0.5);
              var opts = { bubbles: true, cancelable: true, view: window, clientX: cx, clientY: cy, button: 0 };
              try { el.focus({ preventScroll: true }); } catch (e) {}
              try { el.dispatchEvent(new PointerEvent('pointerdown', opts)); } catch (e) {}
              try { el.dispatchEvent(new PointerEvent('pointerup', opts)); } catch (e) {}
              try { el.click(); } catch (e) {
                try { el.dispatchEvent(new MouseEvent('click', opts)); } catch (e2) {}
              }
              return JSON.stringify({
                status: 'CLICKED_EL',
                href: href,
                rectRelX: rectRelX,
                rectRelY: rectRelY
              });
            }
            var sel = document.querySelector('[data-wde-next-select]');
            if (sel) {
              var targetIdx = parseInt(sel.getAttribute('data-wde-next-select') || '-1', 10);
              if (targetIdx >= 0 && targetIdx < sel.options.length) {
                sel.selectedIndex = targetIdx;
                sel.dispatchEvent(new Event('input', { bubbles: true }));
                sel.dispatchEvent(new Event('change', { bubbles: true }));
                return JSON.stringify({ status: 'CHANGED_SELECT', href: '', rectRelX: -1, rectRelY: -1 });
              }
            }
            return JSON.stringify({ status: 'NOT_FOUND', href: '', rectRelX: -1, rectRelY: -1 });
          } catch (e) {
            return JSON.stringify({ status: 'ERROR', error: (e && e.message ? e.message : String(e)), href: '', rectRelX: -1, rectRelY: -1 });
          }
        })();
    """.trimIndent()

    /**
     * Chạm tổng hợp sạch 1 nhịp vào đúng điểm cố định bên cạnh phải (90% chiều rộng, 50% chiều cao — ngang từ tâm màn hình sang sát mép phải)
     * dành cho các web đọc truyện kiểu lật trang khi chạm cạnh phải (hoạt động cả khi chạy ẩn).
     */
    val TAP_RIGHT_EDGE_JS: String = """
        (function() {
          try {
            var vw = window.innerWidth || 360;
            var vh = window.innerHeight || 640;
            var x = Math.round(vw * 0.90);
            var y = Math.round(vh * 0.50);
            var target = document.elementFromPoint(x, y) || document.body;
            if (!target) return 'NO_TARGET';
            var opts = { bubbles: true, cancelable: true, view: window, clientX: x, clientY: y, screenX: x, screenY: y, button: 0 };
            try { target.dispatchEvent(new PointerEvent('pointerdown', opts)); } catch (e) {}
            try { target.dispatchEvent(new PointerEvent('pointerup', opts)); } catch (e) {}
            try { target.dispatchEvent(new MouseEvent('click', opts)); } catch (e) {}
            return 'TAPPED_JS';
          } catch (e) {
            return 'ERROR';
          }
        })();
    """.trimIndent()

    /**
     * Tính tọa độ vùng vuốt ngang an toàn giữa vùng chữ (mặc định 72% → 28% chiều rộng tại 55% chiều cao,
     * tránh xa vùng 20% sát mép đặt icon/thanh công cụ).
     * Kiểm tra `elementFromPoint` tại điểm xuất phát: nếu đang đè lên `<button>`, `<a>`, `<svg>`, `<header>`,
     * `<footer>` hoặc thanh công cụ nổi thì tự động dịch điểm xuất phát vào tâm khung văn bản.
     */
    val COMPUTE_SAFE_SWIPE_COORDS_JS: String = """
        (function() {
          try {
            if (window.__wdeRebindIframeFn) {
              try { window.__wdeRebindIframeFn(); } catch (e0) {}
            }
            var vw = Math.max(1, window.innerWidth || 360);
            var vh = Math.max(1, window.innerHeight || 640);

            var boxLeft = 0;
            var boxRight = vw;
            var boxTop = 0;
            var boxBottom = vh;
            var activeFrame = (window.__wdeActiveIframe && window.__wdeActiveIframe.isConnected) ? window.__wdeActiveIframe : null;
            if (activeFrame) {
              try {
                var fr = activeFrame.getBoundingClientRect();
                if (fr && fr.width >= 120 && fr.height >= 150) {
                  boxLeft = Math.max(0, fr.left);
                  boxRight = Math.min(vw, fr.right);
                  boxTop = Math.max(0, fr.top);
                  boxBottom = Math.min(vh, fr.bottom);
                }
              } catch (eFr) {}
            }
            var boxW = Math.max(120, boxRight - boxLeft);
            var boxH = Math.max(150, boxBottom - boxTop);

            var toolbarMetaRegex = /(?:^|[\s_\-])(toolbar|topbar|bottombar|appbar|header|footer|navbar|menubar|controls|floating|fab|action[-_]?bar|reader[-_]?bar|reader[-_]?menu|icon[-_]?btn)(?:$|[\s_\-])/i;

            function isForbiddenSwipePoint(el, docRef) {
              if (!el || el.nodeType !== 1) return false;
              var cur = el;
              for (var d = 0; d < 6 && cur && cur !== docRef.body && cur !== docRef.documentElement; d++) {
                var tag = (cur.tagName || '').toLowerCase();
                if (tag === 'button' || tag === 'a' || tag === 'svg' || tag === 'header' || tag === 'footer' || tag === 'nav' || tag === 'input' || tag === 'select' || tag === 'textarea' || tag === 'label') {
                  return true;
                }
                var role = (cur.getAttribute && (cur.getAttribute('role') || '').toLowerCase()) || '';
                if (role === 'button' || role === 'link' || role === 'toolbar' || role === 'menubar' || role === 'navigation' || role === 'menuitem' || role === 'tab') {
                  return true;
                }
                try {
                  var winRef = docRef.defaultView || window;
                  var st = winRef.getComputedStyle(cur);
                  if (st && (st.position === 'fixed' || st.position === 'sticky')) {
                    var r = cur.getBoundingClientRect();
                    var meta = ((cur.id || '') + ' ' + (typeof cur.className === 'string' ? cur.className : '')).toLowerCase();
                    if ((r && r.height > 0 && r.height < vh * 0.28) || toolbarMetaRegex.test(meta)) {
                      return true;
                    }
                  }
                } catch (eSt) {}
                cur = cur.parentElement;
              }
              return false;
            }

            function hitTestForbidden(px, py) {
              var hit = document.elementFromPoint(px, py);
              if (!hit) return false;
              if (hit.tagName && hit.tagName.toLowerCase() === 'iframe') {
                try {
                  var ir = hit.getBoundingClientRect();
                  var iDoc = hit.contentDocument || (hit.contentWindow && hit.contentWindow.document);
                  if (iDoc) {
                    var innerHit = iDoc.elementFromPoint(Math.round(px - ir.left), Math.round(py - ir.top));
                    return isForbiddenSwipePoint(innerHit, iDoc);
                  }
                } catch (eIf) {}
                return false;
              }
              return isForbiddenSwipePoint(hit, document);
            }

            function findTextBoxCenter() {
              var docToScan = document;
              var offsetX = 0;
              var offsetY = 0;
              if (activeFrame && window.__wdeActiveDoc && window.__wdeActiveDoc.body) {
                try {
                  var fr2 = activeFrame.getBoundingClientRect();
                  docToScan = window.__wdeActiveDoc;
                  offsetX = fr2.left;
                  offsetY = fr2.top;
                } catch (eIf2) {}
              }
              var selectors = ['#chapter-c', '#chapter-content', '.chapter-c', '.chapter-content', '#vung_doc', '.reading-content', '.nh-read__content', '.chapter-body', 'article', 'main', 'p'];
              var bestRect = null;
              var bestScore = 0;
              for (var s = 0; s < selectors.length; s++) {
                var nodes = docToScan.querySelectorAll(selectors[s]);
                for (var i = 0; i < nodes.length && i < 20; i++) {
                  var n = nodes[i];
                  var txtLen = (n.innerText || n.textContent || '').trim().length;
                  if (txtLen < 30) continue;
                  var r = n.getBoundingClientRect();
                  if (!r || r.width < 100 || r.height < 40) continue;
                  var visTop = Math.max(vh * 0.20, r.top + offsetY);
                  var visBot = Math.min(vh * 0.80, r.bottom + offsetY);
                  var visH = Math.max(0, visBot - visTop);
                  if (visH < 24) continue;
                  var score = visH * Math.min(r.width, vw) + Math.min(txtLen, 2000);
                  if (score > bestScore) {
                    bestScore = score;
                    bestRect = {
                      left: Math.max(vw * 0.20, r.left + offsetX),
                      right: Math.min(vw * 0.80, r.right + offsetX),
                      top: visTop,
                      bottom: visBot
                    };
                  }
                }
                if (bestRect) break;
              }
              if (bestRect) {
                return {
                  cx: (bestRect.left + bestRect.right) / 2,
                  cy: (bestRect.top + bestRect.bottom) / 2,
                  rightSafe: Math.max(vw * 0.22, Math.min(vw * 0.78, bestRect.right - 12)),
                  leftSafe: Math.max(vw * 0.20, Math.min(vw * 0.78, bestRect.left + 12))
                };
              }
              return { cx: boxLeft + boxW * 0.50, cy: boxTop + boxH * 0.55, rightSafe: boxLeft + boxW * 0.72, leftSafe: boxLeft + boxW * 0.28 };
            }

            // Mặc định thu hẹp vào vùng chữ an toàn: 72% -> 28% chiều rộng, 55% chiều cao
            var startX = Math.round(boxLeft + boxW * 0.72);
            var endX = Math.round(boxLeft + boxW * 0.28);
            var y = Math.round(boxTop + boxH * 0.55);
            var shifted = false;

            if (hitTestForbidden(startX, y)) {
              shifted = true;
              var tc = findTextBoxCenter();
              y = Math.round(Math.max(vh * 0.22, Math.min(vh * 0.78, tc.cy)));
              var tryXs = [
                Math.round(tc.cx + Math.min(boxW * 0.22, 90)),
                Math.round(tc.rightSafe),
                Math.round(tc.cx),
                Math.round(boxLeft + boxW * 0.65),
                Math.round(boxLeft + boxW * 0.55)
              ];
              var foundSafe = false;
              for (var t = 0; t < tryXs.length; t++) {
                var candX = Math.max(Math.round(vw * 0.22), Math.min(Math.round(vw * 0.78), tryXs[t]));
                if (!hitTestForbidden(candX, y)) {
                  startX = candX;
                  foundSafe = true;
                  break;
                }
              }
              if (!foundSafe) {
                startX = Math.max(Math.round(vw * 0.50), Math.min(Math.round(vw * 0.76), Math.round(tc.cx)));
              }
            }

            // Đảm bảo quãng đường kéo tối thiểu 160px trong vùng an toàn (tránh nhận nhầm thành Tap mở menu)
            var minDist = Math.min(160, Math.round(vw * 0.64));
            if (startX - endX < minDist) {
              endX = startX - minDist;
              if (endX < Math.round(vw * 0.16)) {
                endX = Math.round(vw * 0.16);
                startX = Math.min(Math.round(vw * 0.80), endX + minDist);
              }
            }

            return JSON.stringify({
              startRelX: Math.max(0.16, Math.min(0.80, startX / vw)),
              endRelX: Math.max(0.16, Math.min(0.80, endX / vw)),
              relY: Math.max(0.20, Math.min(0.80, y / vh)),
              distanceCssPx: Math.abs(startX - endX),
              shifted: shifted
            });
          } catch (e) {
            return JSON.stringify({ startRelX: 0.72, endRelX: 0.28, relY: 0.55, distanceCssPx: 160, shifted: false });
          }
        })();
    """.trimIndent()

    /**
     * Mô phỏng cử chỉ vuốt ngang an toàn (dự phòng JS khi WebView chạy nền/chưa gắn cửa sổ):
     * - Thu hẹp vào vùng chữ giữa màn hình: 72% → 28% chiều rộng tại 55% chiều cao (tránh 20% mép ngoài).
     * - Kiểm tra `elementFromPoint` tại điểm xuất phát: nếu đè lên button/a/svg/header/footer/thanh công cụ nổi
     *   thì tự động dịch vào tâm khung văn bản.
     * - Chuỗi `touchstart` -> 8 bước `touchmove` -> `touchend` (kèm PointerEvent) trong đúng 300ms,
     *   quãng đường kéo tối thiểu 160px, tuyệt đối KHÔNG phát sự kiện `click`.
     */
    val SWIPE_RIGHT_TO_LEFT_JS: String = """
        (function() {
          try {
            if (window.__wdeRebindIframeFn) {
              try { window.__wdeRebindIframeFn(); } catch (e0) {}
            }
            var vw = Math.max(1, window.innerWidth || 360);
            var vh = Math.max(1, window.innerHeight || 640);
            var toolbarMetaRegex = /(?:^|[\s_\-])(toolbar|topbar|bottombar|appbar|header|footer|navbar|menubar|controls|floating|fab|action[-_]?bar|reader[-_]?bar|reader[-_]?menu|icon[-_]?btn)(?:$|[\s_\-])/i;

            function isForbidden(el, docRef) {
              if (!el || el.nodeType !== 1) return false;
              var cur = el;
              for (var d = 0; d < 6 && cur && cur !== docRef.body && cur !== docRef.documentElement; d++) {
                var tag = (cur.tagName || '').toLowerCase();
                if (tag === 'button' || tag === 'a' || tag === 'svg' || tag === 'header' || tag === 'footer' || tag === 'nav' || tag === 'input' || tag === 'select' || tag === 'textarea' || tag === 'label') return true;
                var role = (cur.getAttribute && (cur.getAttribute('role') || '').toLowerCase()) || '';
                if (role === 'button' || role === 'link' || role === 'toolbar' || role === 'menubar' || role === 'navigation' || role === 'menuitem' || role === 'tab') return true;
                try {
                  var winRef = docRef.defaultView || window;
                  var st = winRef.getComputedStyle(cur);
                  if (st && (st.position === 'fixed' || st.position === 'sticky')) {
                    var r = cur.getBoundingClientRect();
                    var meta = ((cur.id || '') + ' ' + (typeof cur.className === 'string' ? cur.className : '')).toLowerCase();
                    if ((r && r.height > 0 && r.height < vh * 0.28) || toolbarMetaRegex.test(meta)) return true;
                  }
                } catch (eSt) {}
                cur = cur.parentElement;
              }
              return false;
            }

            var targetWin = window;
            var targetDoc = document;
            var frameOffsetX = 0;
            var frameOffsetY = 0;
            var activeFrame = (window.__wdeActiveIframe && window.__wdeActiveIframe.isConnected) ? window.__wdeActiveIframe : null;
            if (activeFrame && window.__wdeActiveDoc && window.__wdeActiveWin) {
              try {
                var fr = activeFrame.getBoundingClientRect();
                if (fr && fr.width >= 120 && fr.height >= 150) {
                  targetWin = window.__wdeActiveWin;
                  targetDoc = window.__wdeActiveDoc;
                  frameOffsetX = fr.left;
                  frameOffsetY = fr.top;
                  vw = Math.max(1, targetWin.innerWidth || fr.width);
                  vh = Math.max(1, targetWin.innerHeight || fr.height);
                }
              } catch (eIf) {}
            }

            var startX = Math.round(vw * 0.72);
            var endX = Math.round(vw * 0.28);
            var y = Math.round(vh * 0.55);

            var startEl = targetDoc.elementFromPoint(startX, y);
            if (isForbidden(startEl, targetDoc)) {
              var textSelectors = ['#chapter-c', '#chapter-content', '.chapter-c', '.chapter-content', '#vung_doc', '.reading-content', '.nh-read__content', 'article', 'main', 'p'];
              var textBox = null;
              for (var s = 0; s < textSelectors.length; s++) {
                var cand = targetDoc.querySelector(textSelectors[s]);
                if (cand && (cand.innerText || '').trim().length >= 30) {
                  var cr = cand.getBoundingClientRect();
                  if (cr && cr.width >= 100 && cr.height >= 40) {
                    textBox = cr;
                    break;
                  }
                }
              }
              if (textBox) {
                y = Math.round(Math.max(vh * 0.22, Math.min(vh * 0.78, (Math.max(vh * 0.20, textBox.top) + Math.min(vh * 0.80, textBox.bottom)) / 2)));
                startX = Math.round(Math.max(vw * 0.50, Math.min(vw * 0.78, (textBox.left + textBox.right) / 2 + Math.min(vw * 0.18, 80))));
              } else {
                startX = Math.round(vw * 0.65);
              }
            }

            // Đảm bảo quãng đường kéo tối thiểu 160px trong 300ms để không bị nhận nhầm thành Tap mở menu
            var minDist = Math.min(160, Math.round(vw * 0.64));
            if (startX - endX < minDist) {
              endX = startX - minDist;
              if (endX < Math.round(vw * 0.16)) {
                endX = Math.round(vw * 0.16);
                startX = Math.min(Math.round(vw * 0.80), endX + minDist);
              }
            }

            var target = targetDoc.elementFromPoint(startX, y);
            if (!target || isForbidden(target, targetDoc)) {
              target = targetDoc.querySelector('#chapter-c, #chapter-content, .chapter-c, .chapter-content, .reading-content, article, main') || targetDoc.body;
            }
            if (!target) return 'NO_TARGET';

            var TouchCtor = targetWin.Touch || window.Touch;
            var TouchEvCtor = targetWin.TouchEvent || window.TouchEvent;
            var PtrEvCtor = targetWin.PointerEvent || window.PointerEvent;

            function makeTouch(x) {
              try {
                if (typeof TouchCtor === 'function') {
                  return new TouchCtor({
                    identifier: 1,
                    target: target,
                    clientX: x,
                    clientY: y,
                    pageX: x + (targetWin.scrollX || 0),
                    pageY: y + (targetWin.scrollY || 0),
                    screenX: x + frameOffsetX,
                    screenY: y + frameOffsetY,
                    radiusX: 10,
                    radiusY: 10,
                    force: 0.65
                  });
                }
              } catch (e) {}
              return null;
            }

            // Đúng 8 bước touchmove trong tổng thời gian 300ms, tuyệt đối KHÔNG phát sự kiện click
            var steps = 8;
            var stepDelayMs = Math.round(300 / (steps + 1));
            var startTouch = makeTouch(startX);
            try {
              target.dispatchEvent(new PtrEvCtor('pointerdown', {
                bubbles: true, cancelable: true, pointerId: 1, pointerType: 'touch', isPrimary: true,
                clientX: startX, clientY: y, screenX: startX + frameOffsetX, screenY: y + frameOffsetY, buttons: 1
              }));
            } catch (e) {}
            if (startTouch) {
              try {
                target.dispatchEvent(new TouchEvCtor('touchstart', {
                  bubbles: true, cancelable: true, touches: [startTouch], targetTouches: [startTouch], changedTouches: [startTouch]
                }));
              } catch (e) {}
            }
            function emitStep(i) {
              if (i <= steps) {
                var progress = i / steps;
                var eased = 1 - Math.pow(1 - progress, 2);
                var curX = Math.round(startX + (endX - startX) * eased);
                try {
                  target.dispatchEvent(new PtrEvCtor('pointermove', {
                    bubbles: true, cancelable: true, pointerId: 1, pointerType: 'touch', isPrimary: true,
                    clientX: curX, clientY: y, screenX: curX + frameOffsetX, screenY: y + frameOffsetY, buttons: 1
                  }));
                } catch (e) {}
                var moveTouch = makeTouch(curX);
                if (moveTouch) {
                  try {
                    target.dispatchEvent(new TouchEvCtor('touchmove', {
                      bubbles: true, cancelable: true, touches: [moveTouch], targetTouches: [moveTouch], changedTouches: [moveTouch]
                    }));
                  } catch (e) {}
                }
                setTimeout(function() { emitStep(i + 1); }, stepDelayMs);
              } else {
                var endTouch = makeTouch(endX);
                if (endTouch) {
                  try {
                    target.dispatchEvent(new TouchEvCtor('touchend', {
                      bubbles: true, cancelable: true, touches: [], targetTouches: [], changedTouches: [endTouch]
                    }));
                  } catch (e) {}
                }
                try {
                  target.dispatchEvent(new PtrEvCtor('pointerup', {
                    bubbles: true, cancelable: true, pointerId: 1, pointerType: 'touch', isPrimary: true,
                    clientX: endX, clientY: y, screenX: endX + frameOffsetX, screenY: y + frameOffsetY, buttons: 0
                  }));
                } catch (e) {}
              }
            }
            setTimeout(function() { emitStep(1); }, stepDelayMs);
            return 'SWIPED_SAFE_72_28_300MS';
          } catch (e) {
            return 'ERROR';
          }
        })();
    """.trimIndent()

    /**
     * Quét toàn bộ thẻ <iframe> trên trang, tự động chọn và gắn lại tham chiếu (`window.__wdeActiveIframe`)
     * tới thẻ <iframe> đang hiển thị lớn nhất/mới nhất (rất phổ biến ở EPUB.js, Readium, Google Books, Waka...).
     * Đồng thời gắn MutationObserver nhẹ để tự cập nhật tham chiếu khi DOM thay đổi lớn sau mỗi lần chuyển chương.
     */
    val REBIND_ACTIVE_IFRAME_JS: String = """
        (function() {
          try {
            function findVisibleActiveIframe() {
              var vw = window.innerWidth || 360;
              var vh = window.innerHeight || 640;
              var frames = document.querySelectorAll('iframe');
              var best = null;
              var bestScore = 0;
              for (var i = 0; i < frames.length; i++) {
                var f = frames[i];
                if (!f || !f.isConnected) continue;
                try {
                  var st = window.getComputedStyle(f);
                  if (!st || st.display === 'none' || st.visibility === 'hidden' || parseFloat(st.opacity || '1') < 0.05) continue;
                } catch (eSt) {}
                var r = f.getBoundingClientRect ? f.getBoundingClientRect() : null;
                if (!r || r.width < 120 || r.height < 150) continue;
                var visW = Math.max(0, Math.min(vw, r.right) - Math.max(0, r.left));
                var visH = Math.max(0, Math.min(vh, r.bottom) - Math.max(0, r.top));
                var visibleArea = visW * visH;
                if (visibleArea < 16000) continue;
                // Ưu tiên iframe hiển thị lớn nhất và xuất hiện mới hơn trong DOM nếu diện tích gần tương đương
                var score = visibleArea + (i * 120);
                if (score >= bestScore) {
                  bestScore = score;
                  best = f;
                }
              }
              return { frame: best, count: frames.length, vw: vw, vh: vh };
            }

            if (!window.__wdeRebindIframeFn) {
              window.__wdeRebindIframeFn = function() {
                var res = findVisibleActiveIframe();
                window.__wdeActiveIframe = res.frame || null;
                window.__wdeActiveDoc = null;
                window.__wdeActiveWin = null;
                if (res.frame) {
                  try {
                    window.__wdeActiveWin = res.frame.contentWindow || null;
                    window.__wdeActiveDoc = res.frame.contentDocument || (res.frame.contentWindow && res.frame.contentWindow.document) || null;
                  } catch (eCross) {}
                }
                return res;
              };
            }

            if (!window.__wdeIframeObserver && typeof MutationObserver !== 'undefined' && document.body) {
              try {
                var obs = new MutationObserver(function(mutations) {
                  for (var m = 0; m < mutations.length; m++) {
                    if (mutations[m].addedNodes && mutations[m].addedNodes.length > 0) {
                      if (!window.__wdeActiveIframe || !window.__wdeActiveIframe.isConnected) {
                        window.__wdeRebindIframeFn();
                      }
                      break;
                    }
                  }
                });
                obs.observe(document.body, { childList: true, subtree: true });
                window.__wdeIframeObserver = obs;
              } catch (eObs) {}
            }

            var bound = window.__wdeRebindIframeFn();
            var f = bound.frame;
            if (!f) {
              return JSON.stringify({ found: false, iframeCount: bound.count, sameOrigin: false, textLen: 0 });
            }
            var r = f.getBoundingClientRect();
            var vw = Math.max(1, bound.vw);
            var vh = Math.max(1, bound.vh);
            var relLeft = Math.max(0, Math.min(1, r.left / vw));
            var relTop = Math.max(0, Math.min(1, r.top / vh));
            var relRight = Math.max(0, Math.min(1, r.right / vw));
            var relBottom = Math.max(0, Math.min(1, r.bottom / vh));
            var sameOrigin = false;
            var textLen = 0;
            try {
              var iDoc = window.__wdeActiveDoc;
              if (iDoc && iDoc.body) {
                sameOrigin = true;
                textLen = (iDoc.body.innerText || '').trim().length;
              }
            } catch (eRead) {}
            return JSON.stringify({
              found: true,
              iframeCount: bound.count,
              sameOrigin: sameOrigin,
              textLen: textLen,
              relLeft: relLeft,
              relTop: relTop,
              relRight: relRight,
              relBottom: relBottom,
              relCenterX: (relLeft + relRight) / 2,
              relCenterY: (relTop + relBottom) / 2
            });
          } catch (e) {
            return JSON.stringify({ found: false, error: String(e) });
          }
        })();
    """.trimIndent()

    /**
     * Ưu tiên phím mũi tên phải (Zero-Touch ArrowRight):
     * Gửi sự kiện bàn phím `ArrowRight` vào cả `document`, `window` (lan truyền 1 lần tránh nhảy 2 trang)
     * và bên trong thẻ `<iframe>` đang hiển thị mới nhất mà KHÔNG chạm vào màn hình.
     */
    val PRESS_ARROW_RIGHT_JS: String = """
        (function() {
          try {
            if (window.__wdeRebindIframeFn) {
              try { window.__wdeRebindIframeFn(); } catch (e0) {}
            }
            var evInit = { key: 'ArrowRight', code: 'ArrowRight', keyCode: 39, which: 39, bubbles: true, cancelable: true };
            var activeEl = document.activeElement;
            var activeTag = activeEl && activeEl.tagName ? activeEl.tagName.toLowerCase() : '';
            var isTextInput = (activeTag === 'input' || activeTag === 'textarea' || (activeEl && activeEl.isContentEditable));
            // Phát trên document.body (hoặc document) với bubbles=true để kích hoạt đúng 1 lần trên cả body -> document -> window
            var mainTarget = (!isTextInput && activeEl && activeEl !== document.body && activeEl !== document.documentElement)
              ? activeEl
              : (document.body || document);
            mainTarget.dispatchEvent(new KeyboardEvent('keydown', evInit));
            mainTarget.dispatchEvent(new KeyboardEvent('keyup', evInit));
            // Phát riêng lên window với bubbles=false CHỈ khi mainTarget là document/window không nổi bọt, hoặc phát vào iframe đang hiển thị
            if (mainTarget === document) {
              window.dispatchEvent(new KeyboardEvent('keydown', { key: 'ArrowRight', code: 'ArrowRight', keyCode: 39, which: 39, bubbles: false, cancelable: true }));
              window.dispatchEvent(new KeyboardEvent('keyup', { key: 'ArrowRight', code: 'ArrowRight', keyCode: 39, which: 39, bubbles: false, cancelable: true }));
            }
            if (window.__wdeActiveDoc && window.__wdeActiveWin) {
              try {
                var iDoc = window.__wdeActiveDoc;
                var iWin = window.__wdeActiveWin;
                var iTarget = iDoc.body || iDoc;
                iTarget.dispatchEvent(new iWin.KeyboardEvent('keydown', evInit));
                iTarget.dispatchEvent(new iWin.KeyboardEvent('keyup', evInit));
              } catch (eIf) {}
            }
            return 'KEY_SENT';
          } catch (e) {
            return 'ERROR';
          }
        })();
    """.trimIndent()

    val CONTENT_HASH_PROBE_JS: String = """
        (function() {
          try {
            if (window.__wdeRebindIframeFn) {
              try { window.__wdeRebindIframeFn(); } catch (e0) {}
            }
            var loc = window.location.href || '';
            var title = (document.title || '').trim();
            var vw = window.innerWidth || 360;
            var vh = window.innerHeight || 640;
            var sx = Math.round(window.scrollX || window.pageXOffset || 0);
            var sy = Math.round(window.scrollY || window.pageYOffset || 0);

            // Chữ ký dịch chuyển ngang (scrollLeft / CSS transform) và ảnh/canvas hiển thị giữa màn hình
            var visualSig = '|sx=' + sx + '|sy=' + sy;
            try {
              var midEl = document.elementFromPoint(Math.round(vw * 0.50), Math.round(vh * 0.55));
              var anc = midEl;
              for (var d = 0; d < 7 && anc && anc !== document.documentElement; d++) {
                var asl = Math.round(anc.scrollLeft || 0);
                if (asl !== 0) visualSig += '|sl' + d + '=' + asl;
                var ast = window.getComputedStyle ? window.getComputedStyle(anc) : null;
                if (ast && ast.transform && ast.transform !== 'none') visualSig += '|tr' + d + '=' + ast.transform;
                anc = anc.parentElement;
              }
              if (midEl && midEl.tagName && midEl.tagName.toLowerCase() === 'img') {
                visualSig += '|img=' + (midEl.currentSrc || midEl.src || '').slice(-80);
              }
              var canvases = document.querySelectorAll('canvas');
              for (var ci = 0; ci < canvases.length && ci < 2; ci++) {
                var cv = canvases[ci];
                var cr = cv.getBoundingClientRect ? cv.getBoundingClientRect() : null;
                if (cr && cr.width >= 150 && cr.height >= 150 && cr.bottom > 0 && cr.top < vh) {
                  try {
                    var cCtx = cv.getContext && cv.getContext('2d');
                    if (cCtx) {
                      var px = cCtx.getImageData(Math.floor(cv.width * 0.45), Math.floor(cv.height * 0.45), 6, 6).data;
                      var cSum = 0;
                      for (var p = 0; p < px.length; p += 4) cSum = ((cSum * 31) + px[p] + px[p + 1] + px[p + 2]) >>> 0;
                      visualSig += '|cv' + ci + '=' + cSum;
                    }
                  } catch (eCv) {}
                }
              }
            } catch (eVis) {}

            var iframeDoc = (window.__wdeActiveIframe && window.__wdeActiveIframe.isConnected) ? window.__wdeActiveDoc : null;
            if (iframeDoc && iframeDoc.body) {
              try {
                var ifText = (iframeDoc.body.innerText || '').trim();
                var ifHref = (window.__wdeActiveWin && window.__wdeActiveWin.location) ? (window.__wdeActiveWin.location.href || '') : '';
                var ifSx = Math.round((window.__wdeActiveWin && window.__wdeActiveWin.scrollX) || 0);
                var ifSy = Math.round((window.__wdeActiveWin && window.__wdeActiveWin.scrollY) || 0);
                if (ifText.length > 40) {
                  return loc + '::IF::' + ifHref + '###' + title + '###' + ifText.slice(0, 180) + '|' + ifText.slice(-120) + '|' + ifText.length + '|ifx=' + ifSx + '|ify=' + ifSy + visualSig;
                }
              } catch (eIf) {}
            }
            var selectors = ['#chapter-c', '#chapter-content', '.chapter-c', '.chapter-content', '#vung_doc', '.reading-content', '.nh-read__content', 'article', 'main'];
            for (var i = 0; i < selectors.length; i++) {
              var el = document.querySelector(selectors[i]);
              if (el && (el.innerText || '').trim().length > 120) {
                var t = (el.innerText || '').trim();
                return loc + '###' + title + '###' + t.slice(0, 180) + '|' + t.slice(-120) + '|' + t.length + visualSig;
              }
            }
            var bt = (document.body ? document.body.innerText : '').trim();
            return loc + '###' + title + '###' + bt.slice(0, 180) + '|' + bt.slice(-120) + '|' + bt.length + visualSig;
          } catch (e) {
            return '';
          }
        })();
    """.trimIndent()

    /**
     * Tiêm CSS triệt tiêu toàn bộ hiệu ứng chuyển cảnh / lật trang trong chế độ Quét siêu tốc.
     */
    val INJECT_TURBO_NO_ANIM_CSS_JS: String = """
        (function() {
          try {
            var id = 'bookflux-turbo-no-anim-style';
            var existing = document.getElementById(id);
            if (!existing) {
              var st = document.createElement('style');
              st.id = id;
              st.type = 'text/css';
              // Dùng 1ms thay vì none để các web đọc sách lật trang ngang vẫn nhận đủ sự kiện transitionend/animationend (không bị treo khóa lật trang sau 2-3 trang!)
              st.textContent = '* { transition-duration: 1ms !important; transition-delay: 0ms !important; animation-duration: 1ms !important; animation-delay: 0ms !important; scroll-behavior: auto !important; }';
              (document.head || document.documentElement || document.body).appendChild(st);
            }
            return 'OK';
          } catch (e) {
            return 'ERR';
          }
        })();
    """.trimIndent()

    /**
     * Gỡ bỏ CSS Quét siêu tốc khi dừng quét để trả lại trải nghiệm duyệt web bình thường.
     */
    val REMOVE_TURBO_NO_ANIM_CSS_JS: String = """
        (function() {
          try {
            var el = document.getElementById('bookflux-turbo-no-anim-style');
            if (el && el.parentNode) el.parentNode.removeChild(el);
            return 'OK';
          } catch (e) {
            return 'ERR';
          }
        })();
    """.trimIndent()

    /**
     * Nhảy tức thì xuống cuối trang (cả `window` lẫn khung cuộn nội bộ `overflow-y: auto/scroll`)
     * để làm lộ thanh/nút chuyển chương, nút Next, nút Trang ở chân trang.
     */
    val INSTANT_SCROLL_BOTTOM_JS: String = """
        (function() {
          try {
            var se = document.scrollingElement || document.documentElement || document.body;
            var docH = Math.max(
              se ? se.scrollHeight : 0,
              document.body ? document.body.scrollHeight : 0,
              document.documentElement ? document.documentElement.scrollHeight : 0
            );
            window.scrollTo(0, docH);
            if (se) se.scrollTop = docH;
            var boxes = document.querySelectorAll('main, article, div, section');
            var bestBox = null;
            var bestOverflow = 0;
            for (var i = 0; i < boxes.length; i++) {
              var el = boxes[i];
              var ov = el.scrollHeight - el.clientHeight;
              if (ov > 80 && el.clientHeight >= 180 && ov > bestOverflow) {
                var st = window.getComputedStyle(el);
                if (st && (st.overflowY === 'auto' || st.overflowY === 'scroll' || st.overflowY === 'overlay')) {
                  bestOverflow = ov;
                  bestBox = el;
                }
              }
            }
            if (bestBox) {
              bestBox.scrollTop = bestOverflow;
            }
            return 'OK';
          } catch (e) {
            return 'ERR';
          }
        })();
    """.trimIndent()

    /**
     * Vòng lặp kiểm tra DOM siêu nhẹ chạy mỗi 150ms (Smart DOM Polling):
     * Tính nhanh textHash (FNV-1a 32-bit), chữ đang hiển thị ngay trên khung nhìn (elementFromPoint)
     * và vị trí cuộn ngang/dọc + CSS transform của trình đọc lật trang ngang để phát hiện sang trang tức thì.
     */
    val SMART_DOM_TEXT_PROBE_JS: String = """
        (function() {
          try {
            var loc = window.location.href || '';
            var ready = document.readyState || '';
            var vw = window.innerWidth || 360;
            var vh = window.innerHeight || 640;
            var selectors = ['#chapter-c', '#chapter-content', '.chapter-c', '.chapter-content', '#vung_doc', '.reading-content', '.nh-read__content', '.chapter-body', 'article', 'main'];
            var txt = '';
            var mainEl = null;
            for (var i = 0; i < selectors.length; i++) {
              var el = document.querySelector(selectors[i]);
              if (el) {
                var t = (el.innerText || el.textContent || '').trim();
                if (t.length >= 80) {
                  txt = t;
                  mainEl = el;
                  break;
                }
              }
            }
            if (!txt && document.body) {
              txt = (document.body.innerText || document.body.textContent || '').trim();
            }
            var len = txt.length;
            var sx = Math.round(window.scrollX || window.pageXOffset || (document.documentElement ? document.documentElement.scrollLeft : 0) || 0);
            var sy = Math.round(window.scrollY || window.pageYOffset || (document.documentElement ? document.documentElement.scrollTop : 0) || 0);

            // Lấy mẫu nội dung, tọa độ khung nhìn & trạng thái dịch chuyển (scrollLeft / CSS transform của mọi phần tử tổ tiên)
            // để nhận ra ngay các trình đọc web lật trang ngang không đổi URL hay innerText toàn trang
            var vpSig = '';
            try {
              var ys = [0.30, 0.50, 0.70];
              for (var k = 0; k < ys.length; k++) {
                var vpEl = document.elementFromPoint(Math.round(vw * 0.50), Math.round(vh * ys[k]));
                if (vpEl) {
                  var vr = vpEl.getBoundingClientRect ? vpEl.getBoundingClientRect() : null;
                  var vLeft = vr ? Math.round(vr.left) : 0;
                  var vTop = vr ? Math.round(vr.top) : 0;
                  vpSig += '|' + (vpEl.innerText || vpEl.textContent || '').replace(/\s+/g, ' ').trim().slice(0, 64) + '@' + vLeft + ',' + vTop;
                  if (k === 1) {
                    var anc = vpEl;
                    for (var depth = 0; depth < 8 && anc && anc !== document.documentElement; depth++) {
                      var asl = Math.round(anc.scrollLeft || 0);
                      if (asl !== 0) vpSig += '|asl' + depth + '=' + asl;
                      var ast = window.getComputedStyle ? window.getComputedStyle(anc) : null;
                      if (ast && ast.transform && ast.transform !== 'none') {
                        vpSig += '|at' + depth + '=' + ast.transform;
                      }
                      anc = anc.parentElement;
                    }
                  }
                }
              }
              if (mainEl) {
                var mst = window.getComputedStyle ? window.getComputedStyle(mainEl) : null;
                vpSig += '|msl=' + Math.round(mainEl.scrollLeft || 0) + '|mt=' + (mst && mst.transform && mst.transform !== 'none' ? mst.transform : '');
              }
            } catch (e) {}

            var sample = len > 720
              ? (txt.slice(0, 320) + '|' + txt.slice(Math.floor(len / 2) - 80, Math.floor(len / 2) + 80) + '|' + txt.slice(-240))
              : txt;
            var hashInput = sample + '|sx=' + sx + '|sy=' + sy + vpSig;
            var hash = 2166136261;
            for (var j = 0; j < hashInput.length; j++) {
              hash ^= hashInput.charCodeAt(j);
              hash = Math.imul(hash, 16777619);
            }
            return JSON.stringify({
              url: loc,
              ready: ready !== 'loading',
              textHash: (hash >>> 0),
              textLen: len
            });
          } catch (e) {
            return JSON.stringify({ url: '', ready: false, textHash: 0, textLen: 0 });
          }
        })();
    """.trimIndent()

    val QUICK_PAGE_META_JS: String = """
        (function() {
          try {
            var bookTitle = '';
            var selectors = ['a.truyen-title', '.truyen-title', '.book-title', '.novel-title', '.story-title', 'h1'];
            for (var i = 0; i < selectors.length; i++) {
              var el = document.querySelector(selectors[i]);
              if (el) {
                var t = (el.innerText || el.textContent || '').trim();
                if (t.length >= 2 && t.length <= 120) {
                  bookTitle = t;
                  break;
                }
              }
            }
            return JSON.stringify({
              url: window.location.href || '',
              title: document.title || '',
              bookTitle: bookTitle || document.title || ''
            });
          } catch (e) {
            return JSON.stringify({ url: '', title: '', bookTitle: '' });
          }
        })();
    """.trimIndent()

    private fun jsQuote(value: String): String {
        val escaped = value
            .replace("\\", "\\\\")
            .replace("'", "\\'")
            .replace("\n", " ")
            .replace("\r", " ")
        return "'$escaped'"
    }

    /**
     * Phân tích phần tử DOM nằm tại tọa độ tương đối (relX, relY) khi người dùng chấm chọn điểm sang trang.
     * Tự leo lên phần tử cha có thể bấm được (<a>, <button>, [role="button"], [onclick], .btn) và tạo CSS selector bền vững.
     */
    fun inspectElementAtPointJs(relX: Float, relY: Float): String {
        val clampedX = relX.coerceIn(0f, 1f)
        val clampedY = relY.coerceIn(0f, 1f)
        return """
            (function() {
              try {
                var vw = window.innerWidth || 360;
                var vh = window.innerHeight || 640;
                var x = Math.round(vw * $clampedX);
                var y = Math.round(vh * $clampedY);

                function isClickable(el) {
                  if (!el || el.nodeType !== 1) return false;
                  var tag = (el.tagName || '').toLowerCase();
                  if (tag === 'a' || tag === 'button' || tag === 'input') return true;
                  if (el.getAttribute('role') === 'button' || el.getAttribute('onclick')) return true;
                  var cls = String(el.className || '').toLowerCase();
                  if (/(next|chap|page|btn|nav|forward|sau|tiep)/.test(cls)) return true;
                  try {
                    var st = window.getComputedStyle(el);
                    if (st && st.cursor === 'pointer') return true;
                  } catch (e) {}
                  return false;
                }

                var rawEl = null;
                if (typeof document.elementsFromPoint === 'function') {
                  var stack = document.elementsFromPoint(x, y) || [];
                  for (var i = 0; i < stack.length; i++) {
                    var cand = stack[i];
                    if (cand && cand.id !== 'wde-paper-backdrop' && cand.tagName !== 'HTML') {
                      rawEl = cand;
                      break;
                    }
                  }
                }
                if (!rawEl) rawEl = document.elementFromPoint(x, y);
                if (!rawEl) {
                  return JSON.stringify({ ok: false, relX: $clampedX, relY: $clampedY });
                }

                var target = rawEl;
                var cur = rawEl;
                for (var depth = 0; depth < 7 && cur && cur !== document.body; depth++) {
                  if (isClickable(cur)) {
                    target = cur;
                    var tTag = (cur.tagName || '').toLowerCase();
                    if (tTag === 'a' || tTag === 'button') break;
                  }
                  cur = cur.parentElement;
                }

                function escCss(s) {
                  if (typeof CSS !== 'undefined' && CSS.escape) return CSS.escape(s);
                  return String(s).replace(/([^\w-])/g, '\\$1');
                }

                function meaningfulClasses(el) {
                  var raw = (typeof el.className === 'string' ? el.className : '').trim();
                  if (!raw) return [];
                  return raw.split(/\s+/).filter(function(c) {
                    if (!c || c.length > 48) return false;
                    if (/^(active|hover|focus|disabled|visited|ng-|js-)/.test(c)) return false;
                    if (/^\d+$/.test(c)) return false;
                    return true;
                  }).slice(0, 3);
                }

                function buildSelector(el) {
                  if (!el || el.nodeType !== 1) return '';
                  var id = (el.id || '').trim();
                  if (id && !/^\d+$/.test(id) && !/chapter[-_]?\d+/i.test(id)) {
                    return '#' + escCss(id);
                  }
                  var parts = [];
                  var node = el;
                  for (var d = 0; d < 4 && node && node !== document.body; d++) {
                    var tag = (node.tagName || '').toLowerCase();
                    var nId = (node.id || '').trim();
                    if (nId && !/^\d+$/.test(nId) && !/chapter[-_]?\d+/i.test(nId)) {
                      parts.unshift('#' + escCss(nId));
                      break;
                    }
                    var classes = meaningfulClasses(node);
                    var seg = tag + (classes.length ? '.' + classes.map(escCss).join('.') : '');
                    if (d === 0 && node.getAttribute('rel')) {
                      seg += '[rel="' + node.getAttribute('rel').replace(/"/g, '') + '"]';
                    }
                    parts.unshift(seg);
                    if (classes.length >= 1 && d >= 1) break;
                    node = node.parentElement;
                  }
                  return parts.join(' > ');
                }

                var rect = target.getBoundingClientRect ? target.getBoundingClientRect() : null;
                var resolvedRelX = (rect && rect.width > 0 && vw > 0)
                  ? Math.max(0.02, Math.min(0.98, (rect.left + rect.width / 2) / vw))
                  : $clampedX;
                var resolvedRelY = (rect && rect.height > 0 && vh > 0)
                  ? Math.max(0.02, Math.min(0.98, (rect.top + rect.height / 2) / vh))
                  : $clampedY;

                var textLabel = (target.innerText || target.textContent || target.getAttribute('aria-label') || target.getAttribute('title') || '')
                  .replace(/\s+/g, ' ').trim().slice(0, 60);
                var href = '';
                if (target.tagName && target.tagName.toLowerCase() === 'a') {
                  href = target.href || target.getAttribute('href') || '';
                } else {
                  var innerA = target.querySelector && target.querySelector('a[href]');
                  if (innerA) href = innerA.href || innerA.getAttribute('href') || '';
                }

                return JSON.stringify({
                  ok: true,
                  selector: buildSelector(target),
                  id: (target.id || '').trim(),
                  tagName: (target.tagName || '').toLowerCase(),
                  className: meaningfulClasses(target).join(' '),
                  text: textLabel,
                  href: href,
                  relX: resolvedRelX,
                  relY: resolvedRelY
                });
              } catch (e) {
                return JSON.stringify({ ok: false, relX: $clampedX, relY: $clampedY, error: String(e) });
              }
            })();
        """.trimIndent()
    }

    /**
     * Tự tìm lại đúng nút sang trang mà người dùng đã đánh dấu cho trang web hiện tại
     * (khớp theo #id -> CSS selector -> tag+class+nhãn chữ -> nhãn chữ trên phần tử bấm được),
     * cuộn nút vào màn hình rồi kích hoạt click + trả về href và tọa độ dự phòng.
     */
    fun buildClickCustomNextTargetJs(target: WdeCustomNextTarget): String {
        val qSelector = jsQuote(target.cssSelector.trim())
        val qId = jsQuote(target.elementId.trim())
        val qTag = jsQuote(target.tagName.trim().lowercase())
        val qClass = jsQuote(target.className.trim())
        val qText = jsQuote(target.textLabel.trim())
        val targetRelX = target.relX.coerceIn(0f, 1f)
        val targetRelY = target.relY.coerceIn(0f, 1f)
        return """
            (function() {
              try {
                var savedSelector = $qSelector;
                var savedId = $qId;
                var savedTag = $qTag;
                var savedClass = $qClass;
                var savedText = $qText;
                var savedRelX = $targetRelX;
                var savedRelY = $targetRelY;

                function normText(s) {
                  return String(s || '').replace(/\s+/g, ' ').trim().toLowerCase();
                }

                function elLabel(el) {
                  if (!el) return '';
                  return normText(el.innerText || el.textContent || el.getAttribute('aria-label') || el.getAttribute('title') || '');
                }

                function isDisabled(el) {
                  if (!el) return true;
                  if (el.disabled === true) return true;
                  if (el.getAttribute('aria-disabled') === 'true') return true;
                  var cls = String(el.className || '').toLowerCase();
                  if (/(^|\s)(disabled|is-disabled|btn-disabled|no-next)(\s|$)/.test(cls)) return true;
                  var hrefAttr = (el.getAttribute('href') || '').trim().toLowerCase();
                  if (el.tagName && el.tagName.toLowerCase() === 'a' &&
                      (hrefAttr === '#' || hrefAttr === 'javascript:void(0)' || hrefAttr === 'javascript:;' || hrefAttr === '') &&
                      !el.getAttribute('onclick') && /(disabled)/.test(cls)) {
                    return true;
                  }
                  return false;
                }

                function isVisible(el) {
                  if (!el) return false;
                  try {
                    var st = window.getComputedStyle(el);
                    if (!st || st.display === 'none' || st.visibility === 'hidden' || parseFloat(st.opacity || '1') === 0) {
                      return false;
                    }
                  } catch (e) {}
                  return true;
                }

                var normSavedText = normText(savedText);
                var savedClasses = savedClass ? savedClass.split(/\s+/).filter(Boolean) : [];

                function pickBestCandidate(list) {
                  if (!list || !list.length) return null;
                  var best = null;
                  var bestScore = -9999;
                  var vw = window.innerWidth || 360;
                  for (var i = 0; i < list.length; i++) {
                    var el = list[i];
                    if (!isVisible(el)) continue;
                    var score = 0;
                    var txt = elLabel(el);
                    if (normSavedText) {
                      if (txt === normSavedText) score += 100;
                      else if (txt && (txt.indexOf(normSavedText) >= 0 || normSavedText.indexOf(txt) >= 0)) score += 60;
                      else score -= 30;
                    }
                    if (savedTag && (el.tagName || '').toLowerCase() === savedTag) score += 15;
                    var clsStr = String(el.className || '');
                    for (var c = 0; c < savedClasses.length; c++) {
                      if (clsStr.indexOf(savedClasses[c]) >= 0) score += 12;
                    }
                    try {
                      var r = el.getBoundingClientRect();
                      if (r && r.width > 0 && vw > 0) {
                        var cx = (r.left + r.width / 2) / vw;
                        score -= Math.abs(cx - savedRelX) * 20;
                      }
                    } catch (e) {}
                    if (isDisabled(el)) score -= 50;
                    if (score > bestScore) {
                      bestScore = score;
                      best = el;
                    }
                  }
                  return best;
                }

                var found = null;

                // 1. Exact ID match
                if (savedId) {
                  var byId = document.getElementById(savedId);
                  if (byId && isVisible(byId)) {
                    found = byId;
                  }
                }

                // 2. Saved CSS selector match
                if (!found && savedSelector) {
                  try {
                    var matched = document.querySelectorAll(savedSelector);
                    if (matched && matched.length > 0) {
                      found = pickBestCandidate(matched);
                    }
                  } catch (e) {}
                }

                // 3. Tag + Class + Text match
                if (!found && savedClasses.length > 0) {
                  try {
                    var classSel = (savedTag || '') + '.' + savedClasses.map(function(c) {
                      return (typeof CSS !== 'undefined' && CSS.escape) ? CSS.escape(c) : c;
                    }).join('.');
                    var byCls = document.querySelectorAll(classSel);
                    if (byCls && byCls.length > 0) {
                      found = pickBestCandidate(byCls);
                    }
                  } catch (e) {}
                }

                // 4. Exact/fuzzy text label match on clickable elements
                if (!found && normSavedText) {
                  var clickables = document.querySelectorAll('a, button, [role="button"], [onclick], .btn, input[type="button"], input[type="submit"]');
                  var textMatches = [];
                  for (var j = 0; j < clickables.length; j++) {
                    var ce = clickables[j];
                    var t = elLabel(ce);
                    if (t && (t === normSavedText || (normSavedText.length >= 3 && t.indexOf(normSavedText) >= 0))) {
                      textMatches.push(ce);
                    }
                  }
                  if (textMatches.length > 0) {
                    found = pickBestCandidate(textMatches);
                  }
                }

                if (!found) {
                  return JSON.stringify({ status: 'NOT_FOUND' });
                }

                if (isDisabled(found)) {
                  return JSON.stringify({ status: 'DISABLED' });
                }

                try {
                  found.scrollIntoView({ block: 'center', behavior: 'instant' });
                } catch (e) {}

                var rect = found.getBoundingClientRect ? found.getBoundingClientRect() : null;
                var vw = window.innerWidth || 360;
                var vh = window.innerHeight || 640;
                var rectRelX = (rect && rect.width > 0 && vw > 0)
                  ? Math.max(0.02, Math.min(0.98, (rect.left + rect.width / 2) / vw))
                  : savedRelX;
                var rectRelY = (rect && rect.height > 0 && vh > 0)
                  ? Math.max(0.02, Math.min(0.98, (rect.top + rect.height / 2) / vh))
                  : savedRelY;

                var href = '';
                if (found.tagName && found.tagName.toLowerCase() === 'a') {
                  href = found.href || '';
                } else {
                  var childA = found.querySelector && found.querySelector('a[href]');
                  if (childA) href = childA.href || '';
                }
                if (href && (href.indexOf('javascript:') === 0 || href === window.location.href || href === window.location.href + '#')) {
                  href = '';
                }

                var cx = Math.round(vw * rectRelX);
                var cy = Math.round(vh * rectRelY);
                var opts = { bubbles: true, cancelable: true, view: window, clientX: cx, clientY: cy, button: 0 };
                try { found.dispatchEvent(new PointerEvent('pointerdown', opts)); } catch (e) {}
                try { found.dispatchEvent(new MouseEvent('mousedown', opts)); } catch (e) {}
                try { found.dispatchEvent(new PointerEvent('pointerup', opts)); } catch (e) {}
                try { found.dispatchEvent(new MouseEvent('mouseup', opts)); } catch (e) {}
                try { found.click(); } catch (e) {
                  try { found.dispatchEvent(new MouseEvent('click', opts)); } catch (e2) {}
                }

                return JSON.stringify({
                  status: 'CLICKED',
                  href: href,
                  rectRelX: rectRelX,
                  rectRelY: rectRelY
                });
              } catch (e) {
                return JSON.stringify({ status: 'ERROR', error: String(e) });
              }
            })();
        """.trimIndent()
    }

    /**
     * Gửi ĐÚNG 1 nhịp chạm tổng hợp JS sạch vào tọa độ tương đối (relX, relY)
     * (không bắn trùng lặp nhiều TouchEvent + MouseEvent + click gây nhảy trang lung tung).
     */
    fun tapAtPointJs(relX: Float, relY: Float): String {
        val cx = relX.coerceIn(0.02f, 0.98f)
        val cy = relY.coerceIn(0.02f, 0.98f)
        return """
            (function() {
              try {
                var vw = window.innerWidth || 360;
                var vh = window.innerHeight || 640;
                var x = Math.round(vw * $cx);
                var y = Math.round(vh * $cy);
                var target = document.elementFromPoint(x, y) || document.body;
                if (!target) return 'NO_TARGET';
                var opts = { bubbles: true, cancelable: true, view: window, clientX: x, clientY: y, pageX: x + (window.scrollX || 0), pageY: y + (window.scrollY || 0), screenX: x, screenY: y, button: 0 };
                try { target.dispatchEvent(new PointerEvent('pointerdown', opts)); } catch (e) {}
                try { target.dispatchEvent(new PointerEvent('pointerup', opts)); } catch (e) {}
                try { target.dispatchEvent(new MouseEvent('click', opts)); } catch (e) {
                  try { target.click(); } catch (e2) {}
                }
                return 'TAPPED_POINT';
              } catch (e) {
                return 'ERROR';
              }
            })();
        """.trimIndent()
    }

    /**
     * Chế độ 2 (cuộn dọc): Cuộn mượt xuống đáy khung đọc thực tế (tự dò `window` hoặc thẻ `div` có `overflow-y: auto/scroll`).
     */
    val SMOOTH_SCROLL_TO_BOTTOM_JS: String = """
        (function() {
          try {
            var se = document.scrollingElement || document.documentElement || document.body;
            var docH = Math.max(
              se ? se.scrollHeight : 0,
              document.body ? document.body.scrollHeight : 0,
              document.documentElement ? document.documentElement.scrollHeight : 0
            );
            try {
              window.scrollTo({ top: docH, behavior: 'smooth' });
            } catch (e1) {
              window.scrollTo(0, docH);
            }
            var boxes = document.querySelectorAll('main, article, div, section');
            var bestBox = null;
            var bestOverflow = 0;
            for (var i = 0; i < boxes.length; i++) {
              var el = boxes[i];
              var ov = el.scrollHeight - el.clientHeight;
              if (ov > 80 && el.clientHeight >= 180 && ov > bestOverflow) {
                var st = window.getComputedStyle(el);
                if (st && (st.overflowY === 'auto' || st.overflowY === 'scroll' || st.overflowY === 'overlay')) {
                  bestOverflow = ov;
                  bestBox = el;
                }
              }
            }
            if (bestBox) {
              try {
                bestBox.scrollTo({ top: bestOverflow, behavior: 'smooth' });
              } catch (e2) {
                bestBox.scrollTop = bestOverflow;
              }
            }
            return JSON.stringify({ scrolled: true, hasInnerBox: !!bestBox, docH: docH });
          } catch (e) {
            return JSON.stringify({ scrolled: false, error: String(e) });
          }
        })();
    """.trimIndent()

    /**
     * Chế độ 2 (cuộn dọc + đọc OCR từng màn hình): Cuộn xuống đúng ~80% chiều cao khung nhìn
     * trên khung cuộn thực tế (`window` hoặc `div overflow-y: auto/scroll`) để OCR quét tiếp phần dưới
     * mà không bỏ sót dòng chữ nào trước khi tới đáy bấm nút chuyển chương.
     */
    val SCROLL_ONE_VIEWPORT_DOWN_JS: String = """
        (function() {
          try {
            var boxes = document.querySelectorAll('main, article, div, section');
            var bestBox = null;
            var bestOverflow = 0;
            for (var i = 0; i < boxes.length; i++) {
              var el = boxes[i];
              var ov = el.scrollHeight - el.clientHeight;
              if (ov > 120 && el.clientHeight >= 220 && ov > bestOverflow) {
                var st = window.getComputedStyle(el);
                if (st && (st.overflowY === 'auto' || st.overflowY === 'scroll' || st.overflowY === 'overlay')) {
                  bestOverflow = ov;
                  bestBox = el;
                }
              }
            }
            if (bestBox) {
              var beforeBox = bestBox.scrollTop || 0;
              var maxBox = Math.max(0, bestBox.scrollHeight - bestBox.clientHeight);
              var stepBox = Math.max(180, Math.round(bestBox.clientHeight * 0.80));
              if (maxBox - beforeBox <= 24) {
                return JSON.stringify({ scrolled: false, atBottom: true, deltaPx: 0 });
              }
              var nextBox = Math.min(maxBox, beforeBox + stepBox);
              bestBox.scrollTop = nextBox;
              var actualBoxDelta = (bestBox.scrollTop || 0) - beforeBox;
              return JSON.stringify({
                scrolled: actualBoxDelta >= 32,
                atBottom: (maxBox - (bestBox.scrollTop || 0)) <= 24,
                deltaPx: Math.round(actualBoxDelta)
              });
            }

            var se = document.scrollingElement || document.documentElement || document.body;
            var viewH = window.innerHeight || (se ? se.clientHeight : 0) || 640;
            var docH = Math.max(
              se ? se.scrollHeight : 0,
              document.body ? document.body.scrollHeight : 0,
              document.documentElement ? document.documentElement.scrollHeight : 0
            );
            var beforeY = window.scrollY || (se ? se.scrollTop : 0) || 0;
            var maxY = Math.max(0, docH - viewH);
            if (maxY - beforeY <= 24) {
              return JSON.stringify({ scrolled: false, atBottom: true, deltaPx: 0 });
            }
            var stepY = Math.max(180, Math.round(viewH * 0.80));
            var targetY = Math.min(maxY, beforeY + stepY);
            window.scrollTo(0, targetY);
            var afterY = window.scrollY || (se ? se.scrollTop : 0) || 0;
            var actualDelta = afterY - beforeY;
            return JSON.stringify({
              scrolled: actualDelta >= 32,
              atBottom: (maxY - afterY) <= 24,
              deltaPx: Math.round(actualDelta)
            });
          } catch (e) {
            return JSON.stringify({ scrolled: false, atBottom: true, deltaPx: 0, error: String(e) });
          }
        })();
    """.trimIndent()

    /**
     * Chế độ 2 (cuộn dọc): Tìm và bấm nút chuyển chương ở cuối trang theo đúng thứ tự ưu tiên:
     * (b) Link có số chương kế tiếp `Chương N + 1` hoặc số chương lớn nhất ở cuối trang,
     * (c) Từ khóa chuyển chương ("Chương sau", "Chương tiếp", "Tiếp theo", "Next", "»", "→") nằm gần đáy trang nhất.
     * Cuộn nút vào giữa màn hình rồi kích hoạt click an toàn.
     * (Mức ưu tiên (a) nút người dùng khóa thủ công được chạy trước bằng `buildClickCustomNextTargetJs`).
     */
    val FIND_AND_CLICK_BOTTOM_NEXT_CHAPTER_JS: String = """
        (function() {
          try {
            var curUrl = window.location.href || '';
            var curOrigin = '';
            try { curOrigin = new URL(curUrl).origin; } catch (e) {}

            function norm(s) {
              return String(s || '').replace(/\s+/g, ' ').trim();
            }
            function normLower(s) {
              return norm(s).toLowerCase();
            }
            function isVisible(el) {
              if (!el || el.nodeType !== 1) return false;
              try {
                var st = window.getComputedStyle(el);
                if (!st || st.display === 'none' || st.visibility === 'hidden' || parseFloat(st.opacity || '1') === 0) return false;
                var r = el.getBoundingClientRect();
                if (!r || r.width < 12 || r.height < 12) return false;
              } catch (e) {}
              return true;
            }
            function isDisabled(el) {
              if (!el) return true;
              if (el.disabled === true || el.getAttribute('aria-disabled') === 'true') return true;
              var cls = normLower(el.className || '');
              if (/(^|\s)(disabled|is-disabled|btn-disabled|no-next)(\s|$)/.test(cls)) return true;
              return false;
            }
            function extractChapterNum(str) {
              if (!str) return -1;
              var m = str.match(/(?:chương|chuong|chapter|chap|hồi|hoi|tập|tap|quyển|quyen|c)\s*[:.#\-_]?\s*(\d{1,5})/i);
              if (m && m[1]) return parseInt(m[1], 10);
              return -1;
            }

            // Suy đoán số chương hiện tại N từ tiêu đề / H1 / URL
            var currentChapNum = -1;
            var h1 = document.querySelector('h1, .chapter-title, .chap-title, #chapter-title');
            if (h1) currentChapNum = extractChapterNum(h1.innerText || h1.textContent || '');
            if (currentChapNum < 0) currentChapNum = extractChapterNum(document.title || '');
            if (currentChapNum < 0) currentChapNum = extractChapterNum(curUrl);

            var scrollY = window.scrollY || (document.scrollingElement ? document.scrollingElement.scrollTop : 0) || 0;
            var docH = Math.max(
              document.body ? document.body.scrollHeight : 0,
              document.documentElement ? document.documentElement.scrollHeight : 0,
              window.innerHeight || 640
            );

            var candidates = document.querySelectorAll('a, button, [role="button"], [onclick], .btn');
            var prevNoiseRegex = /(chương trước|chuong truoc|trang trước|trang truoc|prev|previous|trở lại|tro lai|quay lại|quay lai|«|←|mục lục|muc luc|danh sách|danh sach|bình luận|comment|đăng nhập|login)/i;
            var explicitNextTextRegex = /(chương\s*sau|chuong\s*sau|chương\s*tiếp(?:\s*theo)?|chuong\s*tiep(?:\s*theo)?|chương\s*kế(?:\s*tiếp)?|chuong\s*ke(?:\s*tiep)?|tiếp\s*theo|tiep\s*theo|trang\s*sau|trang\s*tiếp|trang\s*tiep|next\s*chapter|next\s*page|\bnext\b|chap\s*sau|chap\s*tiếp|chap\s*tiep|tập\s*sau|tập\s*tiếp|phần\s*sau|phần\s*tiếp)/i;

            function isInsideExcludedChrome(el) {
              if (!el || !el.closest) return false;
              return !!el.closest('header, nav, aside, [role="banner"], [role="navigation"], [role="complementary"]');
            }

            function isBlockedIconOnlyButton(el, visibleTxt, chapNumInText) {
              var hasIcon = !!(el && el.querySelector && el.querySelector('svg, img'));
              var hasExplicitWord = explicitNextTextRegex.test(visibleTxt) || chapNumInText > 0;
              if (hasIcon && !hasExplicitWord) return true;
              if (!hasExplicitWord) return true;
              return false;
            }

            var bestChapExact = null;
            var bestChapExactY = -1;
            var bestChapMax = null;
            var bestChapMaxNum = -1;
            var bestChapMaxY = -1;
            var bestKeyword = null;
            var bestKeywordY = -1;

            for (var i = 0; i < candidates.length; i++) {
              var el = candidates[i];
              if (!isVisible(el) || isDisabled(el)) continue;
              // Chặn tuyệt đối các phần tử nằm trong <header>, <nav>, <aside>
              if (isInsideExcludedChrome(el)) continue;

              // Chỉ lấy chữ hiển thị thực sự (KHÔNG dùng aria-label/title để tránh bấm nhầm nút icon <svg>/<img>)
              var rawLabel = norm(el.innerText || el.textContent || '');
              if (!rawLabel || rawLabel.length > 64) continue;
              if (prevNoiseRegex.test(rawLabel)) continue;

              var textChapNum = extractChapterNum(rawLabel);
              // Loại bỏ hoàn toàn nút chỉ chứa icon <svg>/<img> hoặc không có chữ chuyển chương / Chương N+1
              if (isBlockedIconOnlyButton(el, rawLabel, textChapNum)) continue;

              var href = '';
              if (el.tagName && el.tagName.toLowerCase() === 'a') {
                href = el.href || '';
              } else {
                var innerA = el.querySelector && el.querySelector('a[href]');
                if (innerA) href = innerA.href || '';
              }
              if (href && curOrigin) {
                try {
                  if (new URL(href).origin !== curOrigin) continue;
                } catch (eU) {}
              }
              if (href && (href === curUrl || href === curUrl + '#')) continue;

              var rect = el.getBoundingClientRect();
              var absY = rect.top + scrollY;
              // Ưu tiên các nút nằm nửa dưới / gần đáy trang đọc
              var nearBottom = absY >= docH * 0.45 || rect.top >= (window.innerHeight || 640) * 0.35;

              // (b) Kiểm tra link có số chương kế tiếp Chương N+1 hoặc số chương lớn nhất ở cuối trang
              var num = textChapNum;
              if (num < 0 && href && explicitNextTextRegex.test(rawLabel)) num = extractChapterNum(href);
              if (num > 0 && nearBottom) {
                if (currentChapNum > 0 && num === currentChapNum + 1) {
                  if (absY >= bestChapExactY) {
                    bestChapExactY = absY;
                    bestChapExact = el;
                  }
                } else if (currentChapNum < 0 || num > currentChapNum) {
                  if (num > bestChapMaxNum || (num === bestChapMaxNum && absY > bestChapMaxY)) {
                    bestChapMaxNum = num;
                    bestChapMaxY = absY;
                    bestChapMax = el;
                  }
                }
              }

              // (c) Kiểm tra từ khóa chuyển chương rõ ràng nằm gần đáy trang nhất
              if (explicitNextTextRegex.test(rawLabel)) {
                if (absY >= bestKeywordY) {
                  bestKeywordY = absY;
                  bestKeyword = el;
                }
              }
            }

            var chosen = bestChapExact || bestKeyword || bestChapMax;
            var strategy = bestChapExact ? 'CHAPTER_N_PLUS_1' : (bestKeyword ? 'KEYWORD_BOTTOM' : (bestChapMax ? 'CHAPTER_MAX_BOTTOM' : 'NONE'));
            // Nếu có số chương lớn nhất ở cuối trang và không có N+1, vẫn ưu tiên theo đúng thứ tự (b) trước (c)
            if (!bestChapExact && bestChapMax) {
              chosen = bestChapMax;
              strategy = 'CHAPTER_MAX_BOTTOM';
            }
            if (!chosen && bestKeyword) {
              chosen = bestKeyword;
              strategy = 'KEYWORD_BOTTOM';
            }

            if (!chosen) {
              return JSON.stringify({ status: 'NOT_FOUND', strategy: 'NONE' });
            }

            try {
              chosen.scrollIntoView({ behavior: 'smooth', block: 'center', inline: 'center' });
            } catch (eSc) {
              try { chosen.scrollIntoView(true); } catch (eSc2) {}
            }

            var cRect = chosen.getBoundingClientRect ? chosen.getBoundingClientRect() : null;
            var cx = cRect ? Math.round(cRect.left + cRect.width / 2) : Math.round((window.innerWidth || 360) * 0.5);
            var cy = cRect ? Math.round(cRect.top + cRect.height / 2) : Math.round((window.innerHeight || 640) * 0.5);
            var opts = { bubbles: true, cancelable: true, view: window, clientX: cx, clientY: cy, button: 0 };
            try { chosen.focus({ preventScroll: true }); } catch (eF) {}
            try { chosen.dispatchEvent(new PointerEvent('pointerdown', opts)); } catch (e1) {}
            try { chosen.dispatchEvent(new PointerEvent('pointerup', opts)); } catch (e2) {}
            try { chosen.click(); } catch (e3) {
              try { chosen.dispatchEvent(new MouseEvent('click', opts)); } catch (e4) {}
            }

            var chosenHref = '';
            if (chosen.tagName && chosen.tagName.toLowerCase() === 'a') chosenHref = chosen.href || '';
            return JSON.stringify({
              status: 'CLICKED',
              strategy: strategy,
              label: norm(chosen.innerText || chosen.textContent || ''),
              href: chosenHref
            });
          } catch (e) {
            return JSON.stringify({ status: 'ERROR', error: String(e) });
          }
        })();
    """.trimIndent()

    /**
     * Dự phòng trích xuất văn bản đang hiển thị trong khung nhìn (viewport) — ưu tiên thẻ <iframe> đang hiển thị
     * mới nhất (nếu cùng nguồn) rồi mới tới DOM trang chính.
     */
    val EXTRACT_VISIBLE_VIEWPORT_TEXT_JS: String = """
        (function() {
          try {
            if (window.__wdeRebindIframeFn) {
              try { window.__wdeRebindIframeFn(); } catch (e0) {}
            }
            var targetDoc = document;
            var targetWin = window;
            if (window.__wdeActiveIframe && window.__wdeActiveIframe.isConnected && window.__wdeActiveDoc && window.__wdeActiveWin) {
              try {
                var testBody = window.__wdeActiveDoc.body;
                if (testBody && (testBody.innerText || '').trim().length >= 20) {
                  targetDoc = window.__wdeActiveDoc;
                  targetWin = window.__wdeActiveWin;
                }
              } catch (eIf) {}
            }
            var vh = targetWin.innerHeight || window.innerHeight || 640;
            var topCut = vh * 0.08;
            var botCut = vh * 0.92;
            var selectors = ['#chapter-c p', '#chapter-content p', '.chapter-c p', '.chapter-content p', '.reading-content p', 'article p', 'main p', 'p'];
            var lines = [];
            var seen = {};
            for (var s = 0; s < selectors.length; s++) {
              var nodes = targetDoc.querySelectorAll(selectors[s]);
              for (var i = 0; i < nodes.length; i++) {
                var n = nodes[i];
                var r = n.getBoundingClientRect ? n.getBoundingClientRect() : null;
                if (!r || r.bottom < topCut || r.top > botCut || r.height < 6) continue;
                var txt = (n.innerText || n.textContent || '').replace(/\s+/g, ' ').trim();
                if (txt.length >= 4 && !seen[txt]) {
                  seen[txt] = true;
                  lines.push(txt);
                }
              }
              if (lines.length >= 2) break;
            }
            if (!lines.length && targetDoc.body) {
              var raw = (targetDoc.body.innerText || '').replace(/\s+/g, ' ').trim();
              if (raw.length > 0) lines.push(raw.slice(0, 1200));
            }
            return lines.join('\n');
          } catch (e) {
            return '';
          }
        })();
    """.trimIndent()
}
