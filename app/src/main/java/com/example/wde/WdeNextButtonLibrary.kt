package com.example.wde

/**
 * "Thư viện" dấu hiệu nút sang chương: thuộc tính chuẩn, tên class/id, chữ, mũi tên và icon.
 * Chỉ chạy khi bộ tìm theo chữ không thấy nút. Muốn thêm kiểu nút mới thì thêm vào các danh sách dưới đây.
 */
object WdeNextButtonLibrary {

    val FIND_AND_CLICK_JS: String = """
        (function() {
          try {
            var WORDS = /^\W*(chương sau|chương tiếp( theo)?|chương kế( tiếp)?|trang sau|trang tiếp|tiếp theo|tiếp|sau|next( chapter| chap| page)?|下一章|下一页|下一頁|다음|次へ)\W*$/i;
            var NAMES = /(^|[\s_-])(next[_-]?(chap(ter)?|page)?|(chap(ter)?|page|nav|navi|btn|button)[_-]?next|nextchap(ter)?)($|[\s_-])/i;
            var LABELS = /(chương sau|chương tiếp|trang sau|trang tiếp|tiếp theo|\bnext\b|下一章|下一页|下一頁)/i;
            var ARROWS = /^\s*(›|❯|⟩|→|➔|➜|➤|⇒|▶|►|⏵|>)\s*$/;
            var WEAK_ARROWS = /^\s*(»|>>|⏭|⏩)\s*$/;
            var ICONS = /(fa-(angle|chevron|arrow|caret|long-arrow)-(circle-)?right|fa-arrow-right-long|glyphicon-(chevron|menu|arrow|triangle)-right|(icon|ico|bi|ri|ti|mdi|lucide|feather)[_-](chevron|arrow|angle|caret)[_-]?(circle-)?right|icon[_-]next|arrow[_-]next)/i;
            var MATERIAL = /^(chevron_right|navigate_next|arrow_forward(_ios)?|arrow_right(_alt)?|keyboard_arrow_right|east)$/;
            var BACK = /(prev|trước|truoc|quay lại|trở lại|previous|arrow[_-]left|chevron[_-]left|angle[_-]left|上一章|上一页)/i;

            function attr(el, name) { return (el.getAttribute && el.getAttribute(name)) || ''; }
            function classes(el) { var c = el.className; return typeof c === 'string' ? c : attr(el, 'class'); }
            function visible(el) {
              var st = window.getComputedStyle(el);
              if (!st || st.display === 'none' || st.visibility === 'hidden' || st.opacity === '0') return false;
              var r = el.getBoundingClientRect();
              return r.width >= 8 && r.height >= 8;
            }

            var scrollY = window.scrollY || 0;
            var docH = Math.max(document.body.scrollHeight, document.documentElement.scrollHeight, window.innerHeight || 640);
            var here = window.location.href.split('#')[0];
            var best = null, bestScore = 0, bestY = -1;
            var all = document.querySelectorAll('a, button, [role="button"], [onclick], input[type="button"], .btn');

            for (var i = 0; i < all.length; i++) {
              var el = all[i];
              if (!visible(el) || el.disabled || attr(el, 'aria-disabled') === 'true') continue;
              if (/(^|\s)(disabled|is-disabled)(\s|$)/i.test(classes(el) + ' ' + classes(el.parentElement || el))) continue;
              if (el.closest('header, .swiper, .carousel, .slick-slider, .slider, .banner')) continue;

              var text = String(el.innerText || el.textContent || el.value || '').replace(/\s+/g, ' ').trim();
              if (text.length > 40) continue;
              var label = attr(el, 'aria-label') + ' ' + attr(el, 'title');
              var inner = el.querySelectorAll('i, span, svg, use, img');
              var iconText = classes(el);
              var material = MATERIAL.test(text);
              for (var j = 0; j < inner.length && j < 6; j++) {
                var k = inner[j];
                iconText += ' ' + classes(k) + ' ' + attr(k, 'data-icon') + ' ' + attr(k, 'href') + ' ' + attr(k, 'xlink:href') + ' ' + attr(k, 'alt');
                if (MATERIAL.test(String(k.textContent || '').trim())) material = true;
              }
              if (BACK.test(text + ' ' + label + ' ' + el.id + ' ' + iconText)) continue;
              var href = el.href ? String(el.href) : '';
              if (/^https?:/.test(href) && new URL(href).origin !== window.location.origin) continue;
              if (href && href === here) continue;

              var score = 0;
              if (/(^|\s)next(\s|$)/i.test(attr(el, 'rel'))) score = 100;
              else if (WORDS.test(text)) score = 90;
              else if (NAMES.test(el.id) || NAMES.test(classes(el))) score = 80;
              else if (LABELS.test(label)) score = 75;
              else if (ARROWS.test(text)) score = 60;
              else if (material || ICONS.test(iconText)) score = 50;
              else if (WEAK_ARROWS.test(text)) score = 30;
              if (!score) continue;

              // Nút chỉ nhận theo hình/mũi tên phải nằm ở nửa dưới trang để không bấm nhầm mũi tên quảng cáo, menu
              var y = el.getBoundingClientRect().top + scrollY;
              if (score < 75 && y < docH * 0.5) continue;
              if (score > bestScore || (score === bestScore && y > bestY)) { best = el; bestScore = score; bestY = y; }
            }

            if (!best) return JSON.stringify({ status: 'NOT_FOUND' });
            best.scrollIntoView({ block: 'center' });
            best.click();
            return JSON.stringify({ status: 'CLICKED', score: bestScore, label: best.id || classes(best) });
          } catch (e) {
            return JSON.stringify({ status: 'ERROR', error: String(e) });
          }
        })();
    """.trimIndent()
}
