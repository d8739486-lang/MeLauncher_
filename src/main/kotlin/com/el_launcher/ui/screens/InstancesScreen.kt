package com.el_launcher.ui.screens

import androidx.compose.animation.*
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.VerticalScrollbar
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.defaultScrollbarStyle
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.rememberScrollbarAdapter
import androidx.compose.foundation.verticalScroll
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.KeyboardArrowLeft
import androidx.compose.material.icons.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageShader
import androidx.compose.ui.graphics.ShaderBrush
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.loadImageBitmap
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.el_launcher.model.Instance
import com.el_launcher.model.ModLoader
import com.el_launcher.service.ConfigService
import com.el_launcher.service.MinecraftVersionService
import com.el_launcher.service.ModLoaderService
import com.el_launcher.service.MojangVersion
import com.el_launcher.service.rememberAsyncImage
import com.el_launcher.ui.components.*
import com.el_launcher.ui.theme.MinecraftFontFamily
import com.el_launcher.ui.theme.MinecraftTypography
import java.io.File
import java.util.UUID

private data class PredefinedCover(
    val id: String,
    val name: String,
    val path: String
)

private val GALLERY_COVERS = listOf(
    PredefinedCover("taiga", "Тайга", "covers/taiga.png"),
    PredefinedCover("desert", "Пустыня", "covers/desert.png"),
    PredefinedCover("ocean", "Коралловый океан", "covers/ocean.png"),
    PredefinedCover("lush_caves", "Пышные пещеры", "covers/lush_caves.png"),
    PredefinedCover("blank", "Чистый холст", "textures/blank_painting.png")
)

@Composable
fun InstancesScreen(
    onNavigateBack: () -> Unit
) {
    var config by remember { mutableStateOf(ConfigService.config) }
    var searchQuery by remember { mutableStateOf("") }
    var showCreateDialog by remember { mutableStateOf(false) }
    var instanceToConfigure by remember { mutableStateOf<Instance?>(null) }
    var instanceToDelete by remember { mutableStateOf<Instance?>(null) }
    val modpackSession = com.el_launcher.service.ModpackService.activeSession
    val focusManager = LocalFocusManager.current

    LaunchedEffect(modpackSession) {
        config = ConfigService.config
    }

    val dirtBitmap = remember {
        com.el_launcher.service.ResourceService.loadBitmap("textures/dirt_bg.png")
    }

    val filteredInstances = remember(config.instances, searchQuery) {
        if (searchQuery.isBlank()) config.instances
        else config.instances.filter { it.name.contains(searchQuery, ignoreCase = true) }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = { focusManager.clearFocus() }
            )
            .background(com.el_launcher.ui.theme.themed(Color(0xFF1B1714)))
            .drawBehind {
                if (dirtBitmap != null) {
                    val shader = ImageShader(
                        image = dirtBitmap,
                        tileModeX = TileMode.Repeated,
                        tileModeY = TileMode.Repeated
                    )
                    drawRect(brush = ShaderBrush(shader))
                    drawRect(color = com.el_launcher.ui.theme.themed(Color(0x66000000)))
                }
            }
    ) {
        Column(modifier = Modifier.fillMaxSize()) {
            // Top Navigation Bar
            MinecraftPanel(
                modifier = Modifier.fillMaxWidth(),
                innerPadding = 12.dp
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    PixelButton(
                        text = "Назад",
                        onClick = onNavigateBack,
                        height = 42.dp,
                        fontSize = 15,
                        style = PixelButtonStyle.GRAY,
                        icon = { PixelHomeIcon(size = 16.dp, color = Color.White) }
                    )

                    Spacer(Modifier.width(18.dp))

                    Text(
                        text = "Сборки",
                        style = MinecraftTypography.Header.copy(
                            fontSize = 24.sp,
                            fontWeight = FontWeight.Bold
                        )
                    )

                    Spacer(Modifier.weight(1f))

                    // Search field
                    Box(modifier = Modifier.width(280.dp)) {
                        PixelTextField(
                            value = searchQuery,
                            onValueChange = { searchQuery = it },
                            placeholder = "Поиск сборки..."
                        )
                    }

                    Spacer(Modifier.width(16.dp))

                    PixelButton(
                        text = "Создать сборку",
                        onClick = { showCreateDialog = true },
                        height = 42.dp,
                        fontSize = 15,
                        style = PixelButtonStyle.GREEN
                    )
                }
            }

            // Instances Grid (large, prominent cards)
            if (filteredInstances.isEmpty()) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null,
                            onClick = { focusManager.clearFocus() }
                        ),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = if (searchQuery.isBlank()) "Нет созданных сборок" else "Сборки не найдены",
                        style = MinecraftTypography.SubHeader.copy(color = Color(0xFFAAAAAA), fontSize = 20.sp)
                    )
                }
            } else {
                val gridState = androidx.compose.foundation.lazy.grid.rememberLazyGridState()
                val isWinter = com.el_launcher.ui.theme.ThemeManager.isWinter
                Box(modifier = Modifier.fillMaxSize()) {
                    LazyVerticalGrid(
                        state = gridState,
                        columns = GridCells.Adaptive(minSize = 460.dp),
                        contentPadding = PaddingValues(start = 24.dp, top = 24.dp, end = 36.dp, bottom = 24.dp),
                        verticalArrangement = Arrangement.spacedBy(24.dp),
                        horizontalArrangement = Arrangement.spacedBy(24.dp),
                        modifier = Modifier
                            .fillMaxSize()
                            .clickable(
                                interactionSource = remember { MutableInteractionSource() },
                                indication = null,
                                onClick = { focusManager.clearFocus() }
                            )
                    ) {
                        items(filteredInstances, key = { it.id }) { inst ->
                            InstanceGridCard(
                                instance = inst,
                                isSelected = inst.id == config.selectedInstanceId,
                                onSelect = {
                                    ConfigService.selectInstance(inst.id)
                                    config = ConfigService.config
                                },
                                onSettings = {
                                    instanceToConfigure = inst
                                },
                                onDelete = { instanceToDelete = inst }
                            )
                        }
                    }

                    VerticalScrollbar(
                        adapter = rememberScrollbarAdapter(gridState),
                        style = androidx.compose.foundation.ScrollbarStyle(
                            minimalHeight = 44.dp,
                            thickness = 10.dp,
                            shape = androidx.compose.ui.graphics.RectangleShape,
                            hoverDurationMillis = 180,
                            unhoverColor = if (isWinter) Color(0xFF3A6A9B) else Color(0xFF5A544F),
                            hoverColor = if (isWinter) Color(0xFF6BC6F5) else Color(0xFF88E042)
                        ),
                        modifier = Modifier
                            .align(Alignment.CenterEnd)
                            .fillMaxHeight()
                            .padding(vertical = 12.dp, horizontal = 6.dp)
                    )
                }
            }
        }

        // Create Instance Dialog Modal with smooth emergence
        AnimatedVisibility(
            visible = showCreateDialog,
            enter = fadeIn(tween(220)),
            exit = fadeOut(tween(160))
        ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(com.el_launcher.ui.theme.themed(Color(0xFF141211)))
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        onClick = { showCreateDialog = false }
                    ),
                contentAlignment = Alignment.Center
            ) {
                AnimatedVisibility(
                    visible = showCreateDialog,
                    enter = fadeIn(tween(220)) + scaleIn(tween(220), initialScale = 0.90f),
                    exit = fadeOut(tween(160)) + scaleOut(tween(160), targetScale = 0.90f)
                ) {
                    CreateInstanceDialog(
                        onDismiss = { showCreateDialog = false },
                        onCreate = { newInst ->
                            ConfigService.addInstance(newInst)
                            config = ConfigService.config
                            showCreateDialog = false
                        }
                    )
                }
            }
        }

        // Delete Confirmation Modal
        AnimatedVisibility(
            visible = instanceToDelete != null,
            enter = fadeIn(tween(180)),
            exit = fadeOut(tween(140))
        ) {
            val target = instanceToDelete
            if (target != null) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(com.el_launcher.ui.theme.themed(Color(0xFF141211)))
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null,
                            onClick = { instanceToDelete = null }
                        ),
                    contentAlignment = Alignment.Center
                ) {
                    PixelPanel(
                        modifier = Modifier
                            .width(460.dp)
                            .clickable(
                                interactionSource = remember { MutableInteractionSource() },
                                indication = null,
                                onClick = {}
                            ),
                        innerPadding = 24.dp
                    ) {
                        Column {
                            Text(
                                text = "Удалить сборку?",
                                style = MinecraftTypography.Header.copy(fontSize = 22.sp)
                            )
                            Spacer(Modifier.height(12.dp))
                            Text(
                                text = "Сборка «${target.name}» будет удалена вместе со всеми файлами.",
                                style = MinecraftTypography.Caption.copy(fontSize = 15.sp, color = Color(0xFFDDDDDD))
                            )
                            Spacer(Modifier.height(24.dp))
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.End
                            ) {
                                PixelButton(
                                    text = "Отмена",
                                    onClick = { instanceToDelete = null },
                                    height = 42.dp,
                                    fontSize = 15,
                                    style = PixelButtonStyle.GRAY
                                )
                                Spacer(Modifier.width(12.dp))
                                PixelButton(
                                    text = "Удалить",
                                    onClick = {
                                        ConfigService.deleteInstance(target.id)
                                        config = ConfigService.config
                                        instanceToDelete = null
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

        // Instance Settings Dialog Modal with smooth fade in / fade out
        AnimatedVisibility(
            visible = instanceToConfigure != null,
            enter = fadeIn(tween(180)),
            exit = fadeOut(tween(140))
        ) {
            val instConfig = instanceToConfigure
            if (instConfig != null) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(com.el_launcher.ui.theme.themed(Color(0xFF141211)))
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null,
                            onClick = { instanceToConfigure = null }
                        ),
                    contentAlignment = Alignment.Center
                ) {
                    AnimatedVisibility(
                        visible = instanceToConfigure != null,
                        enter = fadeIn(tween(180)) + scaleIn(tween(180), initialScale = 0.94f),
                        exit = fadeOut(tween(140)) + scaleOut(tween(140), targetScale = 0.94f)
                    ) {
                        InstanceSettingsDialog(
                            instance = instConfig,
                            onDismiss = { instanceToConfigure = null },
                            onSave = { updated ->
                                ConfigService.updateInstance(updated)
                                config = ConfigService.config
                                instanceToConfigure = null
                            }
                        )
                    }
                }
            }
        }

        // Dedicated Modpack Auto-Builder Modal (only opens via ModpackService.startModpackInstall)
        AnimatedVisibility(
            visible = modpackSession != null,
            enter = fadeIn(tween(240)),
            exit = fadeOut(tween(200))
        ) {
            val session = modpackSession
            if (session != null) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(com.el_launcher.ui.theme.themed(Color(0xFF141211))),
                    contentAlignment = Alignment.Center
                ) {
                    AnimatedVisibility(
                        visible = modpackSession != null,
                        enter = fadeIn(tween(240)) + scaleIn(tween(240), initialScale = 0.92f),
                        exit = fadeOut(tween(200)) + scaleOut(tween(200), targetScale = 0.92f)
                    ) {
                        ModpackBuilderModal(
                            session = session,
                            onCancel = { com.el_launcher.service.ModpackService.cancelActiveInstall() }
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun ModpackBuilderModal(
    session: com.el_launcher.service.ModpackInstallSession,
    onCancel: () -> Unit
) {
    val remoteIcon = rememberAsyncImage(session.iconUrl)
    val localCoverBitmap = remember(session.localCoverPath) {
        session.localCoverPath?.let { path ->
            val f = File(path)
            if (f.exists()) try { loadImageBitmap(f.inputStream()) } catch (_: Exception) { null } else null
        }
    }
    val coverBitmap = localCoverBitmap ?: remoteIcon

    val showProgress = session.error == null &&
        session.stage != com.el_launcher.service.ModpackInstallStage.COMPLETING &&
        session.stage != com.el_launcher.service.ModpackInstallStage.CANCELLING

    val loaderPath = when (session.loader) {
        ModLoader.FABRIC -> "loaders/fabric.png"
        ModLoader.FORGE -> "loaders/forge.png"
        ModLoader.NEOFORGE -> "loaders/neoforge.png"
        ModLoader.VANILLA -> "loaders/vanilla.png"
        null -> null
    }
    val loaderBitmap = remember(loaderPath) {
        loaderPath?.let { com.el_launcher.service.ResourceService.loadBitmap(it) }
    }

    PixelPanel(
        modifier = Modifier.width(520.dp),
        innerPadding = 24.dp,
        backgroundColor = com.el_launcher.ui.theme.themed(Color(0xFF221F1D)),
        borderColor = com.el_launcher.ui.theme.themed(Color(0xFF0F0E0D)),
        bevelLight = com.el_launcher.ui.theme.themed(Color(0xFF48423E)),
        bevelDark = com.el_launcher.ui.theme.themed(Color(0xFF48423E))
    ) {
        Column(
            modifier = Modifier.fillMaxWidth(),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            if (session.localCoverPath != null) {
                FramedCoverImage(
                    coverPath = session.localCoverPath,
                    contentDescription = session.title,
                    modifier = Modifier.fillMaxWidth(0.82f)
                )
            } else if (coverBitmap != null) {
                Image(
                    bitmap = coverBitmap,
                    contentDescription = session.title,
                    modifier = Modifier.size(120.dp),
                    contentScale = ContentScale.Crop,
                    filterQuality = FilterQuality.High
                )
            } else {
                Box(
                    modifier = Modifier
                        .size(120.dp)
                        .background(com.el_launcher.ui.theme.themed(Color(0xFF1A1816)))
                )
            }

            Spacer(Modifier.height(16.dp))

            Text(
                text = session.title,
                style = MinecraftTypography.Header.copy(
                    fontSize = 22.sp,
                    fontWeight = FontWeight.Bold,
                    color = Color.White
                ),
                maxLines = 1
            )

            AnimatedVisibility(
                visible = session.gameVersion.isNotBlank() && session.loader != null,
                enter = expandVertically(tween(240)) + fadeIn(tween(240)),
                exit = shrinkVertically(tween(180)) + fadeOut(tween(180))
            ) {
                Row(
                    modifier = Modifier.padding(top = 8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = session.gameVersion,
                        style = MinecraftTypography.Caption.copy(
                            fontSize = 14.sp,
                            fontWeight = FontWeight.Bold,
                            color = Color(0xFFA8A096)
                        )
                    )
                    Spacer(Modifier.width(10.dp))
                    if (loaderBitmap != null) {
                        Image(
                            bitmap = loaderBitmap,
                            contentDescription = session.loader?.name,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(Modifier.width(6.dp))
                    }
                    Text(
                        text = session.loader?.displayName ?: "",
                        style = MinecraftTypography.Caption.copy(
                            fontSize = 14.sp,
                            color = Color(0xFFA8A096)
                        )
                    )
                }
            }

            Spacer(Modifier.height(18.dp))

            AnimatedVisibility(
                visible = showProgress,
                enter = expandVertically(tween(260)) + fadeIn(tween(260)),
                exit = shrinkVertically(tween(300)) + fadeOut(tween(300))
            ) {
                Column(modifier = Modifier.fillMaxWidth()) {
                    if (session.stage == com.el_launcher.service.ModpackInstallStage.PREPARING) {
                        PixelIndeterminateProgressBar(
                            modifier = Modifier.fillMaxWidth(),
                            statusText = session.statusText
                        )
                    } else {
                        PixelProgressBar(
                            progress = session.progress,
                            modifier = Modifier.fillMaxWidth(),
                            statusText = session.statusText
                        )
                    }
                }
            }

            if (session.stage == com.el_launcher.service.ModpackInstallStage.CANCELLING) {
                Text(
                    text = "Отмена...",
                    style = MinecraftTypography.Caption.copy(fontSize = 14.sp, color = Color(0xFFAAAAAA))
                )
            }

            if (session.error != null) {
                Text(
                    text = session.error,
                    style = MinecraftTypography.Caption.copy(fontSize = 14.sp, color = Color(0xFFE05252))
                )
            }

            Spacer(Modifier.height(20.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.End
            ) {
                val canCancel = session.stage != com.el_launcher.service.ModpackInstallStage.COMPLETING &&
                    session.stage != com.el_launcher.service.ModpackInstallStage.CANCELLING
                PixelButton(
                    text = if (session.error != null) "Закрыть" else "Отменить",
                    onClick = onCancel,
                    enabled = canCancel,
                    style = PixelButtonStyle.RED,
                    height = 42.dp,
                    fontSize = 15
                )
            }
        }
    }
}

@Composable
private fun InstanceGridCard(
    instance: Instance,
    isSelected: Boolean,
    onSelect: () -> Unit,
    onSettings: () -> Unit,
    onDelete: () -> Unit
) {
    val coverBitmap = remember(instance.iconPath) {
        if (!instance.iconPath.isNullOrBlank()) {
            val custom = File(instance.iconPath)
            if (custom.isAbsolute && custom.exists()) {
                try { loadImageBitmap(custom.inputStream()) } catch (_: Exception) { null }
            } else {
                com.el_launcher.service.ResourceService.loadBitmap(instance.iconPath)
            }
        } else {
            com.el_launcher.service.ResourceService.loadBitmap("textures/blank_painting.png")
        }
    }

    val loaderPath = when (instance.loader) {
        ModLoader.FABRIC -> "loaders/fabric.png"
        ModLoader.FORGE -> "loaders/forge.png"
        ModLoader.NEOFORGE -> "loaders/neoforge.png"
        ModLoader.VANILLA -> "loaders/vanilla.png"
    }
    val loaderBitmap = remember(loaderPath) {
        com.el_launcher.service.ResourceService.loadBitmap(loaderPath)
    }

    PixelPanel(
        modifier = Modifier.fillMaxWidth(),
        innerPadding = 16.dp,
        backgroundColor = if (isSelected) com.el_launcher.ui.theme.themed(Color(0xFF262320)) else com.el_launcher.ui.theme.themed(Color(0xFF201D1B)),
        borderColor = com.el_launcher.ui.theme.themed(Color(0xFF0F0E0D)),
        bevelLight = com.el_launcher.ui.theme.themed(Color(0xFF48423E)),
        bevelDark = com.el_launcher.ui.theme.themed(Color(0xFF48423E)),
        borderWidth = 2.dp
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            // Large Cover Image in authentic wooden frame
            FramedCoverImage(
                coverPath = instance.iconPath,
                contentDescription = instance.name,
                frameId = com.el_launcher.service.QuestService.getFrameForInstance(instance),
                modifier = Modifier.fillMaxWidth()
            )

            Spacer(Modifier.height(14.dp))

            // Title
            Text(
                text = instance.name,
                style = MinecraftTypography.Header.copy(
                    fontSize = 22.sp,
                    fontWeight = FontWeight.Bold,
                    color = Color.White
                ),
                maxLines = 1
            )

            Spacer(Modifier.height(6.dp))

            // Version and Loader row
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = instance.gameVersion,
                    style = MinecraftTypography.Caption.copy(
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Bold,
                        color = Color(0xFFA8A096)
                    )
                )
                Spacer(Modifier.width(10.dp))
                if (loaderBitmap != null) {
                    Image(
                        bitmap = loaderBitmap,
                        contentDescription = instance.loader.name,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(Modifier.width(6.dp))
                }
                Text(
                    text = instance.loader.name.lowercase().replaceFirstChar { it.uppercase() },
                    style = MinecraftTypography.Caption.copy(
                        fontSize = 14.sp,
                        color = Color(0xFFA8A096)
                    )
                )
            }

            Spacer(Modifier.height(16.dp))

            // Action buttons row: "Выбрано" is compact, "Настройки" is expanded
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                PixelButton(
                    text = if (isSelected) "Выбрано" else "Выбрать",
                    onClick = onSelect,
                    style = if (isSelected) PixelButtonStyle.GREEN else PixelButtonStyle.GRAY,
                    height = 42.dp,
                    fontSize = 15,
                    modifier = Modifier.weight(1f)
                )

                if (!instance.isModpack) {
                    PixelButton(
                        text = "Настройки",
                        onClick = onSettings,
                        style = PixelButtonStyle.GRAY,
                        height = 42.dp,
                        fontSize = 15,
                        modifier = Modifier.weight(1.2f),
                        icon = { PixelGearIcon(size = 16.dp, color = Color.White) }
                    )
                }

                PixelButton(
                    text = "Удалить",
                    onClick = onDelete,
                    style = PixelButtonStyle.RED,
                    height = 42.dp,
                    fontSize = 15,
                    horizontalPadding = 14.dp
                )
            }
        }
    }
}

@Composable
private fun CreateInstanceDialog(
    onDismiss: () -> Unit,
    onCreate: (Instance) -> Unit
) {
    var name by remember { mutableStateOf("") }
    var selectedVersion by remember { mutableStateOf("") }
    var selectedLoader by remember { mutableStateOf(ModLoader.VANILLA) }
    var selectedCoverPath by remember { mutableStateOf(GALLERY_COVERS.first().path) }

    var showCoverGallery by remember { mutableStateOf(false) }
    var isVersionDropdownOpen by remember { mutableStateOf(false) }

    // Load full list of versions from Mojang manifest (cached immediate + async refresh)
    var allVersions by remember { mutableStateOf(MinecraftVersionService.getCachedVersionsFast()) }
    var versionFilterTab by remember { mutableStateOf("Релизы") }
    var versionSearchQuery by remember { mutableStateOf("") }

    LaunchedEffect(Unit) {
        allVersions = MinecraftVersionService.getVersions()
    }

    val filteredVersionList = remember(allVersions, versionFilterTab, versionSearchQuery) {
        allVersions.filter { ver ->
            val matchesTab = when (versionFilterTab) {
                "Релизы" -> ver.type == "release"
                "Снапшоты" -> ver.type == "snapshot"
                "Бета/Альфа" -> ver.type.startsWith("old_")
                else -> true
            }
            val matchesSearch = versionSearchQuery.isBlank() || ver.id.contains(versionSearchQuery.trim(), ignoreCase = true)
            matchesTab && matchesSearch
        }
    }

    val selectedCoverFile = remember(selectedCoverPath) { File(selectedCoverPath) }
    val scrollState = rememberScrollState()
    val coroutineScope = rememberCoroutineScope()
    val versionListState = rememberLazyListState()

    LaunchedEffect(isVersionDropdownOpen, versionFilterTab) {
        if (isVersionDropdownOpen) {
            delay(50)
            val selIdx = filteredVersionList.indexOfFirst { it.id == selectedVersion }
            if (selIdx >= 0) {
                versionListState.scrollToItem((selIdx - 2).coerceAtLeast(0))
            }
        }
    }

    // Automatically scroll outer container down whenever version dropdown expands
    LaunchedEffect(isVersionDropdownOpen) {
        if (isVersionDropdownOpen) {
            snapshotFlow { scrollState.maxValue }
                .collect { maxVal ->
                    scrollState.animateScrollTo(maxVal, tween(200))
                }
        }
    }

    Box(
        modifier = Modifier.fillMaxSize(),
        contentAlignment = Alignment.Center
    ) {
        PixelPanel(
            modifier = Modifier
                .width(720.dp)
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = {}
                ),
            innerPadding = 26.dp
        ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(scrollState)
        ) {
            Text(
                text = "Создать новую сборку",
                style = MinecraftTypography.Header.copy(fontSize = 24.sp)
            )

            Spacer(Modifier.height(18.dp))

            // 1. Cover Frame + Drag & Drop + "Выбрать обложку" button
            Text("Обложка сборки:", style = MinecraftTypography.Caption.copy(fontSize = 15.sp, fontWeight = FontWeight.Bold))
            Spacer(Modifier.height(8.dp))

            CoverDropArea(
                coverFile = selectedCoverFile,
                contentDescription = "Cover",
                onCoverLoaded = { selectedCoverPath = it },
                frameModifier = Modifier
                    .fillMaxWidth(0.85f)
                    .widthIn(max = 520.dp)
            )

            Spacer(Modifier.height(12.dp))

            PixelButton(
                text = "Выбрать обложку",
                onClick = { showCoverGallery = true },
                height = 42.dp,
                fontSize = 15,
                style = PixelButtonStyle.GRAY,
                modifier = Modifier.fillMaxWidth()
            )

            Spacer(Modifier.height(18.dp))

            // 2. Name
            Text("Название сборки:", style = MinecraftTypography.Caption.copy(fontSize = 15.sp, fontWeight = FontWeight.Bold))
            Spacer(Modifier.height(6.dp))
            PixelTextField(
                value = name,
                onValueChange = { name = it },
                placeholder = "Например: Моя сборка"
            )

            Spacer(Modifier.height(18.dp))

            // 3. ModLoader Selector with authentic icons (filtered by game version compatibility)
            val availableLoaders = remember(selectedVersion) {
                ModLoaderService.getSupportedLoadersForVersion(selectedVersion)
            }
            LaunchedEffect(availableLoaders) {
                if (selectedLoader !in availableLoaders) {
                    selectedLoader = ModLoader.VANILLA
                }
            }

            Text("Загрузчик модов:", style = MinecraftTypography.Caption.copy(fontSize = 15.sp, fontWeight = FontWeight.Bold))
            Spacer(Modifier.height(8.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                availableLoaders.forEach { loader ->
                    val isLoaderSel = loader == selectedLoader
                    val loaderPath = when (loader) {
                        ModLoader.FABRIC -> "loaders/fabric.png"
                        ModLoader.FORGE -> "loaders/forge.png"
                        ModLoader.NEOFORGE -> "loaders/neoforge.png"
                        ModLoader.VANILLA -> "loaders/vanilla.png"
                    }
                    val lBitmap = remember(loaderPath) {
                        com.el_launcher.service.ResourceService.loadBitmap(loaderPath)
                    }

                    PixelButton(
                        text = loader.name.lowercase().replaceFirstChar { it.uppercase() },
                        onClick = { selectedLoader = loader },
                        style = if (isLoaderSel) PixelButtonStyle.GREEN else PixelButtonStyle.DARK_GRAY,
                        height = 44.dp,
                        fontSize = 15,
                        icon = {
                            if (lBitmap != null) {
                                Image(
                                    bitmap = lBitmap,
                                    contentDescription = loader.name,
                                    modifier = Modifier.size(22.dp)
                                )
                            }
                        },
                        modifier = Modifier.weight(1f)
                    )
                }
            }

            Spacer(Modifier.height(18.dp))

            // 4. Version Selector (Long rectangular bar + animated dropdown panel)
            Text("Версия игры:", style = MinecraftTypography.Caption.copy(fontSize = 15.sp, fontWeight = FontWeight.Bold))
            Spacer(Modifier.height(6.dp))

            // Rectangular long bar
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(44.dp)
                    .background(com.el_launcher.ui.theme.themed(Color(0xFF282828)))
                    .border(2.dp, if (isVersionDropdownOpen) Color(0xFFFFAF4A) else com.el_launcher.ui.theme.themed(Color(0xFF444444)))
                    .pointerHoverIcon(PointerIcon.Hand)
                    .clickable {
                        isVersionDropdownOpen = !isVersionDropdownOpen
                    }
                    .padding(horizontal = 14.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = if (selectedVersion.isNotBlank()) "Версия: $selectedVersion" else "Выберите версию...",
                    style = TextStyle(
                        fontFamily = MinecraftFontFamily,
                        fontSize = 16.sp,
                        fontWeight = FontWeight.Bold,
                        color = if (selectedVersion.isNotBlank()) Color.White else Color(0xFFAAAAAA)
                    )
                )
                Icon(
                    imageVector = Icons.Default.ArrowDropDown,
                    contentDescription = "Expand",
                    tint = Color.White,
                    modifier = Modifier
                        .size(28.dp)
                        .rotate(if (isVersionDropdownOpen) 180f else 0f)
                )
            }

            // Animated collapsible panel with all versions
            AnimatedVisibility(
                visible = isVersionDropdownOpen,
                enter = expandVertically(tween(200)) + fadeIn(tween(200)),
                exit = shrinkVertically(tween(160)) + fadeOut(tween(160))
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 8.dp)
                        .background(com.el_launcher.ui.theme.themed(Color(0xFF1E1C1A)))
                        .border(2.dp, com.el_launcher.ui.theme.themed(Color(0xFF444444)))
                        .padding(14.dp)
                ) {
                    // Filter tabs
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        listOf("Релизы", "Снапшоты", "Бета/Альфа", "Все").forEach { tab ->
                            val isTabSel = tab == versionFilterTab
                            PixelButton(
                                text = tab,
                                onClick = { versionFilterTab = tab },
                                style = if (isTabSel) PixelButtonStyle.AMBER else PixelButtonStyle.DARK_GRAY,
                                height = 34.dp,
                                fontSize = 13,
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }

                    Spacer(Modifier.height(10.dp))

                    // Version search input
                    PixelTextField(
                        value = versionSearchQuery,
                        onValueChange = { versionSearchQuery = it },
                        placeholder = "Поиск версии (например: 1.21.1)..."
                    )

                    Spacer(Modifier.height(10.dp))

                    // Scrollable list of versions
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(220.dp)
                            .background(com.el_launcher.ui.theme.themed(Color(0xFF141211)))
                            .border(1.dp, com.el_launcher.ui.theme.themed(Color(0xFF333333)))
                    ) {
                        LazyColumn(
                            state = versionListState,
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(end = 8.dp)
                        ) {
                            items(filteredVersionList) { ver ->
                                val isSelected = ver.id == selectedVersion
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .pointerHoverIcon(PointerIcon.Hand)
                                        .background(if (isSelected) com.el_launcher.ui.theme.themed(Color(0xFF2E2926)) else Color.Transparent)
                                        .clickable {
                                            selectedVersion = ver.id
                                            isVersionDropdownOpen = false
                                        }
                                        .padding(horizontal = 12.dp, vertical = 8.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Text(
                                        text = ver.id,
                                        style = TextStyle(
                                            fontFamily = MinecraftFontFamily,
                                            fontSize = 15.sp,
                                            fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Normal,
                                            color = if (isSelected) Color(0xFFFFAF4A) else Color.White
                                        )
                                    )
                                    Text(
                                        text = when (ver.type) {
                                            "release" -> "Релиз"
                                            "snapshot" -> "Снапшот"
                                            else -> "Архив"
                                        },
                                        style = TextStyle(
                                            fontFamily = MinecraftFontFamily,
                                            fontSize = 12.sp,
                                            color = com.el_launcher.ui.theme.themed(Color(0xFF888888))
                                        )
                                    )
                                }
                            }
                        }

                        VerticalScrollbar(
                            adapter = rememberScrollbarAdapter(versionListState),
                            style = defaultScrollbarStyle().copy(
                                unhoverColor = com.el_launcher.ui.theme.themed(Color(0xFF555555)),
                                hoverColor = Color(0xFFFFAF4A),
                                thickness = 6.dp
                            ),
                            modifier = Modifier
                                .align(Alignment.CenterEnd)
                                .fillMaxHeight()
                                .padding(vertical = 2.dp, horizontal = 2.dp)
                        )
                    }
                }
            }

            Spacer(Modifier.height(26.dp))

            // Action buttons
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.End
            ) {
                PixelButton(
                    text = "Отмена",
                    onClick = onDismiss,
                    height = 44.dp,
                    fontSize = 16,
                    style = PixelButtonStyle.GRAY
                )
                Spacer(Modifier.width(12.dp))
                val canCreate = name.isNotBlank() && selectedVersion.isNotBlank()
                PixelButton(
                    text = "Создать",
                    onClick = {
                        if (canCreate) {
                            val newInst = Instance(
                                id = UUID.randomUUID().toString(),
                                name = name.trim(),
                                gameVersion = selectedVersion,
                                loader = selectedLoader,
                                iconPath = selectedCoverPath
                            )
                            onCreate(newInst)
                        }
                    },
                    height = 44.dp,
                    fontSize = 16,
                    style = if (canCreate) PixelButtonStyle.BLUE else PixelButtonStyle.DARK_GRAY,
                    enabled = canCreate
                )
            }
        }
    }

    // Slider-Gallery Modal for Covers with smooth emergence
    AnimatedVisibility(
        visible = showCoverGallery,
        enter = fadeIn(tween(180)),
        exit = fadeOut(tween(140))
    ) {
        CoverGalleryDialog(
            currentCoverPath = selectedCoverPath,
            onSelectCover = {
                selectedCoverPath = it
                showCoverGallery = false
            },
            onDismiss = { showCoverGallery = false }
        )
    }
    }
}
