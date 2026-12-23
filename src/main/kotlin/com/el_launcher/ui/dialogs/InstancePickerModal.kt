package com.el_launcher.ui.dialogs

import androidx.compose.animation.*
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.loadImageBitmap
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.el_launcher.model.Instance
import com.el_launcher.model.ModLoader
import com.el_launcher.service.ConfigService
import com.el_launcher.ui.components.FramedCoverImage
import com.el_launcher.ui.components.PixelButton
import com.el_launcher.ui.components.PixelButtonStyle
import com.el_launcher.ui.components.PixelPanel
import com.el_launcher.ui.theme.MinecraftFontFamily
import com.el_launcher.ui.theme.MinecraftTypography
import java.io.File

@Composable
fun InstancePickerModal(
    selectedInstanceId: String?,
    onSelectInstance: (Instance) -> Unit,
    onClose: () -> Unit
) {
    val instances = ConfigService.config.instances

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(com.el_launcher.ui.theme.themed(Color(0xFF141211)))
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onClose
            ),
        contentAlignment = Alignment.Center
    ) {
        PixelPanel(
            modifier = Modifier
                .width(820.dp)
                .fillMaxHeight(0.82f)
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = {}
                ),
            innerPadding = 20.dp
        ) {
            Column(modifier = Modifier.fillMaxSize()) {
                // Header
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "Выбор сборки",
                        style = MinecraftTypography.Header.copy(
                            fontSize = 20.sp,
                            fontWeight = FontWeight.Bold
                        ),
                        color = Color.White
                    )

                    Spacer(Modifier.weight(1f))

                    PixelButton(
                        text = "X",
                        onClick = onClose,
                        style = PixelButtonStyle.GRAY,
                        height = 36.dp,
                        fontSize = 16
                    )
                }

                Spacer(Modifier.height(16.dp))

                if (instances.isEmpty()) {
                    Box(
                        modifier = Modifier.weight(1f).fillMaxWidth(),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = "Нет доступных сборок",
                            style = MinecraftTypography.Body.copy(fontSize = 16.sp),
                            color = Color.Gray
                        )
                    }
                } else {
                    LazyVerticalGrid(
                        columns = GridCells.Adaptive(minSize = 220.dp),
                        modifier = Modifier.weight(1f).fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(14.dp),
                        verticalArrangement = Arrangement.spacedBy(14.dp)
                    ) {
                        items(instances, key = { it.id }) { inst ->
                            val isSelected = inst.id == selectedInstanceId
                            val coverFile = remember(inst.iconPath) {
                                if (!inst.iconPath.isNullOrBlank()) {
                                    val custom = File(inst.iconPath)
                                    if (custom.isAbsolute && custom.exists()) custom
                                    else com.el_launcher.service.ResourceService.getFile(inst.iconPath)
                                } else com.el_launcher.service.ResourceService.getFile("textures/blank_painting.png")
                            }

                            val loaderPath = when (inst.loader) {
                                ModLoader.FABRIC -> "loaders/fabric.png"
                                ModLoader.FORGE -> "loaders/forge.png"
                                ModLoader.NEOFORGE -> "loaders/neoforge.png"
                                ModLoader.VANILLA -> "loaders/vanilla.png"
                            }
                            val loaderBitmap = remember(loaderPath) {
                                com.el_launcher.service.ResourceService.loadBitmap(loaderPath)
                            }

                            PixelPanel(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable {
                                        ConfigService.selectInstance(inst.id)
                                        onSelectInstance(inst)
                                        onClose()
                                    },
                                innerPadding = 12.dp,
                                backgroundColor = if (isSelected) com.el_launcher.ui.theme.themed(Color(0xFF2E2A27)) else com.el_launcher.ui.theme.themed(Color(0xFF221F1D))
                            ) {
                                Column(modifier = Modifier.fillMaxWidth()) {
                                    FramedCoverImage(
                                        coverFile = coverFile,
                                        contentDescription = inst.name,
                                        frameId = com.el_launcher.service.QuestService.getFrameForInstance(inst),
                                        modifier = Modifier.fillMaxWidth()
                                    )

                                    Spacer(Modifier.height(8.dp))

                                    Text(
                                        text = inst.name,
                                        fontFamily = MinecraftFontFamily,
                                        fontSize = 15.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = Color.White,
                                        maxLines = 1
                                    )

                                    Spacer(Modifier.height(4.dp))

                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        if (loaderBitmap != null) {
                                            Image(
                                                bitmap = loaderBitmap,
                                                contentDescription = inst.loader.displayName,
                                                modifier = Modifier.size(14.dp)
                                            )
                                            Spacer(Modifier.width(6.dp))
                                        }
                                        Text(
                                            text = "${inst.gameVersion} • ${inst.loader.displayName}",
                                            fontFamily = MinecraftFontFamily,
                                            fontSize = 12.sp,
                                            color = Color.Gray
                                        )
                                    }

                                    Spacer(Modifier.height(10.dp))

                                    PixelButton(
                                        text = if (isSelected) "Выбрано" else "Выбрать",
                                        onClick = {
                                            ConfigService.selectInstance(inst.id)
                                            onSelectInstance(inst)
                                            onClose()
                                        },
                                        style = if (isSelected) PixelButtonStyle.GREEN else PixelButtonStyle.GRAY,
                                        height = 34.dp,
                                        fontSize = 13
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
