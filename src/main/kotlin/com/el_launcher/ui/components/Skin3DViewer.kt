package com.el_launcher.ui.components

import androidx.compose.animation.core.withInfiniteAnimationFrameMillis
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.dp
import org.jetbrains.skia.*
import java.io.File
import java.util.concurrent.ConcurrentHashMap
import javax.imageio.ImageIO
import kotlin.math.*

private val skinTransparencyCache = ConcurrentHashMap<String, (Int, Int, Int, Int) -> Boolean>()

// Persistent viewer state across screen navigation and transitions
object Skin3DViewerState {
    var yaw: Float = -0.52f
    var pitch: Float = 0.18f
    var animation: SkinAnimation = SkinAnimation.STAND
    val baseStartTimeMillis: Long = System.currentTimeMillis()
}

enum class SkinAnimation(val displayName: String) {
    STAND("Стойка"),
    WALK("Ходьба"),
    RUN("Бег")
}

private class RenderFace {
    var limbId: Int = 0
    var isOverlay: Boolean = false
    var depth: Float = 0f
    var sortDepth: Float = 0f
    var s00x: Float = 0f
    var s00y: Float = 0f
    var s10x: Float = 0f
    var s10y: Float = 0f
    var s01x: Float = 0f
    var s01y: Float = 0f
    var w: Float = 0f
    var h: Float = 0f
    var srcRect: Rect = Rect.makeWH(0f, 0f)
    var dstRect: Rect = Rect.makeWH(0f, 0f)
    var shadeFilter: ColorFilter? = null
}

@Composable
fun Skin3DViewer(
    skinFile: File,
    modifier: Modifier = Modifier
) {
    var animation by remember { mutableStateOf(Skin3DViewerState.animation) }
    var yaw by remember { mutableStateOf(Skin3DViewerState.yaw) }
    var pitch by remember { mutableStateOf(Skin3DViewerState.pitch) }
    var timeMillis by remember { mutableStateOf(System.currentTimeMillis() - Skin3DViewerState.baseStartTimeMillis) }

    // Read and cache Skia Image
    val skiaImage = remember(skinFile.absolutePath, skinFile.lastModified(), skinFile.length()) {
        if (skinFile.exists()) {
            try {
                Image.makeFromEncoded(skinFile.readBytes())
            } catch (_: Exception) {
                null
            }
        } else null
    }

    // Fast pixel transparency checker for overlay layers
    val isRegionVisible = remember(skinFile.absolutePath, skinFile.lastModified()) {
        if (!skinFile.exists()) return@remember { _: Int, _: Int, _: Int, _: Int -> true }
        val cacheKey = "${skinFile.absolutePath}_${skinFile.lastModified()}"
        skinTransparencyCache.getOrPut(cacheKey) {
            try {
                val bImg = ImageIO.read(skinFile)
                if (bImg == null) return@getOrPut { _: Int, _: Int, _: Int, _: Int -> true }
                val imgW = bImg.width
                val imgH = bImg.height
                val checkRegion: (Int, Int, Int, Int) -> Boolean = { u, v, rw, rh ->
                    var found = false
                    val maxY = (v + rh).coerceAtMost(imgH)
                    val maxX = (u + rw).coerceAtMost(imgW)
                    for (y in v.coerceAtLeast(0) until maxY) {
                        for (x in u.coerceAtLeast(0) until maxX) {
                            if (((bImg.getRGB(x, y) ushr 24) and 0xFF) > 12) {
                                found = true
                                break
                            }
                        }
                        if (found) break
                    }
                    found
                }
                checkRegion
            } catch (_: Exception) {
                { _: Int, _: Int, _: Int, _: Int -> true }
            }
        }
    }

    // Cached Skia color filters for face shading (zero allocation during render loop)
    val shadeFilters = remember {
        val shades = floatArrayOf(1.0f, 0.85f, 0.78f, 0.72f, 0.68f, 0.50f)
        val map = HashMap<Float, ColorFilter>()
        for (shade in shades) {
            val shadeInt = (shade * 255f).toInt().coerceIn(0, 255)
            val shadeColor = (0xFF shl 24) or (shadeInt shl 16) or (shadeInt shl 8) or shadeInt
            map[shade] = ColorFilter.makeBlend(shadeColor, BlendMode.MODULATE)
        }
        map
    }

    // Pre-cached dst Rectangles for standard face dimensions (zero allocation)
    val dstRectCache = remember {
        val map = HashMap<Long, Rect>()
        val dims = listOf(
            8f to 8f, 8f to 4f, 4f to 8f, 4f to 4f,
            8f to 12f, 4f to 12f, 12f to 4f
        )
        for ((w, h) in dims) {
            val key = (w.toRawBits().toLong() shl 32) or (h.toRawBits().toLong() and 0xFFFFFFFFL)
            map[key] = Rect.makeXYWH(0f, 0f, w, h)
        }
        map
    }

    // Pre-allocated reusable render face pool and active list
    val renderFaces = remember { Array(72) { RenderFace() } }
    val renderList = remember { ArrayList<RenderFace>(72) }

    val paint = remember {
        Paint().apply {
            isAntiAlias = false
        }
    }
    val samplingMode = remember { FilterMipmap(FilterMode.NEAREST, MipmapMode.NONE) }

    // Paced animation ticker isolated in its own GPU layer (pauses during dialogs, 24fps in STAND / 60fps in WALK-RUN)
    val isDialogOverlayOpen = com.el_launcher.service.ConfigService.isSettingsOpen ||
        com.el_launcher.service.GameConsoleService.isConsoleOpen

    LaunchedEffect(animation, isDialogOverlayOpen) {
        if (isDialogOverlayOpen) return@LaunchedEffect
        val baseStart = Skin3DViewerState.baseStartTimeMillis
        val delayMs = if (animation == SkinAnimation.STAND) 42L else 16L
        while (true) {
            timeMillis = System.currentTimeMillis() - baseStart
            kotlinx.coroutines.delay(delayMs)
        }
    }

    Column(
        modifier = modifier,
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        // 3D Canvas with drag-to-rotate support
        Box(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .pointerHoverIcon(PointerIcon.Hand)
                .pointerInput(Unit) {
                    detectDragGestures { change, dragAmount ->
                        change.consume()
                        val newYaw = yaw + dragAmount.x * 0.015f
                        yaw = newYaw
                        Skin3DViewerState.yaw = newYaw
                        val newPitch = (pitch + dragAmount.y * 0.015f).coerceIn(-0.85f, 0.85f)
                        pitch = newPitch
                        Skin3DViewerState.pitch = newPitch
                    }
                },
            contentAlignment = Alignment.Center
        ) {
            Canvas(modifier = Modifier.fillMaxSize().graphicsLayer()) {
                val currentImage = skiaImage ?: return@Canvas

                val w = size.width
                val h = size.height
                val cx = w / 2f
                val cy = h / 2f + 16f
                val scale = min(w, h) / 46f

                val timeSec = timeMillis / 1000f

                // Animation variables
                var headPitch = 0f
                var headYaw = 0f
                var headRoll = 0f
                var armR_X = 0f
                var armR_Y = 0f
                var armR_Z = 0f
                var armL_X = 0f
                var armL_Z = 0f
                var legR_X = 0f
                var legL_X = 0f

                when (animation) {
                    SkinAnimation.STAND -> {
                        val t = timeSec * 1.8f
                        headYaw = sin(t * 0.7f) * 0.03f
                        headPitch = sin(t * 0.5f) * 0.02f
                        armR_X = 0f
                        armR_Y = 0f
                        armR_Z = 0f
                        armL_X = 0f
                        armL_Z = 0f
                    }
                    SkinAnimation.WALK -> {
                        val t = timeSec * 4.8f
                        armR_X = sin(t) * 0.55f
                        armL_X = -sin(t) * 0.55f
                        legR_X = -sin(t) * 0.55f
                        legL_X = sin(t) * 0.55f
                        headYaw = sin(t * 0.5f) * 0.04f
                        armR_Z = 0f
                        armL_Z = 0f
                    }
                    SkinAnimation.RUN -> {
                        val t = timeSec * 8.2f
                        armR_X = sin(t) * 1.15f
                        armL_X = -sin(t) * 1.15f
                        legR_X = -sin(t) * 1.15f
                        legL_X = sin(t) * 1.15f
                        headYaw = sin(t * 0.5f) * 0.07f
                        headPitch = 0.12f
                        armR_Z = 0f
                        armL_Z = 0f
                    }
                }

                val cosYaw = cos(yaw)
                val sinYaw = sin(yaw)
                val cosPitch = cos(pitch)
                val sinPitch = sin(pitch)

                var renderFaceCount = 0
                renderList.clear()

                val is64x64 = currentImage.width == currentImage.height
                val uvScaleX = currentImage.width / 64f
                val uvScaleY = currentImage.height / if (is64x64) 64f else 32f

                fun addFace(
                    limbId: Int,
                    isOverlay: Boolean,
                    p00x: Float, p00y: Float, p00z: Float,
                    p10x: Float, p10y: Float, p10z: Float,
                    p01x: Float, p01y: Float, p01z: Float,
                    normX: Float, normY: Float, normZ: Float,
                    u0: Float, v0: Float, uw: Float, vh: Float,
                    shade: Float,
                    rx: Float, ry: Float, rz: Float,
                    px: Float, py: Float, pz: Float
                ) {
                    if (isOverlay && !isRegionVisible(u0.toInt(), v0.toInt(), uw.toInt(), vh.toInt())) {
                        return
                    }

                    // Fast local rotation and translation
                    val cosRx = cos(rx); val sinRx = sin(rx)
                    val cosRy = cos(ry); val sinRy = sin(ry)
                    val cosRz = cos(rz); val sinRz = sin(rz)

                    fun rotL(vx: Float, vy: Float, vz: Float, isNorm: Boolean): FloatArray {
                        val dx = if (isNorm) vx else vx - px
                        val dy = if (isNorm) vy else vy - py
                        val dz = if (isNorm) vz else vz - pz

                        val y1 = dy * cosRx - dz * sinRx
                        val z1 = dy * sinRx + dz * cosRx
                        val x1 = dx

                        val x2 = x1 * cosRy + z1 * sinRy
                        val z2 = -x1 * sinRy + z1 * cosRy
                        val y2 = y1

                        val x3 = x2 * cosRz - y2 * sinRz
                        val y3 = x2 * sinRz + y2 * cosRz
                        val z3 = z2

                        return floatArrayOf(
                            if (isNorm) x3 else x3 + px,
                            if (isNorm) y3 else y3 + py,
                            if (isNorm) z3 else z3 + pz
                        )
                    }

                    val rn = rotL(normX, normY, normZ, true)

                    // Camera normal Z for backface culling (strict <= 0f)
                    val camNormZ = rn[1] * sinPitch + (-rn[0] * sinYaw + rn[2] * cosYaw) * cosPitch
                    if (camNormZ <= 0.0001f) return

                    val r00 = rotL(p00x, p00y, p00z, false)
                    val r10 = rotL(p10x, p10y, p10z, false)
                    val r01 = rotL(p01x, p01y, p01z, false)

                    fun proj(wx: Float, wy: Float, wz: Float): FloatArray {
                        val yRel = wy - 16f
                        val cx1 = wx * cosYaw + wz * sinYaw
                        val cz1 = -wx * sinYaw + wz * cosYaw
                        val cy2 = yRel * cosPitch - cz1 * sinPitch
                        val cz2 = yRel * sinPitch + cz1 * cosPitch
                        return floatArrayOf(cx1 * scale + cx, -cy2 * scale + cy, cz2)
                    }

                    val s00 = proj(r00[0], r00[1], r00[2])
                    val s10 = proj(r10[0], r10[1], r10[2])
                    val s01 = proj(r01[0], r01[1], r01[2])

                    // True quad center depth
                    val depth = (s10[2] + s01[2]) * 0.5f

                    val rf = renderFaces[renderFaceCount++]
                    rf.limbId = limbId
                    rf.isOverlay = isOverlay
                    rf.depth = depth
                    rf.sortDepth = depth + if (isOverlay) 0.05f else 0.0f
                    rf.s00x = s00[0]; rf.s00y = s00[1]
                    rf.s10x = s10[0]; rf.s10y = s10[1]
                    rf.s01x = s01[0]; rf.s01y = s01[1]
                    rf.w = uw
                    rf.h = vh
                    rf.srcRect = Rect.makeXYWH(u0 * uvScaleX, v0 * uvScaleY, uw * uvScaleX, vh * uvScaleY)

                    val key = (uw.toRawBits().toLong() shl 32) or (vh.toRawBits().toLong() and 0xFFFFFFFFL)
                    rf.dstRect = dstRectCache[key] ?: Rect.makeXYWH(0f, 0f, uw, vh)
                    rf.shadeFilter = shadeFilters[shade]

                    renderList.add(rf)
                }

                fun addBox(
                    limbId: Int,
                    minX: Float, minY: Float, minZ: Float, maxX: Float, maxY: Float, maxZ: Float,
                    uTop: Float, vTop: Float, uBot: Float, vBot: Float,
                    uR: Float, vR: Float, uF: Float, vF: Float, uL: Float, vL: Float, uB: Float, vB: Float,
                    wPixels: Float, hPixels: Float, dPixels: Float,
                    rx: Float = 0f, ry: Float = 0f, rz: Float = 0f,
                    px: Float = 0f, py: Float = 0f, pz: Float = 0f,
                    isOverlay: Boolean = false
                ) {
                    // Front (+Z)
                    addFace(limbId, isOverlay, minX, maxY, maxZ, maxX, maxY, maxZ, minX, minY, maxZ,
                        0f, 0f, 1f, uF, vF, wPixels, hPixels, 0.85f, rx, ry, rz, px, py, pz)
                    // Back (-Z)
                    addFace(limbId, isOverlay, maxX, maxY, minZ, minX, maxY, minZ, maxX, minY, minZ,
                        0f, 0f, -1f, uB, vB, wPixels, hPixels, 0.72f, rx, ry, rz, px, py, pz)
                    // Top (+Y)
                    addFace(limbId, isOverlay, minX, maxY, minZ, maxX, maxY, minZ, minX, maxY, maxZ,
                        0f, 1f, 0f, uTop, vTop, wPixels, dPixels, 1.0f, rx, ry, rz, px, py, pz)
                    // Bottom (-Y)
                    addFace(limbId, isOverlay, minX, minY, maxZ, maxX, minY, maxZ, minX, minY, minZ,
                        0f, -1f, 0f, uBot, vBot, wPixels, dPixels, 0.5f, rx, ry, rz, px, py, pz)
                    // Right (-X)
                    addFace(limbId, isOverlay, minX, maxY, minZ, minX, maxY, maxZ, minX, minY, minZ,
                        -1f, 0f, 0f, uR, vR, dPixels, hPixels, 0.68f, rx, ry, rz, px, py, pz)
                    // Left (+X)
                    addFace(limbId, isOverlay, maxX, maxY, maxZ, maxX, maxY, minZ, maxX, minY, maxZ,
                        1f, 0f, 0f, uL, vL, dPixels, hPixels, 0.78f, rx, ry, rz, px, py, pz)
                }

                val isSlim = is64x64 &&
                    !isRegionVisible((54 * uvScaleX).toInt(), (20 * uvScaleY).toInt(), (2 * uvScaleX).toInt().coerceAtLeast(1), (12 * uvScaleY).toInt().coerceAtLeast(1)) &&
                    !isRegionVisible((46 * uvScaleX).toInt(), (52 * uvScaleY).toInt(), (2 * uvScaleX).toInt().coerceAtLeast(1), (12 * uvScaleY).toInt().coerceAtLeast(1))
                val armW = if (isSlim) 3f else 4f

                // 1. Head (Limb 0)
                addBox(
                    limbId = 0,
                    minX = -4f, minY = 24f, minZ = -4f, maxX = 4f, maxY = 32f, maxZ = 4f,
                    uTop = 8f, vTop = 0f, uBot = 16f, vBot = 0f,
                    uR = 0f, vR = 8f, uF = 8f, vF = 8f, uL = 16f, vL = 8f, uB = 24f, vB = 8f,
                    wPixels = 8f, hPixels = 8f, dPixels = 8f,
                    rx = headPitch, ry = headYaw, rz = headRoll,
                    px = 0f, py = 24f, pz = 0f
                )

                // 1b. Head Overlay (Hat / 3D Hair / Hood)
                addBox(
                    limbId = 0,
                    minX = -4.25f, minY = 24f, minZ = -4.25f, maxX = 4.25f, maxY = 32.25f, maxZ = 4.25f,
                    uTop = 40f, vTop = 0f, uBot = 48f, vBot = 0f,
                    uR = 32f, vR = 8f, uF = 40f, vF = 8f, uL = 48f, vL = 8f, uB = 56f, vB = 8f,
                    wPixels = 8f, hPixels = 8f, dPixels = 8f,
                    rx = headPitch, ry = headYaw, rz = headRoll,
                    px = 0f, py = 24f, pz = 0f,
                    isOverlay = true
                )

                // 2. Torso (Limb 1)
                addBox(
                    limbId = 1,
                    minX = -4f, minY = 12f, minZ = -2f, maxX = 4f, maxY = 24f, maxZ = 2f,
                    uTop = 20f, vTop = 16f, uBot = 28f, vBot = 16f,
                    uR = 16f, vR = 20f, uF = 20f, vF = 20f, uL = 28f, vL = 20f, uB = 32f, vB = 20f,
                    wPixels = 8f, hPixels = 12f, dPixels = 4f,
                    rx = 0f, ry = 0f, rz = 0f,
                    px = 0f, py = 12f, pz = 0f
                )

                // 2b. Torso Overlay (3D Jacket)
                if (is64x64) {
                    addBox(
                        limbId = 1,
                        minX = -4.2f, minY = 12.05f, minZ = -2.2f, maxX = 4.2f, maxY = 23.95f, maxZ = 2.2f,
                        uTop = 20f, vTop = 32f, uBot = 28f, vBot = 32f,
                        uR = 16f, vR = 36f, uF = 20f, vF = 36f, uL = 28f, vL = 36f, uB = 32f, vB = 36f,
                        wPixels = 8f, hPixels = 12f, dPixels = 4f,
                        rx = 0f, ry = 0f, rz = 0f,
                        px = 0f, py = 12f, pz = 0f,
                        isOverlay = true
                    )
                }

                // 3. Right Arm (Limb 2)
                addBox(
                    limbId = 2,
                    minX = -4f - armW, minY = 12f, minZ = -2f, maxX = -4f, maxY = 24f, maxZ = 2f,
                    uTop = 44f, vTop = 16f, uBot = 44f + armW, vBot = 16f,
                    uR = 40f, vR = 20f, uF = 44f, vF = 20f, uL = 44f + armW, vL = 20f, uB = 48f + armW, vB = 20f,
                    wPixels = armW, hPixels = 12f, dPixels = 4f,
                    rx = armR_X, ry = armR_Y, rz = armR_Z,
                    px = -5f, py = 22f, pz = 0f
                )

                // 3b. Right Arm Overlay (3D Sleeve)
                if (is64x64) {
                    addBox(
                        limbId = 2,
                        minX = -4f - armW - 0.2f, minY = 11.9f, minZ = -2.2f, maxX = -3.85f, maxY = 23.98f, maxZ = 2.2f,
                        uTop = 44f, vTop = 32f, uBot = 44f + armW, vBot = 32f,
                        uR = 40f, vR = 36f, uF = 44f, vF = 36f, uL = 44f + armW, vL = 36f, uB = 48f + armW, vB = 36f,
                        wPixels = armW, hPixels = 12f, dPixels = 4f,
                        rx = armR_X, ry = armR_Y, rz = armR_Z,
                        px = -5f, py = 22f, pz = 0f,
                        isOverlay = true
                    )
                }

                // 4. Left Arm (Limb 3)
                addBox(
                    limbId = 3,
                    minX = 4f, minY = 12f, minZ = -2f, maxX = 4f + armW, maxY = 24f, maxZ = 2f,
                    uTop = if (is64x64) 36f else 44f, vTop = if (is64x64) 48f else 16f,
                    uBot = if (is64x64) 36f + armW else 44f + armW, vBot = if (is64x64) 48f else 16f,
                    uR = if (is64x64) 32f else 40f, vR = if (is64x64) 52f else 20f,
                    uF = if (is64x64) 36f else 44f, vF = if (is64x64) 52f else 20f,
                    uL = if (is64x64) 36f + armW else 44f + armW, vL = if (is64x64) 52f else 20f,
                    uB = if (is64x64) 40f + armW else 48f + armW, vB = if (is64x64) 52f else 20f,
                    wPixels = armW, hPixels = 12f, dPixels = 4f,
                    rx = armL_X, ry = 0f, rz = armL_Z,
                    px = 5f, py = 22f, pz = 0f
                )

                // 4b. Left Arm Overlay (3D Sleeve)
                if (is64x64) {
                    addBox(
                        limbId = 3,
                        minX = 3.85f, minY = 11.9f, minZ = -2.2f, maxX = 4f + armW + 0.2f, maxY = 23.98f, maxZ = 2.2f,
                        uTop = 52f, vTop = 48f, uBot = 52f + armW, vBot = 48f,
                        uR = 48f, vR = 52f, uF = 52f, vF = 52f, uL = 52f + armW, vL = 52f, uB = 56f + armW, vB = 52f,
                        wPixels = armW, hPixels = 12f, dPixels = 4f,
                        rx = armL_X, ry = 0f, rz = armL_Z,
                        px = 5f, py = 22f, pz = 0f,
                        isOverlay = true
                    )
                }

                // 5. Right Leg (Limb 4)
                addBox(
                    limbId = 4,
                    minX = -4f, minY = 0f, minZ = -2f, maxX = 0f, maxY = 12f, maxZ = 2f,
                    uTop = 4f, vTop = 16f, uBot = 8f, vBot = 16f,
                    uR = 0f, vR = 20f, uF = 4f, vF = 20f, uL = 8f, vL = 20f, uB = 12f, vB = 20f,
                    wPixels = 4f, hPixels = 12f, dPixels = 4f,
                    rx = legR_X, ry = 0f, rz = 0f,
                    px = -1.9f, py = 12f, pz = 0f
                )

                // 5b. Right Leg Overlay (3D Pants)
                if (is64x64) {
                    addBox(
                        limbId = 4,
                        minX = -4.2f, minY = -0.1f, minZ = -2.2f, maxX = 0.1f, maxY = 11.95f, maxZ = 2.2f,
                        uTop = 4f, vTop = 32f, uBot = 8f, vBot = 32f,
                        uR = 0f, vR = 36f, uF = 4f, vF = 36f, uL = 8f, vL = 36f, uB = 12f, vB = 36f,
                        wPixels = 4f, hPixels = 12f, dPixels = 4f,
                        rx = legR_X, ry = 0f, rz = 0f,
                        px = -1.9f, py = 12f, pz = 0f,
                        isOverlay = true
                    )
                }

                // 6. Left Leg (Limb 5)
                addBox(
                    limbId = 5,
                    minX = 0f, minY = 0f, minZ = -2f, maxX = 4f, maxY = 12f, maxZ = 2f,
                    uTop = if (is64x64) 20f else 4f, vTop = if (is64x64) 48f else 16f,
                    uBot = if (is64x64) 24f else 8f, vBot = if (is64x64) 48f else 16f,
                    uR = if (is64x64) 16f else 0f, vR = if (is64x64) 52f else 20f,
                    uF = if (is64x64) 20f else 4f, vF = if (is64x64) 52f else 20f,
                    uL = if (is64x64) 24f else 8f, vL = if (is64x64) 52f else 20f,
                    uB = if (is64x64) 28f else 12f, vB = if (is64x64) 52f else 20f,
                    wPixels = 4f, hPixels = 12f, dPixels = 4f,
                    rx = legL_X, ry = 0f, rz = 0f,
                    px = 1.9f, py = 12f, pz = 0f
                )

                // 6b. Left Leg Overlay (3D Pants)
                if (is64x64) {
                    addBox(
                        limbId = 5,
                        minX = -0.1f, minY = -0.1f, minZ = -2.2f, maxX = 4.2f, maxY = 11.95f, maxZ = 2.2f,
                        uTop = 4f, vTop = 48f, uBot = 8f, vBot = 48f,
                        uR = 0f, vR = 52f, uF = 4f, vF = 52f, uL = 8f, vL = 52f, uB = 12f, vB = 52f,
                        wPixels = 4f, hPixels = 12f, dPixels = 4f,
                        rx = legL_X, ry = 0f, rz = 0f,
                        px = 1.9f, py = 12f, pz = 0f,
                        isOverlay = true
                    )
                }

                // Sort visible faces back to front with overlay guarantee
                renderList.sortBy { it.sortDepth }

                // Draw each face as an affine-transformed single textured quad directly via Skia
                drawIntoCanvas { canvas ->
                    val native = canvas.nativeCanvas

                    for (i in 0 until renderList.size) {
                        val f = renderList[i]
                        native.save()

                        val m00 = (f.s10x - f.s00x) / f.w
                        val m01 = (f.s01x - f.s00x) / f.h
                        val m02 = f.s00x

                        val m10 = (f.s10y - f.s00y) / f.w
                        val m11 = (f.s01y - f.s00y) / f.h
                        val m12 = f.s00y

                        native.concat(Matrix33(m00, m01, m02, m10, m11, m12, 0f, 0f, 1f))
                        paint.colorFilter = f.shadeFilter
                        native.drawImageRect(currentImage, f.srcRect, f.dstRect, samplingMode, paint, true)

                        native.restore()
                    }
                }
            }
        }

        Spacer(Modifier.height(16.dp))

        // 3 animation buttons in one balanced row
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            SkinAnimation.values().forEach { anim ->
                val isSelected = anim == animation
                PixelButton(
                    text = anim.displayName,
                    onClick = {
                        animation = anim
                        Skin3DViewerState.animation = anim
                    },
                    style = if (isSelected) PixelButtonStyle.AMBER else PixelButtonStyle.DARK_GRAY,
                    height = 46.dp,
                    fontSize = 16,
                    horizontalPadding = 12.dp,
                    modifier = Modifier.weight(1f)
                )
            }
        }
    }
}
