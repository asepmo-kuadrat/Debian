package com.example.ui

import androidx.compose.animation.*
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.data.TerminalFile
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.util.*
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.text.SpanStyle

@Composable
fun stylePrompt(promptStr: String, theme: TerminalTheme): androidx.compose.ui.text.AnnotatedString {
    return buildAnnotatedString {
        if (promptStr.contains("debian@android:")) {
            val parts = promptStr.split(":", limit = 2)
            withStyle(style = SpanStyle(color = Color(theme.accent), fontWeight = FontWeight.Bold)) {
                append("debian@android")
            }
            withStyle(style = SpanStyle(color = Color(theme.foreground).copy(alpha = 0.6f))) {
                append(":")
            }
            if (parts.size > 1) {
                val lastPart = parts[1]
                val dir = lastPart.substringBefore("$")
                withStyle(style = SpanStyle(color = Color(theme.promptColor), fontWeight = FontWeight.Bold)) {
                    append(dir)
                }
                withStyle(style = SpanStyle(color = Color(theme.foreground).copy(alpha = 0.9f))) {
                    append("$ ")
                }
            }
        } else {
            // Fallback for custom prompt types
            withStyle(style = SpanStyle(color = Color(theme.promptColor), fontWeight = FontWeight.Bold)) {
                append(promptStr)
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TerminalScreen(
    viewModel: TerminalViewModel,
    modifier: Modifier = Modifier
) {
    val theme by viewModel.currentTheme.collectAsStateWithLifecycle()
    val tabs by viewModel.tabs.collectAsStateWithLifecycle()
    val activeTabId by viewModel.activeTabId.collectAsStateWithLifecycle()
    val files by viewModel.allFiles.collectAsState(initial = emptyList())
    val currentDirFiles by viewModel.currentDirFiles.collectAsStateWithLifecycle()
    val cpu by viewModel.cpuUsage.collectAsStateWithLifecycle()
    val ram by viewModel.ramUsage.collectAsStateWithLifecycle()
    val pkgs by viewModel.installedPackages.collectAsStateWithLifecycle()

    var showSidebar by remember { mutableStateOf(true) }
    var activeTab = tabs.firstOrNull { it.id == activeTabId }

    val coroutineScope = rememberCoroutineScope()

    // Root layout matching theme background
    Box(
        modifier = modifier
            .fillMaxSize()
            .background(Color(0xFF0F0F0F)) // Desktop outer space grey
            .windowInsetsPadding(WindowInsets.statusBars)
    ) {
        Column(modifier = Modifier.fillMaxSize()) {
            // 1. Dynamic GNOME Desktop Header Bar
            GnomeTopBar(cpu = cpu, ram = ram, activeThemeName = theme.displayName)

            // GTK Window Container
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
                    .padding(8.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .border(1.dp, Color(theme.selection), RoundedCornerShape(12.dp))
            ) {
                // Interactive GTK Sidebar Panel (File system browser + quick actions)
                AnimatedVisibility(
                    visible = showSidebar,
                    enter = slideInHorizontally(initialOffsetX = { -it }) + fadeIn(),
                    exit = slideOutHorizontally(targetOffsetX = { -it }) + fadeOut()
                ) {
                    GtkSidebar(
                        currentDir = activeTab?.currentDir ?: "/home/debian",
                        files = currentDirFiles,
                        allFiles = files,
                        theme = theme,
                        viewModel = viewModel,
                        onFolderClick = { folder ->
                            activeTab?.let { t ->
                                t.currentDir = folder.path
                                t.lines.add(TerminalLine("cd ${folder.name}", LineType.INPUT, "debian@android:~$ "))
                                viewModel.executeCommand("cd ${folder.path}")
                            }
                        },
                        onFileClick = { file ->
                            activeTab?.let { t ->
                                t.lines.add(TerminalLine("cat ${file.name}", LineType.INPUT, "debian@android:~$ "))
                                t.lines.add(TerminalLine("[Opening file ${file.name} in reader]", LineType.CYAN))
                                file.content.split("\n").forEach {
                                    t.lines.add(TerminalLine(it))
                                }
                            }
                        }
                    )
                }

                // Main Window Panel (Header Bar, Tabs, Terminal Console Workspace)
                Column(
                    modifier = Modifier
                        .fillMaxHeight()
                        .weight(1f)
                        .background(Color(theme.background))
                ) {
                    // 2. GTK Window Header Bar decoration
                    TerminalWindowHeader(
                        activeTab = activeTab,
                        theme = theme,
                        isSidebarVisible = showSidebar,
                        onToggleSidebar = { showSidebar = !showSidebar },
                        onNewTab = { viewModel.spawnTab() },
                        onClose = { activeTab?.let { viewModel.removeTab(it.id) } }
                    )
                    HorizontalDivider(color = Color(theme.headerBackground), thickness = 1.dp)

                    // 3. Tab List Switcher Row
                    if (tabs.size > 1) {
                        TabRowSection(
                            tabs = tabs,
                            activeTabId = activeTabId,
                            theme = theme,
                            onTabSelected = { viewModel.selectTab(it.id) },
                            onTabClosed = { viewModel.removeTab(it) }
                        )
                    }

                    // 4. Custom APT Installing Overlay if active
                    if (viewModel.isAptUpdating) {
                        AptUpdateOverlay(
                            logText = viewModel.aptLogText,
                            progress = viewModel.packageProgress,
                            theme = theme
                        )
                    }

                    // 5. Active workspace viewport according to current mode
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .weight(1f)
                    ) {
                        if (activeTab != null) {
                            when (activeTab!!.activeMode) {
                                TabMode.SHELL -> {
                                    ShellWorkspace(
                                        tab = activeTab!!,
                                        theme = theme,
                                        viewModel = viewModel
                                    )
                                }
                                TabMode.CMTRIX -> {
                                    CMatrixRunner(
                                        theme = theme,
                                        onExit = {
                                            activeTab!!.activeMode = TabMode.SHELL
                                            activeTab!!.name = "bash"
                                            activeTab!!.lines.add(TerminalLine("cmatrix: terminated.", LineType.YELLOW))
                                        }
                                    )
                                }
                                TabMode.SL -> {
                                    SlTrainRunner(
                                        theme = theme,
                                        onExit = {
                                            activeTab!!.activeMode = TabMode.SHELL
                                            activeTab!!.name = "bash"
                                            activeTab!!.lines.add(TerminalLine("sl: locomotive arrived at station.", LineType.YELLOW))
                                        }
                                    )
                                }
                                TabMode.HTOP -> {
                                    HtopMonitor(
                                        theme = theme,
                                        cpuUsage = cpu,
                                        ramUsage = ram,
                                        pkgsCount = pkgs.size,
                                        onKillProcess = { procName ->
                                            activeTab!!.activeMode = TabMode.SHELL
                                            activeTab!!.name = "bash"
                                            activeTab!!.lines.add(TerminalLine("htop: process '$procName' terminated with SIGHUP.", LineType.GREEN))
                                        },
                                        onExit = {
                                            activeTab!!.activeMode = TabMode.SHELL
                                            activeTab!!.name = "bash"
                                        }
                                    )
                                }
                                TabMode.NANO -> {
                                    NanoEditor(
                                        fileName = activeTab!!.nanoFile,
                                        initialContent = activeTab!!.nanoContent,
                                        theme = theme,
                                        onSave = { txt -> viewModel.saveNanoFile(txt) },
                                        onExit = { viewModel.exitNano() }
                                    )
                                }
                                TabMode.PYTHON_REPL -> {
                                    PythonWorkspace(
                                        tab = activeTab!!,
                                        theme = theme,
                                        viewModel = viewModel
                                    )
                                }
                            }
                        } else {
                            // Empty workspace placeholder
                            Box(
                                modifier = Modifier.fillMaxSize(),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = "Click + in window header to open a shell console",
                                    color = Color(theme.foreground).copy(alpha = 0.5f),
                                    fontFamily = FontFamily.Monospace
                                )
                            }
                        }
                    }
                }
            }

            // GNOME System bottom navigation bar safe area pad
            Spacer(modifier = Modifier.windowInsetsPadding(WindowInsets.navigationBars))
        }
    }
}

// 1. GNOME Desktop Styled Header Bar
@Composable
fun GnomeTopBar(cpu: Int, ram: Double, activeThemeName: String) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(Color(0xFF0F0F0F))
            .padding(horizontal = 14.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                text = "Activities",
                color = Color.White,
                fontSize = 12.sp,
                fontWeight = FontWeight.SemiBold,
                fontFamily = FontFamily.SansSerif,
                modifier = Modifier.clickable { /* decorative */ }
            )
            Spacer(modifier = Modifier.width(16.dp))
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .clip(RoundedCornerShape(12.dp))
                    .background(Color(0xFF2D2D2D))
                    .border(1.dp, Color(0xFF3D3D3D), RoundedCornerShape(12.dp))
                    .padding(horizontal = 10.dp, vertical = 3.dp)
            ) {
                Icon(
                    imageVector = Icons.Default.Terminal,
                    contentDescription = "Terminal",
                    tint = Color(0xFFD70A53),
                    modifier = Modifier.size(14.dp)
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text(
                    text = "Terminal (Debian)",
                    color = Color.White.copy(alpha = 0.9f),
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Normal,
                    fontFamily = FontFamily.SansSerif
                )
            }
        }

        // Center Clock
        val calendar = Calendar.getInstance()
        val timeStr = String.format(
            Locale.US,
            "%tb %d, %02d:%02d:%02d",
            calendar,
            calendar.get(Calendar.DAY_OF_MONTH),
            calendar.get(Calendar.HOUR_OF_DAY),
            calendar.get(Calendar.MINUTE),
            calendar.get(Calendar.SECOND)
        )
        Text(
            text = timeStr,
            color = Color.White.copy(alpha = 0.8f),
            fontSize = 12.sp,
            fontWeight = FontWeight.Medium,
            fontFamily = FontFamily.SansSerif,
            modifier = Modifier.align(Alignment.CenterVertically)
        )

        // Right hand system widget drawer
        Row(verticalAlignment = Alignment.CenterVertically) {
            // CPU and memory badges
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .clip(RoundedCornerShape(6.dp))
                    .background(Color(0xFF2D2D2D))
                    .border(1.dp, Color(0xFF3D3D3D), RoundedCornerShape(6.dp))
                    .padding(horizontal = 6.dp, vertical = 2.dp)
            ) {
                Icon(
                    imageVector = Icons.Default.Memory,
                    contentDescription = "Resource load",
                    tint = Color(0xFFA9DC76),
                    modifier = Modifier.size(11.dp)
                )
                Spacer(modifier = Modifier.width(4.dp))
                Text(
                    text = "CPU $cpu% | RAM ${ram}G",
                    color = Color.White.copy(alpha = 0.9f),
                    fontSize = 10.sp,
                    fontFamily = FontFamily.Monospace,
                    fontWeight = FontWeight.Bold
                )
            }
            Spacer(modifier = Modifier.width(10.dp))
            Icon(
                imageVector = Icons.Default.Wifi,
                contentDescription = "WiFi status",
                tint = Color.White.copy(alpha = 0.8f),
                modifier = Modifier.size(14.dp)
            )
            Spacer(modifier = Modifier.width(8.dp))
            Icon(
                imageVector = Icons.Default.BatteryChargingFull,
                contentDescription = "Battery charge",
                tint = Color(0xFFA9DC76),
                modifier = Modifier.size(14.dp)
            )
        }
    }
}

// 2. GTK Sidebar - File Navigator and GTK Theme Swatcher
@Composable
fun GtkSidebar(
    currentDir: String,
    files: List<TerminalFile>,
    allFiles: List<TerminalFile>,
    theme: TerminalTheme,
    viewModel: TerminalViewModel,
    onFolderClick: (TerminalFile) -> Unit,
    onFileClick: (TerminalFile) -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxHeight()
            .width(241.dp)
            .background(Color(theme.sidebarBackground))
    ) {
        Column(
            modifier = Modifier
                .weight(1f)
                .fillMaxHeight()
        ) {
            // Sidebar Title: Nautilus file listing
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        imageVector = Icons.Default.FolderOpen,
                        contentDescription = "Nautilus File Browser",
                        tint = Color(theme.accent),
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = "Filesystem",
                        color = Color(theme.foreground),
                        fontWeight = FontWeight.Bold,
                        fontSize = 14.sp
                    )
                }
                Text(
                    text = "${files.size} items",
                    color = Color(theme.foreground).copy(alpha = 0.5f),
                    fontSize = 11.sp,
                    fontFamily = FontFamily.Monospace
                )
            }

            // Active path badge
            Text(
                text = "PATH: $currentDir",
                color = Color(theme.accent),
                fontSize = 10.sp,
                fontFamily = FontFamily.Monospace,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp)
                    .clip(RoundedCornerShape(4.dp))
                    .background(Color(theme.background).copy(alpha = 0.5f))
                    .padding(6.dp)
            )

            Divider(
                color = Color(theme.headerBackground),
                modifier = Modifier.padding(top = 8.dp)
            )

            // Lists files and folders under current path
            LazyColumn(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth(),
                contentPadding = PaddingValues(top = 4.dp, bottom = 8.dp)
            ) {
                item {
                    // Parents cd back up button
                    if (currentDir != "/") {
                        SidebarFileRow(
                            name = "..",
                            isDir = true,
                            theme = theme,
                            onClick = {
                                val parent = if (currentDir == "/home") "/" else currentDir.substringBeforeLast("/")
                                onFolderClick(TerminalFile(path = parent, name = "..", parentPath = "", content = "", isDir = true))
                            }
                        )
                    }
                }

                if (files.isEmpty()) {
                    item {
                        Text(
                            text = "Folder is empty",
                            color = Color(theme.foreground).copy(alpha = 0.4f),
                            fontSize = 12.sp,
                            fontFamily = FontFamily.Monospace,
                            modifier = Modifier.padding(16.dp),
                            textAlign = TextAlign.Center
                        )
                    }
                } else {
                    items(files) { file ->
                        SidebarFileRow(
                            name = file.name,
                            isDir = file.isDir,
                            theme = theme,
                            onClick = {
                                if (file.isDir) onFolderClick(file) else onFileClick(file)
                            }
                        )
                    }
                }
            }

            Divider(color = Color(theme.headerBackground))

            // Bottom section: Quick GTK Theme Customizer Palette Dock
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(12.dp)
            ) {
                Text(
                    text = "GTK Color Palette",
                    color = Color(theme.foreground).copy(alpha = 0.9f),
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 12.sp,
                    modifier = Modifier.padding(bottom = 6.dp)
                )

                // Dynamic flow grid of mini swatches
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    viewModel.themes.forEach { t ->
                        val isSelected = t.name == theme.name
                        Box(
                            modifier = Modifier
                                .size(34.dp)
                                .clip(RoundedCornerShape(8.dp))
                                .background(Color(t.background))
                                .border(
                                    width = if (isSelected) 2.dp else 1.dp,
                                    color = if (isSelected) Color(theme.accent) else Color(t.headerBackground),
                                    shape = RoundedCornerShape(8.dp)
                                )
                                .clickable { viewModel.selectTheme(t.name) }
                                .padding(2.dp)
                        ) {
                            // Tiny dot with accent marker
                            Box(
                                modifier = Modifier
                                    .size(12.dp)
                                    .align(Alignment.TopStart)
                                    .clip(CircleShape)
                                    .background(Color(t.accent))
                            )
                            Box(
                                modifier = Modifier
                                    .size(8.dp)
                                    .align(Alignment.BottomEnd)
                                    .clip(CircleShape)
                                    .background(Color(t.promptColor))
                            )
                        }
                    }
                }

                Spacer(modifier = Modifier.height(6.dp))
                Text(
                    text = "Selected Theme: ${theme.displayName}",
                    color = Color(theme.accent),
                    fontSize = 11.sp,
                    fontFamily = FontFamily.Monospace,
                    fontWeight = FontWeight.Medium
                )
            }
        }
        VerticalDivider(color = Color(theme.headerBackground), modifier = Modifier.width(1.dp).fillMaxHeight())
    }
}

@Composable
fun SidebarFileRow(
    name: String,
    isDir: Boolean,
    theme: TerminalTheme,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            imageVector = if (isDir) Icons.Default.Folder else Icons.Default.Description,
            contentDescription = null,
            tint = if (isDir) Color(theme.accent) else Color(theme.foreground).copy(alpha = 0.6f),
            modifier = Modifier.size(16.dp)
        )
        Spacer(modifier = Modifier.width(10.dp))
        Text(
            text = name,
            color = if (isDir) Color(theme.foreground) else Color(theme.foreground).copy(alpha = 0.82f),
            fontWeight = if (isDir) FontWeight.Medium else FontWeight.Normal,
            fontSize = 13.sp,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            fontFamily = FontFamily.Monospace
        )
    }
}

// 3. GTK Window Header Decoration Component
@Composable
fun TerminalWindowHeader(
    activeTab: TerminalTab?,
    theme: TerminalTheme,
    isSidebarVisible: Boolean,
    onToggleSidebar: () -> Unit,
    onNewTab: () -> Unit,
    onClose: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(Color(theme.headerBackground))
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        // Left controls: Sidebar toggle & Tab creation
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconButton(
                onClick = onToggleSidebar,
                modifier = Modifier.size(28.dp)
            ) {
                Icon(
                    imageVector = if (isSidebarVisible) Icons.Default.MenuOpen else Icons.Default.Menu,
                    contentDescription = "Toggle Sidebar Panel",
                    tint = Color(theme.foreground).copy(alpha = 0.8f),
                    modifier = Modifier.size(18.dp)
                )
            }
            Spacer(modifier = Modifier.width(6.dp))
            IconButton(
                onClick = onNewTab,
                modifier = Modifier
                    .size(28.dp)
                    .clip(CircleShape)
                    .background(Color(theme.background).copy(alpha = 0.3f))
            ) {
                Icon(
                    imageVector = Icons.Default.Add,
                    contentDescription = "New Terminal Tab",
                    tint = Color(theme.accent),
                    modifier = Modifier.size(16.dp)
                )
            }
        }

        // Window Title
        val directoryName = activeTab?.currentDir?.substringAfterLast("/")?.ifEmpty { "root" } ?: "bash"
        val activeProg = activeTab?.name ?: "bash"
        Text(
            text = "debian@android: $directoryName [$activeProg]",
            color = Color(theme.foreground),
            fontSize = 13.sp,
            fontWeight = FontWeight.Bold,
            fontFamily = FontFamily.Monospace,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )

        // Right side: simulated GTK close circular traffic controls
        Row(verticalAlignment = Alignment.CenterVertically) {
            // Close Window Dot
            Box(
                modifier = Modifier
                    .padding(horizontal = 4.dp)
                    .size(11.dp)
                    .clip(CircleShape)
                    .background(Color(0xFFFF5F56))
                    .clickable(onClick = onClose)
            )
            // Minimize Dot
            Box(
                modifier = Modifier
                    .padding(horizontal = 4.dp)
                    .size(11.dp)
                    .clip(CircleShape)
                    .background(Color(0xFFFFBD2E))
                    .clickable { /* decorative */ }
            )
            // Maximize Dot
            Box(
                modifier = Modifier
                    .padding(horizontal = 4.dp)
                    .size(11.dp)
                    .clip(CircleShape)
                    .background(Color(0xFF27C93F))
                    .clickable { /* decorative */ }
            )
        }
    }
}

// 4. Tab Row switcher bar
@Composable
fun TabRowSection(
    tabs: List<TerminalTab>,
    activeTabId: Int,
    theme: TerminalTheme,
    onTabSelected: (TerminalTab) -> Unit,
    onTabClosed: (Int) -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(Color(theme.headerBackground))
            .horizontalScroll(rememberScrollState())
            .padding(horizontal = 8.dp, vertical = 2.dp)
    ) {
        tabs.forEach { tab ->
            val isActive = tab.id == activeTabId
            Row(
                modifier = Modifier
                    .padding(end = 4.dp)
                    .clip(RoundedCornerShape(topStart = 8.dp, topEnd = 8.dp))
                    .background(if (isActive) Color(theme.background) else Color.Transparent)
                    .clickable { onTabSelected(tab) }
                    .padding(horizontal = 10.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(
                    imageVector = when (tab.activeMode) {
                        TabMode.SHELL -> Icons.Default.Terminal
                        TabMode.CMTRIX -> Icons.Default.Cyclone
                        TabMode.SL -> Icons.Default.Train
                        TabMode.HTOP -> Icons.Default.QueryStats
                        TabMode.NANO -> Icons.Default.Edit
                        TabMode.PYTHON_REPL -> Icons.Default.Calculate
                    },
                    contentDescription = null,
                    tint = if (isActive) Color(theme.accent) else Color(theme.foreground).copy(alpha = 0.5f),
                    modifier = Modifier.size(13.dp)
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text(
                    text = tab.name,
                    color = if (isActive) Color(theme.foreground) else Color(theme.foreground).copy(alpha = 0.5f),
                    fontSize = 11.sp,
                    fontFamily = FontFamily.Monospace,
                    fontWeight = if (isActive) FontWeight.Bold else FontWeight.Normal
                )
                Spacer(modifier = Modifier.width(8.dp))
                Icon(
                    imageVector = Icons.Default.Close,
                    contentDescription = "Close Tab",
                    tint = Color(theme.foreground).copy(alpha = 0.3f),
                    modifier = Modifier
                        .size(12.dp)
                        .clip(CircleShape)
                        .clickable { onTabClosed(tab.id) }
                )
            }
        }
    }
}

// 5. Classic shell workspace (Entries list + Blinking prompt)
@Composable
fun ShellWorkspace(
    tab: TerminalTab,
    theme: TerminalTheme,
    viewModel: TerminalViewModel
) {
    val listState = rememberLazyListState()
    var inputVal by remember { mutableStateOf("") }
    val focusRequester = remember { FocusRequester() }
    val keyboardController = LocalSoftwareKeyboardController.current

    // Keep console scrolled to bottom when new items are added
    LaunchedEffect(tab.lines.size) {
        if (tab.lines.isNotEmpty()) {
            delay(50)
            listState.animateScrollToItem(tab.lines.size - 1)
        }
    }

    // Auto-focus on start
    LaunchedEffect(tab.id) {
        focusRequester.requestFocus()
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 8.dp, vertical = 4.dp)
    ) {
        // Output buffers
        LazyColumn(
            state = listState,
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            items(tab.lines) { line ->
                Row(modifier = Modifier.fillMaxWidth()) {
                    if (line.prompt.isNotEmpty()) {
                        Text(
                            text = stylePrompt(line.prompt, theme),
                            fontFamily = FontFamily.Monospace,
                            fontSize = 12.sp
                        )
                    }
                    Text(
                        text = line.text,
                        color = when (line.type) {
                            LineType.INPUT -> Color(theme.foreground)
                            LineType.OUTPUT -> Color(theme.foreground).copy(alpha = 0.9f)
                            LineType.ERROR -> Color(0xFFEF5350)
                            LineType.GREEN -> Color(0xFFA9DC76)
                            LineType.BLUE -> Color(0xFF3584E4)
                            LineType.MAGENTA -> Color(0xFFBD93F9)
                            LineType.YELLOW -> Color(0xFFFFD866)
                            LineType.CYAN -> Color(0xFF78E2E8)
                        },
                        fontFamily = FontFamily.Monospace,
                        fontSize = 12.sp,
                        fontWeight = if (line.type == LineType.INPUT) FontWeight.Medium else FontWeight.Normal
                    )
                }
            }
        }

        // Bottom prompt input line
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            val displayDir = if (tab.currentDir == "/home/debian") "~" else tab.currentDir
            Text(
                text = stylePrompt("debian@android:$displayDir$ ", theme),
                fontFamily = FontFamily.Monospace,
                fontSize = 12.sp
            )

            BasicTextField(
                value = inputVal,
                onValueChange = { inputVal = it },
                textStyle = TextStyle(
                    color = Color(theme.foreground),
                    fontFamily = FontFamily.Monospace,
                    fontSize = 12.sp
                ),
                cursorBrush = SolidColor(Color(theme.accent)),
                modifier = Modifier
                    .weight(1f)
                    .focusRequester(focusRequester)
                    .testTag("terminal_input"),
                keyboardOptions = KeyboardOptions(
                    imeAction = ImeAction.Done,
                    autoCorrectEnabled = false
                ),
                keyboardActions = KeyboardActions(
                    onDone = {
                        viewModel.executeCommand(inputVal)
                        inputVal = ""
                        focusRequester.requestFocus()
                    }
                )
            )
        }

        // Virtual Accessory Accessories keyboard bar (arrows, helper cmds)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(Color(theme.headerBackground).copy(alpha = 0.4f))
                .padding(vertical = 4.dp),
            horizontalArrangement = Arrangement.SpaceEvenly
        ) {
            val helpers = listOf("help", "neofetch", "ls", "htop", "cmatrix", "sl", "clear")
            helpers.forEach { helper ->
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(4.dp))
                        .background(Color(theme.headerBackground).copy(alpha = 0.8f))
                        .clickable {
                            inputVal = helper
                            viewModel.executeCommand(helper)
                            inputVal = ""
                            focusRequester.requestFocus()
                        }
                        .padding(horizontal = 8.dp, vertical = 6.dp)
                ) {
                    Text(
                        text = helper,
                        color = Color(theme.accent),
                        fontSize = 10.sp,
                        fontFamily = FontFamily.Monospace,
                        fontWeight = FontWeight.Bold
                    )
                }
            }
        }
    }
}

// 6. Python REPL Workspace
@Composable
fun PythonWorkspace(
    tab: TerminalTab,
    theme: TerminalTheme,
    viewModel: TerminalViewModel
) {
    val listState = rememberLazyListState()
    var inputVal by remember { mutableStateOf("") }
    val focusRequester = remember { FocusRequester() }

    LaunchedEffect(tab.lines.size) {
        if (tab.lines.isNotEmpty()) {
            delay(50)
            listState.animateScrollToItem(tab.lines.size - 1)
        }
    }

    LaunchedEffect(Unit) {
        focusRequester.requestFocus()
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 8.dp, vertical = 4.dp)
    ) {
        LazyColumn(
            state = listState,
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            items(tab.lines) { line ->
                Row(modifier = Modifier.fillMaxWidth()) {
                    if (line.prompt.isNotEmpty()) {
                        Text(
                            text = line.prompt,
                            color = Color(theme.promptColor),
                            fontFamily = FontFamily.Monospace,
                            fontSize = 12.sp
                        )
                    }
                    Text(
                        text = line.text,
                        color = when (line.type) {
                            LineType.INPUT -> Color(theme.foreground)
                            LineType.OUTPUT -> Color(theme.foreground).copy(alpha = 0.9f)
                            LineType.ERROR -> Color(0xFFEF5350)
                            LineType.GREEN -> Color(0xFFA9DC76)
                            LineType.BLUE -> Color(0xFF3584E4)
                            else -> Color(theme.foreground)
                        },
                        fontFamily = FontFamily.Monospace,
                        fontSize = 12.sp
                    )
                }
            }
        }

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = ">>> ",
                color = Color(theme.accent),
                fontFamily = FontFamily.Monospace,
                fontSize = 12.sp,
                fontWeight = FontWeight.Bold
            )

            BasicTextField(
                value = inputVal,
                onValueChange = { inputVal = it },
                textStyle = TextStyle(
                    color = Color(theme.foreground),
                    fontFamily = FontFamily.Monospace,
                    fontSize = 12.sp
                ),
                cursorBrush = SolidColor(Color(theme.accent)),
                modifier = Modifier
                    .weight(1f)
                    .focusRequester(focusRequester),
                keyboardOptions = KeyboardOptions(
                    imeAction = ImeAction.Done,
                    autoCorrectEnabled = false
                ),
                keyboardActions = KeyboardActions(
                    onDone = {
                        viewModel.executePythonLine(inputVal)
                        inputVal = ""
                        focusRequester.requestFocus()
                    }
                )
            )
        }

        // Quick Math accessory keyboard buttons
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(Color(theme.headerBackground).copy(alpha = 0.5f))
                .padding(vertical = 4.dp),
            horizontalArrangement = Arrangement.SpaceEvenly
        ) {
            val helpers = listOf("x = 5", "y = 10", "x + y", "x * y", "exit()")
            helpers.forEach { helper ->
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(4.dp))
                        .background(Color(theme.headerBackground).copy(alpha = 0.8f))
                        .clickable {
                            if (helper == "exit()") {
                                viewModel.executePythonLine("exit()")
                            } else {
                                inputVal = helper
                            }
                        }
                        .padding(horizontal = 8.dp, vertical = 6.dp)
                ) {
                    Text(
                        text = helper,
                        color = Color(theme.accent),
                        fontSize = 10.sp,
                        fontFamily = FontFamily.Monospace,
                        fontWeight = FontWeight.Bold
                    )
                }
            }
        }
    }
}

// 7. APT Installing Progress Bar logger Overlay
@Composable
fun AptUpdateOverlay(
    logText: String,
    progress: Float,
    theme: TerminalTheme
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .height(200.dp)
            .background(Color(theme.background))
    ) {
        Column(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .padding(12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "APT-GET DEBIAN PACKAGE MANAGER",
                    color = Color(theme.accent),
                    fontWeight = FontWeight.Bold,
                    fontSize = 11.sp,
                    fontFamily = FontFamily.Monospace
                )
                CircularProgressIndicator(
                    modifier = Modifier.size(16.dp),
                    color = Color(theme.accent),
                    strokeWidth = 2.dp
                )
            }

            Spacer(modifier = Modifier.height(8.dp))

            // Progress Bar
            LinearProgressIndicator(
                progress = { progress },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(6.dp)
                    .clip(RoundedCornerShape(3.dp)),
                color = Color(theme.accent),
                trackColor = Color(theme.headerBackground),
            )

            Spacer(modifier = Modifier.height(10.dp))

            // Scrolling fetch logs
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .background(Color(theme.headerBackground).copy(alpha = 0.3f))
                    .padding(8.dp)
                    .verticalScroll(rememberScrollState())
            ) {
                Text(
                    text = logText,
                    color = Color(theme.foreground).copy(alpha = 0.85f),
                    fontFamily = FontFamily.Monospace,
                    fontSize = 11.sp
                )
            }
        }
        HorizontalDivider(color = Color(theme.accent), thickness = 1.dp)
    }
}

// 8. CMatrix - Cascading Matrix green rainfall
@Composable
fun CMatrixRunner(
    theme: TerminalTheme,
    onExit: () -> Unit
) {
    var tick by remember { mutableStateOf(0) }
    
    // Core animation tick loop
    LaunchedEffect(Unit) {
        while (true) {
            delay(100)
            tick++
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black)
    ) {
        val chars = remember { "ｱｲｳｴｵｶｷｸｹｺｻｼｽｾｿﾀﾁﾂﾃﾄﾅﾆﾇﾈﾉﾊﾋﾌﾍﾎﾏﾐﾑﾒﾓﾔﾕﾖﾗﾘﾙﾚﾛﾜﾝ1234567890QWERTYUIOPASDFGHJKLZXCVBNM" }
        val streamCount = 35
        val streams = remember {
            List(streamCount) {
                val speed = (2..5).random()
                val charList = List(20) { chars.random().toString() }
                var yOffset = (-50..0).random() * 20f
                object {
                    val x = (10..40).random() * 30f
                    var y = yOffset
                    val sp = speed
                    val ch = charList
                }
            }
        }

        Canvas(modifier = Modifier.fillMaxSize()) {
            streams.forEach { stream ->
                stream.y += stream.sp * 6
                if (stream.y > size.height + 100) {
                    stream.y = -200f
                }
                
                // Draw trailing character streams
                for (i in stream.ch.indices) {
                    val charY = stream.y - (i * 22)
                    if (charY > 0 && charY < size.height) {
                        val isLead = i == 0
                        val rawColor = if (isLead) Color(0xFFEEFFFA) else Color(0xFF00FF41).copy(alpha = 1f - (i * 0.05f).coerceIn(0f, 1f))
                        
                        // We use DrawContext native canvas to draw text symbols
                        drawContext.canvas.nativeCanvas.drawText(
                            stream.ch[i],
                            stream.x,
                            charY,
                            android.graphics.Paint().apply {
                                color = rawColor.value.toInt()
                                textSize = 32f
                                typeface = android.graphics.Typeface.MONOSPACE
                                isFakeBoldText = isLead
                            }
                        )
                    }
                }
            }
        }

        // Overlay floating header info
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(12.dp)
                .background(Color.Black.copy(alpha = 0.7f))
                .padding(8.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "CMATRIX ACTIVE (Neon core rain)",
                color = Color(0xFF00FF41),
                fontWeight = FontWeight.Bold,
                fontSize = 11.sp,
                fontFamily = FontFamily.Monospace
            )
            Button(
                onClick = onExit,
                colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF00FF41), contentColor = Color.Black),
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 2.dp),
                shape = RoundedCornerShape(4.dp)
            ) {
                Text("Exit Stream [X]", fontSize = 10.sp, fontWeight = FontWeight.Black)
            }
        }
    }
}

// 9. SL - Chugging Steam Locomotive Train Animation
@Composable
fun SlTrainRunner(
    theme: TerminalTheme,
    onExit: () -> Unit
) {
    var trainX by remember { mutableStateOf(1000f) }

    // Animate train from right to left
    LaunchedEffect(Unit) {
        while (trainX > -900f) {
            delay(16)
            trainX -= 7f
        }
        onExit()
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black)
    ) {
        val trainAscii = """
      ====        _||___________   
  _D _|  `_  === |debian-release|   
 (   _ _ _ _|_   [_ _ _ _ _ _ _ ]  
 /-/-\_/-|-\_|-/-\_/-|-\_/-|-\_| 
  O-O   O-O     O-O   O-O   O-O    
        """

        Box(
            modifier = Modifier
                .align(Alignment.CenterStart)
                .offset(x = (trainX / 2).dp)
        ) {
            Column {
                // Smoke puff puffs
                Text(
                    text = "      (  ) ( )  (  )\n       ) ( ) (  ) (\n",
                    style = TextStyle(
                        fontFamily = FontFamily.Monospace,
                        color = Color.White.copy(alpha = 0.5f),
                        fontSize = 12.sp,
                        lineHeight = 14.sp
                    )
                )
                Text(
                    text = trainAscii,
                    style = TextStyle(
                        fontFamily = FontFamily.Monospace,
                        color = Color(0xFFD70A53),
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Bold,
                        lineHeight = 15.sp
                    )
                )
            }
        }

        // Action info Overlay header
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(12.dp)
                .background(Color.Black.copy(alpha = 0.8f))
                .padding(8.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "STEAM LOCOMOTIVE CHUGGING (sl: $trainX)",
                color = Color.White,
                fontWeight = FontWeight.Bold,
                fontSize = 10.sp,
                fontFamily = FontFamily.Monospace
            )
            Button(
                onClick = onExit,
                colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFE55D50)),
                contentPadding = PaddingValues(horizontal = 8.dp),
                shape = RoundedCornerShape(4.dp)
            ) {
                Text("Skip Train [Esc]", fontSize = 9.sp, fontWeight = FontWeight.Bold)
            }
        }
    }
}

// 10. HTOP Monitor Panel - Waves + Core diagnostics tables
@Composable
fun HtopMonitor(
    theme: TerminalTheme,
    cpuUsage: Int,
    ramUsage: Double,
    pkgsCount: Int,
    onKillProcess: (String) -> Unit,
    onExit: () -> Unit
) {
    var waveformList = remember { mutableStateListOf<Float>() }

    // Live update waves
    LaunchedEffect(cpuUsage) {
        waveformList.add(cpuUsage / 100f)
        if (waveformList.size > 40) {
            waveformList.removeAt(0)
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0xFF101216))
            .padding(12.dp)
            .verticalScroll(rememberScrollState())
    ) {
        // Core GTK Header Panel info
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    imageVector = Icons.Default.QueryStats,
                    contentDescription = null,
                    tint = Color(0xFFA9DC76),
                    modifier = Modifier.size(18.dp)
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text(
                    text = "HTOP - System Diagnostics",
                    color = Color.White,
                    fontWeight = FontWeight.Bold,
                    fontSize = 14.sp,
                    fontFamily = FontFamily.Monospace
                )
            }
            Button(
                onClick = onExit,
                colors = ButtonDefaults.buttonColors(containerColor = Color(theme.headerBackground), contentColor = Color.White),
                shape = RoundedCornerShape(4.dp),
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 2.dp)
            ) {
                Text("Quit [F10]", fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
            }
        }

        Spacer(modifier = Modifier.height(12.dp))

        // Progress Load bars
        Row(modifier = Modifier.fillMaxWidth()) {
            // CPU Progress bar
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "CPU Load [ $cpuUsage% ]",
                    color = Color(0xFFA9DC76),
                    fontSize = 11.sp,
                    fontFamily = FontFamily.Monospace,
                    fontWeight = FontWeight.Bold
                )
                Spacer(modifier = Modifier.height(4.dp))
                LinearProgressIndicator(
                    progress = { cpuUsage / 100f },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(8.dp)
                        .clip(RoundedCornerShape(4.dp)),
                    color = Color(0xFFA9DC76),
                    trackColor = Color(0xFF262933)
                )
            }

            Spacer(modifier = Modifier.width(16.dp))

            // RAM Progress bar
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "RAM Usage [ $ramUsage GB / 6.0 GB ]",
                    color = Color(0xFF61AFEF),
                    fontSize = 11.sp,
                    fontFamily = FontFamily.Monospace,
                    fontWeight = FontWeight.Bold
                )
                Spacer(modifier = Modifier.height(4.dp))
                LinearProgressIndicator(
                    progress = { (ramUsage / 6.0).toFloat() },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(8.dp)
                        .clip(RoundedCornerShape(4.dp)),
                    color = Color(0xFF61AFEF),
                    trackColor = Color(0xFF262933)
                )
            }
        }

        Spacer(modifier = Modifier.height(14.dp))

        // Real-Time CPU Load waveform canvas drawing
        Text(
            text = "CPU Utilization Waveform History:",
            color = Color.White.copy(alpha = 0.7f),
            fontSize = 11.sp,
            fontFamily = FontFamily.Monospace,
            modifier = Modifier.padding(bottom = 6.dp)
        )

        Canvas(
            modifier = Modifier
                .fillMaxWidth()
                .height(80.dp)
                .background(Color(0xFF1E222A))
                .border(1.dp, Color(theme.headerBackground))
        ) {
            val cellWidth = size.width / 40f
            val path = Path()
            waveformList.forEachIndexed { i, load ->
                val x = i * cellWidth
                val y = size.height - (load * size.height)
                if (i == 0) {
                    path.moveTo(x, y)
                } else {
                    path.lineTo(x, y)
                }
            }
            drawPath(
                path = path,
                color = Color(0xFFA9DC76),
                style = Stroke(width = 3f)
            )
        }

        Spacer(modifier = Modifier.height(14.dp))

        // Active processes details table
        Text(
            text = "Simulated Threads details (PID Table):",
            color = Color.White.copy(alpha = 0.7f),
            fontSize = 11.sp,
            fontFamily = FontFamily.Monospace,
            modifier = Modifier.padding(bottom = 6.dp)
        )

        val processes = remember {
            listOf(
                Quadruple("1041", "debian", "3.2%", "bash"),
                Quadruple("1053", "debian", "28.1%", "cmatrix rain"),
                Quadruple("1059", "debian", "14.0%", "nano source.py"),
                Quadruple("1062", "debian", "5.1%", "python3 repl"),
                Quadruple("2032", "root", "0.2%", "sshd listening")
            )
        }

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .background(Color(0xFF16181D))
                .border(1.dp, Color(theme.headerBackground))
        ) {
            // Header Row
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(Color(theme.headerBackground))
                    .padding(8.dp)
            ) {
                Text("PID", color = Color.White, fontSize = 11.sp, fontFamily = FontFamily.Monospace, modifier = Modifier.weight(1f))
                Text("USER", color = Color.White, fontSize = 11.sp, fontFamily = FontFamily.Monospace, modifier = Modifier.weight(1.5f))
                Text("CPU%", color = Color.White, fontSize = 11.sp, fontFamily = FontFamily.Monospace, modifier = Modifier.weight(1.5f))
                Text("COMMAND", color = Color.White, fontSize = 11.sp, fontFamily = FontFamily.Monospace, modifier = Modifier.weight(3f))
                Text("ACTION", color = Color.White, fontSize = 11.sp, fontFamily = FontFamily.Monospace, modifier = Modifier.weight(2f))
            }

            processes.forEach { proc ->
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 8.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(proc.first, color = Color.White.copy(alpha = 0.8f), fontSize = 11.sp, fontFamily = FontFamily.Monospace, modifier = Modifier.weight(1f))
                    Text(proc.second, color = Color(0xFFFFD866), fontSize = 11.sp, fontFamily = FontFamily.Monospace, modifier = Modifier.weight(1.5f))
                    Text(proc.third, color = Color(0xFFA9DC76), fontSize = 11.sp, fontFamily = FontFamily.Monospace, modifier = Modifier.weight(1.5f))
                    Text(proc.fourth, color = Color(0xFF61AFEF), fontSize = 11.sp, fontFamily = FontFamily.Monospace, modifier = Modifier.weight(3f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Box(
                        modifier = Modifier
                            .weight(2f)
                            .clip(RoundedCornerShape(4.dp))
                            .background(Color(0xFFE55D50).copy(alpha = 0.15f))
                            .border(1.dp, Color(0xFFE55D50), RoundedCornerShape(4.dp))
                            .clickable { onKillProcess(proc.fourth) }
                            .padding(vertical = 2.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text("KILL", color = Color(0xFFE55D50), fontSize = 9.sp, fontWeight = FontWeight.Bold, fontFamily = FontFamily.Monospace)
                    }
                }
            }
        }
    }
}

data class Quadruple<A, B, C, D>(val first: A, val second: B, val third: C, val fourth: D)

// 11. Nano Editor Interface
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun NanoEditor(
    fileName: String,
    initialContent: String,
    theme: TerminalTheme,
    onSave: (String) -> Unit,
    onExit: () -> Unit
) {
    var editorText by remember { mutableStateOf(initialContent) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0xFF1E1E1E))
    ) {
        // Nano Top Descriptor bar
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(Color.White)
                .padding(horizontal = 12.dp, vertical = 4.dp),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                text = "GNU nano 7.2",
                color = Color.Black,
                fontWeight = FontWeight.Bold,
                fontSize = 11.sp,
                fontFamily = FontFamily.Monospace
            )
            Text(
                text = fileName.ifEmpty { "New Document Buffer" },
                color = Color.Black,
                fontWeight = FontWeight.Bold,
                fontSize = 11.sp,
                fontFamily = FontFamily.Monospace
            )
            Text(
                text = "Modified",
                color = if (editorText != initialContent) Color(0xFFD70A53) else Color.Transparent,
                fontWeight = FontWeight.Bold,
                fontSize = 11.sp,
                fontFamily = FontFamily.Monospace
            )
        }

        // Multiline text fields input document canvas
        TextField(
            value = editorText,
            onValueChange = { editorText = it },
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f)
                .testTag("nano_text_editor"),
            textStyle = TextStyle(
                color = Color(0xFFE0E0E0),
                fontFamily = FontFamily.Monospace,
                fontSize = 13.sp,
                lineHeight = 18.sp
            ),
            colors = TextFieldDefaults.colors(
                focusedContainerColor = Color(0xFF161616),
                unfocusedContainerColor = Color(0xFF161616),
                focusedIndicatorColor = Color.Transparent,
                unfocusedIndicatorColor = Color.Transparent
            ),
            placeholder = {
                Text(
                    text = "Start typing programming logic or system setup text strings here...",
                    color = Color.White.copy(alpha = 0.2f),
                    fontFamily = FontFamily.Monospace,
                    fontSize = 13.sp
                )
            }
        )

        // Bottom hotkey visual buttons
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(Color.Black)
                .padding(8.dp),
            horizontalArrangement = Arrangement.SpaceEvenly
        ) {
            Button(
                onClick = { onSave(editorText) },
                colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF38C053), contentColor = Color.White),
                shape = RoundedCornerShape(4.dp),
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 4.dp)
            ) {
                Text("WriteOut (^O)", fontSize = 11.sp, fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Bold)
            }

            Button(
                onClick = onExit,
                colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFE55D50), contentColor = Color.White),
                shape = RoundedCornerShape(4.dp),
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 4.dp)
            ) {
                Text("Exit Editor (^X)", fontSize = 11.sp, fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Bold)
            }
        }
    }
}
