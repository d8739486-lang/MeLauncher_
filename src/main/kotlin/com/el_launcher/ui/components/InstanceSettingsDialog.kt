package com.el_launcher.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.Image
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.rememberScrollbarAdapter
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.res.loadImageBitmap
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.el_launcher.model.Instance
import com.el_launcher.model.ModLoader
import com.el_launcher.service.ConfigService
import com.el_launcher.service.MinecraftVersionService
import com.el_launcher.service.ModLoaderService
import com.el_launcher.service.ModrinthService
import com.el_launcher.service.MojangVersion
import com.el_launcher.service.ResourceService
import com.el_launcher.ui.theme.MinecraftFontFamily
import com.el_launcher.ui.theme.MinecraftTypography
import java.io.File

@Composable
fun InstanceSettingsDialog(
    instance: Instance,
    onDismiss: () -> Unit,
    onSave: (Instance) -> Unit
) {
    var name by remember { mutableStateOf(instance.name) }
    var selectedVersion by remember { mutableStateOf(instance.gameVersion) }
    var selectedLoader by remember { mutableStateOf(instance.loader) }
    var selectedCoverPath by remember { mutableStateOf(instance.iconPath ?: GALLERY_COVERS.first().path) }
    var showCoverGallery by remember { mutableStateOf(false) }
    var showFrameDialog by remember { mutableStateOf(false) }
    var isVersionDropdownOpen by remember { mutableStateOf(false) }

    var allVersions by remember { mutableStateOf(MinecraftVersionService.getCachedVersionsFast()) }
    var versionFilterTab by remember { mutableStateOf("Релизы") }
    var versionSearchQuery by remember { mutableStateOf("") }

    var showMigrationConfirmDialog by remember { mutableStateOf(false) }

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

    fun applySave(cleanMods: Boolean) {
        val instDir = File(ConfigService.instancesDir, instance.id)
        if (cleanMods) {
            val modsDir = File(instDir, "mods")
            if (modsDir.exists()) {
                modsDir.listFiles()?.forEach { it.deleteRecursively() }
            }
            ModrinthService.clearInstalledModsRecord(instance)
        }
        val currentFrameId = ConfigService.config.instances.find { it.id == instance.id }?.coverFrameId ?: instance.coverFrameId
        val updated = instance.copy(
            name = name.trim().ifEmpty { instance.name },
            gameVersion = selectedVersion,
            loader = selectedLoader,
            iconPath = selectedCoverPath,
            coverFrameId = currentFrameId
        )
        onSave(updated)
    }

    Box(
        modifier = Modifier.fillMaxSize(),
        contentAlignment = Alignment.Center
    ) {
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

        val loaderBitmaps = remember {
            mapOf<ModLoader, ImageBitmap?>(
                ModLoader.VANILLA to ResourceService.loadBitmap("loaders/vanilla.png"),
                ModLoader.FABRIC to ResourceService.loadBitmap("loaders/fabric.png"),
                ModLoader.FORGE to ResourceService.loadBitmap("loaders/forge.png"),
                ModLoader.NEOFORGE to ResourceService.loadBitmap("loaders/neoforge.png")
            )
        }

        PixelPanel(
            modifier = Modifier
                .width(680.dp)
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = {}
                ),
            innerPadding = 24.dp
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(scrollState)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = "Настройки сборки",
                        style = MinecraftTypography.Header.copy(fontSize = 24.sp)
                    )

                    PixelButton(
                        text = "Папка сборки",
                        onClick = {
                            val folder = File(ConfigService.instancesDir, instance.id).apply { mkdirs() }
                            com.el_launcher.util.PlatformUtils.openFolder(folder)
                        },
                        style = PixelButtonStyle.GRAY,
                        height = 36.dp,
                        fontSize = 14,
                        horizontalPadding = 12.dp
                    )
                }

                Spacer(Modifier.height(18.dp))

                // 1. Cover
                Text("Обложка сборки:", style = MinecraftTypography.Caption.copy(fontSize = 15.sp, fontWeight = FontWeight.Bold))
                Spacer(Modifier.height(8.dp))

                val coverFile = remember(selectedCoverPath) {
                    if (selectedCoverPath.isNotBlank()) {
                        val f = File(selectedCoverPath)
                        if (f.isAbsolute && f.exists()) f
                        else ResourceService.getFile(selectedCoverPath)
                    } else ResourceService.getFile("textures/blank_painting.png")
                }

                CoverDropArea(
                    coverFile = coverFile,
                    contentDescription = "Обложка",
                    onCoverLoaded = { selectedCoverPath = it },
                    frameId = com.el_launcher.service.QuestService.getFrameForInstance(
                        ConfigService.config.instances.find { it.id == instance.id } ?: instance
                    ),
                    frameModifier = Modifier
                        .height(200.dp)
                        .aspectRatio(520f / 296f)
                )

                Spacer(Modifier.height(10.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    PixelButton(
                        text = "Выбрать обложку",
                        onClick = { showCoverGallery = true },
                        height = 42.dp,
                        fontSize = 15,
                        style = PixelButtonStyle.GRAY,
                        modifier = Modifier.weight(1f)
                    )
                    PixelButton(
                        text = "Выбрать рамку",
                        onClick = { showFrameDialog = true },
                        height = 42.dp,
                        fontSize = 15,
                        style = PixelButtonStyle.BLUE,
                        modifier = Modifier.weight(1f)
                    )
                }

                Spacer(Modifier.height(18.dp))

                // Name
                Text("Название сборки:", style = MinecraftTypography.Caption.copy(fontSize = 15.sp, fontWeight = FontWeight.Bold))
                Spacer(Modifier.height(6.dp))
                PixelTextField(
                    value = name,
                    onValueChange = { name = it },
                    placeholder = "Название сборки"
                )

                Spacer(Modifier.height(16.dp))

                // Mod Loader (filtered by game version compatibility)
                val availableLoaders = remember(selectedVersion) {
                    ModLoaderService.getSupportedLoadersForVersion(selectedVersion)
                }
                LaunchedEffect(availableLoaders) {
                    if (selectedLoader !in availableLoaders) {
                        selectedLoader = ModLoader.VANILLA
                    }
                }

                Text("Загрузчик модов:", style = MinecraftTypography.Caption.copy(fontSize = 15.sp, fontWeight = FontWeight.Bold))
                Spacer(Modifier.height(6.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    availableLoaders.forEach { loader ->
                        val isSelected = loader == selectedLoader
                        PixelButton(
                            text = loader.displayName,
                            onClick = { selectedLoader = loader },
                            style = if (isSelected) PixelButtonStyle.AMBER else PixelButtonStyle.DARK_GRAY,
                            height = 40.dp,
                            fontSize = 14,
                            icon = {
                                val bmp = loaderBitmaps[loader]
                                if (bmp != null) {
                                    Image(
                                        bitmap = bmp,
                                        contentDescription = loader.displayName,
                                        modifier = Modifier.size(20.dp)
                                    )
                                }
                            },
                            modifier = Modifier.weight(1f)
                        )
                    }
                }

                Spacer(Modifier.height(16.dp))

                // Game Version
                Text("Версия игры:", style = MinecraftTypography.Caption.copy(fontSize = 15.sp, fontWeight = FontWeight.Bold))
                Spacer(Modifier.height(6.dp))

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(44.dp)
                        .background(com.el_launcher.ui.theme.themed(Color(0xFF282828)))
                        .border(2.dp, if (isVersionDropdownOpen) Color(0xFFFFAF4A) else com.el_launcher.ui.theme.themed(Color(0xFF444444)))
                        .pointerHoverIcon(PointerIcon.Hand)
                        .clickable {
                            isVersionDropdownOpen = !isVersionDropdownOpen
                            if (isVersionDropdownOpen) {
                                coroutineScope.launch {
                                    delay(80)
                                    scrollState.animateScrollTo(scrollState.maxValue)
                                }
                            }
                        }
                        .padding(horizontal = 14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = "Версия: $selectedVersion",
                        style = TextStyle(
                            fontFamily = MinecraftFontFamily,
                            fontSize = 16.sp,
                            fontWeight = FontWeight.Bold,
                            color = Color.White
                        )
                    )
                    Icon(
                        imageVector = Icons.Default.ArrowDropDown,
                        contentDescription = null,
                        tint = Color.White,
                        modifier = Modifier
                            .size(28.dp)
                            .rotate(if (isVersionDropdownOpen) 180f else 0f)
                    )
                }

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

                        PixelTextField(
                            value = versionSearchQuery,
                            onValueChange = { versionSearchQuery = it },
                            placeholder = "Поиск версии..."
                        )

                        Spacer(Modifier.height(10.dp))

                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(200.dp)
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
                                                color = if (isSelected) Color(0xFFFFAF4A) else Color.White
                                            )
                                        )
                                        Text(
                                            text = ver.type,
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

                Spacer(Modifier.height(24.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    PixelButton(
                        text = "Отмена",
                        onClick = onDismiss,
                        style = PixelButtonStyle.GRAY,
                        height = 44.dp,
                        fontSize = 15,
                        modifier = Modifier.weight(1f)
                    )

                    PixelButton(
                        text = "Сохранить",
                        onClick = {
                            val versionChanged = selectedVersion != instance.gameVersion
                            val loaderChanged = selectedLoader != instance.loader
                            val modsDir = File(ConfigService.instancesDir, "${instance.id}/mods")
                            val hasMods = (modsDir.exists() && modsDir.listFiles()?.isNotEmpty() == true) ||
                                ModrinthService.getInstalledProjects(instance).values.any { it.projectType == "mod" }
                            if ((versionChanged || loaderChanged) && hasMods) {
                                showMigrationConfirmDialog = true
                            } else {
                                applySave(cleanMods = false)
                            }
                        },
                        style = PixelButtonStyle.GREEN,
                        height = 44.dp,
                        fontSize = 15,
                        modifier = Modifier.weight(1.2f)
                    )
                }
            }
        }

        if (showMigrationConfirmDialog) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(com.el_launcher.ui.theme.themed(Color(0xCC000000)))
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        onClick = {}
                    ),
                contentAlignment = Alignment.Center
            ) {
                PixelPanel(
                    modifier = Modifier.width(560.dp),
                    innerPadding = 24.dp,
                    backgroundColor = com.el_launcher.ui.theme.themed(Color(0xFF221F1D)),
                    borderColor = Color(0xFFB3261E)
                ) {
                    Column(modifier = Modifier.fillMaxWidth()) {
                        val versionChanged = selectedVersion != instance.gameVersion
                        val loaderChanged = selectedLoader != instance.loader
                        Text(
                            text = if (versionChanged && loaderChanged) {
                                "Подтверждение смены версии и загрузчика"
                            } else if (loaderChanged) {
                                "Подтверждение смены загрузчика"
                            } else {
                                "Подтверждение смены версии"
                            },
                            style = MinecraftTypography.Header.copy(
                                fontSize = 20.sp,
                                color = Color(0xFFFFAF4A),
                                fontWeight = FontWeight.Bold
                            )
                        )

                        Spacer(Modifier.height(14.dp))

                        Text(
                            text = buildString {
                                if (versionChanged && loaderChanged) {
                                    append("Вы изменяете версию игры с ${instance.gameVersion} (${instance.loader.displayName}) на $selectedVersion (${selectedLoader.displayName}).\n\n")
                                } else if (loaderChanged) {
                                    append("Вы изменяете загрузчик с ${instance.loader.displayName} на ${selectedLoader.displayName}.\n\n")
                                } else {
                                    append("Вы изменяете версию игры с ${instance.gameVersion} на $selectedVersion.\n\n")
                                }
                                append("ВНИМАНИЕ: Все моды будут удалены, так как они несовместимы.")
                                if (versionChanged) {
                                    append("\n\nБудет выполнен перенос версий: например, ресурспак с ${instance.gameVersion} перенесётся на версию новее (на $selectedVersion). НО иногда это может не сработать: ресурспак может либо удалиться, либо продолжать использовать старую версию.")
                                }
                            },
                            style = MinecraftTypography.Body.copy(
                                fontSize = 14.sp,
                                color = Color(0xFFD4CEC7),
                                lineHeight = 20.sp
                            )
                        )

                        Spacer(Modifier.height(18.dp))

                        PixelButton(
                            text = "Справка в браузере (HTML)",
                            onClick = {
                                val docFile = ResourceService.getFile("docs/version_migration.html")
                                if (docFile.exists()) {
                                    com.el_launcher.util.PlatformUtils.openFileOrUrl(docFile.absolutePath)
                                }
                            },
                            style = PixelButtonStyle.GRAY,
                            height = 38.dp,
                            fontSize = 14,
                            modifier = Modifier.fillMaxWidth()
                        )

                        Spacer(Modifier.height(18.dp))

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            PixelButton(
                                text = "Отмена",
                                onClick = { showMigrationConfirmDialog = false },
                                style = PixelButtonStyle.DARK_GRAY,
                                height = 42.dp,
                                fontSize = 14,
                                modifier = Modifier.weight(1f)
                            )

                            PixelButton(
                                text = "Подтвердить смену",
                                onClick = {
                                    showMigrationConfirmDialog = false
                                    applySave(cleanMods = true)
                                },
                                style = PixelButtonStyle.RED,
                                height = 42.dp,
                                fontSize = 14,
                                modifier = Modifier.weight(1.3f)
                            )
                        }
                    }
                }
            }
        }

        // Cover Gallery Dialog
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

        // Frame & Quests Dialog for this instance
        AnimatedVisibility(
            visible = showFrameDialog,
            enter = fadeIn(tween(180)),
            exit = fadeOut(tween(140))
        ) {
            com.el_launcher.ui.dialogs.QuestsDialog(
                instanceId = instance.id,
                onDismiss = { showFrameDialog = false }
            )
        }
    }
}

