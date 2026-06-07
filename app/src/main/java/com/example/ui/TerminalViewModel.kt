package com.example.ui

import android.app.Application
import androidx.compose.runtime.mutableStateListOf
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import androidx.room.Room
import com.example.data.TerminalDatabase
import com.example.data.TerminalFile
import com.example.data.TerminalRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.BufferedReader
import java.io.InputStreamReader
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

enum class LineType {
    INPUT, OUTPUT, ERROR, GREEN, BLUE, MAGENTA, YELLOW, CYAN
}

data class TerminalLine(
    val text: String,
    val type: LineType = LineType.OUTPUT,
    val prompt: String = ""
)

enum class TabMode {
    SHELL, CMTRIX, SL, HTOP, NANO, PYTHON_REPL
}

data class TerminalTab(
    val id: Int,
    var name: String = "bash",
    val lines: MutableList<TerminalLine> = mutableStateListOf(),
    var currentDir: String = "/home/debian",
    var activeMode: TabMode = TabMode.SHELL,
    var nanoFile: String = "",       // Currently editing file
    var nanoContent: String = "",    // Editor buffer
    var pythonVariables: MutableMap<String, Double> = mutableMapOf()
)

data class TerminalTheme(
    val name: String,
    val displayName: String,
    val background: Long,
    val foreground: Long,
    val accent: Long,
    val promptColor: Long,
    val headerBackground: Long,
    val sidebarBackground: Long,
    val selection: Long
)

class TerminalViewModel(application: Application) : AndroidViewModel(application) {

    private val database: TerminalDatabase by lazy {
        Room.databaseBuilder(
            application,
            TerminalDatabase::class.java,
            "debian_terminal_db"
        ).build()
    }

    private val repository: TerminalRepository by lazy {
        TerminalRepository(database.terminalDao)
    }

    // Shared preset themes
    val themes = listOf(
        TerminalTheme("elegant_dark", "Elegant Dark", 0xFF121212, 0xFFE0E0E0, 0xFFD70A53, 0xFF7AA2F7, 0xFF2D2D2D, 0xFF141414, 0xFF3D3D3D),
        TerminalTheme("debian_salsa", "Debian Salsa", 0xFF0D0D11, 0xFFEBEBEB, 0xFFD70A53, 0xFF3584E4, 0xFF1C1D24, 0xFF14151B, 0xFFD70A53),
        TerminalTheme("dracula", "Dracula Vamp", 0xFF282A36, 0xFFF8F8F2, 0xFFBD93F9, 0xFF50FA7B, 0xFF1E1F29, 0xFF1A1B24, 0xFF44475A),
        TerminalTheme("monokai", "Monokai Pro", 0xFF2D2A2E, 0xFFFCFCFA, 0xFFFFD866, 0xFFA9DC76, 0xFF221F22, 0xFF1C1A1C, 0xFF403E41),
        TerminalTheme("one_dark", "One Dark Elite", 0xFF1E1E24, 0xFFABB2BF, 0xFF61AFEF, 0xFF98C379, 0xFF16181D, 0xFF111317, 0xFF3E4452),
        TerminalTheme("retro_amber", "Retro Amber", 0xFF120C04, 0xFFFFA200, 0xFFFFA200, 0xFFFFCC00, 0xFF211507, 0xFF1B0F04, 0xFF402500),
        TerminalTheme("classic_green", "Matrix Shell", 0xFF050505, 0xFF00FF41, 0xFF008F11, 0xFF00FF66, 0xFF0D0D0D, 0xFF080808, 0xFF0B2B0B),
        TerminalTheme("orchis_frost", "Orchis Frost", 0xFF232831, 0xFFECEFF4, 0xFF88C0D0, 0xFF8FBCBB, 0xFF1A1F27, 0xFF141820, 0xFF3B4252),
        TerminalTheme("adwaita", "Adwaita Core", 0xFF242424, 0xFFD6D6D6, 0xFF3584E4, 0xFF57E389, 0xFF303030, 0xFF1E1E1E, 0xFF1C51B0)
    )

    // Core application states
    private val _currentTheme = MutableStateFlow(themes[0])
    val currentTheme: StateFlow<TerminalTheme> = _currentTheme.asStateFlow()

    private val _tabs = MutableStateFlow<List<TerminalTab>>(emptyList())
    val tabs: StateFlow<List<TerminalTab>> = _tabs.asStateFlow()

    private val _activeTabId = MutableStateFlow(1)
    val activeTabId: StateFlow<Int> = _activeTabId.asStateFlow()

    // File hierarchy
    val allFiles = repository.allFiles

    private val _currentDirFiles = MutableStateFlow<List<TerminalFile>>(emptyList())
    val currentDirFiles: StateFlow<List<TerminalFile>> = _currentDirFiles.asStateFlow()

    // Installed Packages
    private val _installedPackages = MutableStateFlow<Set<String>>(
        setOf("neofetch", "help", "clear", "history", "theme") // Base components
    )
    val installedPackages: StateFlow<Set<String>> = _installedPackages.asStateFlow()

    // Command History list
    val commandHistory = repository.commandHistory

    // System Monitor properties (mock GTK process monitor info)
    private val _cpuUsage = MutableStateFlow(12)
    val cpuUsage: StateFlow<Int> = _cpuUsage.asStateFlow()

    private val _ramUsage = MutableStateFlow(2.4) // in GB
    val ramUsage: StateFlow<Double> = _ramUsage.asStateFlow()

    // Status state
    var isAptUpdating = false
    var packageProgress = 0.0f
    var aptLogText = ""

    init {
        // Run database initialization
        viewModelScope.launch {
            initFileSystem()
            loadSavedSettings()
            spawnTab() // Open first tab
            startResourceMonitoring()
        }
    }

    private suspend fun loadSavedSettings() {
        val themeName = withContext(Dispatchers.IO) { repository.getSetting("theme_name") } ?: "elegant_dark"
        val matchedTheme = themes.firstOrNull { it.name == themeName }
        if (matchedTheme != null) {
            _currentTheme.value = matchedTheme
        }

        val pkgs = withContext(Dispatchers.IO) { repository.getSetting("installed_packages") }
        if (pkgs != null) {
            val pkgSet = pkgs.split(",").filter { it.isNotEmpty() }.toSet()
            _installedPackages.value = _installedPackages.value + pkgSet
        } else {
            // Default packages installed
            _installedPackages.value = _installedPackages.value + setOf("nano", "cmatrix", "htop", "fortune", "cowsay")
        }
    }

    private fun startResourceMonitoring() {
        viewModelScope.launch(Dispatchers.Default) {
            while (true) {
                kotlinx.coroutines.delay(2000)
                _cpuUsage.value = (5..35).random()
                _ramUsage.value = String.format(Locale.US, "%.1f", (1.8 + (0..12).random() * 0.1)).toDouble()
            }
        }
    }

    private suspend fun initFileSystem() {
        // Check if welcome file exists in db
        val count = repository.allFiles.first().size
        if (count == 0) {
            withContext(Dispatchers.IO) {
                // Seed base folders
                val folders = listOf(
                    "/",
                    "/home",
                    "/home/debian",
                    "/home/debian/secret_vault",
                    "/etc",
                    "/var",
                    "/bin"
                )
                folders.forEach { folderPath ->
                    val name = if (folderPath == "/") "root" else folderPath.substringAfterLast("/")
                    val parent = if (folderPath == "/") "" else if (folderPath.substringBeforeLast("/") == "") "/" else folderPath.substringBeforeLast("/")
                    repository.insertFile(
                        TerminalFile(folderPath, name, parent, "", true)
                    )
                }

                // Seed initial files
                val welcomeText = """
                    =============== WELCOME TO DEBIAN LINUX ===============
                    
                    This is a highly polished, elegant Debian Terminal emulator
                    simulated entirely in Kotlin and Jetpack Compose.
                    
                    It delivers a high-fidelity GNU/Linux shell experience
                    wrapped in a custom-designed GTK-style visual frame!
                    
                    🚀 REVEAL THE MAGIC:
                    Try typing these interactive commands:
                      neofetch     - Show beautiful Debian system stats.
                      theme        - Check list of gorgeous GTK terminal layouts.
                      htop         - View animated system utilization graphs.
                      cmatrix      - Run full-screen cascading terminal digital rain.
                      sl           - Run the nostalgic locomotive train animation.
                      nano <file>  - Create and edit persistent text files!
                      python       - Open an interactive Python math REPL prompt.
                      cowsay <text>- Run talking cowsay dialog.
                      fortune      - Display developer quotes (try pipes like 'fortune | cowsay'!).
                    
                    💾 PERSISTENT FILESYSTEM:
                    Standard shell utilities like 'ls', 'cd', 'mkdir', 'touch', 
                    'rm', 'cat', and file redirection ('echo text > file.txt') 
                    work perfectly and save directly to SQLite.
                    
                    You can also run local Android systems by prefixing:
                      shell <cmd>  - (e.g. 'shell uname -a' or 'shell id')
                    
                    Enjoy your secure, stylized terminal hacking workbench!
                    =======================================================
                """.trimIndent()

                repository.insertFile(
                    TerminalFile("/home/debian/welcome.txt", "welcome.txt", "/home/debian", welcomeText, false)
                )

                repository.insertFile(
                    TerminalFile(
                        "/home/debian/secret_vault/easter_egg.txt",
                        "easter_egg.txt",
                        "/home/debian/secret_vault",
                        "CONGRATULATIONS! You found the hidden Debian secrets terminal. Write 'sl' for a dynamic train ride! 🚂",
                        false
                    )
                )

                repository.insertFile(
                    TerminalFile(
                        "/etc/motd",
                        "motd",
                        "/etc",
                        "Debian GNU/Linux 12 (bookworm) - AI Studio Edition.\nSecure, Robust, elegant.",
                        false
                    )
                )
            }
        }
        updateCurrentDirFiles()
    }

    private suspend fun updateCurrentDirFiles() {
        val tab = getActiveTab() ?: return
        val currentDir = tab.currentDir
        val filesFlow = repository.getFilesByParent(currentDir)
        viewModelScope.launch {
            filesFlow.collect { files ->
                _currentDirFiles.value = files
            }
        }
    }

    // Tab Management
    fun spawnTab() {
        val currentList = _tabs.value.toMutableList()
        val nextId = (currentList.maxOfOrNull { it.id } ?: 0) + 1
        val newTab = TerminalTab(id = nextId)
        newTab.lines.addAll(listOf(
            TerminalLine("Debian GNU/Linux 12 (bookworm) for arm64 built on " + getFormattedDate(), LineType.CYAN),
            TerminalLine("Type 'help' to review simulated commands or 'neofetch' for system info.", LineType.YELLOW),
            TerminalLine("")
        ))
        currentList.add(newTab)
        _tabs.value = currentList
        _activeTabId.value = nextId
        viewModelScope.launch {
            updateCurrentDirFiles()
        }
    }

    fun removeTab(id: Int) {
        val currentList = _tabs.value.toMutableList()
        if (currentList.size <= 1) return // Keep at least one
        val matchedIndex = currentList.indexOfFirst { it.id == id }
        if (matchedIndex != -1) {
            currentList.removeAt(matchedIndex)
            _tabs.value = currentList
            if (_activeTabId.value == id) {
                _activeTabId.value = currentList.last().id
            }
        }
        viewModelScope.launch {
            updateCurrentDirFiles()
        }
    }

    fun selectTab(id: Int) {
        _activeTabId.value = id
        viewModelScope.launch {
            updateCurrentDirFiles()
        }
    }

    fun getActiveTab(): TerminalTab? {
        return _tabs.value.firstOrNull { it.id == _activeTabId.value }
    }

    fun selectTheme(themeName: String) {
        val matchedTheme = themes.firstOrNull { it.name == themeName }
        if (matchedTheme != null) {
            _currentTheme.value = matchedTheme
            viewModelScope.launch {
                withContext(Dispatchers.IO) { repository.saveSetting("theme_name", themeName) }
            }
            getActiveTab()?.lines?.add(TerminalLine("Visual Theme changed to [${matchedTheme.displayName}] successfully.", LineType.GREEN))
        }
    }

    fun getFormattedDate(): String {
        val sdf = SimpleDateFormat("EEE MMM d HH:mm:ss yyyy", Locale.US)
        return sdf.format(Date())
    }

    // Execution Core Parser
    fun executeCommand(rawInput: String) {
        val tab = getActiveTab() ?: return
        val trimmed = rawInput.trim()
        if (trimmed.isEmpty()) {
            tab.lines.add(TerminalLine("", LineType.INPUT, getPrompt()))
            return
        }

        // Add to persistent terminal command history
        viewModelScope.launch {
            withContext(Dispatchers.IO) { repository.addHistory(trimmed) }
        }

        // Add command echo with custom prompt design
        tab.lines.add(TerminalLine(trimmed, LineType.INPUT, getPrompt()))

        // Parsing Command with pipes/arguments
        val parts = parseCommandLine(trimmed)
        if (parts.isEmpty()) return

        val primaryCmd = parts[0]
        val args = parts.drop(1)

        // Handle pipe checks e.g. "fortune | cowsay"
        if (parts.contains("|")) {
            handlePipedCommand(parts, tab)
            return
        }

        // File redirections support like "echo hello > file.txt" or "echo add >> file.txt"
        if (parts.contains(">") || parts.contains(">>")) {
            handleRedirectionCommand(parts, tab)
            return
        }

        when (primaryCmd) {
            "help" -> {
                tab.lines.addAll(listOf(
                    TerminalLine("Debian Elegant Simulated Shell Command Center:", LineType.GREEN),
                    TerminalLine("  ls                 - List directory contents (Colorized views)"),
                    TerminalLine("  cd [path]          - Change working directories"),
                    TerminalLine("  pwd                - Print working path"),
                    TerminalLine("  cat [file]         - View file content"),
                    TerminalLine("  mkdir [name]       - Create subdirectories"),
                    TerminalLine("  touch [name]       - Create empty document"),
                    TerminalLine("  rm [name]          - Remove directory or file"),
                    TerminalLine("  echo [text]        - Echo string text"),
                    TerminalLine("  neofetch           - Display beautiful Debian OS parameters"),
                    TerminalLine("  theme              - List and switch window GTK color patterns"),
                    TerminalLine("  apt update         - Sync package repositories"),
                    TerminalLine("  apt install [pkg]  - Install cool system programs: cmatrix, htop, sl, nano, python, cowsay, fortune"),
                    TerminalLine("  htop               - Load animated GTK system resource stats"),
                    TerminalLine("  cmatrix            - Load neon cascading green digital code rain"),
                    TerminalLine("  sl                 - Run the nostalgic steam locomotive train"),
                    TerminalLine("  nano [file]        - Run fullscreen interactive documentation editor"),
                    TerminalLine("  python             - Trigger local interactive python terminal"),
                    TerminalLine("  cowsay [msg]       - Show talking developer cow diagram"),
                    TerminalLine("  fortune            - Display daily fortune summary"),
                    TerminalLine("  history            - Display previous lines executed"),
                    TerminalLine("  clear              - Wipe prompt lines cleanly"),
                    TerminalLine("  shell [cmd]        - Execute native Android command (e.g., shell uname -a)"),
                ))
            }
            "clear" -> {
                tab.lines.clear()
            }
            "pwd" -> {
                tab.lines.add(TerminalLine(tab.currentDir))
            }
            "ls", "dir" -> {
                viewModelScope.launch {
                    val files = repository.getFilesByParent(tab.currentDir).first()
                    if (files.isEmpty()) {
                        tab.lines.add(TerminalLine("total 0"))
                    } else {
                        tab.lines.add(TerminalLine("total ${files.size}"))
                        files.forEach { file ->
                            val formatter = SimpleDateFormat("MMM dd HH:mm", Locale.US)
                            val dateStr = formatter.format(Date(file.updatedAt))
                            val prefix = if (file.isDir) "drwxr-xr-x 2 debian debian 4096" else "-rw-r--r-- 1 debian debian ${file.content.length}"
                            val coloredText = file.name
                            val lineType = if (file.isDir) LineType.BLUE else LineType.OUTPUT
                            tab.lines.add(TerminalLine("$prefix $dateStr $coloredText", lineType))
                        }
                    }
                }
            }
            "cd" -> {
                val path = args.firstOrNull() ?: "/home/debian"
                viewModelScope.launch {
                    val targetPath = resolvePath(tab.currentDir, path)
                    val matched = withContext(Dispatchers.IO) { repository.getFileByPath(targetPath) }
                    if (matched != null && matched.isDir) {
                        tab.currentDir = targetPath
                        updateCurrentDirFiles()
                    } else if (targetPath == "/") {
                        tab.currentDir = "/"
                        updateCurrentDirFiles()
                    } else {
                        tab.lines.add(TerminalLine("cd: $path: No such directory", LineType.ERROR))
                    }
                }
            }
            "mkdir" -> {
                val name = args.firstOrNull()
                if (name == null) {
                    tab.lines.add(TerminalLine("mkdir: missing operand", LineType.ERROR))
                } else {
                    viewModelScope.launch {
                        val absolute = resolvePath(tab.currentDir, name)
                        val parent = absolute.substringBeforeLast("/")
                        val parentPath = if (parent.isEmpty()) "/" else parent
                        val check = withContext(Dispatchers.IO) { repository.getFileByPath(absolute) }
                        if (check != null) {
                            tab.lines.add(TerminalLine("mkdir: cannot create directory '$name': File exists", LineType.ERROR))
                        } else {
                            val newDir = TerminalFile(absolute, name, parentPath, "", true)
                            withContext(Dispatchers.IO) { repository.insertFile(newDir) }
                            updateCurrentDirFiles()
                        }
                    }
                }
            }
            "touch" -> {
                val name = args.firstOrNull()
                if (name == null) {
                    tab.lines.add(TerminalLine("touch: missing file operand", LineType.ERROR))
                } else {
                    viewModelScope.launch {
                        val absolute = resolvePath(tab.currentDir, name)
                        val parent = absolute.substringBeforeLast("/")
                        val parentPath = if (parent.isEmpty()) "/" else parent
                        val check = withContext(Dispatchers.IO) { repository.getFileByPath(absolute) }
                        if (check == null) {
                            val newFile = TerminalFile(absolute, name, parentPath, "", false)
                            withContext(Dispatchers.IO) { repository.insertFile(newFile) }
                            updateCurrentDirFiles()
                        } else {
                            // Update timestamp
                            check.updatedAt = System.currentTimeMillis()
                            withContext(Dispatchers.IO) { repository.insertFile(check) }
                            updateCurrentDirFiles()
                        }
                    }
                }
            }
            "cat" -> {
                val name = args.firstOrNull()
                if (name == null) {
                    tab.lines.add(TerminalLine("cat: missing file descriptor", LineType.ERROR))
                } else {
                    viewModelScope.launch {
                        val absolute = resolvePath(tab.currentDir, name)
                        val file = withContext(Dispatchers.IO) { repository.getFileByPath(absolute) }
                        if (file == null) {
                            tab.lines.add(TerminalLine("cat: $name: No such file or directory", LineType.ERROR))
                        } else if (file.isDir) {
                            tab.lines.add(TerminalLine("cat: $name: Is a directory", LineType.ERROR))
                        } else {
                            val linesToShow = file.content.split("\n")
                            linesToShow.forEach { tab.lines.add(TerminalLine(it)) }
                        }
                    }
                }
            }
            "rm" -> {
                val isForceRecursive = args.contains("-rf") || args.contains("-r")
                val cleanArgs = args.filter { it != "-rf" && it != "-r" && it != "-f" }
                val name = cleanArgs.firstOrNull()
                if (name == null) {
                    tab.lines.add(TerminalLine("rm: missing operand", LineType.ERROR))
                } else {
                    viewModelScope.launch {
                        val absolute = resolvePath(tab.currentDir, name)
                        val file = withContext(Dispatchers.IO) { repository.getFileByPath(absolute) }
                        if (file == null) {
                            tab.lines.add(TerminalLine("rm: cannot remove '$name': No such file or directory", LineType.ERROR))
                        } else if (file.isDir && !isForceRecursive) {
                            tab.lines.add(TerminalLine("rm: cannot remove '$name': Is a directory (use -r)", LineType.ERROR))
                        } else {
                            if (file.isDir) {
                                withContext(Dispatchers.IO) { repository.deleteFileAndDescendants(absolute) }
                            } else {
                                withContext(Dispatchers.IO) { repository.deleteFile(file) }
                            }
                            tab.lines.add(TerminalLine("Removed '$name' successfully.", LineType.YELLOW))
                            updateCurrentDirFiles()
                        }
                    }
                }
            }
            "echo" -> {
                val content = args.joinToString(" ").replace("\"", "").replace("'", "")
                tab.lines.add(TerminalLine(content))
            }
            "neofetch" -> {
                if (isPackageInstalled("neofetch")) {
                    triggerNeofetch(tab)
                } else {
                    tab.lines.add(TerminalLine("bash: neofetch: command not found. Install it via 'apt install neofetch'", LineType.ERROR))
                }
            }
            "theme" -> {
                val targetTheme = args.firstOrNull()
                if (targetTheme == null) {
                    tab.lines.add(TerminalLine("Usage: theme [theme-name]", LineType.GREEN))
                    tab.lines.add(TerminalLine("Available GTK Color Schemes:", LineType.GREEN))
                    themes.forEach { t ->
                        tab.lines.add(TerminalLine("  ${t.name.padEnd(16)} - ${t.displayName}"))
                    }
                } else {
                    selectTheme(targetTheme)
                }
            }
            "apt", "apt-get" -> {
                handleAptCommand(args, tab)
            }
            "cmatrix" -> {
                if (isPackageInstalled("cmatrix")) {
                    tab.activeMode = TabMode.CMTRIX
                    tab.name = "cmatrix"
                } else {
                    tab.lines.add(TerminalLine("bash: cmatrix: command not found. Try 'apt install cmatrix'", LineType.ERROR))
                }
            }
            "sl" -> {
                if (isPackageInstalled("sl")) {
                    tab.activeMode = TabMode.SL
                    tab.name = "sl"
                } else {
                    tab.lines.add(TerminalLine("bash: sl: command not found. Try 'apt install sl'", LineType.ERROR))
                }
            }
            "htop" -> {
                if (isPackageInstalled("htop")) {
                    tab.activeMode = TabMode.HTOP
                    tab.name = "htop"
                } else {
                    tab.lines.add(TerminalLine("bash: htop: command not found. Try 'apt install htop'", LineType.ERROR))
                }
            }
            "nano" -> {
                if (isPackageInstalled("nano")) {
                    val fileArg = args.firstOrNull() ?: ""
                    tab.nanoFile = fileArg
                    tab.nanoContent = ""
                    tab.activeMode = TabMode.NANO
                    tab.name = "nano ${fileArg.ifEmpty { "new" }}"
                    if (fileArg.isNotEmpty()) {
                        viewModelScope.launch {
                            val absolute = resolvePath(tab.currentDir, fileArg)
                            val fileObj = withContext(Dispatchers.IO) { repository.getFileByPath(absolute) }
                            if (fileObj != null && !fileObj.isDir) {
                                tab.nanoContent = fileObj.content
                            }
                        }
                    }
                } else {
                    tab.lines.add(TerminalLine("bash: nano: command not found. Try 'apt install nano'", LineType.ERROR))
                }
            }
            "python", "python3" -> {
                if (isPackageInstalled("python")) {
                    tab.activeMode = TabMode.PYTHON_REPL
                    tab.name = "python3"
                    tab.lines.addAll(listOf(
                        TerminalLine("Python 3.11.2 (main, Debian 12) [GCC 12.2.0] on linux", LineType.GREEN),
                        TerminalLine("Type 'exit()' or press Escape / Done to exit.", LineType.YELLOW),
                        TerminalLine("")
                    ))
                } else {
                    tab.lines.add(TerminalLine("bash: python: command not found. Try 'apt install python'", LineType.ERROR))
                }
            }
            "cowsay" -> {
                if (isPackageInstalled("cowsay")) {
                    val msg = if (args.isEmpty()) "Moo! Debian rules." else args.joinToString(" ")
                    val artwork = drawCowsay(msg)
                    artwork.split("\n").forEach { tab.lines.add(TerminalLine(it, LineType.CYAN)) }
                } else {
                    tab.lines.add(TerminalLine("bash: cowsay: command not found. Try 'apt install cowsay'", LineType.ERROR))
                }
            }
            "fortune" -> {
                if (isPackageInstalled("fortune")) {
                    val quote = getRandomFortune()
                    tab.lines.add(TerminalLine(quote, LineType.MAGENTA))
                } else {
                    tab.lines.add(TerminalLine("bash: fortune: command not found. Try 'apt install fortune'", LineType.ERROR))
                }
            }
            "history" -> {
                viewModelScope.launch {
                    val list = repository.commandHistory.first().reversed()
                    list.forEachIndexed { i, record ->
                        tab.lines.add(TerminalLine("  ${(i + 1).toString().padEnd(4)} ${record.command}"))
                    }
                }
            }
            "shell", "run" -> {
                val fullShellCmd = args.joinToString(" ")
                if (fullShellCmd.isEmpty()) {
                    tab.lines.add(TerminalLine("Usage: shell [linux-shell-command]", LineType.ERROR))
                } else {
                    executeRealShellCommand(fullShellCmd, tab)
                }
            }
            else -> {
                tab.lines.add(TerminalLine("bash: $primaryCmd: command not found. Enter 'help' to show all options.", LineType.ERROR))
            }
        }
    }

    // Interactive python REPL core
    fun executePythonLine(line: String) {
        val tab = getActiveTab() ?: return
        val trimmed = line.trim()
        tab.lines.add(TerminalLine(">>> $line", LineType.INPUT))

        if (trimmed == "exit()" || trimmed == "quit" || trimmed == "exit") {
            tab.activeMode = TabMode.SHELL
            tab.name = "bash"
            tab.lines.add(TerminalLine("Exited python environment.", LineType.YELLOW))
            return
        }

        if (trimmed.isEmpty()) return

        try {
            // Check assignment
            if (trimmed.contains("=")) {
                val left = trimmed.substringBefore("=").trim()
                val right = trimmed.substringAfter("=").trim()
                val evaluated = evaluateMathExpression(right, tab.pythonVariables)
                tab.pythonVariables[left] = evaluated
                // Silent on success standard python
            } else {
                val evaluated = evaluateMathExpression(trimmed, tab.pythonVariables)
                // format output cleanly
                val outputText = if (evaluated == evaluated.toInt().toDouble()) evaluated.toInt().toString() else evaluated.toString()
                tab.lines.add(TerminalLine(outputText, LineType.GREEN))
            }
        } catch (e: Exception) {
            tab.lines.add(TerminalLine("SyntaxError: invalid syntax or undefined variables in mathematics parser", LineType.ERROR))
        }
    }

    private fun evaluateMathExpression(expr: String, vars: Map<String, Double>): Double {
        // Simple expression parser
        var cleaned = expr
        vars.forEach { (k, v) ->
            cleaned = cleaned.replace(k, v.toString())
        }
        // Basic calculations loader for simulation
        return try {
            val terms = cleaned.split(Regex("(?<=[-+*/])|(?=[-+*/])")).map { it.trim() }.filter { it.isNotEmpty() }
            if (terms.isEmpty()) return 0.0
            var result = terms[0].toDoubleOrNull() ?: 0.0
            var nextOp = ""
            for (i in 1 until terms.size) {
                val t = terms[i]
                if (t == "+" || t == "-" || t == "*" || t == "/") {
                    nextOp = t
                } else {
                    val value = t.toDoubleOrNull() ?: 0.0
                    when (nextOp) {
                        "+" -> result += value
                        "-" -> result -= value
                        "*" -> result *= value
                        "/" -> if (value != 0.0) result /= value else throw ArithmeticException()
                    }
                }
            }
            result
        } catch (e: Exception) {
            0.0
        }
    }

    // Nano text editor interactions
    fun saveNanoFile(content: String) {
        val tab = getActiveTab() ?: return
        val filename = tab.nanoFile
        if (filename.isEmpty()) {
            tab.lines.add(TerminalLine("nano: Cannot write file without a valid name. Try: nano custom_note.txt", LineType.ERROR))
            tab.activeMode = TabMode.SHELL
            tab.name = "bash"
            return
        }

        viewModelScope.launch {
            val absolute = resolvePath(tab.currentDir, filename)
            val parent = absolute.substringBeforeLast("/")
            val parentPath = if (parent.isEmpty()) "/" else parent
            val existing = withContext(Dispatchers.IO) { repository.getFileByPath(absolute) }
            if (existing != null) {
                existing.content = content
                existing.updatedAt = System.currentTimeMillis()
                withContext(Dispatchers.IO) { repository.insertFile(existing) }
            } else {
                val newFile = TerminalFile(
                    absolute,
                    filename.substringAfterLast("/"),
                    parentPath,
                    content,
                    false
                )
                withContext(Dispatchers.IO) { repository.insertFile(newFile) }
            }
            tab.lines.add(TerminalLine("[ Written ${content.length} characters to terminal file system successfully ]", LineType.GREEN))
            tab.activeMode = TabMode.SHELL
            tab.name = "bash"
            updateCurrentDirFiles()
        }
    }

    fun exitNano() {
        val tab = getActiveTab() ?: return
        tab.activeMode = TabMode.SHELL
        tab.name = "bash"
        tab.lines.add(TerminalLine("Exited nano text editor.", LineType.YELLOW))
    }

    // External real shell execution using java Runtime.exec
    private fun executeRealShellCommand(shellCmd: String, tab: TerminalTab) {
        viewModelScope.launch {
            val output = withContext(Dispatchers.IO) {
                try {
                    val process = Runtime.getRuntime().exec(shellCmd)
                    val reader = BufferedReader(InputStreamReader(process.inputStream))
                    val errReader = BufferedReader(InputStreamReader(process.errorStream))
                    
                    val outLines = mutableListOf<String>()
                    var line: String?
                    while (reader.readLine().also { line = it } != null) {
                        outLines.add(line!!)
                    }
                    var errLine: String?
                    while (errReader.readLine().also { errLine = it } != null) {
                        outLines.add("[stderr] " + errLine!!)
                    }
                    
                    process.waitFor()
                    if (outLines.isEmpty()) {
                        outLines.add("[Process finished with status value: ${process.exitValue()}]")
                    }
                    outLines
                } catch (e: Exception) {
                    listOf("Failed to run shell: " + e.message)
                }
            }
            output.forEach {
                tab.lines.add(TerminalLine(it))
            }
        }
    }

    // apt-get installer logic
    private fun handleAptCommand(args: List<String>, tab: TerminalTab) {
        if (args.isEmpty()) {
            tab.lines.add(TerminalLine("apt-get manager. Usage: apt update | apt install [package name]", LineType.ERROR))
            return
        }

        val sub = args[0]
        if (sub == "update") {
            isAptUpdating = true
            aptLogText = "Connecting to debian.map.fastlydns.net...\nSyncing indices...\n"
            viewModelScope.launch {
                for (i in 1..5) {
                    kotlinx.coroutines.delay(600)
                    packageProgress = (i * 20) / 100f
                    aptLogText += "Get:${i} http://deb.debian.org/debian bookworm InRelease [151 kB]\n"
                }
                aptLogText += "Reading package lists... Done\nBuilding dependency tree... Done\nAll systems up-to-date!\n"
                isAptUpdating = false
                packageProgress = 0.0f
                tab.lines.add(TerminalLine("APT indices updated successfully.", LineType.GREEN))
            }
        } else if (sub == "install") {
            val pkg = args.getOrNull(1)
            if (pkg == null) {
                tab.lines.add(TerminalLine("apt install: missing package argument", LineType.ERROR))
                return
            }

            val validPkgs = setOf("cmatrix", "sl", "htop", "nano", "python", "cowsay", "fortune", "neofetch")
            if (!validPkgs.contains(pkg)) {
                tab.lines.add(TerminalLine("E: Unable to locate package '$pkg'. Supported packages: cmatrix, sl, htop, nano, python, cowsay, fortune, neofetch", LineType.ERROR))
                return
            }

            if (_installedPackages.value.contains(pkg)) {
                tab.lines.add(TerminalLine("$pkg is already the newest version (1.12.0-debian).", LineType.YELLOW))
                return
            }

            isAptUpdating = true
            aptLogText = "Reading package lists... Done\nBuilding dependency tree... Done\n"
            viewModelScope.launch {
                kotlinx.coroutines.delay(400)
                aptLogText += "The following NEW packages will be installed:\n  $pkg\n"
                aptLogText += "0 upgraded, 1 newly installed, 0 to remove.\nNeed to get 852 kB of archives.\n"
                for (i in 1..4) {
                    kotlinx.coroutines.delay(500)
                    packageProgress = i * 0.25f
                    aptLogText += "Fetching http://deb.debian.org/debian/pool/main/${pkg}_v1.0_arm64.deb [${i * 213} kB]...\n"
                }
                aptLogText += "Selecting previously unselected package $pkg.\nPreparing to unpack $pkg...\nUnpacking $pkg...\nSetting up $pkg (1.0-debian)...\nProcessing triggers for man-db...\n"
                kotlinx.coroutines.delay(300)
                isAptUpdating = false
                packageProgress = 0.0f
                
                val current = _installedPackages.value.toMutableSet()
                current.add(pkg)
                _installedPackages.value = current
                withContext(Dispatchers.IO) { repository.saveSetting("installed_packages", current.joinToString(",")) }

                tab.lines.add(TerminalLine("Package '$pkg' successfully installed. Run it typing '$pkg' directly in prompt!", LineType.GREEN))
            }
        } else {
            tab.lines.add(TerminalLine("E: Unsupported apt command '$sub'", LineType.ERROR))
        }
    }

    // Handles terminal redirect outputs like cmd > file or cmd >> file
    private fun handleRedirectionCommand(parts: List<String>, tab: TerminalTab) {
        val redirectOp = if (parts.contains(">>")) ">>" else ">"
        val opIndex = parts.indexOf(redirectOp)
        if (opIndex <= 0 || opIndex >= parts.size - 1) {
            tab.lines.add(TerminalLine("Syntax error near redirection operator '$redirectOp'", LineType.ERROR))
            return
        }

        val targetFile = parts[parts.size - 1]
        val beforeOp = parts.take(opIndex)

        val primaryCmd = beforeOp[0]
        val args = beforeOp.drop(1)

        // Generate data content
        var outputContent = ""
        if (primaryCmd == "echo") {
            outputContent = args.joinToString(" ").replace("\"", "").replace("'", "")
        } else if (primaryCmd == "fortune") {
            outputContent = getRandomFortune()
        } else {
            outputContent = "Output of command '$primaryCmd' recorded."
        }

        viewModelScope.launch {
            val absolute = resolvePath(tab.currentDir, targetFile)
            val parent = absolute.substringBeforeLast("/")
            val parentPath = if (parent.isEmpty()) "/" else parent
            val existing = withContext(Dispatchers.IO) { repository.getFileByPath(absolute) }

            if (existing != null) {
                val nextContent = if (redirectOp == ">>") existing.content + "\n" + outputContent else outputContent
                existing.content = nextContent
                existing.updatedAt = System.currentTimeMillis()
                withContext(Dispatchers.IO) { repository.insertFile(existing) }
            } else {
                val newFile = TerminalFile(
                    absolute,
                    targetFile.substringAfterLast("/"),
                    parentPath,
                    outputContent,
                    false
                )
                withContext(Dispatchers.IO) { repository.insertFile(newFile) }
            }
            tab.lines.add(TerminalLine("Content redirected to '$targetFile' successfully.", LineType.GREEN))
            updateCurrentDirFiles()
        }
    }

    // Handles taped instructions like command | cowsay
    private fun handlePipedCommand(parts: List<String>, tab: TerminalTab) {
        val pipeIndex = parts.indexOf("|")
        if (pipeIndex <= 0 || pipeIndex >= parts.size - 1) {
            tab.lines.add(TerminalLine("Syntax error: trailing pipe symbol", LineType.ERROR))
            return
        }

        val firstHalf = parts.take(pipeIndex)
        val secondHalf = parts.drop(pipeIndex + 1)

        val firstCmd = firstHalf[0]
        val secondCmd = secondHalf[0]

        // Fetch inputs from first cmd
        var pipedInput = ""
        if (firstCmd == "fortune") {
            pipedInput = getRandomFortune()
        } else if (firstCmd == "echo") {
            pipedInput = firstHalf.drop(1).joinToString(" ").replace("\"", "").replace("'", "")
        } else {
            pipedInput = "Input piped from command '$firstCmd'."
        }

        // Apply second cmd
        if (secondCmd == "cowsay") {
            val cowsayResult = drawCowsay(pipedInput)
            cowsayResult.split("\n").forEach { tab.lines.add(TerminalLine(it, LineType.CYAN)) }
        } else {
            tab.lines.add(TerminalLine(pipedInput))
        }
    }

    // Command splitter
    private fun parseCommandLine(line: String): List<String> {
        val list = mutableListOf<String>()
        val sb = java.lang.StringBuilder()
        var inQuotes = false
        var lastChar = ' '
        for (i in 0 until line.length) {
            val c = line[i]
            if (c == '"' || c == '\'') {
                inQuotes = !inQuotes
            } else if (c == ' ' && !inQuotes) {
                if (sb.isNotEmpty()) {
                    list.add(sb.toString())
                    sb.setLength(0)
                }
            } else {
                sb.append(c)
            }
            lastChar = c
        }
        if (sb.isNotEmpty()) {
            list.add(sb.toString())
        }
        return list
    }

    private fun resolvePath(current: String, relative: String): String {
        if (relative.startsWith("/")) return relative
        if (relative == "~" || relative.isEmpty()) return "/home/debian"
        val basePath = if (current.endsWith("/")) current else "$current/"
        val items = (basePath + relative).split("/").filter { it.isNotEmpty() }
        val finalStack = mutableListOf<String>()
        for (item in items) {
            if (item == "..") {
                if (finalStack.isNotEmpty()) finalStack.removeAt(finalStack.size - 1)
            } else if (item != ".") {
                finalStack.add(item)
            }
        }
        return "/" + finalStack.joinToString("/")
    }

    private fun isPackageInstalled(name: String): Boolean {
        return _installedPackages.value.contains(name)
    }

    // Interactive Cowsay painter
    private fun drawCowsay(msg: String): String {
        val len = msg.length
        val top = " " + "_".repeat(len + 2)
        val bubbleText = "< $msg >"
        val bot = " " + "-".repeat(len + 2)
        return """
            $top
            $bubbleText
            $bot
                   \   ^__^
                    \  (oo)\_______
                       (__)\       )\/\
                           ||----w |
                           ||     ||
        """.trimIndent()
    }

    // Programmer dynamic fortune cookie quotes database
    private fun getRandomFortune(): String {
        val quotes = listOf(
            "Talk is cheap. Show me the code. — Linus Torvalds",
            "Programs must be written for people to read, and only incidentally for machines to execute. — Abelson & Sussman",
            "Any fool can write code that a computer can understand. Good programmers write code that humans can understand. — Martin Fowler",
            "Simplicity is the soul of efficiency. — Austin Freeman",
            "You cannot create a great app without persistent state. Keep coding, beautiful souls!",
            "Debian GNU/Linux 12 is extremely fast, solid, and built for true command-line craftspeople.",
            "Make it work, make it right, make it fast. — Kent Beck",
            "There are only two hard things in Computer Science: cache invalidation and naming things. — Phil Karlton",
            "First, solve the problem. Then, write the code. — John Johnson"
        )
        return quotes.random()
    }

    // Neofetch static paint details
    private fun triggerNeofetch(tab: TerminalTab) {
        val systemInfo = """
         _,met#####gg.          debian@android-emulator
      ,g###############P.       -----------------------
    ,g#####P"     ""`###.       OS: Debian GNU/Linux 12 (bookworm)
   ,####P'          `####       Host: Android VirtIO Virtual Machine
  ',####P             ####      Kernel: 5.15-aistudio-arm64
  i####f             i####      Uptime: 2 hours, 14 mins
  i####;         `   :####f     Packages: ${_installedPackages.value.size} (dpkg/apt)
  i####;             i####;     Shell: bash 5.2.15
  `####b          _   ####      Resolution: 1080x2400 (Fluid AMOLED)
   `####b.      ,g##  ####      Theme: Adwaita Dark (Orchis Custom)
     `Y################P'       Terminal font: JetBrains Mono (12sp)
       `'*##########`'          CPU: Cortex-A78 (8-Core @ 2.84 GHz)
                                Memory: ${_ramUsage.value}GB / 6.0GB (35%)
        """.trimIndent()
        
        systemInfo.split("\n").forEach { line ->
            // Highlight logo differently if needed
            if (line.trim().startsWith("_,") || line.trim().startsWith(",g") || line.trim().startsWith("`#") || line.contains("####")) {
                tab.lines.add(TerminalLine(line, LineType.CYAN))
            } else {
                tab.lines.add(TerminalLine(line, LineType.OUTPUT))
            }
        }
    }

    private fun getPrompt(): String {
        val tab = getActiveTab() ?: return "debian@android:~$ "
        val displayDir = if (tab.currentDir == "/home/debian") "~" else tab.currentDir
        return "debian@android:$displayDir$ "
    }
}
