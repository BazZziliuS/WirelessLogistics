package org.cloudea.wirelesslogistics.client.editor

import imgui.ImGui
import imgui.flag.ImGuiCol
import imgui.flag.ImGuiHoveredFlags
import imgui.flag.ImGuiMouseCursor
import imgui.flag.ImGuiStyleVar
import imgui.flag.ImGuiWindowFlags
import net.minecraft.client.Minecraft
import org.cloudea.wirelesslogistics.block.entity.ControllerBlockEntity
import org.cloudea.wirelesslogistics.client.imgui.Gui
import org.cloudea.wirelesslogistics.client.imgui.Icons
import org.cloudea.wirelesslogistics.client.imgui.Theme
import org.cloudea.wirelesslogistics.client.imgui.dp
import org.cloudea.wirelesslogistics.client.imgui.textWidth
import org.cloudea.wirelesslogistics.client.selection.LinkHighlight
import org.cloudea.wirelesslogistics.config.ClientConfig
import org.cloudea.wirelesslogistics.config.ServerConfig
import org.cloudea.wirelesslogistics.integration.guideme.GuideCompat
import org.lwjgl.glfw.GLFW
import kotlin.math.roundToInt

/**
 * The whole editor screen, laid out like an IDE: toolbar on top, node palette on the left, the canvas in the middle,
 * properties on the right and a status bar at the bottom. The side panels can be resized and hidden.
 *
 * On small windows ([compact]) the panels float over the canvas instead of taking room from it, like IDEA's
 * "undocked" tool windows: they open from the toolbar (or Alt+1 / Alt+2) and close on a click into the canvas.
 */
class EditorWindow(private val tile: ControllerBlockEntity, val editor: GraphEditor) {
    private val properties = PropertiesPanel(tile.graph, editor)

    /** Panel widths in logical pixels **/
    private var paletteWidth = ClientConfig.paletteWidth
    private var propertiesWidth = ClientConfig.propertiesWidth

    /** Docked panels (normal windows) **/
    var showPalette = ClientConfig.showPalette
    var showProperties = ClientConfig.showProperties

    /** Floating panels (compact mode), always closed when the editor opens **/
    var floatingPalette = false
        private set
    var floatingProperties = false
        private set

    /** True while the window is too narrow for docked panels **/
    var compact = false
        private set

    fun render() {
        val io = ImGui.getIO()
        val compactWidth = ClientConfig.compactWidth
        compact = compactWidth > 0 && io.displaySizeX / Gui.scale < compactWidth
        editor.expireMessage()

        ImGui.setNextWindowPos(0f, 0f)
        ImGui.setNextWindowSize(io.displaySizeX, io.displaySizeY)
        ImGui.pushStyleVar(ImGuiStyleVar.WindowPadding, 0f, 0f)
        ImGui.pushStyleVar(ImGuiStyleVar.ItemSpacing, 0f, 0f)
        ImGui.begin("##wirelesslogistics_editor", HOST_FLAGS)
        ImGui.popStyleVar()
        // panels are placed edge to edge, the spacing comes back inside each panel

        val toolbarHeight = ImGui.getFrameHeight() + 12.dp
        val statusHeight = ImGui.getTextLineHeight() + 10.dp
        toolbar(toolbarHeight)
        horizontalLine()

        val top = toolbarHeight + 1f
        val middleHeight = io.displaySizeY - toolbarHeight - statusHeight - 2f
        val dockPalette = showPalette && !compact
        val dockProperties = showProperties && !compact
        // docked panels never take more than half of the window together
        val paletteSize = minOf(paletteWidth.dp, io.displaySizeX * 0.22f)
        val propertiesSize = minOf(propertiesWidth.dp, io.displaySizeX * 0.28f)
        if (dockPalette) {
            toolWindow("palette", EditorLang.text("window.palette"), paletteSize, middleHeight) { NodePalette.render(editor) }
            paletteWidth = splitter("palette_splitter", paletteWidth, middleHeight, grow = 1, max = io.displaySizeX * 0.22f / 1f.dp)
        }
        val canvasWidth = ImGui.getContentRegionAvailX() - if (dockProperties) propertiesSize + SPLITTER.dp else 0f
        ImGui.pushStyleColor(ImGuiCol.ChildBg, Theme.rgba(Theme.CANVAS))
        ImGui.beginChild("canvas", canvasWidth, middleHeight, false, ImGuiWindowFlags.NoScrollbar or ImGuiWindowFlags.NoScrollWithMouse)
        ImGui.pushStyleVar(ImGuiStyleVar.ItemSpacing, 8.dp, 6.dp)
        editor.render()
        ImGui.popStyleVar()
        ImGui.endChild()
        ImGui.popStyleColor()
        if (dockProperties) {
            ImGui.sameLine(0f, 0f)
            propertiesWidth = splitter("properties_splitter", propertiesWidth, middleHeight, grow = -1, max = io.displaySizeX * 0.28f / 1f.dp)
            toolWindow("properties", EditorLang.text("window.properties"), propertiesSize, middleHeight) { properties.render() }
        }

        ImGui.popStyleVar()
        handleToolWindowKeys()
        ImGui.end()

        val overPanel = if (compact) floatingPanels(top, middleHeight) else false
        NodePalette.finishDrag(editor, overPanel)
        if (!compact) {
            floatingPalette = false
            floatingProperties = false
        }
        statusBar(statusHeight)
    }

    /** Remembers the layout for the next time the editor opens **/
    fun saveLayout() {
        ClientConfig.showPalette = showPalette
        ClientConfig.showProperties = showProperties
        ClientConfig.paletteWidth = paletteWidth
        ClientConfig.propertiesWidth = propertiesWidth
        ClientConfig.showMiniMap = editor.showMiniMap
        ClientConfig.zoom = editor.zoom
        ClientConfig.save()
    }

    fun togglePalette() {
        if (compact) {
            floatingPalette = !floatingPalette
            floatingProperties = false
        } else showPalette = !showPalette
    }

    fun toggleProperties() {
        if (compact) {
            floatingProperties = !floatingProperties
            floatingPalette = false
        } else showProperties = !showProperties
    }

    /** IDEA's keys: Alt+1 the project (here: palette) view, Alt+2 the second tool window, Ctrl+Shift+F12 hide all **/
    private fun handleToolWindowKeys() {
        val io = ImGui.getIO()
        if (ImGui.isAnyItemActive()) return
        if (io.keyAlt && ImGui.isKeyPressed(GLFW.GLFW_KEY_1, false)) togglePalette()
        if (io.keyAlt && ImGui.isKeyPressed(GLFW.GLFW_KEY_2, false)) toggleProperties()
        if (io.keyCtrl && io.keyShift && ImGui.isKeyPressed(GLFW.GLFW_KEY_F12, false)) {
            if (compact) {
                floatingPalette = false
                floatingProperties = false
            } else {
                val anyOpen = showPalette || showProperties
                showPalette = !anyOpen
                showProperties = !anyOpen
            }
        }
    }

    /** The panels of compact mode, drawn over the canvas as their own windows **/
    private fun floatingPanels(top: Float, height: Float): Boolean {
        val io = ImGui.getIO()
        var hovered = false
        // a node dragged out of the floating palette: the palette steps aside so the canvas is free for the drop
        if (floatingPalette && (NodePalette.dragging != null || NodePalette.draggingTemplate != null)) floatingPalette = false
        if (floatingPalette) {
            val width = minOf(paletteWidth.dp, io.displaySizeX * 0.85f)
            hovered = floatingWindow("palette_float", EditorLang.text("window.palette"), 0f, top, width, height) {
                NodePalette.render(editor)
            }
        }
        if (floatingProperties) {
            val width = minOf(propertiesWidth.dp, io.displaySizeX * 0.85f)
            hovered = floatingWindow("properties_float", EditorLang.text("window.properties"), io.displaySizeX - width, top, width, height) {
                properties.render()
            } || hovered
        }
        // a click into the canvas closes the panel, like an undocked tool window losing focus
        val mouseY = ImGui.getMousePosY()
        val inCanvas = mouseY > top && mouseY < top + height
        if (!hovered && inCanvas && !ImGui.isPopupOpen("", imgui.flag.ImGuiPopupFlags.AnyPopupId) &&
            (ImGui.isMouseClicked(0) || ImGui.isMouseClicked(1))
        ) {
            floatingPalette = false
            floatingProperties = false
        }
        return hovered
    }

    /** A borderless window over the canvas, returns whether the mouse is over it **/
    private inline fun floatingWindow(id: String, title: String, x: Float, y: Float, width: Float, height: Float, content: () -> Unit): Boolean {
        ImGui.setNextWindowPos(x, y)
        ImGui.setNextWindowSize(width, height)
        ImGui.pushStyleVar(ImGuiStyleVar.WindowPadding, 0f, 0f)
        ImGui.pushStyleVar(ImGuiStyleVar.WindowBorderSize, 1f)
        ImGui.pushStyleColor(ImGuiCol.WindowBg, Theme.rgba(Theme.PANEL))
        ImGui.pushStyleColor(ImGuiCol.Border, Theme.rgba(Theme.SEPARATOR))
        ImGui.begin("##$id", FLOATING_FLAGS)
        ImGui.pushStyleVar(ImGuiStyleVar.ItemSpacing, 0f, 0f)
        toolWindow(id, title, width, height, content)
        ImGui.popStyleVar()
        val hovered = ImGui.isWindowHovered(ImGuiHoveredFlags.RootAndChildWindows)
        ImGui.end()
        ImGui.popStyleColor(2)
        ImGui.popStyleVar(2)
        return hovered
    }

    private fun toolbar(height: Float) {
        ImGui.beginChild("toolbar", 0f, height, false, ImGuiWindowFlags.NoScrollbar or ImGuiWindowFlags.NoScrollWithMouse)
        ImGui.setCursorPos(10.dp, (height - ImGui.getFrameHeight()) / 2f)
        ImGui.alignTextToFramePadding()
        ImGui.pushStyleColor(ImGuiCol.Text, Theme.rgba(Theme.ACCENT_HOVER))
        ImGui.text(Icons.SITEMAP)
        ImGui.popStyleColor()
        val width = ImGui.getWindowWidth()
        // the title is the first thing to go on narrow windows, the actions stay
        if (width / Gui.scale > 760f) {
            ImGui.sameLine(0f, 8.dp)
            ImGui.text(tile.blockState.block.name.string)
            if (width / Gui.scale > 980f) {
                ImGui.sameLine(0f, 8.dp)
                val pos = tile.blockPos
                ImGui.textDisabled("${pos.x}, ${pos.y}, ${pos.z}")
            }
            ImGui.sameLine(0f, 24.dp)
        } else ImGui.sameLine(0f, 12.dp)
        toolButtonSeparator()
        if (toolButton(Icons.PLUS, EditorLang.text("tool.add"), "Space")) ImGui.openPopup("toolbar_add")
        if (toolButton(Icons.TRASH, EditorLang.text("tool.delete"), "Del", enabled = editor.selectedNodes.isNotEmpty())) {
            editor.deleteSelection()
        }
        if (toolButton(Icons.UNDO, EditorLang.text("tool.undo"), "Ctrl Z", enabled = editor.canUndo)) editor.undo()
        if (toolButton(Icons.REDO, EditorLang.text("tool.redo"), "Ctrl Y", enabled = editor.canRedo)) editor.redo()
        if (toolButton(Icons.COPY, EditorLang.text("tool.copy"), "Ctrl C")) editor.copySelection()
        if (toolButton(Icons.PASTE, EditorLang.text("tool.paste"), "Ctrl V")) editor.paste()
        if (toolButton(Icons.SAVE, EditorLang.text("tool.save"), enabled = tile.graph.nodes.isNotEmpty())) {
            presetName.set("")
            ImGui.openPopup("toolbar_save")
        }
        if (toolButton(Icons.FOLDER_OPEN, EditorLang.text("tool.load"))) {
            presets = GraphPresets.list()
            ImGui.openPopup("toolbar_load")
        }
        toolButtonSeparator()
        if (toolButton(Icons.OBJECT_GROUP, EditorLang.text("tool.frame"), "Ctrl G", enabled = tile.graph.nodes.isNotEmpty())) editor.createFrame()
        if (toolButton(Icons.SITEMAP, EditorLang.text("tool.arrange"), "Ctrl Alt L", enabled = tile.graph.nodes.isNotEmpty())) editor.arrangeAll()
        if (toolButton(Icons.MAGIC, EditorLang.text("tool.optimize"), enabled = tile.graph.nodes.isNotEmpty())) openOptimizer()
        if (toolButton(Icons.SEARCH, EditorLang.text("tool.find"), "Ctrl F", enabled = tile.graph.nodes.isNotEmpty())) editor.searchRequested = true
        if (toolButton(Icons.CROSSHAIRS, EditorLang.text("tool.focus"), "F")) editor.focusSelection()
        if (toolButton(Icons.HOME, EditorLang.text("tool.reset_view"), "Home")) editor.resetView()
        if (toolButton(Icons.MAP, EditorLang.text("tool.minimap"), active = editor.showMiniMap)) editor.showMiniMap = !editor.showMiniMap
        if (toolButton(Icons.EYE, EditorLang.text("tool.show_in_world"))) showInWorld()
        if (toolButton(Icons.MAP_MARKER, EditorLang.text("tool.pick_blocks"))) pickBlocks()
        toolButtonSeparator()
        val paused = tile.graph.paused
        if (toolButton(if (paused) Icons.PLAY else Icons.PAUSE, EditorLang.text(if (paused) "tool.resume" else "tool.pause"), active = paused)) editor.togglePause()
        if (toolButton(Icons.STEP_FORWARD, EditorLang.text("tool.step"), enabled = paused)) editor.stepGraph()
        toolButtonSeparator()
        if (toolButton(Icons.ZOOM_OUT, EditorLang.text("tool.zoom_out"), "Ctrl -")) editor.zoomOut()
        // the zoom level, a click goes back to 100%
        val percent = "${(editor.zoom * 100).roundToInt()}%"
        ImGui.pushStyleColor(ImGuiCol.Button, 0)
        ImGui.pushStyleVar(ImGuiStyleVar.FrameBorderSize, 0f)
        if (ImGui.button("$percent##zoom_reset", textWidth("200%") + ImGui.getStyle().framePaddingX * 2, ImGui.getFrameHeight())) {
            editor.setZoom(1f)
        }
        ImGui.popStyleVar()
        ImGui.popStyleColor()
        tooltip(EditorLang.text("tool.zoom_reset"), "Ctrl 0")
        ImGui.sameLine(0f, 4.dp)
        if (toolButton(Icons.ZOOM_IN, EditorLang.text("tool.zoom_in"), "Ctrl +")) editor.zoomIn()

        if (ImGui.beginPopup("toolbar_add")) {
            for (type in NodePalette.types) if (NodePalette.item(type)) {
                editor.createNode(type)
                ImGui.closeCurrentPopup()
            }
            ImGui.endPopup()
        }

        savePopup()
        loadPopup()
        optimizerPopup()
        searchPopup()
        templatePopup()

        // panel toggles on the right, like IDEA's tool window buttons
        val icons = listOfNotNull(Icons.BOOK.takeIf { GuideCompat.isLoaded }, Icons.CUBES, Icons.COLUMNS)
        val right = width - icons.sumOf { (toolButtonWidth(it) + 4.dp).toDouble() }.toFloat() - 10.dp
        ImGui.sameLine(right)
        if (GuideCompat.isLoaded && toolButton(Icons.BOOK, EditorLang.text("tool.guide"))) GuideCompat.open()
        val paletteOpen = if (compact) floatingPalette else showPalette
        val propertiesOpen = if (compact) floatingProperties else showProperties
        if (toolButton(Icons.CUBES, EditorLang.text("tool.palette"), "Alt 1", active = paletteOpen)) togglePalette()
        if (toolButton(Icons.COLUMNS, EditorLang.text("tool.properties"), "Alt 2", active = propertiesOpen)) toggleProperties()
        ImGui.endChild()
    }

    /** For tests: opens the analysis as the toolbar button does **/
    internal fun openOptimizer() {
        editor.optimizer.analyse()
        optimizerRequested = true
    }

    private var optimizerRequested = false

    private fun optimizerPopup() {
        if (optimizerRequested) {
            optimizerRequested = false
            ImGui.openPopup("toolbar_optimize")
        }
        if (!ImGui.beginPopup("toolbar_optimize")) {
            editor.highlighted = emptyList()
            return
        }
        if (editor.optimizer.draw()) ImGui.closeCurrentPopup()
        ImGui.endPopup()
    }

    internal val search = GraphSearch(editor) { tile.graph }

    private fun searchPopup() {
        if (editor.searchRequested) {
            editor.searchRequested = false
            ImGui.openPopup("toolbar_find")
        }
        if (!ImGui.beginPopup("toolbar_find")) return
        if (search.draw()) ImGui.closeCurrentPopup()
        ImGui.endPopup()
    }

    private val templateName = imgui.type.ImString(64)
    private var templateNodes: List<Int> = emptyList()

    /** Saves the nodes the editor asked for as a template of the palette, under a name the player types **/
    private fun templatePopup() {
        editor.templateRequested?.let {
            editor.templateRequested = null
            templateNodes = it
            templateName.set("")
            ImGui.openPopup("toolbar_template")
        }
        if (!ImGui.beginPopup("toolbar_template")) return
        ImGui.textDisabled(EditorLang.count("template.title", templateNodes.size))
        if (ImGui.isWindowAppearing()) ImGui.setKeyboardFocusHere()
        ImGui.setNextItemWidth(220.dp)
        val enter = ImGui.inputTextWithHint("##template_name", EditorLang.text("save.name"), templateName,
            imgui.flag.ImGuiInputTextFlags.EnterReturnsTrue)
        val name = GraphTemplates.cleanName(templateName.get())
        val exists = name != null && name in GraphTemplates.list()
        if (exists) ImGui.textColored(Theme.rgba(Theme.WARNING), EditorLang.text("save.overwrite"))
        ImGui.beginDisabled(name == null)
        if ((ImGui.button(EditorLang.text(if (exists) "save.replace" else "save.button")) || enter) && name != null) {
            val text = editor.encodeNodes(templateNodes)
            val ok = text != null && GraphTemplates.save(name, text)
            GraphTemplates.changed()
            editor.showMessage(EditorLang.text(if (ok) "template.done" else "save.failed", name), error = !ok)
            ImGui.closeCurrentPopup()
        }
        ImGui.endDisabled()
        ImGui.endPopup()
    }

    /** Closes the editor to pick blocks in the world for new Block Links, then opens it again **/
    fun pickBlocks() {
        Minecraft.getInstance().tell {
            org.cloudea.wirelesslogistics.client.selection.BlockSelection.startLinking(tile, reopen = true)
        }
    }

    private val presetName = imgui.type.ImString(64)
    private var presets: List<String> = emptyList()

    /** Saves the whole graph to a file under a name the player types **/
    private fun savePopup() {
        if (!ImGui.beginPopup("toolbar_save")) return
        ImGui.textDisabled(EditorLang.text("save.title"))
        if (ImGui.isWindowAppearing()) ImGui.setKeyboardFocusHere()
        ImGui.setNextItemWidth(220.dp)
        val enter = ImGui.inputTextWithHint("##preset_name", EditorLang.text("save.name"), presetName,
            imgui.flag.ImGuiInputTextFlags.EnterReturnsTrue)
        val name = GraphPresets.cleanName(presetName.get())
        val exists = name != null && name in GraphPresets.list()
        if (exists) ImGui.textColored(Theme.rgba(Theme.WARNING), EditorLang.text("save.overwrite"))
        ImGui.beginDisabled(name == null)
        if ((ImGui.button(EditorLang.text(if (exists) "save.replace" else "save.button")) || enter) && name != null) {
            val text = editor.encodeAll()
            val ok = text != null && GraphPresets.save(name, text)
            editor.showMessage(EditorLang.text(if (ok) "save.done" else "save.failed", name), error = !ok)
            ImGui.closeCurrentPopup()
        }
        ImGui.endDisabled()
        ImGui.endPopup()
    }

    /** Lists the saved graphs: add one to this graph or replace this graph with it **/
    private fun loadPopup() {
        if (!ImGui.beginPopup("toolbar_load")) return
        ImGui.textDisabled(EditorLang.text("load.title"))
        if (presets.isEmpty()) ImGui.textDisabled(EditorLang.text("load.empty"))
        for (name in presets) {
            ImGui.pushID(name)
            ImGui.alignTextToFramePadding()
            ImGui.text(name)
            ImGui.sameLine(maxOf(160.dp, textWidth(name) + 16.dp))
            if (ImGui.smallButton(EditorLang.text("load.add"))) {
                editor.paste(GraphPresets.read(name) ?: "", replace = false)
                ImGui.closeCurrentPopup()
            }
            if (ImGui.isItemHovered()) ImGui.setTooltip(EditorLang.text("load.add.hint"))
            ImGui.sameLine()
            if (ImGui.smallButton(EditorLang.text("load.replace"))) {
                editor.paste(GraphPresets.read(name) ?: "", replace = true)
                ImGui.closeCurrentPopup()
            }
            if (ImGui.isItemHovered()) ImGui.setTooltip(EditorLang.text("load.replace.hint"))
            ImGui.sameLine()
            if (ImGui.smallButton(Icons.TRASH)) {
                GraphPresets.delete(name)
                presets = GraphPresets.list()
            }
            if (ImGui.isItemHovered()) ImGui.setTooltip(EditorLang.text("load.delete"))
            ImGui.popID()
        }
        examples()
        ImGui.separator()
        if (ImGui.smallButton(EditorLang.text("load.folder"))) {
            runCatching { java.nio.file.Files.createDirectories(GraphPresets.folder) }
            net.minecraft.Util.getPlatform().openFile(GraphPresets.folder.toFile())
        }
        ImGui.endPopup()
    }

    /** The ready-made graphs of the guide, under the saved ones: Add or Replace like a saved graph **/
    private fun examples() {
        ImGui.separator()
        ImGui.textDisabled(EditorLang.text("load.examples"))
        for (example in ExampleGraphs.available) {
            ImGui.pushID("example_" + example.key)
            val name = EditorLang.text("example.${example.key}")
            ImGui.alignTextToFramePadding()
            ImGui.text(name)
            if (ImGui.isItemHovered()) ImGui.setTooltip(EditorLang.text("example.${example.key}.hint"))
            ImGui.sameLine(maxOf(160.dp, textWidth(name) + 16.dp))
            val scale = 1.dp * editor.zoom
            if (ImGui.smallButton(EditorLang.text("load.add"))) {
                val (text, columns) = ExampleGraphs.encodeWithColumns(tile, example, scale)
                editor.pasteExample(text, columns, replace = false)
                ImGui.closeCurrentPopup()
            }
            if (ImGui.isItemHovered()) ImGui.setTooltip(EditorLang.text("load.add.hint"))
            ImGui.sameLine()
            if (ImGui.smallButton(EditorLang.text("load.replace"))) {
                val (text, columns) = ExampleGraphs.encodeWithColumns(tile, example, scale)
                editor.pasteExample(text, columns, replace = true)
                ImGui.closeCurrentPopup()
            }
            if (ImGui.isItemHovered()) ImGui.setTooltip(EditorLang.text("load.replace.hint"))
            ImGui.popID()
        }
    }

    /** Its own window pinned to the bottom edge, so it never depends on how the panels above add up **/
    private fun statusBar(height: Float) {
        val io = ImGui.getIO()
        ImGui.setNextWindowPos(0f, io.displaySizeY - height)
        ImGui.setNextWindowSize(io.displaySizeX, height)
        ImGui.pushStyleVar(ImGuiStyleVar.WindowPadding, 0f, 0f)
        // without NoBringToFrontOnFocus: imgui puts new windows with it behind all others, under the main window
        ImGui.begin("##wirelesslogistics_status", HOST_FLAGS and ImGuiWindowFlags.NoBringToFrontOnFocus.inv())
        ImGui.popStyleVar()
        val x = ImGui.getWindowPosX()
        val y = ImGui.getWindowPosY()
        ImGui.getWindowDrawList().addRectFilled(x, y, x + io.displaySizeX, y + 1f, Theme.rgba(Theme.PANEL_BORDER))
        ImGui.setCursorPos(10.dp, (height - ImGui.getTextLineHeight()) / 2f)

        val graph = tile.graph
        val sinceSync = System.currentTimeMillis() - editor.lastSync
        val sync = if (sinceSync < 2000) "${Icons.CHECK} ${EditorLang.text("status.saved")}" else ""
        val nodes = "${graph.nodes.size}/${ServerConfig.maxNodes}"
        val links = "${graph.links.size}/${ServerConfig.maxLinks}"
        val counters = "${EditorLang.text("node_count", nodes)}   ${EditorLang.text("link_count", links)}   $sync"
        // problems (a click goes to the next one), a graph switched off by redstone or slowed by the event limits
        val status = editor.status
        val errors = status.errors
        val warnings = status.warnings
        val state = listOfNotNull(
            if (graph.paused) "${Icons.PAUSE} ${EditorLang.text("status.paused")}" else null,
            if (!status.active) "${Icons.PAUSE} ${EditorLang.text("status.off")}" else null,
            if (status.throttled) "${Icons.WARNING} ${EditorLang.text("status.throttled")}" else null,
            if (errors + warnings > 0) "${Icons.WARNING} ${EditorLang.count("status.problems", errors + warnings)}" else null
        ).joinToString("   ")
        val stateWidth = if (state.isEmpty()) 0f else textWidth(state) + 24.dp
        val counterWidth = textWidth(counters) + stateWidth
        val message = editor.message
        val left = when {
            message != null && editor.messageIsError -> "${Icons.WARNING}  $message"
            message != null -> message
            compact -> EditorLang.text("status.hints_compact")
            else -> EditorLang.text("status.hints")
        }
        val leftColor = when {
            message == null -> Theme.TEXT_DIM
            editor.messageIsError -> Theme.ERROR
            else -> Theme.TEXT
        }
        val bothFit = textWidth(left) + counterWidth + 40.dp < ImGui.getWindowWidth()
        // no room for both: a message wins over the counters, the counters over the hints
        if (bothFit || message != null) {
            ImGui.pushStyleColor(ImGuiCol.Text, Theme.rgba(leftColor))
            ImGui.text(left)
            ImGui.popStyleColor()
        }
        if (bothFit || message == null) {
            if (bothFit) ImGui.sameLine(ImGui.getWindowWidth() - counterWidth - 12.dp)
            else ImGui.setCursorPosX(ImGui.getWindowWidth() - counterWidth - 12.dp)
            if (state.isNotEmpty()) {
                ImGui.pushStyleColor(ImGuiCol.Text, Theme.rgba(if (errors > 0 || status.throttled) Theme.ERROR else Theme.WARNING))
                ImGui.text(state)
                ImGui.popStyleColor()
                if (ImGui.isItemHovered()) {
                    ImGui.setMouseCursor(imgui.flag.ImGuiMouseCursor.Hand)
                    ImGui.setTooltip(EditorLang.text("status.problems_hint"))
                }
                if (ImGui.isItemClicked()) editor.focusNextProblem()
                ImGui.sameLine(0f, 24.dp)
            }
            val full = graph.nodes.size >= ServerConfig.maxNodes || graph.links.size >= ServerConfig.maxLinks
            ImGui.pushStyleColor(ImGuiCol.Text, Theme.rgba(if (full) Theme.ERROR else Theme.TEXT_DIM))
            ImGui.text(counters)
            ImGui.popStyleColor()
        }
        ImGui.end()
    }

    private inline fun toolWindow(id: String, title: String, width: Float, height: Float, content: () -> Unit) {
        ImGui.beginChild(id, width, height, false)
        ImGui.setCursorPos(10.dp, 6.dp)
        ImGui.textDisabled(title.uppercase())
        ImGui.setCursorPosY(ImGui.getCursorPosY() + 4.dp)
        ImGui.pushStyleVar(ImGuiStyleVar.WindowPadding, 10.dp, 6.dp)
        ImGui.pushStyleVar(ImGuiStyleVar.ItemSpacing, 8.dp, 6.dp)
        ImGui.beginChild("${id}_content", 0f, 0f, false, ImGuiWindowFlags.AlwaysUseWindowPadding)
        content()
        ImGui.endChild()
        ImGui.popStyleVar(2)
        ImGui.endChild()
        ImGui.sameLine(0f, 0f)
    }

    /** A thin draggable line between panels, returns the new width of the panel it resizes **/
    private fun splitter(id: String, width: Float, height: Float, grow: Int, max: Float): Float {
        val x = ImGui.getCursorScreenPosX()
        val y = ImGui.getCursorScreenPosY()
        ImGui.invisibleButton(id, SPLITTER.dp, height)
        val active = ImGui.isItemActive()
        val hovered = ImGui.isItemHovered()
        if (hovered || active) ImGui.setMouseCursor(ImGuiMouseCursor.ResizeEW)
        val color = if (hovered || active) Theme.rgba(Theme.ACCENT) else Theme.rgba(Theme.PANEL_BORDER)
        ImGui.getWindowDrawList().addRectFilled(x, y, x + SPLITTER.dp, y + height, color)
        ImGui.sameLine(0f, 0f)
        // what is drawn is never wider than [max]: the width does not go on growing past it unseen
        val shown = width.coerceAtMost(maxOf(max, 160f))
        if (!active) return width
        val delta = ImGui.getIO().mouseDeltaX / 1f.dp
        return (shown + delta * grow).coerceIn(160f, maxOf(160f, minOf(600f, max)))
    }

    private fun horizontalLine() {
        val x = ImGui.getCursorScreenPosX()
        val y = ImGui.getCursorScreenPosY()
        ImGui.getWindowDrawList().addRectFilled(x, y, x + ImGui.getWindowWidth(), y + 1f, Theme.rgba(Theme.PANEL_BORDER))
        ImGui.dummy(0f, 1f)
    }

    /** A flat icon button like IDEA's toolbar actions, with the action name and shortcut as tooltip **/
    /** Closes the editor and lights up the linked blocks and the range in the world for a few seconds **/
    fun showInWorld() {
        // after the frame: the screen must not go away while it is being drawn
        Minecraft.getInstance().tell {
            Minecraft.getInstance().setScreen(null)
            LinkHighlight.show(tile)
        }
    }

    private fun toolButtonWidth(icon: String): Float =
        maxOf(ImGui.getFrameHeight(), textWidth(icon) + ImGui.getStyle().framePaddingY * 2)

    private fun toolButton(icon: String, tooltip: String, shortcut: String = "", enabled: Boolean = true, active: Boolean = false): Boolean {
        val size = ImGui.getFrameHeight()
        if (active) ImGui.pushStyleColor(ImGuiCol.Button, Theme.rgba(Theme.SELECTION))
        else ImGui.pushStyleColor(ImGuiCol.Button, 0)
        ImGui.pushStyleVar(ImGuiStyleVar.FrameBorderSize, 0f)
        if (!enabled) ImGui.beginDisabled()
        // some icons are wider than the square button: ImGui then left-aligns them and they slip off the
        // highlight, so the button is as wide as its icon and the icon centred
        val width = toolButtonWidth(icon)
        ImGui.pushStyleVar(ImGuiStyleVar.ButtonTextAlign, 0.5f, 0.5f)
        val clicked = ImGui.button("$icon##$tooltip", width, size)
        ImGui.popStyleVar()
        if (!enabled) ImGui.endDisabled()
        ImGui.popStyleVar()
        ImGui.popStyleColor()
        tooltip(tooltip, shortcut)
        ImGui.sameLine(0f, 4.dp)
        return clicked
    }

    private fun tooltip(text: String, shortcut: String) {
        if (!ImGui.isItemHovered(ImGuiHoveredFlags.AllowWhenDisabled)) return
        ImGui.beginTooltip()
        ImGui.text(text)
        if (shortcut.isNotEmpty()) {
            ImGui.sameLine()
            ImGui.textDisabled(shortcut)
        }
        ImGui.endTooltip()
    }

    private fun toolButtonSeparator() {
        val x = ImGui.getCursorScreenPosX()
        val y = ImGui.getCursorScreenPosY()
        val height = ImGui.getFrameHeight()
        ImGui.getWindowDrawList().addRectFilled(x, y + 4.dp, x + 1f, y + height - 4.dp, Theme.rgba(Theme.SEPARATOR))
        ImGui.dummy(1f, height)
        ImGui.sameLine(0f, 8.dp)
    }

    private companion object {
        const val SPLITTER = 4f
        const val HOST_FLAGS = ImGuiWindowFlags.NoDecoration or ImGuiWindowFlags.NoMove or ImGuiWindowFlags.NoResize or
            ImGuiWindowFlags.NoSavedSettings or ImGuiWindowFlags.NoBringToFrontOnFocus or ImGuiWindowFlags.NoNavFocus
        const val FLOATING_FLAGS = ImGuiWindowFlags.NoDecoration or ImGuiWindowFlags.NoMove or ImGuiWindowFlags.NoResize or
            ImGuiWindowFlags.NoSavedSettings or ImGuiWindowFlags.NoNavFocus
    }
}

