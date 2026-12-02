package com.example.ui.components

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.util.LruCache
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.BrokenImage
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Remove
import androidx.compose.material.icons.rounded.ZoomIn
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.data.ReaderMediaToken
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import kotlin.math.roundToInt

/**
 * Low-RAM LRU bitmap cache for inline EPUB/PDF images and full-resolution Zoom Lightbox previews.
 */
object ReaderImageCache {
    private val maxCacheKb = ((Runtime.getRuntime().maxMemory() / 1024L) / 10L)
        .toInt()
        .coerceIn(8 * 1024, 32 * 1024)

    private val bitmapCache = object : LruCache<String, Bitmap>(maxCacheKb) {
        override fun sizeOf(key: String, value: Bitmap): Int {
            return (value.allocationByteCount / 1024).coerceAtLeast(1)
        }
    }

    suspend fun loadBitmap(filePath: String, maxEdgePx: Int): ImageBitmap? = withContext(Dispatchers.IO) {
        val cacheKey = "$filePath@$maxEdgePx"
        bitmapCache.get(cacheKey)?.let { cached ->
            if (!cached.isRecycled) return@withContext cached.asImageBitmap()
        }
        val file = File(filePath)
        if (!file.exists() || !file.isFile) return@withContext null
        runCatching {
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeFile(filePath, bounds)
            if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return@runCatching null

            var sample = 1
            while (bounds.outWidth / sample > maxEdgePx || bounds.outHeight / sample > maxEdgePx) {
                sample *= 2
            }
            val decodeOpts = BitmapFactory.Options().apply {
                inSampleSize = sample
                inPreferredConfig = Bitmap.Config.ARGB_8888
            }
            val decoded = BitmapFactory.decodeFile(filePath, decodeOpts) ?: return@runCatching null
            bitmapCache.put(cacheKey, decoded)
            decoded.asImageBitmap()
        }.getOrNull()
    }
}

/**
 * Renders an inline EPUB/PDF illustration, diagram, or chart with responsive fit (`max-width: 100%; height: auto; margin: 12dp auto;`),
 * crisp rendering, caption support, and tap / double-tap to launch the interactive Zoom Lightbox.
 */
@Composable
fun ReaderInlineImageCard(
    entry: ReaderMediaToken.ImageEntry,
    inkColor: Color,
    fontFamily: FontFamily,
    onOpenZoom: (ReaderMediaToken.ImageEntry) -> Unit,
    modifier: Modifier = Modifier,
    maxHeightDp: Dp = 440.dp
) {
    val imageBitmap by produceState<ImageBitmap?>(initialValue = null, key1 = entry.absolutePath) {
        value = ReaderImageCache.loadBitmap(entry.absolutePath, maxEdgePx = 1400)
    }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(vertical = 12.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        val bmp = imageBitmap
        if (bmp != null) {
            val aspectRatio = (bmp.width.toFloat() / bmp.height.coerceAtLeast(1).toFloat())
                .coerceIn(0.45f, 3.0f)
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(8.dp))
                    .border(1.dp, inkColor.copy(alpha = 0.16f), RoundedCornerShape(8.dp))
                    .background(Color.White.copy(alpha = 0.94f))
                    .pointerInput(entry) {
                        detectTapGestures(
                            onTap = { onOpenZoom(entry) },
                            onDoubleTap = { onOpenZoom(entry) }
                        )
                    }
                    .testTag("reader_inline_image")
            ) {
                Image(
                    bitmap = bmp,
                    contentDescription = entry.caption.ifBlank { "Hình minh họa trong sách — chạm để phóng to" },
                    contentScale = ContentScale.Fit,
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = maxHeightDp)
                        .aspectRatio(aspectRatio, matchHeightConstraintsFirst = false)
                )

                // Subtle bottom-end zoom hint badge
                Surface(
                    shape = RoundedCornerShape(999.dp),
                    color = Color(0xB318181B),
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .padding(8.dp)
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.ZoomIn,
                            contentDescription = "Phóng to hình ảnh",
                            tint = Color.White,
                            modifier = Modifier.size(14.dp)
                        )
                        Spacer(modifier = Modifier.width(3.dp))
                        Text(
                            text = "Phóng to",
                            color = Color.White,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Medium
                        )
                    }
                }
            }
        } else {
            val fileExists = remember(entry.absolutePath) { File(entry.absolutePath).exists() }
            if (!fileExists) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(8.dp))
                        .border(1.dp, inkColor.copy(alpha = 0.16f), RoundedCornerShape(8.dp))
                        .padding(horizontal = 14.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.Center
                ) {
                    Icon(
                        imageVector = Icons.Rounded.BrokenImage,
                        contentDescription = null,
                        tint = inkColor.copy(alpha = 0.45f),
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = "Không tải được hình minh họa",
                        fontSize = 13.sp,
                        color = inkColor.copy(alpha = 0.6f),
                        fontFamily = fontFamily
                    )
                }
            } else {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(160.dp)
                        .clip(RoundedCornerShape(8.dp))
                        .background(inkColor.copy(alpha = 0.06f))
                )
            }
        }

        if (entry.caption.isNotBlank()) {
            Spacer(modifier = Modifier.height(6.dp))
            Text(
                text = entry.caption,
                fontFamily = fontFamily,
                fontSize = 13.sp,
                lineHeight = 18.sp,
                color = inkColor.copy(alpha = 0.72f),
                textAlign = TextAlign.Center,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 10.dp)
            )
        }
    }
}

/**
 * Full-screen interactive Zoom Lightbox for EPUB/PDF charts, diagrams, and illustrations.
 * Supports pinch-to-zoom (1x..5x), pan drag, double-tap toggle (1x <-> 2.5x), and accessible +/- zoom controls.
 */
@Composable
fun ReaderImageLightboxDialog(
    entry: ReaderMediaToken.ImageEntry,
    onDismiss: () -> Unit
) {
    val fullBitmap by produceState<ImageBitmap?>(initialValue = null, key1 = entry.absolutePath) {
        value = ReaderImageCache.loadBitmap(entry.absolutePath, maxEdgePx = 2400)
    }

    var scale by remember(entry.absolutePath) { mutableFloatStateOf(1f) }
    var offset by remember(entry.absolutePath) { mutableStateOf(Offset.Zero) }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(
            usePlatformDefaultWidth = false,
            decorFitsSystemWindows = false
        )
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color(0xF50B0B0E))
                .testTag("reader_image_lightbox")
        ) {
            // Interactive pinch-to-zoom & pan canvas
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .pointerInput(entry.absolutePath) {
                        detectTapGestures(
                            onDoubleTap = {
                                if (scale > 1.25f) {
                                    scale = 1f
                                    offset = Offset.Zero
                                } else {
                                    scale = 2.6f
                                }
                            }
                        )
                    }
                    .pointerInput(entry.absolutePath) {
                        detectTransformGestures { _, pan, zoom, _ ->
                            val nextScale = (scale * zoom).coerceIn(1f, 5f)
                            scale = nextScale
                            if (nextScale <= 1.02f) {
                                offset = Offset.Zero
                            } else {
                                val maxPanX = (size.width * (nextScale - 1f)) / 2f
                                val maxPanY = (size.height * (nextScale - 1f)) / 2f
                                offset = Offset(
                                    x = (offset.x + pan.x).coerceIn(-maxPanX, maxPanX),
                                    y = (offset.y + pan.y).coerceIn(-maxPanY, maxPanY)
                                )
                            }
                        }
                    },
                contentAlignment = Alignment.Center
            ) {
                val bmp = fullBitmap
                if (bmp != null) {
                    Image(
                        bitmap = bmp,
                        contentDescription = entry.caption.ifBlank { "Xem phóng to hình minh họa" },
                        contentScale = ContentScale.Fit,
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(horizontal = 12.dp, vertical = 72.dp)
                            .graphicsLayer {
                                scaleX = scale
                                scaleY = scale
                                translationX = offset.x
                                translationY = offset.y
                            }
                    )
                }
            }

            // Top bar: caption + Close button
            Row(
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .fillMaxWidth()
                    .statusBarsPadding()
                    .padding(horizontal = 16.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = entry.caption.ifBlank { "Xem hình minh họa (chạm đúp hoặc chụm ngón để phóng to)" },
                    color = Color.White.copy(alpha = 0.90f),
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Medium,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                Spacer(modifier = Modifier.width(12.dp))
                IconButton(
                    onClick = onDismiss,
                    modifier = Modifier
                        .size(48.dp)
                        .clip(CircleShape)
                        .background(Color(0xCC27272A))
                        .testTag("lightbox_close_button")
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Close,
                        contentDescription = "Đóng xem ảnh phóng to",
                        tint = Color.White
                    )
                }
            }

            // Bottom zoom controls bar
            Surface(
                shape = RoundedCornerShape(999.dp),
                color = Color(0xD918181B),
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .navigationBarsPadding()
                    .padding(bottom = 20.dp)
                    .border(1.dp, Color.White.copy(alpha = 0.18f), RoundedCornerShape(999.dp))
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    IconButton(
                        onClick = {
                            val next = (scale - 0.5f).coerceAtLeast(1f)
                            scale = next
                            if (next <= 1.02f) offset = Offset.Zero
                        },
                        modifier = Modifier
                            .size(44.dp)
                            .testTag("lightbox_zoom_out")
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Remove,
                            contentDescription = "Thu nhỏ",
                            tint = Color.White
                        )
                    }

                    Text(
                        text = "${(scale * 100f).roundToInt()}%",
                        color = Color.White,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier
                            .clickable {
                                scale = 1f
                                offset = Offset.Zero
                            }
                            .padding(horizontal = 10.dp, vertical = 8.dp)
                    )

                    IconButton(
                        onClick = {
                            scale = (scale + 0.5f).coerceAtMost(5f)
                        },
                        modifier = Modifier
                            .size(44.dp)
                            .testTag("lightbox_zoom_in")
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Add,
                            contentDescription = "Phóng to",
                            tint = Color.White
                        )
                    }
                }
            }
        }
    }
}
