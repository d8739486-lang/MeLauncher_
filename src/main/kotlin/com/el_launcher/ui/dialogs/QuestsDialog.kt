package com.el_launcher.ui.dialogs

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ScrollbarStyle
import androidx.compose.foundation.VerticalScrollbar
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollbarAdapter
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.el_launcher.service.ConfigService
import com.el_launcher.service.QuestService
import com.el_launcher.ui.components.FramedCoverImage
import com.el_launcher.ui.components.PixelButton
import com.el_launcher.ui.components.PixelButtonStyle
import com.el_launcher.ui.components.PixelPanel
import com.el_launcher.ui.components.PixelProgressBar
import com.el_launcher.ui.theme.MinecraftFontFamily
import com.el_launcher.ui.theme.ThemeManager
import com.el_launcher.ui.theme.themed

@Composable
fun QuestsDialog(
    instanceId: String? = null,
    onDismiss: () -> Unit
) {
    @Suppress("UNUSED_VARIABLE")
    val tick = QuestService.frameUpdateTick
    val cfg = ConfigService.config
    val selectedInstance = cfg.instances.find { it.id == (instanceId ?: cfg.selectedInstanceId) } ?: cfg.instances.firstOrNull()
    val selectedFrame = QuestService.getFrameForInstance(selectedInstance)
    val previewCoverPath = selectedInstance?.iconPath
    val isWinter = ThemeManager.isWinter

    var activeTab by remember { mutableStateOf("Рамки") }
    var lockedNotice by remember { mutableStateOf<String?>(null) }

    val frames = remember(tick) {
        QuestService.visibleFrames(cfg)
    }
    val unlockedFramesCount = remember(tick, cfg) {
        frames.count { QuestService.isFrameUnlocked(it.id, cfg) }
    }
    val claimedQuestsCount = remember(tick, cfg) {
        QuestService.quests.count { QuestService.isQuestClaimed(it.id, cfg) }
    }

    val scrollbarStyle = remember(isWinter) {
        ScrollbarStyle(
            minimalHeight = 44.dp,
            thickness = 10.dp,
            shape = RectangleShape,
            hoverDurationMillis = 180,
            unhoverColor = if (isWinter) Color(0xFF3A6A9B) else Color(0xFF5A544F),
            hoverColor = if (isWinter) Color(0xFF6BC6F5) else Color(0xFF88E042)
        )
    }

    val accentColor = if (isWinter) Color(0xFFFFD54F) else Color(0xFF88E042)
    val dividerColor = themed(Color(0xFF36302C))

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(themed(Color(0xD90D0C0B)))
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onDismiss
            ),
        contentAlignment = Alignment.Center
    ) {
        PixelPanel(
            modifier = Modifier
                .width(1020.dp)
                .height(820.dp)
                .graphicsLayer()
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = {}
                ),
            innerPadding = 26.dp
        ) {
            Column(modifier = Modifier.fillMaxSize()) {
                // Верхняя панель вкладок и счётчика
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    PixelButton(
                        text = "Рамки",
                        onClick = {
                            activeTab = "Рамки"
                            lockedNotice = null
                        },
                        style = if (activeTab == "Рамки") PixelButtonStyle.AMBER else PixelButtonStyle.GRAY,
                        height = 48.dp,
                        fontSize = 17,
                        horizontalPadding = 28.dp
                    )
                    Spacer(Modifier.width(12.dp))
                    PixelButton(
                        text = "Квесты",
                        onClick = {
                            activeTab = "Квесты"
                            lockedNotice = null
                        },
                        style = if (activeTab == "Квесты") PixelButtonStyle.AMBER else PixelButtonStyle.GRAY,
                        height = 48.dp,
                        fontSize = 17,
                        horizontalPadding = 28.dp
                    )

                    Spacer(Modifier.weight(1f))

                    Text(
                        text = if (activeTab == "Рамки") {
                            "$unlockedFramesCount / ${frames.size}"
                        } else {
                            "$claimedQuestsCount / ${QuestService.quests.size}"
                        },
                        fontFamily = MinecraftFontFamily,
                        fontSize = 18.sp,
                        fontWeight = FontWeight.Bold,
                        color = Color(0xFFD6DCE5)
                    )

                    Spacer(Modifier.width(18.dp))

                    PixelButton(
                        text = "X",
                        onClick = onDismiss,
                        style = PixelButtonStyle.GRAY,
                        height = 48.dp,
                        fontSize = 17,
                        horizontalPadding = 18.dp
                    )
                }

                Spacer(Modifier.height(16.dp))
                HorizontalDivider(color = dividerColor, thickness = 1.dp)

                if (lockedNotice != null && activeTab == "Рамки") {
                    Spacer(Modifier.height(12.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            text = lockedNotice!!,
                            fontFamily = MinecraftFontFamily,
                            fontSize = 15.sp,
                            fontWeight = FontWeight.Bold,
                            color = Color(0xFFFFCA28)
                        )
                        PixelButton(
                            text = "Квесты",
                            onClick = {
                                activeTab = "Квесты"
                                lockedNotice = null
                            },
                            style = PixelButtonStyle.AMBER,
                            height = 36.dp,
                            fontSize = 14,
                            horizontalPadding = 18.dp
                        )
                    }
                    Spacer(Modifier.height(12.dp))
                    HorizontalDivider(color = dividerColor, thickness = 1.dp)
                }

                Spacer(Modifier.height(16.dp))

                if (activeTab == "Рамки") {
                    val gridState = rememberLazyGridState()
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxWidth()
                            .clipToBounds()
                    ) {
                        LazyVerticalGrid(
                            columns = GridCells.Fixed(3),
                            state = gridState,
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(end = 18.dp),
                            horizontalArrangement = Arrangement.spacedBy(22.dp),
                            verticalArrangement = Arrangement.spacedBy(24.dp),
                            contentPadding = PaddingValues(bottom = 12.dp)
                        ) {
                            items(frames, key = { it.id }) { frame ->
                                val unlocked = QuestService.isFrameUnlocked(frame.id, cfg)
                                val isSelected = selectedFrame == frame.id

                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clickable(
                                            interactionSource = remember { MutableInteractionSource() },
                                            indication = null
                                        ) {
                                            if (unlocked) {
                                                QuestService.selectFrameForInstance(selectedInstance?.id, frame.id)
                                                lockedNotice = null
                                            } else {
                                                lockedNotice = "Рамка «${frame.title}» открывается в разделе «Квесты»"
                                            }
                                        },
                                    horizontalAlignment = Alignment.CenterHorizontally
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .let { m ->
                                                if (isSelected) m.border(2.dp, accentColor).padding(3.dp)
                                                else m.padding(5.dp)
                                            },
                                        contentAlignment = Alignment.Center
                                    ) {
                                        FramedCoverImage(
                                            coverPath = previewCoverPath,
                                            contentDescription = frame.title,
                                            frameId = frame.id,
                                            modifier = Modifier.fillMaxWidth()
                                        )
                                        if (!unlocked) {
                                            Box(
                                                modifier = Modifier
                                                    .matchParentSize()
                                                    .background(Color(0xAD0D0C0B)),
                                                contentAlignment = Alignment.Center
                                            ) {
                                                PixelLockIcon(size = 30.dp, color = Color(0xFFE0E0E0))
                                            }
                                        }
                                    }

                                    Spacer(Modifier.height(10.dp))

                                    Text(
                                        text = frame.title,
                                        fontFamily = MinecraftFontFamily,
                                        fontSize = 16.sp,
                                        fontWeight = FontWeight.Bold,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        color = when {
                                            isSelected -> accentColor
                                            unlocked -> Color.White
                                            else -> themed(Color(0xFF7D7873))
                                        }
                                    )

                                    Spacer(Modifier.height(8.dp))

                                    PixelButton(
                                        text = when {
                                            isSelected -> "Выбрано"
                                            unlocked -> "Выбрать"
                                            else -> "Закрыто"
                                        },
                                        onClick = {
                                            if (unlocked) {
                                                QuestService.selectFrameForInstance(selectedInstance?.id, frame.id)
                                                lockedNotice = null
                                            } else {
                                                lockedNotice = "Рамка «${frame.title}» открывается в разделе «Квесты»"
                                            }
                                        },
                                        style = when {
                                            isSelected -> PixelButtonStyle.GREEN
                                            unlocked -> PixelButtonStyle.GRAY
                                            else -> PixelButtonStyle.DARK_GRAY
                                        },
                                        height = 40.dp,
                                        fontSize = 14,
                                        icon = if (!unlocked) {
                                            { PixelLockIcon(size = 14.dp, color = themed(Color(0xFF8C8782))) }
                                        } else null,
                                        modifier = Modifier.fillMaxWidth()
                                    )
                                }
                            }
                        }

                        VerticalScrollbar(
                            adapter = rememberScrollbarAdapter(gridState),
                            style = scrollbarStyle,
                            modifier = Modifier
                                .align(Alignment.CenterEnd)
                                .fillMaxHeight()
                        )
                    }
                } else {
                    val listState = rememberLazyListState()
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxWidth()
                            .clipToBounds()
                    ) {
                        LazyColumn(
                            state = listState,
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(end = 18.dp),
                            contentPadding = PaddingValues(bottom = 12.dp)
                        ) {
                            itemsIndexed(QuestService.quests, key = { _, q -> q.id }) { index, quest ->
                                if (index > 0) {
                                    HorizontalDivider(color = dividerColor, thickness = 1.dp)
                                }

                                val claimed = QuestService.isQuestClaimed(quest.id, cfg)
                                val available = claimed || QuestService.isQuestAvailable(index, cfg)
                                val current = if (available) quest.currentProvider(cfg).coerceAtMost(quest.target) else 0L
                                val canClaim = !claimed && available && current >= quest.target
                                val frac = when {
                                    claimed -> 1f
                                    available && quest.target > 0 -> (current.toFloat() / quest.target.toFloat()).coerceIn(0f, 1f)
                                    else -> 0f
                                }

                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(vertical = 16.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(20.dp)
                                ) {
                                    // Наглядное превью рамки-награды слева
                                    Box(
                                        modifier = Modifier.width(148.dp),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        FramedCoverImage(
                                            coverPath = previewCoverPath,
                                            contentDescription = quest.rewardFrame.title,
                                            frameId = quest.rewardFrame.id,
                                            modifier = Modifier.fillMaxWidth()
                                        )
                                        if (!claimed && !canClaim) {
                                            Box(
                                                modifier = Modifier
                                                    .matchParentSize()
                                                    .background(Color(0x9E0D0C0B)),
                                                contentAlignment = Alignment.Center
                                            ) {
                                                PixelLockIcon(size = 22.dp, color = Color(0xFFD8D8D8))
                                            }
                                        }
                                    }

                                    // Центральная колонка с названием, условием и полосой прогресса
                                    Column(
                                        modifier = Modifier.weight(1f),
                                        verticalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.SpaceBetween,
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Text(
                                                text = "${index + 1}. ${quest.title} — ${quest.rewardFrame.title}",
                                                fontFamily = MinecraftFontFamily,
                                                fontSize = 18.sp,
                                                fontWeight = FontWeight.Bold,
                                                color = when {
                                                    canClaim -> accentColor
                                                    claimed -> Color(0xFFA8B4C2)
                                                    available -> Color.White
                                                    else -> themed(Color(0xFF77726E))
                                                }
                                            )

                                            if (available && !claimed) {
                                                Text(
                                                    text = "$current / ${quest.target}",
                                                    fontFamily = MinecraftFontFamily,
                                                    fontSize = 15.sp,
                                                    fontWeight = FontWeight.Bold,
                                                    color = if (canClaim) accentColor else Color(0xFFD0D8E2)
                                                )
                                            }
                                        }

                                        Text(
                                            text = when {
                                                claimed -> quest.description
                                                available -> quest.description
                                                else -> "Выполните предыдущий квест"
                                            },
                                            fontFamily = MinecraftFontFamily,
                                            fontSize = 14.sp,
                                            color = if (available) Color(0xFFB8C2CE) else themed(Color(0xFF66625E))
                                        )

                                        if (available && !claimed) {
                                            PixelProgressBar(
                                                progress = frac,
                                                modifier = Modifier.fillMaxWidth(),
                                                height = 14.dp
                                            )
                                        }
                                    }

                                    // Кнопка получения награды справа
                                    PixelButton(
                                        text = when {
                                            claimed -> "Получено"
                                            canClaim -> "Получить"
                                            else -> "Закрыто"
                                        },
                                        onClick = { QuestService.claimQuest(index) },
                                        enabled = canClaim,
                                        style = when {
                                            canClaim -> PixelButtonStyle.AMBER
                                            else -> PixelButtonStyle.DARK_GRAY
                                        },
                                        height = 46.dp,
                                        fontSize = 15,
                                        icon = if (!claimed && !canClaim) {
                                            { PixelLockIcon(size = 14.dp, color = themed(Color(0xFF88837E))) }
                                        } else null,
                                        modifier = Modifier.width(156.dp)
                                    )
                                }
                            }
                        }

                        VerticalScrollbar(
                            adapter = rememberScrollbarAdapter(listState),
                            style = scrollbarStyle,
                            modifier = Modifier
                                .align(Alignment.CenterEnd)
                                .fillMaxHeight()
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun PixelLockIcon(size: Dp = 14.dp, color: Color = Color.Gray) {
    Canvas(modifier = Modifier.size(size)) {
        val u = this.size.width / 8f
        drawRect(color, Offset(2f * u, 1f * u), Size(4f * u, 1f * u))
        drawRect(color, Offset(2f * u, 2f * u), Size(1f * u, 2f * u))
        drawRect(color, Offset(5f * u, 2f * u), Size(1f * u, 2f * u))
        drawRect(color, Offset(1f * u, 4f * u), Size(6f * u, 4f * u))
        drawRect(themed(Color(0xFF221F1D)), Offset(3.5f * u, 5.2f * u), Size(1f * u, 1.8f * u))
    }
}
