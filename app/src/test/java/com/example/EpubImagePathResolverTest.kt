package com.example

import com.example.pipeline.EpubImagePathResolver
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class EpubImagePathResolverTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    @Test
    fun decodeUrlPathSafely_decodesSpacesAndPreservesPlusAndStripsQueryFragment() {
        assertEquals(
            "../Images/Fig+1 final (2).png",
            EpubImagePathResolver.decodeUrlPathSafely("..\\Images\\Fig+1%20final%20%282%29.png?v=2#top")
        )
        assertEquals(
            "OEBPS/Images/chương 1.jpg",
            EpubImagePathResolver.decodeUrlPathSafely("OEBPS/Images/ch%C6%B0%C6%A1ng%201.jpg")
        )
    }

    @Test
    fun normalizeRelativePosixPath_resolvesParentAndCurrentDirs() {
        assertEquals(
            "OEBPS/Images/diagram 1.png",
            EpubImagePathResolver.normalizeRelativePosixPath(
                chapterRelativeDir = "OEBPS/Text",
                rawSrc = "../Images/./diagram%201.png"
            )
        )
        assertEquals(
            "Images/cover.jpg",
            EpubImagePathResolver.normalizeRelativePosixPath(
                chapterRelativeDir = "OPS/xhtml/sub",
                rawSrc = "/Images/cover.jpg"
            )
        )
    }

    @Test
    fun resolveFromIndex_matchesRelativeCaseInsensitiveUrlEncodedAndOebpsPrefix() {
        val index = LinkedHashMap<String, String>()
        EpubImagePathResolver.indexImagePath(
            index = index,
            relativePathFromRoot = "OEBPS/Images/My Chart+1.PNG",
            value = "/storage/books/1/images/my_chart.png",
            opfBaseRelativeDir = "OEBPS"
        )
        EpubImagePathResolver.indexImagePath(
            index = index,
            relativePathFromRoot = "OPS/media/fig02.jpg",
            value = "/storage/books/1/images/fig02.jpg",
            opfBaseRelativeDir = "OPS"
        )

        assertEquals(
            "/storage/books/1/images/my_chart.png",
            EpubImagePathResolver.resolveFromIndex("../Images/My%20Chart+1.PNG", "OEBPS/Text", index)
        )
        assertEquals(
            "/storage/books/1/images/my_chart.png",
            EpubImagePathResolver.resolveFromIndex("./images/my%20chart+1.png#ref", "OEBPS", index)
        )
        assertEquals(
            "/storage/books/1/images/my_chart.png",
            EpubImagePathResolver.resolveFromIndex("OEBPS/Images/MY CHART+1.png", "", index)
        )
        assertEquals(
            "/storage/books/1/images/fig02.jpg",
            EpubImagePathResolver.resolveFromIndex("../media/FIG02.JPG", "OPS/chapters", index)
        )
        assertNull(
            EpubImagePathResolver.resolveFromIndex("https://example.com/My%20Chart+1.PNG", "OEBPS/Text", index)
        )
        assertNull(
            EpubImagePathResolver.resolveFromIndex("data:image/png;base64,AAAA", "OEBPS/Text", index)
        )
        assertNull(
            EpubImagePathResolver.resolveFromIndex("../Images/missing.png", "OEBPS/Text", index)
        )
    }

    @Test
    fun isDecodableImageFile_rejectsMissingZeroByteAndCorruptedFiles() {
        val missing = File(tempFolder.root, "missing.png")
        assertFalse(EpubImagePathResolver.isDecodableImageFile(missing))

        val emptyPng = tempFolder.newFile("empty.png")
        assertFalse(EpubImagePathResolver.isDecodableImageFile(emptyPng))

        val corruptedPng = tempFolder.newFile("corrupted.png").apply {
            writeText("NOT_AN_IMAGE_PAYLOAD_12345")
        }
        assertFalse(EpubImagePathResolver.isDecodableImageFile(corruptedPng))

        val validSvg = tempFolder.newFile("diagram.svg").apply {
            writeText("""<svg xmlns="http://www.w3.org/2000/svg" width="10" height="10"></svg>""")
        }
        assertTrue(EpubImagePathResolver.isDecodableImageFile(validSvg))
    }
}
