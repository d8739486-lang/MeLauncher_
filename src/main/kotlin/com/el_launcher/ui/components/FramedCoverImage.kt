package com.el_launcher.ui.components

import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Canvas as GraphicsCanvas
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Paint
import androidx.compose.ui.graphics.drawscope.CanvasDrawScope
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.layout
import androidx.compose.ui.res.loadImageBitmap
import androidx.compose.ui.unit.Constraints
import com.el_launcher.service.QuestService
import com.el_launcher.service.ResourceService
import java.awt.RenderingHints
import java.awt.image.BufferedImage
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.concurrent.ConcurrentHashMap
import javax.imageio.ImageIO
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin

private val coverBitmapCache = ConcurrentHashMap<String, ImageBitmap>()
private var cachedFrameBitmap: ImageBitmap? = null

private fun loadOptimizedCoverBitmap(coverFile: File): ImageBitmap? {
    return try {
        if (coverFile.isAbsolute && coverFile.exists()) {
            val raw = ImageIO.read(coverFile) ?: return loadImageBitmap(coverFile.inputStream())
            val maxW = 640
            val maxH = 368
            if (raw.width > maxW * 1.25 || raw.height > maxH * 1.25) {
                val scale = min(maxW.toDouble() / raw.width, maxH.toDouble() / raw.height)
                val nw = (raw.width * scale).roundToInt().coerceAtLeast(1)
                val nh = (raw.height * scale).roundToInt().coerceAtLeast(1)
                val scaled = BufferedImage(nw, nh, BufferedImage.TYPE_INT_ARGB)
                val g = scaled.createGraphics()
                g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR)
                g.drawImage(raw, 0, 0, nw, nh, null)
                g.dispose()
                val baos = ByteArrayOutputStream()
                ImageIO.write(scaled, "png", baos)
                loadImageBitmap(ByteArrayInputStream(baos.toByteArray()))
            } else {
                loadImageBitmap(coverFile.inputStream())
            }
        } else {
            ResourceService.loadBitmap(coverFile.path)
        }
    } catch (_: Exception) {
        null
    }
}

@Composable
fun FramedCoverImage(
    coverPath: String?,
    contentDescription: String?,
    modifier: Modifier = Modifier,
    frameId: String = QuestService.selectedFrameId
) {
    val file = remember(coverPath) {
        if (!coverPath.isNullOrBlank()) {
            val f = File(coverPath)
            if (f.isAbsolute && f.exists()) f else ResourceService.getFile(coverPath)
        } else {
            ResourceService.getFile("textures/blank_painting.png")
        }
    }
    FramedCoverImage(coverFile = file, contentDescription = contentDescription, modifier = modifier, frameId = frameId)
}

@Composable
fun FramedCoverImage(
    coverFile: File,
    contentDescription: String?,
    modifier: Modifier = Modifier,
    frameId: String = QuestService.selectedFrameId
) {
    val frameBitmap = remember {
        cachedFrameBitmap ?: ResourceService.loadBitmap("textures/painting_frame.png")?.also {
            cachedFrameBitmap = it
        }
    }

    val coverBitmap = remember(coverFile.path, coverFile.lastModified()) {
        val key = "${coverFile.path}:${coverFile.lastModified()}"
        coverBitmapCache[key] ?: run {
            val loaded = loadOptimizedCoverBitmap(coverFile)
            if (loaded != null) {
                if (coverBitmapCache.size > 48) coverBitmapCache.clear()
                coverBitmapCache[key] = loaded
            }
            loaded
        }
    }

    val isBlankPainting = coverFile.name == "blank_painting.png" || coverFile.path.contains("blank_painting")
    val padXRatio = 24f / 520f
    val padYRatio = 24f / 296f

    // Обычный Box без SubcomposeLayout (BoxWithConstraints убран для исключения лагов при скролле и анимациях)
    Box(
        modifier = modifier
            .aspectRatio(520f / 296f, matchHeightConstraintsFirst = true)
            .clipToBounds(),
        contentAlignment = Alignment.Center
    ) {
        if (isBlankPainting && (frameId == "wood" || frameId == "none")) {
            if (coverBitmap != null) {
                Image(
                    bitmap = coverBitmap,
                    contentDescription = contentDescription,
                    filterQuality = FilterQuality.Medium,
                    modifier = Modifier.fillMaxSize(),
                    contentScale = ContentScale.FillBounds
                )
            }
        } else if (frameId == "none") {
            if (coverBitmap != null) {
                Image(
                    bitmap = coverBitmap,
                    contentDescription = contentDescription,
                    filterQuality = FilterQuality.Medium,
                    modifier = Modifier.fillMaxSize(),
                    contentScale = ContentScale.Crop
                )
            }
        } else {
            if (coverBitmap != null) {
                Image(
                    bitmap = coverBitmap,
                    contentDescription = contentDescription,
                    filterQuality = FilterQuality.Medium,
                    modifier = Modifier
                        .fillMaxSize()
                        .layout { measurable, constraints ->
                            val w = constraints.maxWidth
                            val h = constraints.maxHeight
                            val px = (w * padXRatio).roundToInt()
                            val py = (h * padYRatio).roundToInt()
                            val innerW = (w - px * 2).coerceAtLeast(0)
                            val innerH = (h - py * 2).coerceAtLeast(0)
                            val placeable = measurable.measure(Constraints.fixed(innerW, innerH))
                            layout(w, h) {
                                placeable.place(px, py)
                            }
                        }
                        .clipToBounds(),
                    contentScale = ContentScale.Crop
                )
            }

            if (frameId == "wood") {
                if (frameBitmap != null) {
                    Image(
                        bitmap = frameBitmap,
                        contentDescription = null,
                        filterQuality = FilterQuality.Medium,
                        modifier = Modifier.fillMaxSize(),
                        contentScale = ContentScale.FillBounds
                    )
                }
            } else {
                PixelCustomFrameOverlay(
                    frameId = frameId,
                    padXRatio = padXRatio,
                    padYRatio = padYRatio,
                    modifier = Modifier.fillMaxSize()
                )
            }
        }
    }
}

private fun frameHash(x: Int, y: Int): Int {
    var h = x * 374761393 + y * 668265263 + 0x1B873593
    h = (h xor (h ushr 13)) * 1274126177
    return h xor (h ushr 16)
}

@Composable
private fun PixelCustomFrameOverlay(
    frameId: String,
    padXRatio: Float,
    padYRatio: Float,
    modifier: Modifier = Modifier
) {
    Spacer(
        modifier = modifier.drawWithCache {
            val bw = size.width.roundToInt().coerceAtLeast(1)
            val bh = size.height.roundToInt().coerceAtLeast(1)
            val cachedOverlay = ImageBitmap(bw, bh)
            val canvas = GraphicsCanvas(cachedOverlay)
            val scope = CanvasDrawScope()

            scope.draw(this, layoutDirection, canvas, Size(bw.toFloat(), bh.toFloat())) {
                drawStandardCustomFrame(frameId, bw.toFloat(), bh.toFloat(), padXRatio, padYRatio)
            }

            onDrawBehind {
                drawImage(cachedOverlay)
            }
        }
    )
}

private fun DrawScope.drawStandardCustomFrame(
    frameId: String,
    w: Float,
    h: Float,
    padXRatio: Float,
    padYRatio: Float
) {
    val palette = when (frameId) {
        "dark" -> Triple(Color(0xFF1E1B19), Color(0xFF332E2B), Color(0xFF0E0D0C))
        "white" -> Triple(Color(0xFFE5E5E5), Color(0xFFFFFFFF), Color(0xFFA0A0A0))
        "stone" -> Triple(Color(0xFF7D7D7D), Color(0xFFA8A8A8), Color(0xFF4B4B4B))
        "iron" -> Triple(Color(0xFFBFC4C9), Color(0xFFE8ECEF), Color(0xFF6B7075))
        "gold" -> Triple(Color(0xFFD99B26), Color(0xFFFFD859), Color(0xFF8C5A0B))
        "ruby" -> Triple(Color(0xFFB5242E), Color(0xFFFF5964), Color(0xFF660E14))
        "diamond" -> Triple(Color(0xFF36C2C7), Color(0xFF80F5F2), Color(0xFF196E73))
        "netherite" -> Triple(Color(0xFF423D42), Color(0xFF6A5E68), Color(0xFF1E1A1E))
        else -> Triple(Color(0xFF7D7D7D), Color(0xFFA8A8A8), Color(0xFF4B4B4B))
    }
    val main = palette.first
    val light = palette.second
    val dark = palette.third

    val fx = ceil(w * padXRatio).coerceAtLeast(3f)
    val fy = ceil(h * padYRatio).coerceAtLeast(3f)
    val minF = minOf(fx, fy)
    val b = kotlin.math.round(minF * 0.2f).coerceIn(1f, floor(minF / 4f).coerceAtLeast(1f))
    val borderColor = Color(0xFF100E0D)

    drawRect(main, Offset(0f, 0f), Size(w, fy))
    drawRect(main, Offset(0f, h - fy), Size(w, fy))
    drawRect(main, Offset(0f, fy), Size(fx, h - 2f * fy))
    drawRect(main, Offset(w - fx, fy), Size(fx, h - 2f * fy))

    drawRect(borderColor, Offset(0f, 0f), Size(w, b))
    drawRect(borderColor, Offset(0f, h - b), Size(w, b))
    drawRect(borderColor, Offset(0f, b), Size(b, h - 2f * b))
    drawRect(borderColor, Offset(w - b, b), Size(b, h - 2f * b))

    drawRect(light, Offset(b, b), Size((w - 3f * b).coerceAtLeast(0f), b))
    drawRect(light, Offset(b, 2f * b), Size(b, (h - 4f * b).coerceAtLeast(0f)))
    drawRect(dark, Offset(2f * b, h - 2f * b), Size((w - 3f * b).coerceAtLeast(0f), b))
    drawRect(dark, Offset(w - 2f * b, 2f * b), Size(b, (h - 4f * b).coerceAtLeast(0f)))

    drawRect(borderColor, Offset(fx - b, fy - b), Size((w - 2f * (fx - b)).coerceAtLeast(0f), b))
    drawRect(borderColor, Offset(fx - b, h - fy), Size((w - 2f * (fx - b)).coerceAtLeast(0f), b))
    drawRect(borderColor, Offset(fx - b, fy), Size(b, (h - 2f * fy).coerceAtLeast(0f)))
    drawRect(borderColor, Offset(w - fx, fy), Size(b, (h - 2f * fy).coerceAtLeast(0f)))
}


