package com.example.wde

/**
 * Bộ JavaScript thời gian thực cho trình duyệt web WDE (PHẦN 7):
 * 1. `INSTALL_REALTIME_OBSERVER_JS`:
 *    - Theo dõi `MutationObserver` (debounce) và bắt `history.pushState` / `replaceState` / `popstate`
 *      để tự động nhận diện cả trang tải chậm (AJAX/SPA) hoặc chuyển trang không reload.
 *    - Theo dõi vị trí cuộn của người dùng cho chế độ "Tự sang chương": khi bật và người dùng
 *      cuộn cách đáy nội dung dưới 60px rồi dừng 1.5 giây, gọi về Kotlin để tự chuyển sang chương tiếp theo.
 * 2. `DETECT_STORY_AND_CHAPTERS_JS`:
 *    - Ở trang Mục lục: trích xuất Tên truyện (`h1`, `og:title`), Tác giả, Thể loại, Ảnh bìa (`og:image`) & toàn bộ link chương.
 *    - Ở trang Đọc chương: nhận diện nội dung chính, link mục lục gốc & chuỗi nút "Chương sau" / "Chương trước".
 * 3. `CLICK_TOOLBAR_NEXT_CHAPTER_JS` & `CLICK_TOOLBAR_PREV_CHAPTER_JS`:
 *    - Bắt chính xác `a[rel="next"]`, `#next_chap`, `.btn-next`, nút chứa "Chương sau", "Chương tiếp", "Next", "»".
 */
object WdeRealtimeDetectorJs {

    const val INSTALL_REALTIME_OBSERVER_JS: String = """
        (function() {
          try {
            if (window.__wdeRealtimeInstalled) {
              return 'ALREADY_INSTALLED';
            }
            window.__wdeRealtimeInstalled = true;
            window.__wdeAutoNextEnabled = !!window.__wdeAutoNextEnabled;
            window.__wdeAutoNextFiredUrl = '';
            window.__wdeAutoNextTimer = null;
            window.__wdeMutTimer = null;
            window.__wdeLastNotifiedUrl = window.location.href || '';

            function notifyDomChanged(reason) {
              try {
                if (window.__wdeMutTimer) clearTimeout(window.__wdeMutTimer);
                window.__wdeMutTimer = setTimeout(function() {
                  try {
                    if (window.BookFluxTextBridge && typeof window.BookFluxTextBridge.onDomMutated === 'function') {
                      window.BookFluxTextBridge.onDomMutated(window.location.href || '');
                    }
                  } catch (e) {}
                }, reason === 'history' ? 280 : 520);
              } catch (e) {}
            }

            // 1. Bắt history.pushState / replaceState / popstate / hashchange (SPA không reload)
            var origPush = history.pushState;
            if (typeof origPush === 'function') {
              history.pushState = function() {
                var ret = origPush.apply(this, arguments);
                window.__wdeAutoNextFiredUrl = '';
                notifyDomChanged('history');
                return ret;
              };
            }
            var origReplace = history.replaceState;
            if (typeof origReplace === 'function') {
              history.replaceState = function() {
                var ret = origReplace.apply(this, arguments);
                notifyDomChanged('history');
                return ret;
              };
            }
            window.addEventListener('popstate', function() {
              window.__wdeAutoNextFiredUrl = '';
              notifyDomChanged('history');
            }, true);
            window.addEventListener('hashchange', function() {
              notifyDomChanged('history');
            }, true);

            // 2. MutationObserver theo dõi DOM tải chậm / chèn danh sách chương động
            if (typeof MutationObserver !== 'undefined' && document.body) {
              var obs = new MutationObserver(function(mutations) {
                var significant = false;
                for (var i = 0; i < mutations.length; i++) {
                  var m = mutations[i];
                  if (m.addedNodes && m.addedNodes.length > 0) {
                    for (var j = 0; j < m.addedNodes.length; j++) {
                      var nd = m.addedNodes[j];
                      if (nd && nd.nodeType === 1 && nd.id !== 'wde-paper-backdrop' && nd.id !== 'wde-web-reader-style' && nd.id !== 'wde-normal-browse-scale') {
                        significant = true;
                        break;
                      }
                    }
                  }
                  if (significant) break;
                }
                if (significant) {
                  notifyDomChanged('mutation');
                }
              });
              obs.observe(document.body, { childList: true, subtree: true });
            }

            // 3. Chế độ "Tự sang chương": cuộn cách đáy nội dung < 60px và dừng 1.5 giây
            function getRemainingBottomPx() {
              var se = document.scrollingElement || document.documentElement || document.body;
              var scrollH = Math.max(
                se ? se.scrollHeight : 0,
                document.body ? document.body.scrollHeight : 0,
                document.documentElement ? document.documentElement.scrollHeight : 0
              );
              var clientH = window.innerHeight || (se ? se.clientHeight : 640);
              var scrollTop = window.pageYOffset || (se ? se.scrollTop : 0) || 0;
              if (scrollH > clientH + 100) {
                return { remaining: scrollH - (scrollTop + clientH), scrollable: true };
              }
              // Kiểm tra vùng cuộn nội bộ nếu web đặt thanh cuộn trong <div>/<main>
              var boxes = document.querySelectorAll('main, article, div, section');
              for (var b = 0; b < boxes.length; b++) {
                var el = boxes[b];
                var ov = el.scrollHeight - el.clientHeight;
                if (ov > 120) {
                  var st = window.getComputedStyle(el);
                  if (st && (st.overflowY === 'auto' || st.overflowY === 'scroll')) {
                    return { remaining: el.scrollHeight - (el.scrollTop + el.clientHeight), scrollable: true };
                  }
                }
              }
              return { remaining: 9999, scrollable: false };
            }

            function scheduleAutoNextCheck() {
              if (window.__wdeAutoNextTimer) {
                clearTimeout(window.__wdeAutoNextTimer);
                window.__wdeAutoNextTimer = null;
              }
              if (!window.__wdeAutoNextEnabled) return;
              var curUrl = window.location.href || '';
              if (window.__wdeAutoNextFiredUrl === curUrl) return;
              var info = getRemainingBottomPx();
              if (!info.scrollable) return;
              if (info.remaining <= 60) {
                window.__wdeAutoNextTimer = setTimeout(function() {
                  if (!window.__wdeAutoNextEnabled) return;
                  var checkNow = getRemainingBottomPx();
                  var nowUrl = window.location.href || '';
                  if (checkNow.scrollable && checkNow.remaining <= 60 && window.__wdeAutoNextFiredUrl !== nowUrl) {
                    window.__wdeAutoNextFiredUrl = nowUrl;
                    try {
                      if (window.BookFluxTextBridge && typeof window.BookFluxTextBridge.onAutoNextBottomReached === 'function') {
                        window.BookFluxTextBridge.onAutoNextBottomReached(nowUrl);
                      }
                    } catch (e) {}
                  }
                }, 1500);
              }
            }

            window.addEventListener('scroll', scheduleAutoNextCheck, { passive: true, capture: true });
            window.addEventListener('touchend', scheduleAutoNextCheck, { passive: true, capture: true });

            return 'INSTALLED';
          } catch (e) {
            return 'ERR:' + String(e);
          }
        })();
    """

    fun setAutoNextEnabledJs(enabled: Boolean): String = """
        (function() {
          window.__wdeAutoNextEnabled = ${if (enabled) "true" else "false"};
          window.__wdeAutoNextFiredUrl = '';
          if (!window.__wdeAutoNextEnabled && window.__wdeAutoNextTimer) {
            clearTimeout(window.__wdeAutoNextTimer);
            window.__wdeAutoNextTimer = null;
          }
          return window.__wdeAutoNextEnabled ? 'ON' : 'OFF';
        })();
    """.trimIndent()

    const val DETECT_STORY_AND_CHAPTERS_JS: String = """
        (function() {
          try {
            var doc = document;
            var curUrl = window.location.href || '';
            if (!doc.body || !/^https?:\/\//i.test(curUrl)) {
              return JSON.stringify({ pageType: 'UNKNOWN', pageUrl: curUrl });
            }
            var curHost = '';
            try { curHost = (new URL(curUrl)).hostname.toLowerCase(); } catch (e) {}
            var curNorm = curUrl.split('#')[0].replace(/\/+$/, '').toLowerCase();

            // Không báo phát hiện trên trang tìm kiếm thuần (Google, Bing, DuckDuckGo)
            if (/^(www\.)?(google|bing|duckduckgo|yahoo)\./i.test(curHost)) {
              return JSON.stringify({ pageType: 'UNKNOWN', pageUrl: curUrl });
            }

            function isVisible(el) {
              if (!el) return false;
              if (el.id === 'wde-paper-backdrop' || el.id === 'wde-web-reader-style' || el.id === 'wde-normal-browse-scale') return false;
              try {
                var st = window.getComputedStyle(el);
                if (!st || st.display === 'none' || st.visibility === 'hidden' || parseFloat(st.opacity || '1') < 0.08) return false;
                var r = el.getBoundingClientRect();
                return r.width >= 2 && r.height >= 2;
              } catch (e) {
                return true;
              }
            }

            function resolveSameHostUrl(raw) {
              if (!raw) return '';
              raw = String(raw).trim();
              if (!raw || raw === '#' || /^javascript:/i.test(raw) || /^mailto:/i.test(raw)) return '';
              try {
                var resolved = new URL(raw, curUrl).href;
                var h = (new URL(resolved)).hostname.toLowerCase();
                if (curHost && h !== curHost) return '';
                return resolved;
              } catch (e) {
                return '';
              }
            }

            function resolveAnyHttpUrl(raw) {
              if (!raw) return '';
              raw = String(raw).trim();
              if (!raw || /^data:/i.test(raw)) return '';
              try {
                var resolved = new URL(raw, curUrl).href;
                return /^https?:\/\//i.test(resolved) ? resolved : '';
              } catch (e) {
                return '';
              }
            }

            function isDisabled(el) {
              if (!el) return true;
              if (el.disabled === true || el.getAttribute('aria-disabled') === 'true') return true;
              var cls = String(el.className || '').toLowerCase();
              if (/\b(disabled|btn-disabled|is-disabled|inactive|no-next|no-prev)\b/.test(cls)) return true;
              var pCls = el.parentElement ? String(el.parentElement.className || '').toLowerCase() : '';
              if (/\bdisabled\b/.test(pCls)) return true;
              return false;
            }

            // 1. Trích xuất Tên truyện (h1, og:title, .truyen-title, breadcrumb)
            var bookTitle = '';
            var ogTitleEl = doc.querySelector('meta[property="og:title"]');
            var ogTitle = ogTitleEl ? (ogTitleEl.getAttribute('content') || '').trim() : '';
            var titleSelectors = [
              'a.truyen-title', '.truyen-title', '.book-title', '.novel-title', '.story-title',
              'h1.title', 'h1[itemprop="name"]', '.info-holder h1', '.book-info h1', 'h1'
            ];
            for (var ts = 0; ts < titleSelectors.length; ts++) {
              var tEl = doc.querySelector(titleSelectors[ts]);
              if (tEl && isVisible(tEl)) {
                var tTxt = (tEl.innerText || tEl.textContent || '').replace(/\s+/g, ' ').trim();
                if (tTxt.length >= 2 && tTxt.length <= 130) {
                  bookTitle = tTxt;
                  break;
                }
              }
            }
            if (!bookTitle && ogTitle.length >= 2) bookTitle = ogTitle;
            if (!bookTitle) bookTitle = (doc.title || '').trim();

            // 2. Trích xuất Tác giả
            var author = '';
            var authorSelectors = [
              'meta[name="author"]', 'meta[property="book:author"]',
              'a[itemprop="author"]', '[itemprop="author"]',
              'a[href*="tac-gia"]', 'a[href*="/author/"]', '.author a', '.author', '.book-author'
            ];
            for (var as = 0; as < authorSelectors.length; as++) {
              var aEl = doc.querySelector(authorSelectors[as]);
              if (aEl) {
                var aTxt = (aEl.getAttribute('content') || aEl.innerText || aEl.textContent || '')
                  .replace(/^tác\s*giả\s*[:：]\s*/i, '').replace(/\s+/g, ' ').trim();
                if (aTxt.length >= 2 && aTxt.length <= 80) {
                  author = aTxt;
                  break;
                }
              }
            }

            // 3. Trích xuất Thể loại
            var genres = [];
            var genreNodes = doc.querySelectorAll('[itemprop="genre"], a[href*="the-loai"], .categories a, .genre a');
            for (var gi = 0; gi < genreNodes.length && genres.length < 2; gi++) {
              var gTxt = (genreNodes[gi].innerText || genreNodes[gi].textContent || '').trim();
              if (gTxt.length >= 2 && gTxt.length <= 36 && genres.indexOf(gTxt) === -1) {
                genres.push(gTxt);
              }
            }
            var genre = genres.join(', ');

            // 4. Trích xuất Ảnh bìa (og:image, cover img)
            var coverUrl = '';
            var coverMetaSels = ['meta[property="og:image"]', 'meta[name="twitter:image"]'];
            for (var cm = 0; cm < coverMetaSels.length && !coverUrl; cm++) {
              var cMeta = doc.querySelector(coverMetaSels[cm]);
              if (cMeta) coverUrl = resolveAnyHttpUrl(cMeta.getAttribute('content'));
            }
            if (!coverUrl) {
              var coverImgSels = ['.book img', '.books img', '.book-cover img', '.story-cover img', '.nh-thumb img', '.cover img', '.book-info img', 'img[itemprop="image"]'];
              for (var ci = 0; ci < coverImgSels.length && !coverUrl; ci++) {
                var imgEl = doc.querySelector(coverImgSels[ci]);
                if (imgEl) {
                  coverUrl = resolveAnyHttpUrl(imgEl.getAttribute('data-src') || imgEl.getAttribute('src') || imgEl.currentSrc);
                }
              }
            }

            // 5. Trích xuất link Mục lục gốc (khi đang ở trang Đọc chương)
            var tocUrl = '';
            var tocSelectors = [
              'a.truyen-title', '.truyen-title a', '.book-title a',
              'a[title*="Mục lục" i]', 'a[title*="Danh sách chương" i]',
              '.breadcrumb li:nth-child(2) a', '.breadcrumbs a:nth-of-type(2)'
            ];
            for (var toci = 0; toci < tocSelectors.length && !tocUrl; toci++) {
              var tocEl = doc.querySelector(tocSelectors[toci]);
              if (tocEl) {
                var th = resolveSameHostUrl(tocEl.getAttribute('href'));
                if (th && th.split('#')[0].replace(/\/+$/, '').toLowerCase() !== curNorm) {
                  tocUrl = th;
                }
              }
            }
            if (!tocUrl) {
              var tocAnchors = doc.querySelectorAll('a[href]');
              for (var ta = 0; ta < tocAnchors.length; ta++) {
                var taTxt = (tocAnchors[ta].innerText || '').replace(/\s+/g, ' ').trim().toLowerCase();
                if (taTxt === 'mục lục' || taTxt === 'danh sách chương' || taTxt === 'table of contents') {
                  var tah = resolveSameHostUrl(tocAnchors[ta].getAttribute('href'));
                  if (tah && tah.split('#')[0].replace(/\/+$/, '').toLowerCase() !== curNorm) {
                    tocUrl = tah;
                    break;
                  }
                }
              }
            }

            // 6. Kiểm tra vùng nội dung chương chính & tiêu đề chương
            var contentSelectors = [
              '#chapter-c', '#chapter-content', '.chapter-c', '.chapter-content', '.chapter-body',
              '#vung_doc', '#content_chap', '#chapter_content', '#js-truyenkk-read-content',
              '.reading-content', '.chapter-text', '.box-chap', '.nh-read__content',
              '[id*="chapter"][id*="content"]', '[class*="chapter"][class*="content"]'
            ];
            var mainContentLen = 0;
            for (var cs = 0; cs < contentSelectors.length; cs++) {
              var cEl = doc.querySelector(contentSelectors[cs]);
              if (cEl && isVisible(cEl)) {
                var l = (cEl.innerText || '').trim().length;
                if (l > mainContentLen) mainContentLen = l;
              }
            }
            var currentChapterTitle = '';
            var chapTitleSels = ['.chapter-title', 'a.chapter-title', 'h1.chapter-title', 'h2.chapter-title', '.chap-title', '#chapter-title'];
            for (var cts = 0; cts < chapTitleSels.length; cts++) {
              var ctEl = doc.querySelector(chapTitleSels[cts]);
              if (ctEl && isVisible(ctEl)) {
                var ctTxt = (ctEl.innerText || '').replace(/\s+/g, ' ').trim();
                if (ctTxt.length >= 2 && ctTxt.length <= 160) {
                  currentChapterTitle = ctTxt;
                  break;
                }
              }
            }

            // 7. Tìm nút Chương sau & Chương trước (đúng theo selector ưu tiên)
            function findNavButton(isNext) {
              var sels = isNext
                ? ['a[rel="next"]', '#next_chap', 'a#next_chap', 'a#next-chap', '.btn-next', 'a.btn-next', 'button.btn-next', '.next-chap', '.next_chap', '.next-chapter', '#next_chapter', 'button#next_chap']
                : ['a[rel="prev"]', '#prev_chap', 'a#prev_chap', 'a#prev-chap', '.btn-prev', 'a.btn-prev', 'button.btn-prev', '.prev-chap', '.prev_chap', '.prev-chapter', '#prev_chapter', 'button#prev_chap'];
              for (var s = 0; s < sels.length; s++) {
                var nodes = doc.querySelectorAll(sels[s]);
                for (var n = 0; n < nodes.length; n++) {
                  var el = nodes[n];
                  if (isDisabled(el)) continue;
                  var href = resolveSameHostUrl(el.getAttribute('href') || el.getAttribute('data-href') || '');
                  if (href && href.split('#')[0].replace(/\/+$/, '').toLowerCase() === curNorm) href = '';
                  if (href || isVisible(el)) {
                    return { found: true, href: href };
                  }
                }
              }
              var regex = isNext
                ? /^(chương\s*(sau|tiếp(\s*theo)?|kế(\s*tiếp)?)|chuong\s*(sau|tiep)|next(\s*chapter)?|tiếp\s*theo|»|→|>>)$/i
                : /^(chương\s*(trước)|chuong\s*(truoc)|prev(ious)?(\s*chapter)?|quay\s*lại|«|←|<<)$/i;
              var allBtns = doc.querySelectorAll('a, button, [role="button"]');
              for (var k = 0; k < allBtns.length; k++) {
                var b = allBtns[k];
                if (!isVisible(b) || isDisabled(b)) continue;
                var lbl = (b.innerText || b.getAttribute('title') || b.getAttribute('aria-label') || '').replace(/\s+/g, ' ').trim();
                if (lbl.length > 0 && lbl.length <= 36 && regex.test(lbl)) {
                  var bHref = resolveSameHostUrl(b.getAttribute('href') || b.getAttribute('data-href') || '');
                  if (bHref && bHref.split('#')[0].replace(/\/+$/, '').toLowerCase() === curNorm) bHref = '';
                  return { found: true, href: bHref };
                }
              }
              return { found: false, href: '' };
            }

            var nextInfo = findNavButton(true);
            var prevInfo = findNavButton(false);

            // 8. Quét danh sách link chương (ưu tiên khung mục lục -> toàn trang)
            var chapters = [];
            var seenChapUrls = {};
            var chapUrlRe = /(chuong|chapter|chap|hoi|quyen|tap|c)[-_\/=]?\d+/i;
            var chapTitleRe = /^(chương|chuong|chapter|chap|hồi|tập|quyển|tiết|phần|ngoại\s*truyện|vĩ\s*thanh|mở\s*đầu)\b/i;

            function scanAnchorList(anchors, strictMode) {
              for (var i = 0; i < anchors.length && chapters.length < 2500; i++) {
                var a = anchors[i];
                var href = resolveSameHostUrl(a.getAttribute('href'));
                if (!href) continue;
                var norm = href.split('#')[0].replace(/\/+$/, '').toLowerCase();
                if (norm === curNorm || seenChapUrls[norm]) continue;
                var txt = (a.innerText || a.textContent || a.getAttribute('title') || '').replace(/\s+/g, ' ').trim();
                if (txt.length < 2 || txt.length > 160) continue;
                if (strictMode && !chapUrlRe.test(href) && !chapTitleRe.test(txt)) continue;
                seenChapUrls[norm] = true;
                chapters.push({ index: chapters.length + 1, title: txt, url: href });
              }
            }

            var tocContainerSels = [
              '#list-chapter a[href]', '.list-chapter a[href]', '#chapter-list a[href]',
              '.chapter-list a[href]', '.list-chap a[href]', '.chapters a[href]',
              '.book-chapters a[href]', '.panel-chapters a[href]', 'ul.list-chapter a[href]'
            ];
            for (var tc = 0; tc < tocContainerSels.length; tc++) {
              var foundA = doc.querySelectorAll(tocContainerSels[tc]);
              if (foundA && foundA.length >= 2) {
                scanAnchorList(foundA, false);
                if (chapters.length >= 2) break;
              }
            }
            if (chapters.length < 3) {
              scanAnchorList(doc.querySelectorAll('a[href]'), true);
            }

            // Phân loại trang: CHAPTER hay TOC
            var looksLikeChapterUrl = chapUrlRe.test(curUrl);
            var isChapterPage = (mainContentLen >= 220 && (looksLikeChapterUrl || nextInfo.found || prevInfo.found || !!currentChapterTitle))
              || (mainContentLen >= 600 && chapters.length < 15);
            var isTocPage = !isChapterPage && chapters.length >= 3;

            var pageType = 'UNKNOWN';
            if (isChapterPage) {
              pageType = 'CHAPTER';
            } else if (isTocPage) {
              pageType = 'TOC';
            }

            // Nếu đang ở trang Đọc chương và bookTitle đang giống tiêu đề chương -> ưu tiên breadcrumb/og:title/toc link
            if (pageType === 'CHAPTER' && tocUrl) {
              var tocLinkEl = doc.querySelector('a.truyen-title, .truyen-title a, .book-title a, .breadcrumb li:nth-child(2) a');
              if (tocLinkEl) {
                var betterTitle = (tocLinkEl.innerText || tocLinkEl.textContent || '').replace(/\s+/g, ' ').trim();
                if (betterTitle.length >= 2 && betterTitle.length <= 120) {
                  bookTitle = betterTitle;
                }
              }
            }

            return JSON.stringify({
              pageType: pageType,
              pageUrl: curUrl,
              bookTitle: bookTitle,
              author: author,
              genre: genre,
              coverUrl: coverUrl,
              tocUrl: pageType === 'TOC' ? curUrl : tocUrl,
              chapters: pageType === 'TOC' ? chapters : (chapters.length >= 5 ? chapters : []),
              currentChapterTitle: currentChapterTitle,
              nextChapterUrl: nextInfo.href,
              prevChapterUrl: prevInfo.href,
              hasNextButton: nextInfo.found,
              hasPrevButton: prevInfo.found
            });
          } catch (e) {
            return JSON.stringify({ pageType: 'UNKNOWN', pageUrl: window.location.href || '', error: String(e) });
          }
        })();
    """

    /**
     * Bắt chính xác nút chuyển chương (Sau / Trước) trên thanh công cụ trình duyệt:
     * ưu tiên `a[rel="next"]`, `#next_chap`, `.btn-next`, nút chứa `"Chương sau"`, `"Chương tiếp"`, `"Next"`, `"»"`.
     */
    fun buildToolbarStepChapterJs(isNext: Boolean): String {
        val selectorsArray = if (isNext) {
            "['a[rel=\"next\"]', '#next_chap', 'a#next_chap', 'a#next-chap', 'a#nextChap', '.btn-next', 'a.btn-next', 'button.btn-next', '.next-chap', 'a.next-chap', 'a.next_chap', 'a.chap-next', 'a.next-chapter', '#next_chapter', 'button#next_chap', 'button#next_chapter', '[data-action*=\"next\" i]']"
        } else {
            "['a[rel=\"prev\"]', '#prev_chap', 'a#prev_chap', 'a#prev-chap', 'a#prevChap', '.btn-prev', 'a.btn-prev', 'button.btn-prev', '.prev-chap', 'a.prev-chap', 'a.prev_chap', 'a.chap-prev', 'a.prev-chapter', '#prev_chapter', 'button#prev_chap', 'button#prev_chapter', '[data-action*=\"prev\" i]']"
        }
        val textRegex = if (isNext) {
            "/(chương\\s*(sau|tiếp(\\s*theo)?|kế(\\s*tiếp)?)|chuong\\s*(sau|tiep)|next(\\s*chapter)?|tiếp\\s*theo|^sau$|^tiếp$|^»$|^→$|^>>$)/i"
        } else {
            "/(chương\\s*trước|chuong\\s*truoc|prev(ious)?(\\s*chapter)?|^trước$|^«$|^←$|^<<$)/i"
        }
        val rejectRegex = if (isNext) {
            "/(trước|prev|previous|mục\\s*lục|báo\\s*lỗi|bình\\s*luận)/i"
        } else {
            "/(sau|tiếp|next|mục\\s*lục|báo\\s*lỗi|bình\\s*luận)/i"
        }
        val stepDelta = if (isNext) 1 else -1

        return """
            (function() {
              try {
                var curUrl = window.location.href || '';
                var curNorm = curUrl.split('#')[0].replace(/\/+$/, '').toLowerCase();
                var curHost = '';
                try { curHost = (new URL(curUrl)).hostname.toLowerCase(); } catch (e) {}

                function isDisabled(el) {
                  if (!el) return true;
                  if (el.disabled === true || el.getAttribute('aria-disabled') === 'true') return true;
                  var cls = String(el.className || '').toLowerCase();
                  if (/\b(disabled|btn-disabled|is-disabled|inactive|no-next|no-prev)\b/.test(cls)) return true;
                  var pCls = el.parentElement ? String(el.parentElement.className || '').toLowerCase() : '';
                  if (/\bdisabled\b/.test(pCls)) return true;
                  return false;
                }

                function isVisible(el) {
                  if (!el) return false;
                  try {
                    var st = window.getComputedStyle(el);
                    if (!st || st.display === 'none' || st.visibility === 'hidden' || parseFloat(st.opacity || '1') < 0.08) return false;
                    var r = el.getBoundingClientRect();
                    return r.width >= 2 && r.height >= 2;
                  } catch (e) { return true; }
                }

                function resolveHref(el) {
                  if (!el) return '';
                  var raw = el.getAttribute('href') || el.getAttribute('data-href') || el.getAttribute('data-url') || '';
                  if (!raw && el.querySelector) {
                    var inner = el.querySelector('a[href]');
                    if (inner) raw = inner.getAttribute('href') || '';
                  }
                  raw = String(raw || '').trim();
                  if (!raw || raw === '#' || /^javascript:/i.test(raw)) return '';
                  try {
                    var abs = new URL(raw, curUrl).href;
                    var h = (new URL(abs)).hostname.toLowerCase();
                    if (curHost && h !== curHost) return '';
                    if (abs.split('#')[0].replace(/\/+$/, '').toLowerCase() === curNorm) return '';
                    return abs;
                  } catch (e) { return ''; }
                }

                var target = null;
                var targetHref = '';

                // 1. Selector ưu tiên cao nhất
                var sels = $selectorsArray;
                for (var i = 0; i < sels.length && !target; i++) {
                  var list = document.querySelectorAll(sels[i]);
                  for (var j = 0; j < list.length; j++) {
                    var el = list[j];
                    if (isDisabled(el)) continue;
                    var h = resolveHref(el);
                    if (isVisible(el) || h) {
                      target = el;
                      targetHref = h;
                      break;
                    }
                  }
                }

                // 2. Quét nút có chữ "Chương sau", "Chương tiếp", "Next", "»"
                if (!target) {
                  var re = $textRegex;
                  var rej = $rejectRegex;
                  var nodes = document.querySelectorAll('a, button, [role="button"], span[onclick], div[onclick]');
                  for (var k = 0; k < nodes.length; k++) {
                    var nd = nodes[k];
                    if (!isVisible(nd) || isDisabled(nd)) continue;
                    var lbl = (nd.innerText || nd.textContent || nd.getAttribute('title') || nd.getAttribute('aria-label') || '').replace(/\s+/g, ' ').trim();
                    if (!lbl || lbl.length > 42 || rej.test(lbl)) continue;
                    if (re.test(lbl)) {
                      var clickEl = (nd.closest && nd.closest('a, button, [role="button"]')) || nd;
                      if (isDisabled(clickEl)) continue;
                      target = clickEl;
                      targetHref = resolveHref(clickEl);
                      break;
                    }
                  }
                }

                // 3. Dự phòng URL số chương +/- 1 trên trang
                if (!target && !targetHref) {
                  var urlNumRe = /(chuong|chapter|chap|hoi|tap|c)([\-_\/=]?)(\d+)/i;
                  var cm = curUrl.match(urlNumRe);
                  if (cm) {
                    var targetNum = parseInt(cm[3], 10) + ($stepDelta);
                    if (targetNum > 0) {
                      var allA = document.querySelectorAll('a[href]');
                      for (var ai = 0; ai < allA.length; ai++) {
                        var ah = resolveHref(allA[ai]);
                        if (!ah) continue;
                        var am = ah.match(urlNumRe);
                        if (am && am[1].toLowerCase() === cm[1].toLowerCase() && parseInt(am[3], 10) === targetNum) {
                          target = allA[ai];
                          targetHref = ah;
                          break;
                        }
                      }
                    }
                  }
                }

                if (!target && !targetHref) {
                  return JSON.stringify({ status: 'NOT_FOUND', href: '' });
                }

                if (target) {
                  try { target.scrollIntoView({ behavior: 'instant', block: 'center' }); } catch (e) {}
                  var rect = target.getBoundingClientRect ? target.getBoundingClientRect() : null;
                  var cx = rect ? Math.round(rect.left + rect.width / 2) : 100;
                  var cy = rect ? Math.round(rect.top + rect.height / 2) : 100;
                  var opts = { bubbles: true, cancelable: true, view: window, clientX: cx, clientY: cy, button: 0 };
                  try { target.dispatchEvent(new PointerEvent('pointerdown', opts)); } catch (e) {}
                  try { target.dispatchEvent(new MouseEvent('mousedown', opts)); } catch (e) {}
                  try { target.dispatchEvent(new PointerEvent('pointerup', opts)); } catch (e) {}
                  try { target.dispatchEvent(new MouseEvent('mouseup', opts)); } catch (e) {}
                  try { target.click(); } catch (e) {}
                }

                return JSON.stringify({ status: 'CLICKED', href: targetHref });
              } catch (e) {
                return JSON.stringify({ status: 'ERROR', href: '', error: String(e) });
              }
            })();
        """.trimIndent()
    }
}
