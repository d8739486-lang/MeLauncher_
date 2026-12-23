package com.el_launcher.ui.components

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.painter.BitmapPainter
import androidx.compose.ui.graphics.toComposeImageBitmap
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.el_launcher.model.Account
import com.el_launcher.model.AccountType
import com.el_launcher.service.ElyByAuthService
import java.awt.image.BufferedImage
import java.io.File
import javax.imageio.ImageIO

object SkinHeadCache {
    private val cache = mutableMapOf<String, ImageBitmap>()

    fun getHeadBitmap(skinFile: File): ImageBitmap? {
        if (!skinFile.exists()) return null
        val key = "${skinFile.absolutePath}_${skinFile.lastModified()}"
        return cache.getOrPut(key) {
            try {
                val src = ImageIO.read(skinFile) ?: return null
                val head = BufferedImage(8, 8, BufferedImage.TYPE_INT_ARGB)
                val g = head.createGraphics()

                // 1. Base head front face: x=8..15, y=8..15
                g.drawImage(src, 0, 0, 8, 8, 8, 8, 16, 16, null)

                // 2. Hat / Helmet overlay front face: x=40..47, y=8..15 (if texture is at least 48px wide)
                if (src.width >= 48 && src.height >= 16) {
                    g.drawImage(src, 0, 0, 8, 8, 40, 8, 48, 16, null)
                }

                g.dispose()
                head.toComposeImageBitmap()
            } catch (_: Exception) {
                return null
            }
        }
    }
}

@Composable
fun AccountAvatar(
    account: Account?,
    size: Dp = 44.dp,
    modifier: Modifier = Modifier
) {
    val isElyBy = account?.type == AccountType.ELY_BY
    val skinFile = remember(account?.id, account?.username, isElyBy) {
        ElyByAuthService.getSkinFileForAccount(account)
    }

    val headBitmap = remember(skinFile.absolutePath, skinFile.lastModified()) {
        SkinHeadCache.getHeadBitmap(skinFile)
    }

    Box(
        modifier = modifier
            .size(size)
            .background(Color(0xFF2E2926))
            .border(1.5.dp, Color(0xFF141211)),
        contentAlignment = Alignment.Center
    ) {
        if (headBitmap != null) {
            Image(
                bitmap = headBitmap,
                contentDescription = account?.username ?: "Avatar",
                filterQuality = FilterQuality.None,
                modifier = Modifier.fillMaxSize()
            )
        } else {
            // Fallback: steve.png if available
            val fallbackBitmap = remember {
                com.el_launcher.service.ResourceService.loadBitmap("icons/steve.png")
            }
            if (fallbackBitmap != null) {
                Image(
                    bitmap = fallbackBitmap,
                    contentDescription = "Steve Avatar",
                    filterQuality = FilterQuality.None,
                    modifier = Modifier.fillMaxSize()
                )
            }
        }
    }
}

@Composable
fun ElyByLogo(
    modifier: Modifier = Modifier,
    size: Dp = 14.dp
) {
    val elyBitmap = remember {
        com.el_launcher.service.ResourceService.loadBitmap("icons/elyby.png")
    }

    if (elyBitmap != null) {
        Image(
            bitmap = elyBitmap,
            contentDescription = "Ely.by",
            modifier = modifier.size(size)
        )
    }
}


