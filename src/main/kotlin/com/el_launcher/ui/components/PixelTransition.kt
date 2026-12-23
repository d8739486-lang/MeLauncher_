package com.el_launcher.ui.components

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.ShaderBrush
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import org.jetbrains.skia.RuntimeEffect
import org.jetbrains.skia.RuntimeShaderBuilder

private const val DITHER_WAVE_SKSL = """
uniform float progress;
uniform float blockSize;
uniform float2 resolution;
uniform float direction;

half4 main(float2 coord) {
    float2 block = floor(coord / blockSize);
    float blockY = (block.y * blockSize) / resolution.y;
    if (direction < 0.0) {
        blockY = 1.0 - blockY;
    }
    
    float waveWidth = 0.14;
    float lead = progress * (1.0 + waveWidth);
    float localProgress = (lead - blockY) / waveWidth;
    
    if (localProgress <= 0.0) {
        return half4(1.0, 1.0, 1.0, 0.0);
    }
    if (localProgress >= 1.0) {
        return half4(1.0, 1.0, 1.0, 1.0);
    }
    
    float rnd = fract(sin(dot(block, float2(12.9898, 78.233))) * 43758.5453);
    float a = step(rnd, localProgress);
    return half4(1.0, 1.0, 1.0, a);
}
"""

val pixelDitherRuntimeEffect: RuntimeEffect? by lazy {
    try {
        RuntimeEffect.makeForShader(DITHER_WAVE_SKSL)
    } catch (_: Exception) {
        null
    }
}

@Composable
fun PixelDitherTransition(
    targetScreen: String,
    modifier: Modifier = Modifier,
    blockSizeDp: Float = 12f,
    durationMillis: Int = 800,
    content: @Composable (String) -> Unit
) {
    val density = LocalDensity.current.density
    val blockSizePx = blockSizeDp * density

    var currentScreen by remember { mutableStateOf(targetScreen) }
    var previousScreen by remember { mutableStateOf<String?>(null) }
    var isTransitioning by remember { mutableStateOf(false) }
    var transitionDirection by remember { mutableStateOf(1f) }

    val animProgress = remember { Animatable(1f) }

    val runtimeEffect = remember { pixelDitherRuntimeEffect }

    LaunchedEffect(targetScreen) {
        if (targetScreen != currentScreen) {
            transitionDirection = if (targetScreen == "Главная") -1f else 1f
            previousScreen = currentScreen
            currentScreen = targetScreen
            isTransitioning = true
            animProgress.snapTo(0f)
            animProgress.animateTo(
                targetValue = 1f,
                animationSpec = tween(durationMillis = durationMillis, easing = FastOutSlowInEasing)
            )
            isTransitioning = false
            previousScreen = null
        }
    }

    Box(modifier = modifier) {
        val prev = previousScreen
        if (isTransitioning && prev != null) {
            // Previous screen underneath
            Box(modifier = Modifier.fillMaxSize()) {
                content(prev)
            }

            // Current (incoming) screen on top with cascading GPU pixel wave dissolve
            val progressVal = animProgress.value
            val effect = runtimeEffect
            val dir = transitionDirection
            if (effect != null) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .graphicsLayer {
                            compositingStrategy = CompositingStrategy.Offscreen
                        }
                        .drawWithContent {
                            drawContent()
                            val builder = RuntimeShaderBuilder(effect)
                            builder.uniform("progress", progressVal)
                            builder.uniform("blockSize", blockSizePx)
                            builder.uniform("resolution", size.width, size.height)
                            builder.uniform("direction", dir)
                            val shader = builder.makeShader()
                            drawRect(
                                brush = ShaderBrush(shader),
                                blendMode = BlendMode.DstIn
                            )
                        }
                ) {
                    content(currentScreen)
                }
            } else {
                // Fallback if shader unsupported: fast crossfade
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .graphicsLayer { alpha = progressVal }
                ) {
                    content(currentScreen)
                }
            }
        } else {
            // No transition active: pure direct render, zero overhead
            Box(modifier = Modifier.fillMaxSize()) {
                content(currentScreen)
            }
        }
    }
}
