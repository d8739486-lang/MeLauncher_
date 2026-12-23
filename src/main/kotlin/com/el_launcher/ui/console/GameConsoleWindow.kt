package com.el_launcher.ui.console

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.VerticalScrollbar
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.defaultScrollbarStyle
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollbarAdapter
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Window
import androidx.compose.ui.window.WindowPlacement
import androidx.compose.ui.window.WindowPosition
import androidx.compose.ui.window.rememberWindowState
import com.el_launcher.service.ConsoleLogLevel
import com.el_launcher.service.GameConsoleService
import com.el_launcher.ui.components.PixelButton
import com.el_launcher.ui.components.PixelButtonStyle
import com.el_launcher.ui.components.PixelPanel
import com.el_launcher.ui.theme.MinecraftFontFamily
import com.el_launcher.ui.theme.MinecraftTypography
import java.awt.FileDialog
import java.awt.Frame
import java.awt.Toolkit
import java.awt.datatransfer.StringSelection
import java.io.File

@Composable
fun GameConsoleOverlay(
    onClose: () -> Unit
) {
    val instance = GameConsoleService.activeInstance

    var showCloseWarningModal by remember { mutableStateOf(false) }
    var showKillConfirmModal by remember { mutableStateOf(false) }

    val listState = rememberLazyListState()

    // Auto-scroll to bottom on new log line
    LaunchedEffect(GameConsoleService.logLines.size) {
        if (GameConsoleService.logLines.isNotEmpty()) {
            listState.scrollToItem(GameConsoleService.logLines.lastIndex)
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0xD90D0C0B))
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = {}
            )
            .padding(horizontal = 36.dp, vertical = 24.dp),
        contentAlignment = Alignment.Center
    ) {
        PixelPanel(
            modifier = Modifier.fillMaxSize(),
            innerPadding = 20.dp,
            backgroundColor = Color(0xFF1E1B18),
            borderColor = Color(0xFF0F0E0D),
            bevelLight = Color(0xFF3E3A36),
            bevelDark = Color(0xFF3E3A36),
            borderWidth = 3.dp,
            bevelWidth = 3.dp
        ) {
            Column(
                modifier = Modifier.fillMaxSize()
            ) {
                // Top Header Row
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column {
                        Text(
                            text = "Консоль игры",
                            style = MinecraftTypography.Header.copy(fontSize = 20.sp, color = Color.White)
                        )
                        Spacer(Modifier.height(2.dp))
                        Text(
                            text = if (instance != null) "${instance.name} • ${instance.gameVersion} • Vanilla" else "Minecraft",
                            style = TextStyle(
                                fontFamily = MinecraftFontFamily,
                                fontSize = 13.sp,
                                color = Color(0xFFAAAAAA)
                            )
                        )
                    }

                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        PixelButton(
                            text = "Копировать всё",
                            onClick = {
                                val allText = GameConsoleService.logLines.joinToString("\n") { "[${it.timestamp}] ${it.text}" }
                                try {
                                    val sel = StringSelection(allText)
                                    Toolkit.getDefaultToolkit().systemClipboard.setContents(sel, null)
                                } catch (_: Exception) {}
                            },
                            style = PixelButtonStyle.GRAY,
                            height = 36.dp,
                            fontSize = 13,
                            horizontalPadding = 12.dp
                        )

                        PixelButton(
                            text = "Экспорт в .txt",
                            onClick = {
                                try {
                                    val dialog = FileDialog(null as Frame?, "Сохранить логи консоли", FileDialog.SAVE).apply {
                                        file = "minecraft_log_${System.currentTimeMillis()}.txt"
                                        isVisible = true
                                    }
                                    val dir = dialog.directory
                                    val f = dialog.file
                                    if (dir != null && f != null) {
                                        val target = File(dir, if (f.endsWith(".txt")) f else "$f.txt")
                                        val allText = GameConsoleService.logLines.joinToString("\n") { "[${it.timestamp}] ${it.text}" }
                                        target.writeText(allText)
                                    }
                                } catch (_: Exception) {}
                            },
                            style = PixelButtonStyle.GRAY,
                            height = 36.dp,
                            fontSize = 13,
                            horizontalPadding = 12.dp
                        )

                        Spacer(Modifier.width(6.dp))

                        // Status Indicator
                        val isRunning = GameConsoleService.isGameRunning
                        val isStopping = GameConsoleService.isStopping
                        val exitCode = GameConsoleService.exitCode
                        val hasCrash = GameConsoleService.hasCrashError
                        val statusColor = when {
                            isStopping -> Color(0xFFFFAF4A)
                            isRunning -> Color(0xFF88E042)
                            hasCrash -> Color(0xFFFF5555)
                            else -> Color(0xFFAAAAAA)
                        }
                        val statusText = when {
                            isStopping -> "● ОСТАНОВКА..."
                            isRunning -> "● ИГРА ЗАПУЩЕНА"
                            hasCrash && exitCode != null -> "● КРАШ (код $exitCode)"
                            hasCrash -> "● ОШИБКА ЗАПУСКА"
                            exitCode == 143 || exitCode == 130 -> "● ОСТАНОВЛЕНА"
                            exitCode == 0 -> "● ЗАВЕРШЕНА (0)"
                            exitCode != null -> "● ЗАВЕРШЕНА ($exitCode)"
                            else -> "● ОЖИДАНИЕ"
                        }

                        Text(
                            text = statusText,
                            style = TextStyle(
                                fontFamily = MinecraftFontFamily,
                                fontSize = 14.sp,
                                fontWeight = FontWeight.Bold,
                                color = statusColor
                            )
                        )
                    }
                }

                Spacer(Modifier.height(10.dp))

                // Log viewport Box with dark background
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .background(Color(0xFF0F0E0D))
                        .border(2.dp, Color(0xFF333333))
                        .padding(8.dp)
                ) {
                    SelectionContainer {
                        LazyColumn(
                            state = listState,
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(end = 10.dp)
                        ) {
                            items(
                                items = GameConsoleService.logLines,
                                key = { it.id }
                            ) { line ->
                                val textColor = when (line.level) {
                                    ConsoleLogLevel.INFO -> Color(0xFFDCD6CD)
                                    ConsoleLogLevel.WARN -> Color(0xFFFFAF4A)
                                    ConsoleLogLevel.ERROR -> Color(0xFFFF5555)
                                }
                                Text(
                                    text = "[${line.timestamp}] ${line.text}",
                                    style = TextStyle(
                                        fontFamily = FontFamily.Monospace,
                                        fontSize = 12.sp,
                                        color = textColor
                                    ),
                                    modifier = Modifier.fillMaxWidth().padding(vertical = 1.dp)
                                )
                            }
                        }
                    }

                    VerticalScrollbar(
                        adapter = rememberScrollbarAdapter(listState),
                        style = defaultScrollbarStyle().copy(
                            unhoverColor = Color(0xFF555555),
                            hoverColor = Color(0xFFFFAF4A),
                            thickness = 6.dp
                        ),
                        modifier = Modifier
                            .align(Alignment.CenterEnd)
                            .fillMaxHeight()
                    )
                }

                Spacer(Modifier.height(12.dp))

                // Bottom Buttons row
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        PixelButton(
                            text = "Скрыть",
                            onClick = onClose,
                            style = PixelButtonStyle.GRAY,
                            height = 40.dp,
                            fontSize = 14,
                            horizontalPadding = 16.dp
                        )

                        PixelButton(
                            text = "Закрыть консоль",
                            onClick = {
                                if (GameConsoleService.isGameRunning) {
                                    showCloseWarningModal = true
                                } else {
                                    onClose()
                                }
                            },
                            style = PixelButtonStyle.DARK_GRAY,
                            height = 40.dp,
                            fontSize = 14,
                            horizontalPadding = 14.dp
                        )
                    }

                    Row(
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        PixelButton(
                            text = if (GameConsoleService.isStopping) "Остановка..." else "Остановить",
                            onClick = { GameConsoleService.stopGame() },
                            enabled = GameConsoleService.isGameRunning && !GameConsoleService.isStopping,
                            style = PixelButtonStyle.AMBER,
                            height = 40.dp,
                            fontSize = 14,
                            horizontalPadding = 16.dp
                        )

                        PixelButton(
                            text = "Убить процесс",
                            onClick = { showKillConfirmModal = true },
                            enabled = GameConsoleService.isGameRunning,
                            style = PixelButtonStyle.RED,
                            height = 40.dp,
                            fontSize = 14,
                            horizontalPadding = 16.dp
                        )
                    }
                }
            }

            // Modal: Close Console Warning
            if (showCloseWarningModal) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(Color(0xD9000000))
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null,
                            onClick = {}
                        ),
                    contentAlignment = Alignment.Center
                ) {
                    PixelPanel(
                        modifier = Modifier.width(480.dp),
                        innerPadding = 22.dp
                    ) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Text(
                                text = "Предупреждение",
                                style = MinecraftTypography.Header.copy(fontSize = 18.sp, color = Color(0xFFFFAF4A))
                            )
                            Spacer(Modifier.height(12.dp))
                            Text(
                                text = "Minecraft продолжит работать в фоновом режиме, но окно консоли будет закрыто. Вы уверены?",
                                style = TextStyle(
                                    fontFamily = MinecraftFontFamily,
                                    fontSize = 14.sp,
                                    color = Color.White
                                )
                            )
                            Spacer(Modifier.height(20.dp))
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                PixelButton(
                                    text = "Отмена",
                                    onClick = { showCloseWarningModal = false },
                                    style = PixelButtonStyle.GRAY,
                                    height = 40.dp,
                                    fontSize = 14,
                                    modifier = Modifier.weight(1f)
                                )
                                PixelButton(
                                    text = "Закрыть консоль",
                                    onClick = {
                                        showCloseWarningModal = false
                                        onClose()
                                    },
                                    style = PixelButtonStyle.AMBER,
                                    height = 40.dp,
                                    fontSize = 14,
                                    modifier = Modifier.weight(1.2f)
                                )
                            }
                        }
                    }
                }
            }

            // Modal: Kill Minecraft Confirmation (2-step)
            if (showKillConfirmModal) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(Color(0xD9000000))
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null,
                            onClick = {}
                        ),
                    contentAlignment = Alignment.Center
                ) {
                    PixelPanel(
                        modifier = Modifier.width(480.dp),
                        innerPadding = 22.dp
                    ) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Text(
                                text = "Принудительное завершение",
                                style = MinecraftTypography.Header.copy(fontSize = 18.sp, color = Color(0xFFFF5555))
                            )
                            Spacer(Modifier.height(12.dp))
                            Text(
                                text = "Внимание! Принудительное завершение процесса (SIGKILL) может привести к повреждению мира и потере несохранённых данных. Вы абсолютно уверены?",
                                style = TextStyle(
                                    fontFamily = MinecraftFontFamily,
                                    fontSize = 14.sp,
                                    color = Color.White
                                )
                            )
                            Spacer(Modifier.height(20.dp))
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                PixelButton(
                                    text = "Отмена",
                                    onClick = { showKillConfirmModal = false },
                                    style = PixelButtonStyle.GRAY,
                                    height = 40.dp,
                                    fontSize = 14,
                                    modifier = Modifier.weight(1f)
                                )
                                PixelButton(
                                    text = "Убить процесс",
                                    onClick = {
                                        showKillConfirmModal = false
                                        GameConsoleService.killGame()
                                    },
                                    style = PixelButtonStyle.RED,
                                    height = 40.dp,
                                    fontSize = 14,
                                    modifier = Modifier.weight(1.2f)
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

