package com.el_launcher.ui.screens

import androidx.compose.animation.*
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.VerticalScrollbar
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.rememberScrollbarAdapter
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageShader
import androidx.compose.ui.graphics.ShaderBrush
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.loadImageBitmap
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.el_launcher.model.Instance
import com.el_launcher.model.ModLoader
import com.el_launcher.service.*
import com.el_launcher.ui.components.*
import com.el_launcher.ui.dialogs.InstancePickerModal
import com.el_launcher.ui.dialogs.ScreenshotLightboxModal
import com.el_launcher.ui.theme.MinecraftFontFamily
import com.el_launcher.ui.theme.MinecraftTypography
import com.el_launcher.util.PlatformUtils
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.io.File
import java.util.Locale

private data class InstalledFileItem(
    val file: File,
    val name: String,
    val isEnabled: Boolean,
    val projectType: String
)

private fun formatDownloads(count: Long): String {
    return when {
        count >= 1_000_000 -> String.format(Locale.US, "%.1fM", count / 1_000_000.0)
        count >= 1_000 -> String.format(Locale.US, "%.1fK", count / 1_000.0)
        else -> count.toString()
    }
}

private fun formatFileSize(bytes: Long): String {
    if (bytes <= 0L) return ""
    val mb = bytes / (1024.0 * 1024.0)
    return if (mb >= 1.0) String.format(Locale.US, "%.1f МБ", mb) else "${(bytes / 1024L).coerceAtLeast(1L)} КБ"
}

@Composable
fun CatalogScreen(
    onNavigateBack: () -> Unit,
    onNavigate: (String) -> Unit = {}
) {
    val coroutineScope = rememberCoroutineScope()
    var currentConfig by remember { mutableStateOf(ConfigService.config) }
    var selectedInstanceId by remember { mutableStateOf(ConfigService.config.selectedInstanceId) }
    val activeInstance = remember(selectedInstanceId, currentConfig.instances) {
        currentConfig.instances.find { it.id == selectedInstanceId }
    }

    var showInstancePicker by remember { mutableStateOf(false) }
    var activeTab by remember { mutableStateOf("Каталог") } // "Каталог" or "Установлено"
    var contentType by remember {
        mutableStateOf(
            when {
                ConfigService.config.selectedInstanceId == null -> "modpack"
                ConfigService.config.instances.find { it.id == ConfigService.config.selectedInstanceId }?.isModpack == true -> "resourcepack"
                else -> "mod"
            }
        )
    } // "mod", "resourcepack", "shader", "modpack"

    // If vanilla, switch mod/shader to resourcepack; if modpack, switch mod to resourcepack
    LaunchedEffect(activeInstance?.loader, activeInstance?.isModpack) {
        if (activeInstance?.loader == ModLoader.VANILLA && (contentType == "mod" || contentType == "shader")) {
            contentType = "resourcepack"
        } else if (activeInstance?.isModpack == true && contentType == "mod") {
            contentType = "resourcepack"
        }
    }

    var searchQuery by remember { mutableStateOf("") }
    var items by remember { mutableStateOf<List<ModrinthHit>>(emptyList()) }
    var totalHits by remember { mutableStateOf(0) }
    var offset by remember { mutableStateOf(0) }
    var isLoading by remember { mutableStateOf(false) }

    // Installed projects tracking
    var installedRecord by remember(activeInstance) {
        mutableStateOf(activeInstance?.let { ModrinthService.getInstalledProjects(it) } ?: emptyMap())
    }

    // Modal detail view
    var selectedProjectHit by remember { mutableStateOf<ModrinthHit?>(null) }
    var projectDetails by remember { mutableStateOf<ModrinthProject?>(null) }
    var projectTeam by remember { mutableStateOf<List<ModrinthTeamMember>>(emptyList()) }
    var compatibleVersions by remember { mutableStateOf<List<ModrinthVersion>>(emptyList()) }
    var selectedVersion by remember { mutableStateOf<ModrinthVersion?>(null) }
    var isDetailLoading by remember { mutableStateOf(false) }

    // Lightbox state
    var lightboxUrls by remember { mutableStateOf<List<String>>(emptyList()) }
    var lightboxIndex by remember { mutableStateOf(0) }
    var showLightbox by remember { mutableStateOf(false) }

    // Search Job
    var searchJob by remember { mutableStateOf<Job?>(null) }
    var isFirstSearchQuery by remember { mutableStateOf(true) }
    var catalogDeleteHit by remember { mutableStateOf<ModrinthHit?>(null) }
    var catalogDeleteStep by remember { mutableStateOf(0) }

    fun refreshCatalog(resetOffset: Boolean = true) {
        searchJob?.cancel()
        searchJob = coroutineScope.launch {
            if (resetOffset) {
                offset = 0
                items = emptyList()
            }
            isLoading = true
            try {
                val isModpack = contentType == "modpack"
                val gameVer = if (isModpack) null else activeInstance?.gameVersion
                val loader = if (contentType == "mod" && activeInstance?.loader != ModLoader.VANILLA) {
                    activeInstance?.loader?.name?.lowercase()
                } else null

                val result = ModrinthService.search(
                    query = searchQuery,
                    projectType = contentType,
                    gameVersion = gameVer,
                    loader = loader,
                    offset = if (resetOffset) 0 else offset,
                    limit = 24
                )
                if (resetOffset) {
                    items = result.hits
                } else {
                    items = items + result.hits
                }
                totalHits = result.total_hits
            } finally {
                isLoading = false
            }
        }
    }

    LaunchedEffect(activeInstance?.id, activeInstance?.gameVersion, activeInstance?.loader, contentType) {
        if (activeTab == "Каталог" && (activeInstance != null || contentType == "modpack")) {
            refreshCatalog(resetOffset = true)
        }
    }

    LaunchedEffect(searchQuery) {
        if (isFirstSearchQuery) {
            isFirstSearchQuery = false
            return@LaunchedEffect
        }
        if (activeTab == "Каталог" && (activeInstance != null || contentType == "modpack")) {
            delay(350)
            refreshCatalog(resetOffset = true)
        }
    }

    val dirtBitmap = remember {
        com.el_launcher.service.ResourceService.loadBitmap("textures/dirt_bg.png")
    }

    val gridState = rememberLazyGridState()

    // Pagination trigger
    LaunchedEffect(gridState.layoutInfo.visibleItemsInfo.lastOrNull()?.index) {
        val lastVisible = gridState.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: 0
        if (lastVisible >= items.size - 6 && items.size < totalHits && !isLoading && items.isNotEmpty()) {
            offset += 24
            refreshCatalog(resetOffset = false)
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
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

                    Spacer(Modifier.width(16.dp))

                    // Instance Picker Button
                    PixelButton(
                        text = activeInstance?.let { "Сборка: ${it.name}" } ?: "Выбрать сборку",
                        onClick = { showInstancePicker = true },
                        height = 42.dp,
                        fontSize = 15,
                        style = if (activeInstance != null) PixelButtonStyle.DARK_GRAY else PixelButtonStyle.AMBER
                    )

                    Spacer(Modifier.width(16.dp))

                    // Mode switch: Каталог / Установлено
                    PixelButton(
                        text = "Каталог",
                        onClick = { activeTab = "Каталог" },
                        height = 42.dp,
                        fontSize = 15,
                        style = if (activeTab == "Каталог") PixelButtonStyle.GREEN else PixelButtonStyle.GRAY
                    )

                    Spacer(Modifier.width(8.dp))

                    PixelButton(
                        text = "Установлено в сборке",
                        onClick = { activeTab = "Установлено" },
                        height = 42.dp,
                        fontSize = 15,
                        style = if (activeTab == "Установлено") PixelButtonStyle.GREEN else PixelButtonStyle.GRAY
                    )
                }
            }

            // Main Content Area with Animated Transition
            AnimatedContent(
                targetState = Triple(activeTab, activeInstance != null, contentType == "modpack"),
                transitionSpec = {
                    fadeIn(tween(200)) togetherWith fadeOut(tween(180))
                },
                modifier = Modifier.weight(1f).fillMaxWidth()
            ) { (tab, hasInstance, isModpackMode) ->
                if (!hasInstance && (tab == "Установлено" || !isModpackMode)) {
                    // Empty state when no instance is selected
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(32.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        PixelPanel(innerPadding = 24.dp) {
                            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                Text(
                                    text = "Не выбрана сборка",
                                    style = MinecraftTypography.Header.copy(fontSize = 20.sp),
                                    color = Color.White
                                )
                                Spacer(Modifier.height(16.dp))
                                PixelButton(
                                    text = "Выбрать сборку",
                                    onClick = { showInstancePicker = true },
                                    style = PixelButtonStyle.GREEN,
                                    height = 44.dp
                                )
                            }
                        }
                    }
                } else if (tab == "Установлено") {
                    InstalledContentSection(
                        instance = activeInstance!!,
                        installedRecord = installedRecord,
                        onOpenFolder = { sub ->
                            val folder = File(ConfigService.instancesDir, "${activeInstance.id}/$sub")
                            PlatformUtils.openFolder(folder)
                        },
                        onOpenProject = { projectId, slug, type ->
                            isDetailLoading = true
                            coroutineScope.launch {
                                val proj = ModrinthService.getProject(slug?.ifBlank { projectId } ?: projectId)
                                if (proj != null) {
                                    val fakeHit = ModrinthHit(
                                        project_id = proj.id,
                                        project_type = when (type) {
                                            "resourcepacks" -> "resourcepack"
                                            "shaderpacks" -> "shader"
                                            else -> "mod"
                                        },
                                        slug = proj.slug,
                                        author = null,
                                        title = proj.title,
                                        description = proj.description,
                                        icon_url = proj.icon_url,
                                        gallery = proj.gallery.map { it.url }
                                    )
                                    selectedProjectHit = fakeHit
                                    projectDetails = proj
                                    val teamId = proj.team
                                    projectTeam = if (!teamId.isNullOrBlank()) ModrinthService.getTeam(teamId) else emptyList()
                                    val loaderParam = if (fakeHit.project_type == "mod" && activeInstance.loader != ModLoader.VANILLA) {
                                        activeInstance.loader.name.lowercase()
                                    } else null
                                    compatibleVersions = ModrinthService.getCompatibleVersions(
                                        projectId = fakeHit.project_id,
                                        gameVersion = activeInstance.gameVersion,
                                        loader = loaderParam
                                    )
                                    selectedVersion = compatibleVersions.firstOrNull()
                                }
                                isDetailLoading = false
                            }
                        },
                        onRefreshRecord = {
                            installedRecord = ModrinthService.getInstalledProjects(activeInstance)
                        }
                    )
                } else {
                    // Catalog Grid View
                    Column(modifier = Modifier.fillMaxSize().padding(16.dp)) {
                        // Category Filters Row & Search Field
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            val isVanilla = activeInstance == null || activeInstance.loader == ModLoader.VANILLA
                            val isModpackInst = activeInstance?.isModpack == true

                            PixelButton(
                                text = "Моды",
                                onClick = { contentType = "mod" },
                                enabled = !isVanilla && !isModpackInst,
                                height = 38.dp,
                                fontSize = 14,
                                style = if (contentType == "mod") PixelButtonStyle.GREEN else PixelButtonStyle.GRAY
                            )
                            Spacer(Modifier.width(8.dp))

                            PixelButton(
                                text = "Ресурспаки",
                                onClick = { contentType = "resourcepack" },
                                enabled = activeInstance != null,
                                height = 38.dp,
                                fontSize = 14,
                                style = if (contentType == "resourcepack") PixelButtonStyle.GREEN else PixelButtonStyle.GRAY
                            )
                            Spacer(Modifier.width(8.dp))

                            PixelButton(
                                text = "Шейдеры",
                                onClick = { contentType = "shader" },
                                enabled = !isVanilla,
                                height = 38.dp,
                                fontSize = 14,
                                style = if (contentType == "shader") PixelButtonStyle.GREEN else PixelButtonStyle.GRAY
                            )
                            Spacer(Modifier.width(8.dp))

                            PixelButton(
                                text = "Модпаки",
                                onClick = { contentType = "modpack" },
                                height = 38.dp,
                                fontSize = 14,
                                style = if (contentType == "modpack") PixelButtonStyle.GREEN else PixelButtonStyle.GRAY
                            )

                            Spacer(Modifier.weight(1f))

                            Box(modifier = Modifier.width(320.dp)) {
                                PixelTextField(
                                    value = searchQuery,
                                    onValueChange = { searchQuery = it },
                                    placeholder = "Поиск..."
                                )
                            }
                        }

                        val modpackStatus = ModpackService.installingModpacks.values.firstOrNull()
                        if (modpackStatus != null) {
                            Spacer(Modifier.height(8.dp))
                            Text(
                                text = modpackStatus,
                                color = Color(0xFFFFAA00),
                                fontSize = 13.sp
                            )
                        }

                        Spacer(Modifier.height(14.dp))

                        // Grid of Cards
                        Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
                            if (items.isEmpty() && isLoading) {
                                Box(
                                    modifier = Modifier.fillMaxSize(),
                                    contentAlignment = Alignment.Center
                                ) {
                                    PixelIndeterminateProgressBar(
                                        modifier = Modifier.width(260.dp),
                                        statusText = "Загрузка..."
                                    )
                                }
                            } else if (items.isEmpty()) {
                                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                                    Text(
                                        text = "Ничего не найдено",
                                        style = MinecraftTypography.Body.copy(fontSize = 16.sp),
                                        color = Color.Gray
                                    )
                                }
                            } else {
                                LazyVerticalGrid(
                                    columns = GridCells.Fixed(3),
                                    state = gridState,
                                    modifier = Modifier.fillMaxSize().padding(end = 12.dp),
                                    horizontalArrangement = Arrangement.spacedBy(14.dp),
                                    verticalArrangement = Arrangement.spacedBy(14.dp)
                                ) {
                                    items(items, key = { it.project_id }) { hit ->
                                        val isModpackHit = hit.project_type == "modpack" || contentType == "modpack"
                                        val isInstalled = !isModpackHit && installedRecord.containsKey(hit.project_id)
                                        val isInstalling = ModrinthService.installingProjects.containsKey(hit.project_id) ||
                                            ModpackService.installingModpacks.containsKey(hit.project_id)

                                        val inst = activeInstance
                                        if (!isModpackHit && inst == null) return@items

                                        CatalogItemMiniCard(
                                            hit = hit,
                                            isInstalled = isInstalled,
                                            isInstalling = isInstalling,
                                            onClick = {
                                                selectedProjectHit = hit
                                                isDetailLoading = true
                                                coroutineScope.launch {
                                                    projectDetails = ModrinthService.getProject(hit.slug.ifBlank { hit.project_id })
                                                    val teamId = projectDetails?.team
                                                    projectTeam = if (!teamId.isNullOrBlank()) {
                                                        ModrinthService.getTeam(teamId)
                                                    } else emptyList()

                                                    if (isModpackHit) {
                                                        compatibleVersions = ModrinthService.getCompatibleVersions(
                                                            projectId = hit.project_id,
                                                            gameVersion = null,
                                                            loader = null
                                                        )
                                                    } else if (inst != null) {
                                                        val loaderParam = if (hit.project_type == "mod" && inst.loader != ModLoader.VANILLA) {
                                                            inst.loader.name.lowercase()
                                                        } else null

                                                        compatibleVersions = ModrinthService.getCompatibleVersions(
                                                            projectId = hit.project_id,
                                                            gameVersion = inst.gameVersion,
                                                            loader = loaderParam
                                                        )
                                                    }
                                                    selectedVersion = compatibleVersions.firstOrNull()
                                                    isDetailLoading = false
                                                }
                                            },
                                            onInstall = {
                                                if (!isInstalled && !isInstalling) {
                                                    if (isModpackHit) {
                                                        ModpackService.startModpackInstall(
                                                            hit = hit,
                                                            version = null,
                                                            onNavigateToInstances = { onNavigate("Сборки") },
                                                            onNavigateToHome = { onNavigate("Главная") }
                                                        )
                                                    } else if (inst != null) {
                                                        coroutineScope.launch {
                                                            ModrinthService.installingProjects[hit.project_id] = true
                                                            try {
                                                                ModrinthService.installProject(hit, inst)
                                                                installedRecord = ModrinthService.getInstalledProjects(inst)
                                                            } finally {
                                                                ModrinthService.installingProjects.remove(hit.project_id)
                                                            }
                                                        }
                                                    }
                                                }
                                            },
                                            onDelete = {
                                                if (!isModpackHit && inst != null) {
                                                    catalogDeleteHit = hit
                                                    catalogDeleteStep = 1
                                                }
                                            }
                                        )
                                    }

                                    if (isLoading) {
                                        item(span = { androidx.compose.foundation.lazy.grid.GridItemSpan(3) }) {
                                            Box(
                                                modifier = Modifier.fillMaxWidth().padding(vertical = 16.dp),
                                                contentAlignment = Alignment.Center
                                            ) {
                                                PixelIndeterminateProgressBar(
                                                    modifier = Modifier.width(220.dp),
                                                    statusText = "Загрузка..."
                                                )
                                            }
                                        }
                                    }
                                }

                                VerticalScrollbar(
                                    adapter = rememberScrollbarAdapter(gridState),
                                    modifier = Modifier.align(Alignment.CenterEnd).fillMaxHeight()
                                )
                            }
                        }
                    }
                }
            }
        }

        // Instance Picker Modal
        AnimatedVisibility(
            visible = showInstancePicker,
            enter = fadeIn(tween(180)) + scaleIn(tween(180), initialScale = 0.94f),
            exit = fadeOut(tween(140)) + scaleOut(tween(140), targetScale = 0.94f)
        ) {
            InstancePickerModal(
                selectedInstanceId = selectedInstanceId,
                onSelectInstance = { inst ->
                    selectedInstanceId = inst.id
                    currentConfig = ConfigService.config
                    showInstancePicker = false
                },
                onClose = { showInstancePicker = false }
            )
        }

        // Project Detail Modal
        AnimatedVisibility(
            visible = selectedProjectHit != null,
            enter = fadeIn(tween(180)) + scaleIn(tween(180), initialScale = 0.95f),
            exit = fadeOut(tween(140)) + scaleOut(tween(140), targetScale = 0.95f)
        ) {
            val hit = selectedProjectHit
            val isModpackHit = hit?.project_type == "modpack" || contentType == "modpack"
            if (hit != null && (activeInstance != null || isModpackHit)) {
                val isInstalled = !isModpackHit && installedRecord.containsKey(hit.project_id)
                val isInstalling = ModrinthService.installingProjects.containsKey(hit.project_id) ||
                    ModpackService.installingModpacks.containsKey(hit.project_id)

                ProjectDetailModal(
                    hit = hit,
                    details = projectDetails,
                    team = projectTeam,
                    versions = compatibleVersions,
                    selectedVersion = selectedVersion,
                    onSelectVersion = { selectedVersion = it },
                    isLoading = isDetailLoading,
                    isInstalled = isInstalled,
                    isInstalling = isInstalling,
                    onOpenScreenshot = { urls, index ->
                        lightboxUrls = urls
                        lightboxIndex = index
                        showLightbox = true
                    },
                    onClose = {
                        selectedProjectHit = null
                        projectDetails = null
                        projectTeam = emptyList()
                        compatibleVersions = emptyList()
                        selectedVersion = null
                    },
                    onInstall = {
                        if (!isInstalled && !isInstalling) {
                            if (isModpackHit) {
                                val chosenVer = selectedVersion
                                selectedProjectHit = null
                                projectDetails = null
                                projectTeam = emptyList()
                                compatibleVersions = emptyList()
                                selectedVersion = null
                                ModpackService.startModpackInstall(
                                    hit = hit,
                                    version = chosenVer,
                                    onNavigateToInstances = { onNavigate("Сборки") },
                                    onNavigateToHome = { onNavigate("Главная") }
                                )
                            } else if (activeInstance != null) {
                                coroutineScope.launch {
                                    ModrinthService.installingProjects[hit.project_id] = true
                                    try {
                                        val ver = selectedVersion
                                        if (ver != null) {
                                            ModrinthService.installSpecificVersion(hit, ver, activeInstance)
                                        } else {
                                            ModrinthService.installProject(hit, activeInstance)
                                        }
                                        installedRecord = ModrinthService.getInstalledProjects(activeInstance)
                                    } finally {
                                        ModrinthService.installingProjects.remove(hit.project_id)
                                    }
                                }
                            }
                        }
                    },
                    onDelete = {
                        if (!isModpackHit && activeInstance != null) {
                            catalogDeleteHit = hit
                            catalogDeleteStep = 1
                        }
                    }
                )
            }
        }

        // Screenshot Lightbox Modal
        AnimatedVisibility(
            visible = showLightbox,
            enter = fadeIn(tween(160)),
            exit = fadeOut(tween(140))
        ) {
            ScreenshotLightboxModal(
                urls = lightboxUrls,
                initialIndex = lightboxIndex,
                onClose = { showLightbox = false }
            )
        }

        // Double confirmation modal for deleting from Catalog
        AnimatedVisibility(
            visible = catalogDeleteHit != null && catalogDeleteStep > 0,
            enter = fadeIn(tween(160)),
            exit = fadeOut(tween(120))
        ) {
            val targetHit = catalogDeleteHit
            val inst = activeInstance
            if (targetHit != null && inst != null) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(com.el_launcher.ui.theme.themed(Color(0xD90D0C0B)))
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null,
                            onClick = {
                                catalogDeleteHit = null
                                catalogDeleteStep = 0
                            }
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
                                text = if (catalogDeleteStep == 1) "Удалить файл?" else "Точно удалить?",
                                style = MinecraftTypography.Header.copy(fontSize = 20.sp)
                            )
                            Spacer(Modifier.height(12.dp))
                            Text(
                                text = if (catalogDeleteStep == 1) {
                                    "«${targetHit.title}» будет удалён из сборки."
                                } else {
                                    "Подтвердите удаление «${targetHit.title}»."
                                },
                                style = MinecraftTypography.Caption.copy(fontSize = 14.sp, color = Color(0xFFDDDDDD))
                            )
                            Spacer(Modifier.height(22.dp))
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.End
                            ) {
                                PixelButton(
                                    text = "Отмена",
                                    onClick = {
                                        catalogDeleteHit = null
                                        catalogDeleteStep = 0
                                    },
                                    height = 40.dp,
                                    fontSize = 14,
                                    style = PixelButtonStyle.GRAY
                                )
                                Spacer(Modifier.width(12.dp))
                                if (catalogDeleteStep == 1) {
                                    PixelButton(
                                        text = "Удалить",
                                        onClick = { catalogDeleteStep = 2 },
                                        height = 40.dp,
                                        fontSize = 14,
                                        style = PixelButtonStyle.RED
                                    )
                                } else {
                                    PixelButton(
                                        text = "Удалить",
                                        onClick = {
                                            ModrinthService.removeInstalledProject(inst, targetHit.project_id)
                                            installedRecord = ModrinthService.getInstalledProjects(inst)
                                            catalogDeleteHit = null
                                            catalogDeleteStep = 0
                                        },
                                        height = 40.dp,
                                        fontSize = 14,
                                        style = PixelButtonStyle.RED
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

@Composable
private fun CatalogItemMiniCard(
    hit: ModrinthHit,
    isInstalled: Boolean,
    isInstalling: Boolean,
    onClick: () -> Unit,
    onInstall: () -> Unit,
    onDelete: () -> Unit = {}
) {
    val iconBitmap = rememberAsyncImage(hit.icon_url)

    PixelPanel(
        modifier = Modifier.fillMaxWidth().height(180.dp),
        innerPadding = 14.dp,
        onClick = onClick
    ) {
        Box(modifier = Modifier.fillMaxSize()) {
            Column(
                modifier = Modifier.fillMaxSize(),
                verticalArrangement = Arrangement.SpaceBetween
            ) {
            // Top Row: Icon + Title + Author & Downloads
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                if (iconBitmap != null) {
                    Image(
                        bitmap = iconBitmap,
                        contentDescription = hit.title,
                        modifier = Modifier.size(54.dp),
                        contentScale = ContentScale.Crop
                    )
                } else {
                    Box(
                        modifier = Modifier
                            .size(54.dp)
                            .background(com.el_launcher.ui.theme.themed(Color(0xFF22201F)))
                    )
                }

                Spacer(Modifier.width(12.dp))

                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = hit.title,
                        fontFamily = MinecraftFontFamily,
                        fontSize = 16.sp,
                        fontWeight = FontWeight.Bold,
                        color = Color.White,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    if (!hit.author.isNullOrBlank()) {
                        Spacer(Modifier.height(3.dp))
                        Text(
                            text = hit.author,
                            fontFamily = MinecraftFontFamily,
                            fontSize = 12.sp,
                            color = Color(0xFFAAAAAA),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }

            // Description
            Text(
                text = hit.description,
                fontFamily = MinecraftFontFamily,
                fontSize = 13.sp,
                color = Color(0xFFC4C4C4),
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                lineHeight = 17.sp,
                modifier = Modifier.padding(vertical = 4.dp)
            )

            // Bottom Row: Install/Delete Button + Stats (Downloads & Follows with icons)
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                PixelButton(
                    text = when {
                        isInstalling -> "Загрузка..."
                        isInstalled -> "Удалить"
                        else -> "Установить"
                    },
                    onClick = if (isInstalled) onDelete else onInstall,
                    enabled = !isInstalling,
                    style = if (isInstalled) PixelButtonStyle.RED else PixelButtonStyle.GREEN,
                    height = 38.dp,
                    fontSize = 14,
                    icon = {
                        if (isInstalled) {
                            PixelTrashIcon(size = 14.dp, color = Color.White)
                        } else if (!isInstalling) {
                            PixelDownloadIcon(size = 14.dp, color = Color.White)
                        }
                    }
                )

                Spacer(Modifier.weight(1f))

                // Downloads with Icon
                Row(verticalAlignment = Alignment.CenterVertically) {
                    PixelDownloadIcon(size = 14.dp, color = Color(0xFFAAAAAA))
                    Spacer(Modifier.width(5.dp))
                    Text(
                        text = formatDownloads(hit.downloads),
                        fontFamily = MinecraftFontFamily,
                        fontSize = 13.sp,
                        color = Color(0xFFCCCCCC)
                    )
                }

                Spacer(Modifier.width(14.dp))

                // Follows/Favorites with Heart Icon
                Row(verticalAlignment = Alignment.CenterVertically) {
                    PixelHeartIcon(size = 14.dp, color = Color(0xFFE24C4C))
                    Spacer(Modifier.width(5.dp))
                    Text(
                        text = formatDownloads(hit.follows),
                        fontFamily = MinecraftFontFamily,
                        fontSize = 13.sp,
                        color = Color(0xFFCCCCCC)
                    )
                }
            }
        }

        // Indeterminate progress bar at bottom without changing card size
        androidx.compose.animation.AnimatedVisibility(
            visible = isInstalling,
            enter = fadeIn(tween(150)),
            exit = fadeOut(tween(180)),
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .offset(y = 10.dp)
                .fillMaxWidth()
        ) {
            PixelIndeterminateProgressBar(
                modifier = Modifier.fillMaxWidth(),
                statusText = null,
                height = 5.dp
            )
        }
        }
    }
}

@Composable
private fun ProjectDetailModal(
    hit: ModrinthHit,
    details: ModrinthProject?,
    team: List<ModrinthTeamMember>,
    versions: List<ModrinthVersion>,
    selectedVersion: ModrinthVersion?,
    onSelectVersion: (ModrinthVersion) -> Unit,
    isLoading: Boolean,
    isInstalled: Boolean,
    isInstalling: Boolean,
    onOpenScreenshot: (List<String>, Int) -> Unit,
    onClose: () -> Unit,
    onInstall: () -> Unit,
    onDelete: () -> Unit = {}
) {
    val iconBitmap = rememberAsyncImage(hit.icon_url)
    val scrollState = rememberScrollState()
    var detailTab by remember { mutableStateOf("Описание") } // "Описание", "Изображения", "Версии"
    val galleryUrls = details?.gallery?.map { it.url } ?: hit.gallery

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
                .width(960.dp)
                .fillMaxHeight(0.92f)
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = {}
                ),
            innerPadding = 24.dp
        ) {
            Column(modifier = Modifier.fillMaxSize()) {
                // Header: Icon, Title, Install Button (Top right), Close Button
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    if (iconBitmap != null) {
                        Image(
                            bitmap = iconBitmap,
                            contentDescription = hit.title,
                            modifier = Modifier.size(68.dp),
                            contentScale = ContentScale.Crop
                        )
                    } else {
                        Box(
                            modifier = Modifier
                                .size(68.dp)
                                .background(com.el_launcher.ui.theme.themed(Color(0xFF22201F)))
                        )
                    }

                    Spacer(Modifier.width(16.dp))

                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = hit.title,
                            fontFamily = MinecraftFontFamily,
                            fontSize = 22.sp,
                            fontWeight = FontWeight.Bold,
                            color = Color.White
                        )
                        Spacer(Modifier.height(3.dp))
                        Text(
                            text = "${hit.author ?: ""} • ${formatDownloads(hit.downloads)} скачиваний • ${formatDownloads(hit.follows)} подписчиков",
                            fontFamily = MinecraftFontFamily,
                            fontSize = 14.sp,
                            color = Color.Gray
                        )
                    }

                    PixelButton(
                        text = "X",
                        onClick = onClose,
                        style = PixelButtonStyle.GRAY,
                        height = 42.dp,
                        fontSize = 18
                    )
                }

                Spacer(Modifier.height(16.dp))

                // Detail Section Tabs + Install Button in one row
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    PixelButton(
                        text = "Описание",
                        onClick = { detailTab = "Описание" },
                        height = 38.dp,
                        fontSize = 14,
                        style = if (detailTab == "Описание") PixelButtonStyle.GREEN else PixelButtonStyle.GRAY
                    )

                    Spacer(Modifier.width(8.dp))

                    PixelButton(
                        text = "Изображения (${galleryUrls.size})",
                        onClick = { detailTab = "Изображения" },
                        height = 38.dp,
                        fontSize = 14,
                        style = if (detailTab == "Изображения") PixelButtonStyle.GREEN else PixelButtonStyle.GRAY
                    )

                    Spacer(Modifier.width(8.dp))

                    PixelButton(
                        text = "Версии (${versions.size})",
                        onClick = { detailTab = "Версии" },
                        height = 38.dp,
                        fontSize = 14,
                        style = if (detailTab == "Версии") PixelButtonStyle.GREEN else PixelButtonStyle.GRAY
                    )

                    Spacer(Modifier.weight(1f))

                    val selectedSize = (selectedVersion?.files?.firstOrNull { it.primary } ?: selectedVersion?.files?.firstOrNull())?.size ?: 0L
                    if (selectedSize > 0L) {
                        Text(
                            text = formatFileSize(selectedSize),
                            fontFamily = MinecraftFontFamily,
                            fontSize = 13.sp,
                            color = Color(0xFFAAAAAA),
                            modifier = Modifier.padding(end = 12.dp)
                        )
                    }

                    PixelButton(
                        text = when {
                            isInstalling -> "Загрузка..."
                            isInstalled -> "Удалить"
                            else -> "Установить"
                        },
                        onClick = if (isInstalled) onDelete else onInstall,
                        enabled = !isInstalling,
                        style = if (isInstalled) PixelButtonStyle.RED else PixelButtonStyle.GREEN,
                        height = 38.dp,
                        fontSize = 14,
                        horizontalPadding = 18.dp,
                        icon = {
                            if (isInstalled) {
                                PixelTrashIcon(size = 14.dp, color = Color.White)
                            } else if (!isInstalling) {
                                PixelDownloadIcon(size = 14.dp, color = Color.White)
                            }
                        }
                    )
                }

                Spacer(Modifier.height(16.dp))

                // Tab Content Body
                Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
                    when (detailTab) {
                        "Изображения" -> {
                            if (galleryUrls.isEmpty()) {
                                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                                    Text(
                                        text = "Нет изображений",
                                        fontFamily = MinecraftFontFamily,
                                        fontSize = 16.sp,
                                        color = Color.Gray
                                    )
                                }
                            } else {
                                val galleryGridState = rememberScrollState()
                                Column(
                                    modifier = Modifier
                                        .fillMaxSize()
                                        .verticalScroll(galleryGridState),
                                    verticalArrangement = Arrangement.spacedBy(14.dp)
                                ) {
                                    galleryUrls.chunked(2).forEach { rowUrls ->
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.spacedBy(14.dp)
                                        ) {
                                            rowUrls.forEach { url ->
                                                val galleryBmp = rememberAsyncImage(url)
                                                val originalIndex = galleryUrls.indexOf(url)
                                                Box(
                                                    modifier = Modifier
                                                        .weight(1f)
                                                        .height(260.dp)
                                                        .clickable { onOpenScreenshot(galleryUrls, originalIndex) }
                                                        .border(1.dp, com.el_launcher.ui.theme.themed(Color(0xFF383634)))
                                                        .background(com.el_launcher.ui.theme.themed(Color(0xFF1B1918))),
                                                    contentAlignment = Alignment.Center
                                                ) {
                                                    if (galleryBmp != null) {
                                                        Image(
                                                            bitmap = galleryBmp,
                                                            contentDescription = null,
                                                            modifier = Modifier.fillMaxSize(),
                                                            contentScale = ContentScale.Fit,
                                                            filterQuality = FilterQuality.High
                                                        )
                                                    } else {
                                                        Text(
                                                            text = "Загрузка...",
                                                            fontFamily = MinecraftFontFamily,
                                                            fontSize = 14.sp,
                                                            color = Color.Gray
                                                        )
                                                    }
                                                }
                                            }
                                            if (rowUrls.size == 1) {
                                                Spacer(Modifier.weight(1f))
                                            }
                                        }
                                    }
                                }
                            }
                        }
                        "Версии" -> {
                            if (versions.isEmpty()) {
                                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                                    Text(
                                        text = "Нет совместимых версий",
                                        fontFamily = MinecraftFontFamily,
                                        fontSize = 16.sp,
                                        color = Color.Gray
                                    )
                                }
                            } else {
                                val versionsScroll = rememberScrollState()
                                Column(
                                    modifier = Modifier
                                        .fillMaxSize()
                                        .verticalScroll(versionsScroll),
                                    verticalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    versions.forEach { v ->
                                        val isChosen = v.id == selectedVersion?.id
                                        PixelPanel(
                                            modifier = Modifier.fillMaxWidth(),
                                            innerPadding = 12.dp,
                                            backgroundColor = if (isChosen) com.el_launcher.ui.theme.themed(Color(0xFF2C2825)) else com.el_launcher.ui.theme.themed(Color(0xFF201D1B))
                                        ) {
                                            Row(
                                                modifier = Modifier.fillMaxWidth(),
                                                verticalAlignment = Alignment.CenterVertically
                                            ) {
                                                Column(modifier = Modifier.weight(1f)) {
                                                    Text(
                                                        text = v.version_number ?: v.name,
                                                        fontFamily = MinecraftFontFamily,
                                                        fontSize = 15.sp,
                                                        fontWeight = FontWeight.Bold,
                                                        color = if (isChosen) com.el_launcher.ui.theme.themed(Color(0xFF88E042)) else Color.White
                                                    )
                                                    Spacer(Modifier.height(3.dp))
                                                    val vFile = v.files.firstOrNull { it.primary } ?: v.files.firstOrNull()
                                                    val sizePart = vFile?.size?.takeIf { it > 0L }?.let { " • ${formatFileSize(it)}" } ?: ""
                                                    Text(
                                                        text = "Minecraft: ${v.game_versions.joinToString(", ")} • Загрузчики: ${v.loaders.joinToString(", ")}$sizePart",
                                                        fontFamily = MinecraftFontFamily,
                                                        fontSize = 12.sp,
                                                        color = Color(0xFFAAAAAA)
                                                    )
                                                }

                                                Spacer(Modifier.width(12.dp))

                                                PixelButton(
                                                    text = if (isChosen) "Выбрана" else "Выбрать",
                                                    onClick = { onSelectVersion(v) },
                                                    style = if (isChosen) PixelButtonStyle.GREEN else PixelButtonStyle.GRAY,
                                                    height = 36.dp,
                                                    fontSize = 13
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }
                        else -> {
                            // "Описание"
                            Column(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .verticalScroll(scrollState)
                            ) {
                                val descText = details?.body?.ifBlank { details.description.ifBlank { hit.description } }
                                    ?: hit.description

                                val featuredBannerUrl = details?.gallery?.firstOrNull { it.featured }?.url
                                if (featuredBannerUrl != null && !descText.contains(featuredBannerUrl)) {
                                    val bannerBmp = rememberAsyncImage(featuredBannerUrl)
                                    if (bannerBmp != null) {
                                        Image(
                                            bitmap = bannerBmp,
                                            contentDescription = "Banner",
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .heightIn(max = 240.dp)
                                                .padding(bottom = 12.dp),
                                            contentScale = ContentScale.FillWidth,
                                            filterQuality = FilterQuality.High
                                        )
                                    }
                                }

                                MarkdownText(
                                    markdown = descText,
                                    modifier = Modifier.fillMaxWidth()
                                )

                                Spacer(Modifier.height(16.dp))

                                // Authors with Avatars
                                if (team.isNotEmpty()) {
                                    Text(
                                        text = "Авторы",
                                        fontFamily = MinecraftFontFamily,
                                        fontSize = 16.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = Color.White
                                    )
                                    Spacer(Modifier.height(8.dp))
                                    team.forEach { member ->
                                        val avatarBmp = rememberAsyncImage(member.user.avatar_url)
                                        Row(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .clickable {
                                                    PlatformUtils.openFileOrUrl("https://modrinth.com/user/${member.user.username}")
                                                }
                                                .padding(vertical = 4.dp, horizontal = 4.dp),
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            if (avatarBmp != null) {
                                                Image(
                                                    bitmap = avatarBmp,
                                                    contentDescription = member.user.username,
                                                    modifier = Modifier.size(24.dp),
                                                    contentScale = ContentScale.Crop
                                                )
                                            } else {
                                                Box(
                                                    modifier = Modifier
                                                        .size(24.dp)
                                                        .background(com.el_launcher.ui.theme.themed(Color(0xFF333333)))
                                                )
                                            }
                                            Spacer(Modifier.width(8.dp))
                                            Text(
                                                text = "${member.user.username} — ${member.role}",
                                                fontFamily = MinecraftFontFamily,
                                                fontSize = 13.sp,
                                                color = Color(0xFF55AAFF)
                                            )
                                        }
                                    }
                                    Spacer(Modifier.height(16.dp))
                                }

                                // External Links
                                val links = mutableListOf<Pair<String, String>>()
                                val modrinthUrl = "https://modrinth.com/${hit.project_type}/${hit.slug.ifBlank { hit.project_id }}"
                                links.add("Modrinth" to modrinthUrl)

                                details?.source_url?.let { if (it.isNotBlank()) links.add("Исходный код" to it) }
                                details?.wiki_url?.let { if (it.isNotBlank()) links.add("Wiki" to it) }
                                details?.issues_url?.let { if (it.isNotBlank()) links.add("Issues" to it) }
                                details?.discord_url?.let { if (it.isNotBlank()) links.add("Discord" to it) }

                                if (links.isNotEmpty()) {
                                    Text(
                                        text = "Ссылки",
                                        fontFamily = MinecraftFontFamily,
                                        fontSize = 16.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = Color.White
                                    )
                                    Spacer(Modifier.height(8.dp))
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        links.forEach { (label, url) ->
                                            PixelButton(
                                                text = label,
                                                onClick = { PlatformUtils.openFileOrUrl(url) },
                                                style = PixelButtonStyle.GRAY,
                                                height = 34.dp,
                                                fontSize = 13
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }

                    if (detailTab == "Описание") {
                        VerticalScrollbar(
                            adapter = rememberScrollbarAdapter(scrollState),
                            modifier = Modifier.align(Alignment.CenterEnd).fillMaxHeight()
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun InstalledContentSection(
    instance: Instance,
    installedRecord: Map<String, InstalledEntry>,
    onOpenFolder: (String) -> Unit,
    onOpenProject: (String, String?, String) -> Unit,
    onRefreshRecord: () -> Unit
) {
    var installedType by remember(instance.id, instance.isModpack) {
        mutableStateOf(if (instance.isModpack) "resourcepacks" else "mods")
    } // "mods", "resourcepacks", "shaderpacks"
    var installedSearchQuery by remember { mutableStateOf("") }
    var fileList by remember { mutableStateOf<List<InstalledFileItem>>(emptyList()) }
    var deleteTarget by remember { mutableStateOf<Pair<InstalledFileItem, InstalledEntry?>?>(null) }
    var deleteConfirmStep by remember { mutableStateOf(0) } // 1 -> first confirm, 2 -> second confirm
    var showExportDialog by remember { mutableStateOf(false) }
    var showImportDialog by remember { mutableStateOf(false) }

    fun refreshFiles() {
        val folder = File(ConfigService.instancesDir, "${instance.id}/$installedType")
        if (!folder.exists()) {
            folder.mkdirs()
            fileList = emptyList()
            return
        }

        val files = folder.listFiles()?.filter { it.isFile && !it.name.endsWith(".part") } ?: emptyList()
        fileList = files.map { file ->
            val isEnabled = !file.name.endsWith(".disabled")
            InstalledFileItem(
                file = file,
                name = file.name,
                isEnabled = isEnabled,
                projectType = installedType
            )
        }.sortedBy { it.name.lowercase() }
        onRefreshRecord()
    }

    LaunchedEffect(instance.id, installedType) {
        refreshFiles()
    }

    Box(modifier = Modifier.fillMaxSize()) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(16.dp)
        ) {
            // Top filter bar
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                if (!instance.isModpack) {
                    PixelButton(
                        text = "Моды",
                        onClick = { installedType = "mods" },
                        height = 38.dp,
                        fontSize = 14,
                        style = if (installedType == "mods") PixelButtonStyle.GREEN else PixelButtonStyle.GRAY
                    )
                    Spacer(Modifier.width(8.dp))
                }

                PixelButton(
                    text = "Ресурспаки",
                    onClick = { installedType = "resourcepacks" },
                    height = 38.dp,
                    fontSize = 14,
                    style = if (installedType == "resourcepacks") PixelButtonStyle.GREEN else PixelButtonStyle.GRAY
                )
                Spacer(Modifier.width(8.dp))

                PixelButton(
                    text = "Шейдеры",
                    onClick = { installedType = "shaderpacks" },
                    height = 38.dp,
                    fontSize = 14,
                    style = if (installedType == "shaderpacks") PixelButtonStyle.GREEN else PixelButtonStyle.GRAY
                )

                Spacer(Modifier.weight(1f))

                val activeImportStatus = com.el_launcher.service.McpackService.importingStatus[instance.id]

                if (!instance.isModpack) {
                    PixelButton(
                        text = "Экспорт (.mcpack)",
                        onClick = { showExportDialog = true },
                        height = 38.dp,
                        fontSize = 13,
                        style = PixelButtonStyle.DARK_GRAY
                    )

                    Spacer(Modifier.width(8.dp))

                    PixelButton(
                        text = if (activeImportStatus != null) "Загрузка..." else "Импорт (.mcpack)",
                        onClick = {
                            if (activeImportStatus == null) {
                                showImportDialog = true
                            }
                        },
                        enabled = activeImportStatus == null,
                        height = 38.dp,
                        fontSize = 13,
                        style = PixelButtonStyle.AMBER
                    )

                    Spacer(Modifier.width(8.dp))
                }

                PixelButton(
                    text = "Открыть папку",
                    onClick = { onOpenFolder(installedType) },
                    height = 38.dp,
                    fontSize = 14,
                    style = PixelButtonStyle.GRAY
                )
            }

            val activeImportText = com.el_launcher.service.McpackService.importingStatus[instance.id]
            if (activeImportText != null) {
                Spacer(Modifier.height(8.dp))
                Text(
                    text = "$activeImportText (можно заниматься своими делами)",
                    color = Color(0xFFFFAA00),
                    fontSize = 13.sp
                )
            }

            Spacer(Modifier.height(10.dp))

            Box(modifier = Modifier.width(320.dp)) {
                PixelTextField(
                    value = installedSearchQuery,
                    onValueChange = { installedSearchQuery = it },
                    placeholder = "Поиск..."
                )
            }

            Spacer(Modifier.height(12.dp))

            val filteredFileList = remember(fileList, installedSearchQuery, installedRecord) {
                val q = installedSearchQuery.trim()
                if (q.isBlank()) fileList
                else fileList.filter { item ->
                    val cleanName = item.file.name.removeSuffix(".disabled")
                    val entry = installedRecord.values.firstOrNull {
                        it.filename == item.file.name || it.filename == cleanName
                    }
                    item.name.contains(q, ignoreCase = true) ||
                        (entry?.title?.contains(q, ignoreCase = true) == true)
                }
            }

            // Files grid
            if (filteredFileList.isEmpty()) {
                Box(
                    modifier = Modifier.weight(1f).fillMaxWidth(),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = if (fileList.isEmpty()) "Папка пуста" else "Ничего не найдено",
                        style = MinecraftTypography.Body.copy(fontSize = 16.sp),
                        color = Color.Gray
                    )
                }
            } else {
                val installedGridState = rememberLazyGridState()
                Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
                    LazyVerticalGrid(
                        columns = GridCells.Fixed(3),
                        state = installedGridState,
                        modifier = Modifier.fillMaxSize().padding(end = 12.dp),
                        horizontalArrangement = Arrangement.spacedBy(14.dp),
                        verticalArrangement = Arrangement.spacedBy(14.dp)
                    ) {
                        items(filteredFileList, key = { it.file.absolutePath }) { item ->
                            val cleanName = item.file.name.removeSuffix(".disabled")
                            val entry = installedRecord.values.firstOrNull {
                                it.filename == item.file.name || it.filename == cleanName
                            }

                            InstalledItemCard(
                                file = item.file,
                                entry = entry,
                                isEnabled = item.isEnabled,
                                projectType = item.projectType,
                                onClick = {
                                    if (entry != null) {
                                        onOpenProject(entry.projectId, entry.slug, item.projectType)
                                    }
                                },
                                onToggleEnable = if (item.projectType == "mods") {
                                    {
                                        val newFile = if (item.isEnabled) {
                                            File(item.file.parentFile, "${item.file.name}.disabled")
                                        } else {
                                            File(item.file.parentFile, item.file.name.removeSuffix(".disabled"))
                                        }
                                        item.file.renameTo(newFile)
                                        refreshFiles()
                                    }
                                } else null,
                                onDelete = {
                                    deleteTarget = item to entry
                                    deleteConfirmStep = 1
                                }
                            )
                        }
                    }

                    VerticalScrollbar(
                        adapter = rememberScrollbarAdapter(installedGridState),
                        modifier = Modifier.align(Alignment.CenterEnd).fillMaxHeight()
                    )
                }
            }
        }

        // Double confirmation modal for deleting installed items
        AnimatedVisibility(
            visible = deleteTarget != null && deleteConfirmStep > 0,
            enter = fadeIn(tween(160)),
            exit = fadeOut(tween(120))
        ) {
            val pair = deleteTarget
            if (pair != null) {
                val (item, entry) = pair
                val displayName = entry?.title ?: item.file.name.removeSuffix(".disabled")
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(com.el_launcher.ui.theme.themed(Color(0xD90D0C0B)))
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null,
                            onClick = {
                                deleteTarget = null
                                deleteConfirmStep = 0
                            }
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
                                text = if (deleteConfirmStep == 1) "Удалить файл?" else "Точно удалить?",
                                style = MinecraftTypography.Header.copy(fontSize = 20.sp)
                            )
                            Spacer(Modifier.height(12.dp))
                            Text(
                                text = if (deleteConfirmStep == 1) {
                                    "«$displayName» будет удалён из сборки."
                                } else {
                                    "Подтвердите удаление «$displayName»."
                                },
                                style = MinecraftTypography.Caption.copy(fontSize = 14.sp, color = Color(0xFFDDDDDD))
                            )
                            Spacer(Modifier.height(22.dp))
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.End
                            ) {
                                PixelButton(
                                    text = "Отмена",
                                    onClick = {
                                        deleteTarget = null
                                        deleteConfirmStep = 0
                                    },
                                    height = 40.dp,
                                    fontSize = 14,
                                    style = PixelButtonStyle.GRAY
                                )
                                Spacer(Modifier.width(12.dp))
                                if (deleteConfirmStep == 1) {
                                    PixelButton(
                                        text = "Удалить",
                                        onClick = { deleteConfirmStep = 2 },
                                        height = 40.dp,
                                        fontSize = 14,
                                        style = PixelButtonStyle.RED
                                    )
                                } else {
                                    PixelButton(
                                        text = "Удалить",
                                        onClick = {
                                            if (entry != null) {
                                                ModrinthService.removeInstalledProject(instance, entry.projectId)
                                            } else {
                                                ModrinthService.deleteInstalledFile(instance, item.projectType, item.file.name)
                                            }
                                            deleteTarget = null
                                            deleteConfirmStep = 0
                                            refreshFiles()
                                        },
                                        height = 40.dp,
                                        fontSize = 14,
                                        style = PixelButtonStyle.RED
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }

        if (showExportDialog) {
            com.el_launcher.ui.dialogs.McpackExportDialog(
                instance = instance,
                onDismiss = { showExportDialog = false }
            )
        }

        if (showImportDialog) {
            com.el_launcher.ui.dialogs.McpackImportDialog(
                instance = instance,
                onDismiss = { showImportDialog = false },
                onImportStarted = { refreshFiles() }
            )
        }
    }
}

@Composable
private fun InstalledItemCard(
    file: File,
    entry: InstalledEntry?,
    isEnabled: Boolean,
    projectType: String,
    onClick: () -> Unit,
    onToggleEnable: (() -> Unit)?,
    onDelete: () -> Unit
) {
    val remoteIcon = rememberAsyncImage(entry?.iconUrl)
    val localArchiveIcon = com.el_launcher.util.rememberArchiveIcon(file)
    val iconBitmap = localArchiveIcon ?: remoteIcon

    PixelPanel(
        modifier = Modifier.fillMaxWidth().height(180.dp),
        innerPadding = 14.dp,
        onClick = if (entry != null) onClick else null
    ) {
        Column(
            modifier = Modifier.fillMaxSize(),
            verticalArrangement = Arrangement.SpaceBetween
        ) {
            // Top Row: Icon + Title + Author / Version
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                if (iconBitmap != null) {
                    Image(
                        bitmap = iconBitmap,
                        contentDescription = entry?.title,
                        modifier = Modifier.size(54.dp),
                        contentScale = ContentScale.Crop
                    )
                } else {
                    Box(
                        modifier = Modifier
                            .size(54.dp)
                            .background(com.el_launcher.ui.theme.themed(Color(0xFF22201F))),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = if (projectType == "mods") "MOD" else if (projectType == "resourcepacks") "RP" else "SH",
                            fontFamily = MinecraftFontFamily,
                            fontSize = 12.sp,
                            color = com.el_launcher.ui.theme.themed(Color(0xFF666666))
                        )
                    }
                }

                Spacer(Modifier.width(12.dp))

                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = entry?.title ?: file.name.removeSuffix(".disabled"),
                        fontFamily = MinecraftFontFamily,
                        fontSize = 16.sp,
                        fontWeight = FontWeight.Bold,
                        color = if (isEnabled) Color.White else Color.Gray,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Spacer(Modifier.height(3.dp))
                    Text(
                        text = when {
                            !entry?.author.isNullOrBlank() -> "${entry.author} • ${entry.versionName ?: file.name}"
                            !entry?.versionName.isNullOrBlank() -> "Версия: ${entry.versionName}"
                            else -> file.name
                        },
                        fontFamily = MinecraftFontFamily,
                        fontSize = 12.sp,
                        color = Color(0xFFAAAAAA),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            // Middle Row: Filename and file size
            val sizeMb = file.length() / (1024.0 * 1024.0)
            val sizeStr = if (sizeMb >= 1.0) "%.1f МБ".format(sizeMb) else "${file.length() / 1024} КБ"
            Text(
                text = "${file.name} • $sizeStr",
                fontFamily = MinecraftFontFamily,
                fontSize = 12.sp,
                color = com.el_launcher.ui.theme.themed(Color(0xFF888888)),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )

            // Bottom Row: Delete button + Enable/Disable toggle (for mods)
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                PixelButton(
                    text = "Удалить",
                    onClick = onDelete,
                    style = PixelButtonStyle.RED,
                    height = 36.dp,
                    fontSize = 13,
                    icon = { PixelTrashIcon(size = 14.dp, color = Color.White) }
                )

                Spacer(Modifier.weight(1f))

                if (onToggleEnable != null) {
                    PixelButton(
                        text = if (isEnabled) "Включен" else "Отключен",
                        onClick = onToggleEnable,
                        style = if (isEnabled) PixelButtonStyle.GREEN else PixelButtonStyle.GRAY,
                        height = 36.dp,
                        fontSize = 13
                    )
                }
            }
        }
    }
}
