package com.el_launcher.ui.screens

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.togetherWith
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Person
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.ImageShader
import androidx.compose.ui.graphics.ShaderBrush
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.graphics.painter.BitmapPainter
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.loadImageBitmap
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.el_launcher.model.Account
import com.el_launcher.model.AccountType
import com.el_launcher.model.Instance
import com.el_launcher.model.ModLoader
import com.el_launcher.service.*
import com.el_launcher.ui.components.*
import com.el_launcher.ui.theme.MinecraftColors
import com.el_launcher.ui.theme.ThemeManager
import com.el_launcher.ui.theme.MinecraftFontFamily
import com.el_launcher.ui.theme.MinecraftTypography
import kotlinx.coroutines.launch
import java.io.File
import java.util.UUID

@Composable
fun HomeScreen(
    onNavigate: (String) -> Unit = {}
) {
    var config by remember { mutableStateOf(ConfigService.config) }
    var showAccountDialog by remember { mutableStateOf(false) }
    var showAccountMenu by remember { mutableStateOf(false) }
    var accountToDelete by remember { mutableStateOf<Account?>(null) }
    var showInstanceSettings by remember { mutableStateOf(false) }
    var showQuestsDialog by remember { mutableStateOf(false) }
    var isLaunching by remember { mutableStateOf(false) }
    var launchStatus by remember { mutableStateOf<String?>(null) }

    val selectedInstance = config.instances.find { it.id == config.selectedInstanceId }
        ?: config.instances.firstOrNull()
    val selectedAccount = config.accounts.find { it.id == config.selectedAccountId }
        ?: config.accounts.firstOrNull()

    val isDownloading = MinecraftDownloadService.isDownloading
    val downloadProgress = MinecraftDownloadService.downloadProgress
    val downloadStatusText = MinecraftDownloadService.downloadStatusText

    var checkVersionTrigger by remember { mutableStateOf(0) }
    val isVersionInstalled = remember(selectedInstance?.id, selectedInstance?.gameVersion, selectedInstance?.loader, checkVersionTrigger) {
        selectedInstance?.let { MinecraftDownloadService.checkInstanceInstalled(it) } ?: false
    }

    val isGameRunning = GameConsoleService.isGameRunning
    val hasCrashError = GameConsoleService.hasCrashError
    val lastErrorMessage = GameConsoleService.lastErrorMessage
    val coroutineScope = rememberCoroutineScope()

    val downloadedModpackTitle = ModpackService.completedNotificationTitle
    LaunchedEffect(downloadedModpackTitle) {
        if (downloadedModpackTitle != null) {
            config = ConfigService.config
            kotlinx.coroutines.delay(10_000)
            if (ModpackService.completedNotificationTitle == downloadedModpackTitle) {
                ModpackService.completedNotificationTitle = null
            }
        }
    }

    var skinUpdateKey by remember { mutableStateOf(0) }
    val currentSkinFile = remember(selectedAccount?.id, selectedAccount?.username, selectedAccount?.type, skinUpdateKey) {
        ElyByAuthService.getSkinFileForAccount(selectedAccount)
    }

    LaunchedEffect(selectedAccount?.id, selectedAccount?.username, selectedAccount?.type) {
        if (selectedAccount != null && selectedAccount.username.isNotBlank()) {
            val downloaded = ElyByAuthService.downloadSkinForAccount(selectedAccount)
            if (downloaded != null) {
                skinUpdateKey++
            }
        }
    }

    val dirtBitmap = remember {
        ResourceService.loadBitmap("textures/dirt_bg.png")
    }

    fun launchGameAction() {
        val inst = selectedInstance ?: return
        val acc = selectedAccount ?: return
        if (McpackService.isImporting(inst.id)) {
            launchStatus = "Дождитесь окончания загрузки сборки!"
            return
        }
        isLaunching = true
        launchStatus = "Запуск игры..."
        GameConsoleService.startLaunch(inst)

        coroutineScope.launch {
            val res = MinecraftLaunchService.launch(
                instance = inst,
                account = acc,
                allocatedMemoryMb = config.allocatedMemoryMb,
                customJavaPath = if (config.autoJava) null else config.javaPath
            )
            isLaunching = false
            launchStatus = null
            if (res.isFailure) {
                GameConsoleService.failLaunch(res.exceptionOrNull()?.message ?: "Ошибка запуска процесса")
            }
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(com.el_launcher.ui.theme.themed(Color(0xFF1A1715)))
    ) {
        // Fullscreen layout (TopBar, Content, BottomBar)
        Column(
            modifier = Modifier.fillMaxSize()
        ) {
            // Top Navigation Bar
            TopBar(
                activeTab = "Главная",
                onTabSelect = { tab ->
                    if (tab == "Настройки") {
                        ConfigService.isSettingsOpen = true
                    } else {
                        onNavigate(tab)
                    }
                },
                onOpenFolder = {
                    val folder = if (selectedInstance != null) {
                        File(ConfigService.instancesDir, selectedInstance.id).apply { mkdirs() }
                    } else ConfigService.instancesDir
                    com.el_launcher.util.PlatformUtils.openFolder(folder)
                }
            )

            // Main Central Viewport: Centered Instance with authentic Minecraft dirt texture
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .background(com.el_launcher.ui.theme.themed(Color(0xFF1B1714)))
                    .drawBehind {
                        if (dirtBitmap != null) {
                            val shader = ImageShader(
                                image = dirtBitmap,
                                tileModeX = TileMode.Repeated,
                                tileModeY = TileMode.Repeated
                            )
                            drawRect(brush = ShaderBrush(shader))
                        }
                    },
                contentAlignment = Alignment.Center
            ) {
                val centerState = when {
                    hasCrashError -> "ERROR"
                    isGameRunning || isLaunching -> "RUNNING"
                    else -> "NORMAL"
                }

                AnimatedContent(
                    targetState = centerState,
                    transitionSpec = {
                        fadeIn(tween(260, easing = FastOutSlowInEasing)) togetherWith
                            fadeOut(tween(200, easing = FastOutSlowInEasing))
                    },
                    contentAlignment = Alignment.Center,
                    modifier = Modifier.fillMaxSize()
                ) { target ->
                    when (target) {
                        "ERROR" -> {
                            // Error Card in Bare Bones style (Lunar Client style)
                            PixelPanel(
                                modifier = Modifier
                                    .width(640.dp)
                                    .fillMaxHeight()
                                    .heightIn(max = 520.dp)
                                    .padding(vertical = 16.dp),
                                innerPadding = 24.dp,
                                backgroundColor = com.el_launcher.ui.theme.themed(Color(0xFF221F1D)),
                                borderColor = com.el_launcher.ui.theme.themed(Color(0xFF0F0E0D)),
                                bevelLight = com.el_launcher.ui.theme.themed(Color(0xFF48423E)),
                                bevelDark = com.el_launcher.ui.theme.themed(Color(0xFF48423E))
                            ) {
                                Column(
                                    modifier = Modifier.fillMaxSize(),
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    verticalArrangement = Arrangement.Center
                                ) {
                                    androidx.compose.foundation.Canvas(
                                        modifier = Modifier
                                            .width(420.dp)
                                            .height(200.dp)
                                            .border(2.dp, Color(0xFF3E3A36))
                                    ) {
                                        val w = size.width
                                        val h = size.height

                                        // 1. Sunset/sky bands
                                        val skyBands = listOf(
                                            Color(0xFFD97B29),
                                            Color(0xFFE8983B),
                                            Color(0xFFF3B552),
                                            Color(0xFFF7CE76)
                                        )
                                        val bandH = (h * 0.78f) / skyBands.size
                                        skyBands.forEachIndexed { idx, col ->
                                            drawRect(
                                                color = col,
                                                topLeft = androidx.compose.ui.geometry.Offset(0f, idx * bandH),
                                                size = androidx.compose.ui.geometry.Size(w, bandH + 1f)
                                            )
                                        }

                                        // 2. Blocky sun with glow
                                        drawRect(
                                            color = Color(0x44FFF6C0),
                                            topLeft = androidx.compose.ui.geometry.Offset(w * 0.41f, h * 0.14f),
                                            size = androidx.compose.ui.geometry.Size(w * 0.18f, h * 0.34f)
                                        )
                                        drawRect(
                                            color = Color(0xFFFFFCE0),
                                            topLeft = androidx.compose.ui.geometry.Offset(w * 0.43f, h * 0.18f),
                                            size = androidx.compose.ui.geometry.Size(w * 0.14f, h * 0.26f)
                                        )

                                        // 3. Blocky clouds with bottom shadow
                                        fun drawCloud(cx: Float, cy: Float, cw: Float, ch: Float) {
                                            drawRect(Color(0xFFD6B98C), androidx.compose.ui.geometry.Offset(cx, cy + ch * 0.72f), androidx.compose.ui.geometry.Size(cw, ch * 0.28f))
                                            drawRect(Color(0xFFFFF7E6), androidx.compose.ui.geometry.Offset(cx, cy), androidx.compose.ui.geometry.Size(cw, ch * 0.75f))
                                            drawRect(Color(0xFFFFF7E6), androidx.compose.ui.geometry.Offset(cx + cw * 0.2f, cy - ch * 0.35f), androidx.compose.ui.geometry.Size(cw * 0.55f, ch * 0.4f))
                                        }
                                        drawCloud(w * 0.08f, h * 0.14f, w * 0.22f, h * 0.10f)
                                        drawCloud(w * 0.70f, h * 0.12f, w * 0.24f, h * 0.11f)

                                        // 4. Layered mountains
                                        val m1 = androidx.compose.ui.graphics.Path().apply {
                                            moveTo(0f, h * 0.78f)
                                            lineTo(w * 0.14f, h * 0.48f)
                                            lineTo(w * 0.28f, h * 0.48f)
                                            lineTo(w * 0.44f, h * 0.78f)
                                            close()
                                        }
                                        drawPath(m1, Color(0xFFB5773E))
                                        val m2 = androidx.compose.ui.graphics.Path().apply {
                                            moveTo(w * 0.56f, h * 0.78f)
                                            lineTo(w * 0.80f, h * 0.44f)
                                            lineTo(w * 0.92f, h * 0.44f)
                                            lineTo(w, h * 0.62f)
                                            lineTo(w, h * 0.78f)
                                            close()
                                        }
                                        drawPath(m2, Color(0xFFA66A34))

                                        // 5. 3D Grass/Dirt blocks on left and right
                                        fun drawBlock(bx: Float, by: Float, bw: Float, bh: Float) {
                                            val side = bw * 0.18f
                                            // Dirt front + side
                                            drawRect(Color(0xFF6E4B32), androidx.compose.ui.geometry.Offset(bx, by), androidx.compose.ui.geometry.Size(bw, bh))
                                            drawRect(Color(0xFF533723), androidx.compose.ui.geometry.Offset(bx + bw, by), androidx.compose.ui.geometry.Size(side, bh))
                                            // Grass top + side
                                            val gh = bh * 0.28f
                                            drawRect(Color(0xFF63A832), androidx.compose.ui.geometry.Offset(bx, by), androidx.compose.ui.geometry.Size(bw, gh))
                                            drawRect(Color(0xFF4B8523), androidx.compose.ui.geometry.Offset(bx + bw, by), androidx.compose.ui.geometry.Size(side, gh))
                                            drawRect(Color(0xFF7BC644), androidx.compose.ui.geometry.Offset(bx, by - gh * 0.35f), androidx.compose.ui.geometry.Size(bw, gh * 0.35f))
                                        }
                                        drawBlock(w * 0.08f, h * 0.62f, w * 0.16f, h * 0.18f)
                                        drawBlock(w * 0.74f, h * 0.65f, w * 0.17f, h * 0.15f)

                                        // Cactus on right block
                                        drawRect(Color(0xFF4B8523), androidx.compose.ui.geometry.Offset(w * 0.81f, h * 0.50f), androidx.compose.ui.geometry.Size(w * 0.035f, h * 0.15f))
                                        drawRect(Color(0xFF63A832), androidx.compose.ui.geometry.Offset(w * 0.79f, h * 0.54f), androidx.compose.ui.geometry.Size(w * 0.02f, h * 0.04f))
                                        drawRect(Color(0xFF63A832), androidx.compose.ui.geometry.Offset(w * 0.845f, h * 0.52f), androidx.compose.ui.geometry.Size(w * 0.02f, h * 0.04f))

                                        // 6. Ground layer
                                        drawRect(Color(0xFF63A832), androidx.compose.ui.geometry.Offset(0f, h * 0.78f), androidx.compose.ui.geometry.Size(w, h * 0.06f))
                                        drawRect(Color(0xFF5D3F29), androidx.compose.ui.geometry.Offset(0f, h * 0.84f), androidx.compose.ui.geometry.Size(w, h * 0.16f))

                                        // 7. Detailed 3D Creeper in center
                                        val cx = w * 0.455f
                                        val headW = w * 0.09f
                                        val headH = h * 0.19f
                                        val headY = h * 0.37f
                                        val sideW = headW * 0.22f
                                        // Head front + side
                                        drawRect(Color(0xFF5FA838), androidx.compose.ui.geometry.Offset(cx, headY), androidx.compose.ui.geometry.Size(headW, headH))
                                        drawRect(Color(0xFF457E27), androidx.compose.ui.geometry.Offset(cx + headW, headY), androidx.compose.ui.geometry.Size(sideW, headH))
                                        // Creeper face
                                        val eyeW = headW * 0.22f
                                        val eyeH = headH * 0.22f
                                        drawRect(Color(0xFF1A1A1A), androidx.compose.ui.geometry.Offset(cx + headW * 0.16f, headY + headH * 0.22f), androidx.compose.ui.geometry.Size(eyeW, eyeH))
                                        drawRect(Color(0xFF1A1A1A), androidx.compose.ui.geometry.Offset(cx + headW * 0.62f, headY + headH * 0.22f), androidx.compose.ui.geometry.Size(eyeW, eyeH))
                                        drawRect(Color(0xFF1A1A1A), androidx.compose.ui.geometry.Offset(cx + headW * 0.36f, headY + headH * 0.44f), androidx.compose.ui.geometry.Size(headW * 0.28f, headH * 0.26f))
                                        drawRect(Color(0xFF1A1A1A), androidx.compose.ui.geometry.Offset(cx + headW * 0.24f, headY + headH * 0.56f), androidx.compose.ui.geometry.Size(headW * 0.14f, headH * 0.26f))
                                        drawRect(Color(0xFF1A1A1A), androidx.compose.ui.geometry.Offset(cx + headW * 0.62f, headY + headH * 0.56f), androidx.compose.ui.geometry.Size(headW * 0.14f, headH * 0.26f))
                                        // Body front + side
                                        val bodyW = headW * 0.84f
                                        val bodyX = cx + (headW - bodyW) / 2f
                                        val bodyY = headY + headH
                                        val bodyH = h * 0.16f
                                        drawRect(Color(0xFF559932), androidx.compose.ui.geometry.Offset(bodyX, bodyY), androidx.compose.ui.geometry.Size(bodyW, bodyH))
                                        drawRect(Color(0xFF3E7322), androidx.compose.ui.geometry.Offset(bodyX + bodyW, bodyY), androidx.compose.ui.geometry.Size(sideW * 0.85f, bodyH))
                                        // Feet (shifted slightly back toward the body center/depth)
                                        val footW = bodyW * 0.40f
                                        val footH = h * 0.08f
                                        val footY = bodyY + bodyH
                                        val footBackShift = sideW * 0.28f
                                        drawRect(Color(0xFF457E27), androidx.compose.ui.geometry.Offset(bodyX + footBackShift, footY), androidx.compose.ui.geometry.Size(footW, footH))
                                        drawRect(Color(0xFF325C1B), androidx.compose.ui.geometry.Offset(bodyX + footBackShift + footW, footY), androidx.compose.ui.geometry.Size(sideW * 0.45f, footH))
                                        drawRect(Color(0xFF457E27), androidx.compose.ui.geometry.Offset(bodyX + bodyW - footW + footBackShift, footY), androidx.compose.ui.geometry.Size(footW, footH))
                                        drawRect(Color(0xFF325C1B), androidx.compose.ui.geometry.Offset(bodyX + bodyW + footBackShift, footY), androidx.compose.ui.geometry.Size(sideW * 0.45f, footH))

                                        // Redstone sparks in sky (away from creeper head)
                                        drawRect(Color(0xFFE03C28), androidx.compose.ui.geometry.Offset(w * 0.59f, h * 0.28f), androidx.compose.ui.geometry.Size(5f, 5f))
                                        drawRect(Color(0xFFE03C28), androidx.compose.ui.geometry.Offset(w * 0.61f, h * 0.32f), androidx.compose.ui.geometry.Size(5f, 5f))
                                    }

                                    Spacer(Modifier.height(16.dp))

                                    Text(
                                        text = "Ой, произошла ошибка и Майнкрафт не запустился",
                                        style = MinecraftTypography.Header.copy(
                                            fontSize = 19.sp,
                                            fontWeight = FontWeight.Bold,
                                            color = Color(0xFFFF6666)
                                        )
                                    )

                                    Spacer(Modifier.height(6.dp))

                                    Text(
                                        text = lastErrorMessage ?: "Игра завершилась с ошибкой",
                                        style = TextStyle(
                                            fontFamily = MinecraftFontFamily,
                                            fontSize = 13.sp,
                                            color = Color(0xFFD4CEC7)
                                        )
                                    )

                                    Spacer(Modifier.height(20.dp))

                                    Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                                        if (selectedInstance != null) {
                                            PixelButton(
                                                text = "Восстановить файлы",
                                                onClick = {
                                                    GameConsoleService.clearError()
                                                    MinecraftDownloadService.startInstanceDownload(selectedInstance) { success ->
                                                        checkVersionTrigger++
                                                        if (success) {
                                                            launchGameAction()
                                                        }
                                                    }
                                                },
                                                style = PixelButtonStyle.GREEN,
                                                height = 42.dp,
                                                fontSize = 14,
                                                horizontalPadding = 18.dp
                                            )
                                        }

                                        PixelButton(
                                            text = "Открыть консоль",
                                            onClick = { GameConsoleService.openConsole() },
                                            style = PixelButtonStyle.GRAY,
                                            height = 42.dp,
                                            fontSize = 14,
                                            horizontalPadding = 16.dp
                                        )
                                        PixelButton(
                                            text = "Понятно",
                                            onClick = { GameConsoleService.clearError() },
                                            style = PixelButtonStyle.AMBER,
                                            height = 42.dp,
                                            fontSize = 14,
                                            horizontalPadding = 20.dp
                                        )
                                    }
                                }
                            }
                        }
                        "RUNNING" -> {
                            // Game Running or Launching Status Center
                            PixelPanel(
                                modifier = Modifier
                                    .width(720.dp)
                                    .fillMaxHeight(0.92f)
                                    .heightIn(max = 520.dp)
                                    .padding(vertical = 16.dp),
                                innerPadding = 36.dp,
                                backgroundColor = com.el_launcher.ui.theme.themed(Color(0xFF221F1D)),
                                borderColor = com.el_launcher.ui.theme.themed(Color(0xFF0F0E0D)),
                                bevelLight = com.el_launcher.ui.theme.themed(Color(0xFF48423E)),
                                bevelDark = com.el_launcher.ui.theme.themed(Color(0xFF48423E)),
                                borderWidth = 3.dp,
                                bevelWidth = 3.dp
                            ) {
                                Column(
                                    modifier = Modifier.fillMaxSize(),
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    verticalArrangement = Arrangement.Center
                                ) {
                                    val appIcon = remember {
                                        ResourceService.loadBitmap("icons/icon.png")
                                    }
                                    if (appIcon != null) {
                                        Image(
                                            bitmap = appIcon,
                                            contentDescription = "Minecraft",
                                            modifier = Modifier.size(140.dp),
                                            filterQuality = FilterQuality.None
                                        )
                                    }

                                    Spacer(Modifier.height(24.dp))

                                    val isStopping = GameConsoleService.isStopping
                                    val titleText = when {
                                        isStopping -> "Остановка игры..."
                                        isGameRunning -> "Майнкрафт запущен!"
                                        else -> "Майнкрафт запускается..."
                                    }
                                    val titleColor = when {
                                        isStopping -> Color(0xFFFFAF4A)
                                        isGameRunning -> com.el_launcher.ui.theme.themed(Color(0xFF88E042))
                                        else -> Color(0xFFFFAF4A)
                                    }

                                    Text(
                                        text = titleText,
                                        style = MinecraftTypography.Header.copy(
                                            fontSize = 36.sp,
                                            fontWeight = FontWeight.Bold,
                                            color = titleColor
                                        )
                                    )

                                    Spacer(Modifier.height(12.dp))

                                    Text(
                                        text = "${selectedInstance?.name} • ${selectedInstance?.gameVersion} • ${selectedInstance?.loader?.displayName ?: "Vanilla"}",
                                        style = TextStyle(
                                            fontFamily = MinecraftFontFamily,
                                            fontSize = 20.sp,
                                            color = Color(0xFFD4CEC7)
                                        )
                                    )

                                    Spacer(Modifier.height(28.dp))

                                    Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                                        PixelButton(
                                            text = "Открыть консоль",
                                            onClick = { GameConsoleService.openConsole() },
                                            style = PixelButtonStyle.GRAY,
                                            height = 54.dp,
                                            fontSize = 18,
                                            horizontalPadding = 28.dp
                                        )
                                        if (isGameRunning) {
                                            PixelButton(
                                                text = if (isStopping) "Остановка..." else "Остановить игру",
                                                onClick = { GameConsoleService.stopGame() },
                                                enabled = !isStopping,
                                                style = PixelButtonStyle.RED,
                                                height = 54.dp,
                                                fontSize = 18,
                                                horizontalPadding = 28.dp
                                            )
                                        }
                                    }
                                }
                            }
                        }
                        else -> {
                            // Normal mode: Skin viewer + Selected instance card (1:1 square ratio)
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.Center,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .fillMaxHeight()
                                    .padding(horizontal = 24.dp, vertical = 16.dp)
                            ) {
                                // Left: Card "Ваш скин" (1:1 square)
                                PixelPanel(
                                    modifier = Modifier
                                        .fillMaxHeight(0.92f)
                                        .aspectRatio(1f)
                                        .heightIn(max = 520.dp),
                                    innerPadding = 22.dp,
                                    backgroundColor = com.el_launcher.ui.theme.themed(Color(0xFF221F1D)),
                                    borderColor = com.el_launcher.ui.theme.themed(Color(0xFF0F0E0D)),
                                    bevelLight = com.el_launcher.ui.theme.themed(Color(0xFF48423E)),
                                    bevelDark = com.el_launcher.ui.theme.themed(Color(0xFF48423E)),
                                    borderWidth = 3.dp,
                                    bevelWidth = 3.dp
                                ) {
                                    Column(
                                        modifier = Modifier.fillMaxSize()
                                    ) {
                                        Text(
                                            text = "Ваш скин:",
                                            style = MinecraftTypography.Header.copy(
                                                fontSize = 22.sp,
                                                fontWeight = FontWeight.Bold,
                                                color = Color.White
                                            )
                                        )

                                        Spacer(Modifier.height(14.dp))

                                        Box(
                                            modifier = Modifier
                                                .weight(1f)
                                                .fillMaxWidth()
                                        ) {
                                            Skin3DViewer(
                                                skinFile = currentSkinFile,
                                                modifier = Modifier.fillMaxSize()
                                            )
                                        }
                                    }
                                }

                                Spacer(Modifier.width(28.dp))

                                // Right: Card "Выбранная сборка" (1:1 square)
                                SelectedInstanceCard(
                                    instance = selectedInstance,
                                    onNavigate = onNavigate,
                                    onOpenSettings = {
                                        if (selectedInstance != null) {
                                            showInstanceSettings = true
                                        }
                                    },
                                    onOpenQuests = { showQuestsDialog = true },
                                    modifier = Modifier
                                        .fillMaxHeight(0.92f)
                                        .aspectRatio(1f)
                                        .heightIn(max = 520.dp)
                                )
                            }
                        }
                    }
                }
            }

            // Bottom Control Bar
            BottomBar(
                selectedAccount = selectedAccount,
                selectedInstance = selectedInstance,
                showAccountMenu = showAccountMenu,
                onToggleAccountMenu = { showAccountMenu = !showAccountMenu },
                isVersionInstalled = isVersionInstalled,
                isDownloading = isDownloading,
                downloadProgress = downloadProgress,
                downloadStatusText = downloadStatusText,
                onCancelDownload = { MinecraftDownloadService.cancelDownload() },
                isLaunching = isLaunching,
                isGameRunning = isGameRunning,
                isStopping = GameConsoleService.isStopping,
                launchStatus = launchStatus,
                onButtonClick = {
                    if (selectedInstance == null) {
                        onNavigate("Сборки")
                        return@BottomBar
                    }
                    if (isGameRunning) {
                        GameConsoleService.stopGame()
                        return@BottomBar
                    }
                    if (selectedAccount != null) {
                        if (!isVersionInstalled) {
                            MinecraftDownloadService.startInstanceDownload(selectedInstance) { success ->
                                checkVersionTrigger++
                                if (success) {
                                    launchGameAction()
                                }
                            }
                        } else {
                            launchGameAction()
                        }
                    }
                }
            )
        }

        // Transparent dismissal layer when popup menu is open
        if (showAccountMenu) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null
                    ) { showAccountMenu = false }
            )
        }

        // Account Dropdown Popup Overlay: Placed in root Box directly above the widget
        // 12dp from left edge (matches BottomBar innerPadding), 82dp from bottom (matches widget top + gap)
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(start = 12.dp, bottom = 82.dp),
            contentAlignment = Alignment.BottomStart
        ) {
            AccountDropdownPopup(
                visible = showAccountMenu,
                accounts = config.accounts,
                selectedAccountId = config.selectedAccountId,
                onSelectAccount = { acc ->
                    ConfigService.selectAccount(acc.id)
                    config = ConfigService.config
                    showAccountMenu = false
                },
                onAddNewAccount = {
                    showAccountMenu = false
                    showAccountDialog = true
                }
            )
        }

        // Modal overlay for adding / managing accounts with smooth backdrop + panel scale
        AnimatedVisibility(
            visible = showAccountDialog,
            enter = fadeIn(tween(160)),
            exit = fadeOut(tween(120))
        ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(com.el_launcher.ui.theme.themed(Color(0xD90D0C0B)))
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        onClick = { showAccountDialog = false }
                    ),
                contentAlignment = Alignment.Center
            ) {
                AnimatedVisibility(
                    visible = showAccountDialog,
                    enter = fadeIn(tween(160)) + scaleIn(tween(160), initialScale = 0.93f),
                    exit = fadeOut(tween(120)) + scaleOut(tween(120), targetScale = 0.93f)
                ) {
                    AccountDialogPanel(
                        accounts = config.accounts,
                        selectedAccountId = config.selectedAccountId,
                        onSelect = {
                            ConfigService.selectAccount(it.id)
                            config = ConfigService.config
                        },
                        onDeleteRequest = { acc ->
                            accountToDelete = acc
                        },
                        onAdd = { newAcc ->
                            ConfigService.addAccount(newAcc)
                            config = ConfigService.config
                        },
                        onDismiss = { showAccountDialog = false }
                    )
                }
            }
        }

        // Separate confirmation modal for deleting an account
        AnimatedVisibility(
            visible = accountToDelete != null,
            enter = fadeIn(tween(160)),
            exit = fadeOut(tween(120))
        ) {
            val acc = accountToDelete
            if (acc != null) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(com.el_launcher.ui.theme.themed(Color(0xD90D0C0B)))
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null,
                            onClick = { accountToDelete = null }
                        ),
                    contentAlignment = Alignment.Center
                ) {
                    AnimatedVisibility(
                        visible = accountToDelete != null,
                        enter = fadeIn(tween(160)) + scaleIn(tween(160), initialScale = 0.93f),
                        exit = fadeOut(tween(120)) + scaleOut(tween(120), targetScale = 0.93f)
                    ) {
                        PixelPanel(
                            modifier = Modifier
                                .width(460.dp)
                                .clickable(
                                    interactionSource = remember { MutableInteractionSource() },
                                    indication = null,
                                    onClick = {}
                                ),
                            innerPadding = 24.dp,
                            bevelLight = com.el_launcher.ui.theme.themed(Color(0xFF48423E)),
                            bevelDark = com.el_launcher.ui.theme.themed(Color(0xFF48423E))
                        ) {
                            Column(modifier = Modifier.fillMaxWidth()) {
                                Text(
                                    text = "Удаление аккаунта",
                                    style = MinecraftTypography.Header
                                )
                                Spacer(Modifier.height(14.dp))
                                Text(
                                    text = "Удалить аккаунт \"${acc.username}\"?",
                                    style = MinecraftTypography.SubHeader
                                )
                                Spacer(Modifier.height(24.dp))
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.End
                                ) {
                                    PixelButton(
                                        text = "Отмена",
                                        onClick = { accountToDelete = null },
                                        height = 42.dp,
                                        fontSize = 15,
                                        style = PixelButtonStyle.GRAY
                                    )
                                    Spacer(Modifier.width(10.dp))
                                    PixelButton(
                                        text = "Удалить",
                                        onClick = {
                                            ConfigService.deleteAccount(acc.id)
                                            config = ConfigService.config
                                            accountToDelete = null
                                        },
                                        height = 42.dp,
                                        fontSize = 15,
                                        style = PixelButtonStyle.RED
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }

        // Quests & Frames Dialog
        AnimatedVisibility(
            visible = showQuestsDialog,
            enter = fadeIn(tween(180)),
            exit = fadeOut(tween(140))
        ) {
            com.el_launcher.ui.dialogs.QuestsDialog(
                instanceId = selectedInstance?.id,
                onDismiss = { showQuestsDialog = false }
            )
        }

        // Modpack Downloaded Notification Window (auto-dismisses after 10s, can close manually)
        AnimatedVisibility(
            visible = downloadedModpackTitle != null,
            enter = fadeIn(tween(200)) + scaleIn(tween(200), initialScale = 0.94f),
            exit = fadeOut(tween(180)) + scaleOut(tween(180), targetScale = 0.94f)
        ) {
            val packName = downloadedModpackTitle
            if (packName != null) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(24.dp),
                    contentAlignment = Alignment.TopCenter
                ) {
                    PixelPanel(
                        modifier = Modifier.width(440.dp),
                        innerPadding = 18.dp,
                        backgroundColor = com.el_launcher.ui.theme.themed(Color(0xFF221F1D)),
                        borderColor = com.el_launcher.ui.theme.themed(Color(0xFF0F0E0D)),
                        bevelLight = com.el_launcher.ui.theme.themed(Color(0xFF48423E)),
                        bevelDark = com.el_launcher.ui.theme.themed(Color(0xFF48423E))
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "Модпак скачан",
                                    style = MinecraftTypography.Header.copy(fontSize = 18.sp, color = com.el_launcher.ui.theme.themed(Color(0xFF88E042)))
                                )
                                Spacer(Modifier.height(4.dp))
                                Text(
                                    text = packName,
                                    style = MinecraftTypography.Body.copy(fontSize = 14.sp, color = Color.White),
                                    maxLines = 1
                                )
                            }
                            Spacer(Modifier.width(12.dp))
                            PixelButton(
                                text = "Закрыть",
                                onClick = { ModpackService.completedNotificationTitle = null },
                                style = PixelButtonStyle.GRAY,
                                height = 36.dp,
                                fontSize = 13
                            )
                        }
                    }
                }
            }
        }

        // Instance Settings Dialog Modal with smooth fade in / fade out
        AnimatedVisibility(
            visible = showInstanceSettings && selectedInstance != null,
            enter = fadeIn(tween(180)),
            exit = fadeOut(tween(140))
        ) {
            val inst = selectedInstance
            if (inst != null) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(com.el_launcher.ui.theme.themed(Color(0xD90D0C0B)))
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null,
                            onClick = { showInstanceSettings = false }
                        ),
                    contentAlignment = Alignment.Center
                ) {
                    AnimatedVisibility(
                        visible = showInstanceSettings && selectedInstance != null,
                        enter = fadeIn(tween(180)) + scaleIn(tween(180), initialScale = 0.94f),
                        exit = fadeOut(tween(140)) + scaleOut(tween(140), targetScale = 0.94f)
                    ) {
                        InstanceSettingsDialog(
                            instance = inst,
                            onDismiss = { showInstanceSettings = false },
                            onSave = { updatedInst ->
                                ConfigService.updateInstance(updatedInst)
                                config = ConfigService.config
                                showInstanceSettings = false
                            }
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun TopBar(
    activeTab: String,
    onTabSelect: (String) -> Unit,
    onOpenFolder: () -> Unit
) {
    MinecraftPanel(
        modifier = Modifier.fillMaxWidth(),
        innerPadding = 12.dp
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            // App Name / Logo badge
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.padding(horizontal = 8.dp)
            ) {
                val iconPath = ThemeManager.current.iconPath
                val bitmap = remember(iconPath) {
                    ResourceService.loadBitmap(iconPath) ?: ResourceService.loadBitmap("icons/icon.png")
                }
                if (bitmap != null) {
                    Image(
                        bitmap = bitmap,
                        contentDescription = "Logo",
                        filterQuality = FilterQuality.High,
                        modifier = Modifier.size(46.dp)
                    )
                    Spacer(Modifier.width(10.dp))
                }
                Text(
                    text = "MeLauncher",
                    style = MinecraftTypography.Header.copy(
                        fontSize = 24.sp,
                        fontWeight = FontWeight.Bold
                    )
                )
            }

            Spacer(Modifier.width(20.dp))

            // Navigation Tabs with pixel buttons
            val tabs = listOf("Главная", "Сборки", "Каталог", "Настройки")
            tabs.forEach { tab ->
                val isActive = tab == activeTab
                PixelButton(
                    text = tab,
                    onClick = { onTabSelect(tab) },
                    height = 42.dp,
                    style = if (isActive) PixelButtonStyle.GREEN else PixelButtonStyle.GRAY,
                    fontSize = 16,
                    icon = when (tab) {
                        "Главная" -> { { PixelHomeIcon(size = 16.dp, color = Color.White) } }
                        "Сборки" -> { { PixelChestIcon(size = 16.dp, color = Color.White) } }
                        "Каталог" -> { { PixelBookIcon(size = 16.dp, color = Color.White) } }
                        "Настройки" -> { { PixelGearIcon(size = 16.dp, color = Color.White) } }
                        else -> null
                    }
                )
                Spacer(Modifier.width(8.dp))
            }

            Spacer(Modifier.weight(1f))

            // Quick Folder Action
            PixelButton(
                text = "Папка игры",
                onClick = onOpenFolder,
                height = 42.dp,
                style = PixelButtonStyle.GRAY,
                fontSize = 16
            )
        }
    }
}


@Composable
private fun SelectedInstanceCard(
    instance: Instance?,
    onNavigate: (String) -> Unit,
    onOpenSettings: () -> Unit,
    onOpenQuests: () -> Unit,
    modifier: Modifier = Modifier
) {
    val customCoverFile = if (!instance?.iconPath.isNullOrBlank()) {
        val direct = File(instance!!.iconPath)
        if (direct.exists()) direct else ResourceService.getFile(instance.iconPath)
    } else null
    val coverFile = if (customCoverFile != null && customCoverFile.exists()) {
        customCoverFile
    } else {
        ResourceService.getFile("textures/blank_painting.png")
    }

    val loaderPath = when (instance?.loader) {
        ModLoader.FABRIC -> "loaders/fabric.png"
        ModLoader.FORGE -> "loaders/forge.png"
        ModLoader.NEOFORGE -> "loaders/neoforge.png"
        ModLoader.VANILLA -> "loaders/vanilla.png"
        null -> null
    }
    val loaderBitmap = remember(loaderPath) {
        loaderPath?.let { ResourceService.loadBitmap(it) }
    }

    PixelPanel(
        modifier = modifier,
        innerPadding = 22.dp,
        backgroundColor = com.el_launcher.ui.theme.themed(Color(0xFF221F1D)),
        borderColor = com.el_launcher.ui.theme.themed(Color(0xFF0F0E0D)),
        bevelLight = com.el_launcher.ui.theme.themed(Color(0xFF48423E)),
        bevelDark = com.el_launcher.ui.theme.themed(Color(0xFF48423E)),
        borderWidth = 3.dp,
        bevelWidth = 3.dp
    ) {
        Column(
            modifier = Modifier.fillMaxSize()
        ) {
            // Header row with "Выбранная сборка:" and corner action "Все сборки"
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = "Выбранная сборка:",
                    style = MinecraftTypography.Header.copy(
                        fontSize = 22.sp,
                        fontWeight = FontWeight.Bold,
                        color = Color.White
                    )
                )

                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    PixelButton(
                        text = "Рамки",
                        onClick = onOpenQuests,
                        style = PixelButtonStyle.BLUE,
                        height = 50.dp,
                        fontSize = 18,
                        horizontalPadding = 22.dp
                    )
                    PixelButton(
                        text = "Все сборки",
                        onClick = { onNavigate("Сборки") },
                        style = PixelButtonStyle.GRAY,
                        height = 50.dp,
                        fontSize = 18,
                        horizontalPadding = 22.dp
                    )
                }
            }

            Spacer(Modifier.height(14.dp))

            if (instance != null) {
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .padding(bottom = 12.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center
                ) {
                    // Cover in painting frame
                    FramedCoverImage(
                        coverFile = coverFile,
                        contentDescription = instance.name,
                        frameId = com.el_launcher.service.QuestService.getFrameForInstance(instance),
                        modifier = Modifier
                            .fillMaxWidth(0.86f)
                            .widthIn(max = 380.dp)
                    )

                    Spacer(Modifier.height(18.dp))

                    Text(
                        text = instance.name,
                        style = MinecraftTypography.Header.copy(
                            fontSize = 28.sp,
                            fontWeight = FontWeight.Bold,
                            color = Color.White
                        )
                    )

                    Spacer(Modifier.height(8.dp))

                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.Center
                    ) {
                        if (loaderBitmap != null) {
                            Image(
                                painter = BitmapPainter(loaderBitmap),
                                contentDescription = instance.loader.displayName,
                                modifier = Modifier.size(20.dp)
                            )
                            Spacer(Modifier.width(8.dp))
                        }

                        Text(
                            text = "${instance.gameVersion} • ${instance.loader.displayName}",
                            style = MinecraftTypography.Body.copy(
                                color = Color(0xFFD4CEC7),
                                fontSize = 16.sp,
                                fontWeight = FontWeight.Bold
                            )
                        )
                    }
                }

                Spacer(Modifier.height(16.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    PixelButton(
                        text = "Сменить сборку",
                        onClick = { onNavigate("Сборки") },
                        style = PixelButtonStyle.GREEN,
                        height = 46.dp,
                        fontSize = 16,
                        modifier = Modifier.weight(1f)
                    )

                    if (!instance.isModpack) {
                        PixelButton(
                            text = "Настройки",
                            onClick = onOpenSettings,
                            style = PixelButtonStyle.GRAY,
                            height = 46.dp,
                            fontSize = 16,
                            horizontalPadding = 18.dp,
                            icon = { PixelGearIcon(size = 18.dp, color = Color.White) }
                        )
                    }
                }
            } else {
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth(),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center
                ) {
                    FramedCoverImage(
                        coverFile = coverFile,
                        contentDescription = "Нет сборок",
                        modifier = Modifier
                            .fillMaxWidth(0.86f)
                            .widthIn(max = 380.dp)
                    )

                    Spacer(Modifier.height(18.dp))

                    Text(
                        text = "Нет сборок",
                        style = MinecraftTypography.Header.copy(
                            fontSize = 28.sp,
                            fontWeight = FontWeight.Bold,
                            color = Color.White
                        )
                    )

                    Spacer(Modifier.height(8.dp))

                    Text(
                        text = "Создайте сборку для запуска игры",
                        style = MinecraftTypography.Body.copy(
                            color = Color(0xFFD4CEC7),
                            fontSize = 15.sp
                        )
                    )
                }

                Spacer(Modifier.height(16.dp))

                PixelButton(
                    text = "Создать сборку",
                    onClick = { onNavigate("Сборки") },
                    style = PixelButtonStyle.GREEN,
                    height = 46.dp,
                    fontSize = 16,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        }
    }
}

@Composable
private fun AccountDropdownPopup(
    visible: Boolean,
    accounts: List<Account>,
    selectedAccountId: String?,
    onSelectAccount: (Account) -> Unit,
    onAddNewAccount: () -> Unit
) {
    AnimatedVisibility(
        visible = visible,
        enter = expandVertically(
            expandFrom = Alignment.Bottom,
            animationSpec = tween(durationMillis = 180, easing = FastOutSlowInEasing)
        ) + fadeIn(animationSpec = tween(180)),
        exit = shrinkVertically(
            shrinkTowards = Alignment.Bottom,
            animationSpec = tween(durationMillis = 150, easing = FastOutSlowInEasing)
        ) + fadeOut(animationSpec = tween(150))
    ) {
        PixelPanel(
            modifier = Modifier.width(360.dp),
            innerPadding = 10.dp,
            backgroundColor = com.el_launcher.ui.theme.themed(Color(0xFF221F1D)),
            borderColor = com.el_launcher.ui.theme.themed(Color(0xFF141211)),
            bevelLight = com.el_launcher.ui.theme.themed(Color(0xFF3E3834)),
            bevelDark = com.el_launcher.ui.theme.themed(Color(0xFF161413))
        ) {
            Column {
                // List of profiles
                accounts.forEach { acc ->
                    val isSelected = acc.id == selectedAccountId
                    val isAccElyBy = acc.type == AccountType.ELY_BY
                    val itemHoverSource = remember { MutableInteractionSource() }
                    val isItemHovered by itemHoverSource.collectIsHoveredAsState()

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .pointerHoverIcon(PointerIcon.Hand)
                            .clickable(
                                interactionSource = itemHoverSource,
                                indication = null,
                                onClick = { onSelectAccount(acc) }
                            )
                            .background(
                                if (isSelected) com.el_launcher.ui.theme.themed(Color(0xFF2E2926)) else if (isItemHovered) com.el_launcher.ui.theme.themed(Color(0xFF262220)) else Color.Transparent
                            )
                            .padding(horizontal = 10.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        AccountAvatar(
                            account = acc,
                            size = 30.dp
                        )

                        Spacer(Modifier.width(12.dp))

                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = acc.username,
                                style = MinecraftTypography.SubHeader.copy(
                                    fontSize = 17.sp,
                                    fontWeight = FontWeight.Bold
                                )
                            )
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text(
                                    text = if (isAccElyBy) "Ely.by" else "Офлайн",
                                    style = MinecraftTypography.Caption.copy(
                                        fontSize = 13.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = Color(0xFFAAAAAA)
                                    )
                                )
                                if (isAccElyBy) {
                                    Spacer(Modifier.width(6.dp))
                                    ElyByLogo(size = 14.dp)
                                }
                            }
                        }

                        if (isSelected) {
                            Icon(
                                imageVector = Icons.Default.Check,
                                contentDescription = null,
                                tint = Color(0xFFFFAF4A),
                                modifier = Modifier.size(20.dp)
                            )
                        }
                    }
                    Spacer(Modifier.height(4.dp))
                }

                Spacer(Modifier.height(6.dp))

                // Manage accounts button
                PixelButton(
                    text = "Управление аккаунтами",
                    onClick = onAddNewAccount,
                    height = 42.dp,
                    fontSize = 15,
                    style = PixelButtonStyle.AMBER,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        }
    }
}

@Composable
private fun BottomBar(
    selectedAccount: Account?,
    selectedInstance: Instance?,
    showAccountMenu: Boolean,
    onToggleAccountMenu: () -> Unit,
    isVersionInstalled: Boolean,
    isDownloading: Boolean,
    downloadProgress: Float,
    downloadStatusText: String,
    onCancelDownload: () -> Unit,
    isLaunching: Boolean,
    isGameRunning: Boolean,
    isStopping: Boolean,
    launchStatus: String?,
    onButtonClick: () -> Unit
) {
    val arrowRotation by animateFloatAsState(
        targetValue = if (showAccountMenu) 180f else 0f,
        animationSpec = tween(durationMillis = 180, easing = FastOutSlowInEasing)
    )

    MinecraftPanel(
        modifier = Modifier
            .fillMaxWidth()
            .animateContentSize(),
        innerPadding = 0.dp
    ) {
        Box(modifier = Modifier.fillMaxWidth().height(IntrinsicSize.Min)) {
            Column(
                modifier = Modifier.fillMaxWidth().padding(12.dp)
            ) {
            // Smoothly expanding Progress Bar section
            AnimatedVisibility(
                visible = isDownloading,
                enter = expandVertically(tween(220, easing = FastOutSlowInEasing)) + fadeIn(tween(180)),
                exit = shrinkVertically(tween(180, easing = FastOutSlowInEasing)) + fadeOut(tween(140))
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(bottom = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    PixelProgressBar(
                        progress = downloadProgress,
                        statusText = downloadStatusText,
                        modifier = Modifier.weight(1f)
                    )
                    PixelButton(
                        text = "Отмена",
                        onClick = onCancelDownload,
                        style = PixelButtonStyle.DARK_GRAY,
                        height = 36.dp,
                        fontSize = 13,
                        horizontalPadding = 12.dp
                    )
                }
            }

            // Controls row
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                // Account Widget Button (360.dp, spacious, big bold text)
                PixelPanel(
                    modifier = Modifier
                        .width(360.dp)
                        .height(62.dp),
                    innerPadding = 8.dp,
                    backgroundColor = com.el_launcher.ui.theme.themed(Color(0xFF24201E)),
                    borderColor = com.el_launcher.ui.theme.themed(Color(0xFF141211)),
                    bevelLight = com.el_launcher.ui.theme.themed(Color(0xFF3E3834)),
                    bevelDark = com.el_launcher.ui.theme.themed(Color(0xFF161413)),
                    onClick = onToggleAccountMenu
                ) {
                    val isElyBy = selectedAccount?.type == AccountType.ELY_BY
                    Row(
                        modifier = Modifier.fillMaxSize(),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        AccountAvatar(
                            account = selectedAccount,
                            size = 44.dp
                        )

                        Spacer(Modifier.width(12.dp))

                        Column(
                            modifier = Modifier.weight(1f),
                            verticalArrangement = Arrangement.Center
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text(
                                    text = selectedAccount?.username ?: "Без аккаунта",
                                    style = MinecraftTypography.SubHeader.copy(
                                        fontSize = 19.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = Color.White
                                    )
                                )
                            }
                            Spacer(Modifier.height(2.dp))
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text(
                                    text = if (isElyBy) "Ely.by" else "Офлайн",
                                    style = MinecraftTypography.Caption.copy(
                                        fontSize = 14.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = Color(0xFFD4CEC7)
                                    )
                                )
                                if (isElyBy) {
                                    Spacer(Modifier.width(6.dp))
                                    ElyByLogo(size = 14.dp)
                                }
                            }
                        }

                        Icon(
                            imageVector = Icons.Default.ArrowDropDown,
                            contentDescription = "Select",
                            tint = MinecraftColors.TextGray,
                            modifier = Modifier
                                .size(32.dp)
                                .rotate(arrowRotation)
                        )
                    }
                }

                // Spacer when winter scene is drawn as full-panel background
                if (ThemeManager.isWinter) {
                    Spacer(Modifier.weight(1f))
                }

                // Launch Status message if any
                if (launchStatus != null) {
                    Text(
                        text = launchStatus,
                        style = MinecraftTypography.Caption.copy(
                            fontSize = 14.sp,
                            fontWeight = FontWeight.Bold,
                            color = MinecraftColors.TextGray
                        ),
                        modifier = Modifier.padding(horizontal = 12.dp)
                    )
                }

                // Big Stepped Pixel Button with Pixel Play Arrow or Pixel Download Icon
                val btnText = when {
                    selectedInstance == null -> "Создать сборку"
                    isDownloading -> "Загрузка..."
                    isStopping -> "Остановка..."
                    isGameRunning -> "Остановить"
                    isLaunching -> "Запуск..."
                    !isVersionInstalled -> "Скачать"
                    else -> "Играть"
                }

                val btnStyle = when {
                    selectedInstance == null -> PixelButtonStyle.BLUE
                    isStopping -> PixelButtonStyle.DARK_GRAY
                    isGameRunning -> PixelButtonStyle.RED
                    isLaunching -> PixelButtonStyle.DARK_GRAY
                    !isVersionInstalled -> PixelButtonStyle.GREEN
                    else -> PixelButtonStyle.LIME
                }

                val btnEnabled = if (selectedInstance == null) {
                    !isDownloading && !isLaunching && !isGameRunning && !isStopping
                } else if (isGameRunning) {
                    !isStopping
                } else {
                    !isDownloading && !isLaunching && selectedAccount != null
                }

                PixelButton(
                    text = btnText,
                    onClick = onButtonClick,
                    height = 62.dp,
                    modifier = Modifier.width(250.dp),
                    style = btnStyle,
                    fontSize = if (btnText.length > 7) 18 else 24,
                    enabled = btnEnabled,
                    icon = when {
                        selectedInstance == null || isGameRunning || isStopping -> null
                        !isVersionInstalled -> {
                            { PixelDownloadIcon(size = 20.dp, color = Color.White) }
                        }
                        else -> {
                            { PixelPlayArrow(size = 18.dp, color = Color.White) }
                        }
                    }
                )
            }
        }
        }
    }
}

@Composable
private fun AccountDialogPanel(
    accounts: List<Account>,
    selectedAccountId: String?,
    onSelect: (Account) -> Unit,
    onDeleteRequest: (Account) -> Unit,
    onAdd: (Account) -> Unit,
    onDismiss: () -> Unit
) {
    var newNickname by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var selectedType by remember { mutableStateOf(AccountType.OFFLINE) }
    var isAuthLoading by remember { mutableStateOf(false) }
    var authError by remember { mutableStateOf<String?>(null) }
    val coroutineScope = rememberCoroutineScope()

    val elyBitmap = remember {
        ResourceService.loadBitmap("icons/elyby.png")
    }
    val steveBitmap = remember {
        ResourceService.loadBitmap("icons/steve.png")
    }

    PixelPanel(
        modifier = Modifier
            .width(520.dp)
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = {}
            ),
        innerPadding = 24.dp,
        bevelLight = com.el_launcher.ui.theme.themed(Color(0xFF48423E)),
        bevelDark = com.el_launcher.ui.theme.themed(Color(0xFF48423E))
    ) {
            Column(modifier = Modifier.fillMaxWidth()) {
                Text("Управление аккаунтами", style = MinecraftTypography.Header)
                Spacer(Modifier.height(14.dp))

                // Existing accounts list
                accounts.forEach { acc ->
                    val isSelected = acc.id == selectedAccountId
                    val isEly = acc.type == AccountType.ELY_BY
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .pointerHoverIcon(PointerIcon.Hand)
                            .background(if (isSelected) com.el_launcher.ui.theme.themed(Color(0xFF2E2926)) else Color.Transparent)
                            .clickable { onSelect(acc) }
                            .padding(horizontal = 8.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            AccountAvatar(
                                account = acc,
                                size = 28.dp
                            )
                            Spacer(Modifier.width(10.dp))
                            Column {
                                Text(acc.username, style = MinecraftTypography.SubHeader)
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Text(if (isEly) "Ely.by" else "Офлайн", style = MinecraftTypography.Caption)
                                    if (isEly) {
                                        Spacer(Modifier.width(5.dp))
                                        ElyByLogo(size = 13.dp)
                                    }
                                }
                            }
                        }

                        Row(verticalAlignment = Alignment.CenterVertically) {
                            if (isSelected) {
                                Icon(
                                    imageVector = Icons.Default.Check,
                                    contentDescription = null,
                                    tint = Color(0xFFFFAF4A),
                                    modifier = Modifier.size(20.dp)
                                )
                                Spacer(Modifier.width(12.dp))
                            }
                            Icon(
                                imageVector = Icons.Default.Delete,
                                contentDescription = "Удалить",
                                tint = Color(0xFFE05252),
                                modifier = Modifier
                                    .size(22.dp)
                                    .pointerHoverIcon(PointerIcon.Hand)
                                    .clickable { onDeleteRequest(acc) }
                            )
                        }
                    }
                    Spacer(Modifier.height(6.dp))
                }

                Spacer(Modifier.height(14.dp))
                Text("Добавить новый профиль:", style = MinecraftTypography.SubHeader)
                Spacer(Modifier.height(8.dp))

                // Type picker buttons with icons
                Row(modifier = Modifier.fillMaxWidth()) {
                    val isOffline = selectedType == AccountType.OFFLINE
                    val isEly = selectedType == AccountType.ELY_BY

                    PixelButton(
                        text = "Офлайн",
                        onClick = {
                            selectedType = AccountType.OFFLINE
                            password = ""
                            authError = null
                        },
                        style = if (isOffline) PixelButtonStyle.GRAY else PixelButtonStyle.DARK_GRAY,
                        height = 42.dp,
                        fontSize = 15,
                        icon = {
                            if (steveBitmap != null) {
                                Image(
                                    painter = BitmapPainter(steveBitmap),
                                    contentDescription = null,
                                    modifier = Modifier.size(20.dp)
                                )
                            }
                        },
                        modifier = Modifier.weight(1f)
                    )
                    Spacer(Modifier.width(10.dp))
                    PixelButton(
                        text = "Ely.by",
                        onClick = {
                            selectedType = AccountType.ELY_BY
                            authError = null
                        },
                        style = if (isEly) PixelButtonStyle.GREEN else PixelButtonStyle.DARK_GRAY,
                        height = 42.dp,
                        fontSize = 15,
                        icon = {
                            if (elyBitmap != null) {
                                Image(
                                    painter = BitmapPainter(elyBitmap),
                                    contentDescription = null,
                                    modifier = Modifier.size(20.dp)
                                )
                            }
                        },
                        modifier = Modifier.weight(1f)
                    )
                }

                Spacer(Modifier.height(14.dp))

                PixelTextField(
                    value = newNickname,
                    onValueChange = {
                        newNickname = it
                        authError = null
                    },
                    placeholder = if (selectedType == AccountType.ELY_BY) "Email / Никнейм Ely.by" else "Никнейм",
                    enabled = !isAuthLoading
                )

                // Password field for Ely.by accounts with smooth appearance
                AnimatedVisibility(
                    visible = selectedType == AccountType.ELY_BY,
                    enter = expandVertically(tween(160)) + fadeIn(tween(160)),
                    exit = shrinkVertically(tween(120)) + fadeOut(tween(120))
                ) {
                    Column {
                        Spacer(Modifier.height(10.dp))
                        PixelTextField(
                            value = password,
                            onValueChange = {
                                password = it
                                authError = null
                            },
                            placeholder = "Пароль",
                            enabled = !isAuthLoading,
                            isPassword = true
                        )
                    }
                }

                if (isAuthLoading) {
                    Spacer(Modifier.height(16.dp))
                    PixelProgressBar(text = "Авторизация в Ely.by...")
                } else if (authError != null) {
                    Spacer(Modifier.height(10.dp))
                    Text(
                        text = authError!!,
                        style = TextStyle(
                            fontFamily = MinecraftFontFamily,
                            fontSize = 14.sp,
                            fontWeight = FontWeight.Bold,
                            color = Color(0xFFFF5555)
                        )
                    )
                }

                Spacer(Modifier.height(20.dp))

                val canAdd = if (selectedType == AccountType.ELY_BY) {
                    newNickname.isNotBlank() && password.isNotBlank()
                } else {
                    newNickname.isNotBlank()
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    PixelButton(
                        text = "Закрыть",
                        onClick = onDismiss,
                        height = 42.dp,
                        style = PixelButtonStyle.GRAY,
                        fontSize = 15,
                        enabled = !isAuthLoading
                    )
                    Spacer(Modifier.width(10.dp))
                    PixelButton(
                        text = if (isAuthLoading) "Вход..." else "Добавить аккаунт",
                        onClick = {
                            if (canAdd && !isAuthLoading) {
                                if (selectedType == AccountType.ELY_BY) {
                                    isAuthLoading = true
                                    authError = null
                                    coroutineScope.launch {
                                        val res = ElyByAuthService.authenticate(newNickname, password)
                                        isAuthLoading = false
                                        when (res) {
                                            is ElyAuthResult.Success -> {
                                                onAdd(res.account)
                                                newNickname = ""
                                                password = ""
                                                authError = null
                                            }
                                            is ElyAuthResult.Error -> {
                                                authError = res.message
                                            }
                                        }
                                    }
                                } else {
                                    onAdd(
                                        Account(
                                            id = UUID.randomUUID().toString(),
                                            username = newNickname.trim(),
                                            type = AccountType.OFFLINE,
                                            uuid = UUID.randomUUID().toString()
                                        )
                                    )
                                    newNickname = ""
                                    password = ""
                                    authError = null
                                }
                            }
                        },
                        style = if (canAdd) PixelButtonStyle.BLUE else PixelButtonStyle.DARK_GRAY,
                        height = 42.dp,
                        fontSize = 15,
                        enabled = canAdd && !isAuthLoading
                    )
                }
            }
        }
}

