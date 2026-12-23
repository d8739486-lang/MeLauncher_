package com.el_launcher.installer

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.el_launcher.ui.components.PixelButton
import com.el_launcher.ui.components.PixelButtonStyle
import com.el_launcher.ui.components.PixelPanel
import com.el_launcher.ui.theme.MinecraftFontFamily
import kotlinx.coroutines.launch
import java.io.File

@Composable
fun UninstallerScreen(
    installDir: File,
    onExit: () -> Unit
) {
    var removeData by remember { mutableStateOf(false) }
    var isUninstalling by remember { mutableStateOf(false) }
    var isFinished by remember { mutableStateOf(false) }
    var statusText by remember { mutableStateOf("Папка: ${installDir.absolutePath}") }
    var errorText by remember { mutableStateOf<String?>(null) }

    val coroutineScope = rememberCoroutineScope()

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0xFF141211))
            .padding(16.dp),
        contentAlignment = Alignment.Center
    ) {
        PixelPanel(
            modifier = Modifier.fillMaxSize(),
            innerPadding = 20.dp
        ) {
            Column(
                modifier = Modifier.fillMaxSize(),
                verticalArrangement = Arrangement.SpaceBetween
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text(
                        text = "Удаление MeLauncher",
                        fontFamily = MinecraftFontFamily,
                        fontSize = 18.sp,
                        fontWeight = FontWeight.Bold,
                        color = Color.White
                    )

                    Text(
                        text = statusText,
                        fontFamily = MinecraftFontFamily,
                        fontSize = 13.sp,
                        color = Color(0xFFCCCCCC)
                    )

                    if (errorText != null) {
                        Text(
                            text = errorText!!,
                            fontFamily = MinecraftFontFamily,
                            fontSize = 13.sp,
                            color = Color(0xFFFF5555)
                        )
                    }

                    if (!isUninstalling && !isFinished) {
                        InstallerCheckboxItem(
                            text = "Удалить сборки, миры и настройки",
                            checked = removeData,
                            onCheckedChange = { removeData = it }
                        )
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.End,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    if (!isUninstalling && !isFinished) {
                        PixelButton(
                            text = "Отмена",
                            onClick = onExit,
                            style = PixelButtonStyle.GRAY,
                            height = 38.dp,
                            fontSize = 13
                        )
                        Spacer(Modifier.width(10.dp))
                        PixelButton(
                            text = "Удалить",
                            onClick = {
                                isUninstalling = true
                                errorText = null
                                coroutineScope.launch {
                                    val result = InstallationManager.performUninstall(
                                        installDir = installDir,
                                        removeData = removeData,
                                        onProgress = { _, msg -> statusText = msg }
                                    )
                                    isUninstalling = false
                                    if (result.isSuccess) {
                                        isFinished = true
                                    } else {
                                        errorText = result.exceptionOrNull()?.message ?: "Ошибка удаления"
                                    }
                                }
                            },
                            style = PixelButtonStyle.RED,
                            height = 38.dp,
                            fontSize = 13
                        )
                    } else if (isFinished) {
                        PixelButton(
                            text = "Закрыть",
                            onClick = onExit,
                            style = PixelButtonStyle.GREEN,
                            height = 38.dp,
                            fontSize = 13
                        )
                    }
                }
            }
        }
    }
}
