package com.example

import com.example.wde.WdeChapterLink
import com.example.wde.WdeHtmlToc
import org.jsoup.Jsoup
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class WdeHtmlTocTest {

    private fun link(n: Int, title: String = "Chương $n") =
        WdeChapterLink(index = 0, title = title, url = "https://a.vn/truyen/chuong-$n")

    @Test
    fun latestBlockAndReversedTocAreSorted() {
        val raw = listOf(link(5), link(4)) + listOf(link(1), link(2), link(3), link(4), link(5))
        val report = WdeHtmlToc.organize(raw)
        assertEquals(listOf(1, 2, 3, 4, 5), report.links.map { WdeHtmlToc.chapterNumber(it) })
        assertTrue(report.isComplete)
        assertEquals(listOf(1, 2, 3), WdeHtmlToc.organize(listOf(link(3), link(2), link(1))).links.map { WdeHtmlToc.chapterNumber(it) })
    }

    @Test
    fun missingNumbersAreReported() {
        val report = WdeHtmlToc.organize(listOf(link(1), link(2), link(4)))
        assertEquals(listOf(3), report.missingNumbers)
        assertFalse(report.isComplete)
    }

    @Test
    fun volumeRestartKeepsSiteOrder() {
        fun v(q: Int, n: Int) = WdeChapterLink(0, "Quyển $q Chương $n", "https://a.vn/q$q/chuong-$n")
        val raw = listOf(v(1, 1), v(1, 2), v(2, 1), v(2, 2))
        val report = WdeHtmlToc.organize(raw)
        assertEquals(raw.map { it.url }, report.links.map { it.url })
        assertTrue(report.isComplete)
    }

    @Test
    fun urlIncrementAndSplitPages() {
        assertEquals("https://a.vn/t/chuong-6", WdeHtmlToc.incrementChapterUrl("https://a.vn/t/chuong-5"))
        assertNull(WdeHtmlToc.incrementChapterUrl("https://a.vn/t/gioi-thieu"))
        assertTrue(WdeHtmlToc.isSplitContinuation("https://a.vn/t/chuong-5", "https://a.vn/t/chuong-5/2"))
        assertTrue(WdeHtmlToc.isSplitContinuation("https://a.vn/t/chuong-5/2", "https://a.vn/t/chuong-5/3"))
        assertTrue(WdeHtmlToc.isSplitContinuation("https://a.vn/t/chuong-5.html", "https://a.vn/t/chuong-5.html?page=2"))
        assertFalse(WdeHtmlToc.isSplitContinuation("https://a.vn/t/chuong-5", "https://a.vn/t/chuong-6"))
        assertFalse(WdeHtmlToc.isSplitContinuation("https://a.vn/t/1", "https://a.vn/t/2"))
    }

    @Test
    fun tocLinkAndDescription() {
        val doc = Jsoup.parse(
            """<meta property="og:description" content="Mô tả truyện"><a href="/truyen">Mục lục</a>""",
            "https://a.vn/truyen/chuong-5"
        )
        assertEquals("https://a.vn/truyen", WdeHtmlToc.findTocLink(doc, "https://a.vn/truyen/chuong-5"))
        assertEquals("Mô tả truyện", WdeHtmlToc.extractDescription(doc))
    }

    @Test
    fun numberedTocPagesAreAllGenerated() {
        val doc = Jsoup.parse(
            """<a href="/truyen/2/#chapterList">2</a><a href="/truyen/161/#chapterList">161</a><a href="/khac/999/">x</a>""",
            "https://a.vn/truyen/"
        )
        val pages = WdeHtmlToc.tocPageUrls(doc, "https://a.vn/truyen/")
        assertEquals(160, pages.size)
        assertEquals("https://a.vn/truyen/2/", pages.first())
        assertEquals("https://a.vn/truyen/161/", pages.last())
    }
}
