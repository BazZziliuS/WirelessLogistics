package org.cloudea.wirelesslogistics.client.imgui

import com.mojang.blaze3d.platform.GlStateManager
import imgui.ImFont
import imgui.ImFontConfig
import imgui.ImGui
import imgui.extension.imnodes.ImNodes
import imgui.extension.imnodes.flag.ImNodesStyleFlags
import imgui.flag.ImGuiConfigFlags
import imgui.gl3.ImGuiImplGl3
import imgui.glfw.ImGuiImplGlfw
import net.minecraft.client.Minecraft
import org.cloudea.wirelesslogistics.config.ClientConfig
import org.cloudea.wirelesslogistics.util.info
import org.cloudea.wirelesslogistics.util.warn
import org.lwjgl.glfw.GLFW
import org.lwjgl.opengl.GL11

/**
 * Owns the imgui / imnodes contexts and their GLFW + OpenGL backends, the fonts and the UI scale.
 */
object Gui {
    /** Font size in logical pixels **/
    private const val FONT_SIZE = 15f

    private val handle: Long get() = Minecraft.getInstance().window.window
    private val imGuiGlfw = ImGuiImplGlfw()
    private val imGuiGl3 = ImGuiImplGl3()
    private var initialized = false

    /** True once imgui has been created **/
    internal val isInitialized: Boolean get() = initialized

    /**
     * Test hook: runs after the GLFW backend polled the input and before imgui uses it,
     * so automated tests can feed mouse/keyboard state without a focused window. Always null in normal play.
     */
    @JvmStatic
    internal var inputHook: (() -> Unit)? = null

    /**
     * Size multiplier of the whole UI. imgui works in physical pixels, so on a 4K screen the default
     * sizes would be unreadable. Derived from the OS content scale and the window height.
     */
    var scale: Float = 1f
        private set

    /**
     * Extra multiplier while the zoomed node canvas is drawn, so every [dp] size inside the canvas follows the zoom.
     * Always 1 outside of it.
     */
    internal var contentZoom: Float = 1f

    /** The UI font (text + icons) **/
    lateinit var uiFont: ImFont
        private set

    /**
     * Fonts for the zoomed canvas: the same font at 1x and [CANVAS_FONT_FACTOR]x the UI size. Zooming scales the
     * smaller one down or the bigger one up, so text stays sharp at every zoom level.
     */
    private lateinit var canvasFont: ImFont
    private lateinit var canvasFontLarge: ImFont

    /** Size factor of the large canvas font **/
    private const val CANVAS_FONT_FACTOR = 2f

    /** JetBrains Mono (SIL OFL 1.1), bundled because the imgui default font has no Cyrillic **/
    private val textFont: ByteArray? by lazy { readFont("JetBrainsMono-Regular.ttf") }

    /** Font Awesome 4.7 (SIL OFL 1.1), merged into the text font for [Icons] **/
    private val iconFont: ByteArray? by lazy { readFont("FontAwesome.ttf") }

    /** Only the icons [Icons] names, a few dozen glyphs instead of the whole Font Awesome block **/
    private val iconRanges: ShortArray by lazy {
        val codes = Icons::class.java.declaredFields
            .filter { it.type == String::class.java }
            .mapNotNull { field -> runCatching { field.isAccessible = true; field.get(null) as? String }.getOrNull() }
            .flatMap { it.toList() }.map { it.code }.filter { it in Icons.FIRST..Icons.LAST }.toSortedSet()
        val ranges = ArrayList<Short>()
        for (code in codes) {
            ranges += code.toShort()
            ranges += code.toShort()
        }
        ranges += 0
        ranges.toShortArray()
    }

    /** Latin, Cyrillic, general punctuation (… — «») and arrows **/
    private val textRanges = intArrayOf(0x0020, 0x00FF, 0x0400, 0x052F, 0x2000, 0x206F, 0x2190, 0x21FF, 0x2DE0, 0x2DFF, 0xA640, 0xA69F, 0)
        .map(Int::toShort).toShortArray()

    fun init() {
        if (initialized) return
        ImGui.createContext()
        val io = ImGui.getIO()
        io.iniFilename = null // the layout is not saved, the editor builds it every frame
        io.addConfigFlags(ImGuiConfigFlags.NavEnableKeyboard)
        Theme.applyStyle(ImGui.getStyle())
        imGuiGlfw.init(handle, true)
        ImNodes.createContext()
        ImNodes.getStyle().setFlags(ImNodesStyleFlags.NodeOutline or ImNodesStyleFlags.GridLines)
        applyScale(targetScale())
        withCleanTextureUpload {
            // Minecraft runs an OpenGL 3.2 core context, GLSL 150 works everywhere (macOS included)
            imGuiGl3.init("#version 150")
        }
        initialized = true
        info { "Created the imgui context (ui scale ${scale}x)" }
    }

    /** Runs [frame] between the start and the end of an imgui frame **/
    /** True between [startFrame] and [endFrame]: imgui and imnodes state must not be torn down then **/
    var inFrame = false
        private set

    private val afterFrame = ArrayList<() -> Unit>()

    /** Runs [task] now, or right after the current frame if one is being drawn **/
    fun afterFrame(task: () -> Unit) {
        if (inFrame) afterFrame += task else task()
    }

    inline fun frame(frame: () -> Unit) {
        startFrame()
        try {
            frame()
        } finally {
            endFrame()
        }
    }

    fun startFrame() {
        updateScale()
        imGuiGlfw.newFrame()
        inputHook?.invoke()
        ImGui.newFrame()
        inFrame = true
    }

    fun endFrame() {
        ImGui.render()
        imGuiGl3.renderDrawData(ImGui.getDrawData())
        inFrame = false
        if (afterFrame.isNotEmpty()) {
            val tasks = afterFrame.toList()
            afterFrame.clear()
            tasks.forEach { it() }
        }
    }

    private fun readFont(name: String): ByteArray? =
        Gui::class.java.getResourceAsStream("/assets/wirelesslogistics/font/$name")?.use { it.readBytes() }
            ?: null.also { warn { "UI font $name is missing" } }

    /**
     * The scale the UI should have for the current window: the OS DPI scale (125%, 150%, ...) or the window
     * height relative to 1080p, whatever is bigger, in quarter steps.
     */
    private fun targetScale(): Float {
        val configured = ClientConfig.uiScale
        if (configured > 0f) return configured.coerceIn(0.5f, 4f)
        val x = FloatArray(1)
        val y = FloatArray(1)
        GLFW.glfwGetWindowContentScale(handle, x, y)
        val width = IntArray(1)
        val height = IntArray(1)
        GLFW.glfwGetFramebufferSize(handle, width, height)
        var raw = maxOf(1f, x[0], height[0] / 1080f)
        // small windows (laptops, a game window that is not maximized) get a smaller UI, down to 75%
        val fit = minOf(height[0] / 720f, width[0] / 1280f)
        if (fit < 1f) raw = minOf(raw, maxOf(0.75f, fit * maxOf(1f, x[0])))
        // keep room for the side panels: a 1600 px window on a 175% monitor would otherwise only be ~900 px wide
        // in UI pixels and fall into the compact layout, while a smaller window (smaller UI) would not
        val compactWidth = ClientConfig.compactWidth
        if (compactWidth > 0) raw = minOf(raw, maxOf(1f, width[0] / (compactWidth + 100f)))
        return (kotlin.math.floor(raw * 4f) / 4f).coerceAtLeast(0.75f)
    }

    /** Follows the window to another monitor / resolution **/
    private fun updateScale() {
        val target = targetScale()
        if (target != scale) {
            applyScale(target)
            withCleanTextureUpload { imGuiGl3.updateFontsTexture() }
            info { "UI scale changed to ${scale}x" }
        }
    }

    /**
     * Rebuilds the fonts at the new size and scales every imgui / imnodes size. Must run outside a frame.
     */
    private fun applyScale(newScale: Float) {
        // scaleAllSizes multiplies the current sizes, so only apply the change
        val ratio = newScale / scale
        scale = newScale
        buildFonts(newScale)
        ImGui.getStyle().scaleAllSizes(ratio)

        nodeStyleZoom = -1f
        applyNodeStyle(1f)
    }

    private var nodeStyleZoom = -1f

    /** Sizes of the node editor for the canvas [zoom], cheap to call every frame **/
    fun applyNodeStyle(zoom: Float) {
        if (zoom == nodeStyleZoom) return
        nodeStyleZoom = zoom
        val s = scale * zoom
        val nodes = ImNodes.getStyle()
        nodes.setGridSpacing(24f * s)
        nodes.setNodeCornerRounding(6f * s)
        nodes.setNodePadding(12f * s, 7f * s)
        nodes.setNodeBorderThickness(1f * s)
        nodes.setLinkThickness(2.5f * s)
        nodes.setLinkLineSegmentsPerLength(0.1f / s)
        nodes.setLinkHoverDistance(8f * s)
        nodes.setPinCircleRadius(4.5f * s)
        nodes.setPinQuadSideLength(8f * s)
        nodes.setPinTriangleSideLength(10f * s)
        nodes.setPinLineThickness(1.5f * s)
        nodes.setPinHoverRadius(10f * s)
        nodes.setPinOffset(0f)
        nodes.setMiniMapPadding(6f * scale, 6f * scale)
        nodes.setMiniMapOffset(8f * scale, 8f * scale)
    }

    /** Pushes the font for the canvas at [zoom], pop it with [ImGui.popFont] **/
    fun pushCanvasFont(zoom: Float) {
        val font = if (zoom > 1.01f) canvasFontLarge else canvasFont
        // the font scale is read when the font is pushed
        font.scale = if (zoom > 1.01f) zoom / CANVAS_FONT_FACTOR else zoom
        ImGui.pushFont(font)
    }

    private fun buildFonts(scale: Float) {
        val fonts = ImGui.getIO().fonts
        fonts.clear()
        uiFont = addFont(FONT_SIZE * scale)
        canvasFont = addFont(FONT_SIZE * scale)
        canvasFontLarge = addFont(FONT_SIZE * scale * CANVAS_FONT_FACTOR)
        fonts.build()
    }

    /** The text font with the icons merged in, at [size] physical pixels **/
    private fun addFont(size: Float): ImFont {
        val fonts = ImGui.getIO().fonts
        val text = textFont
        val config = ImFontConfig()
        config.oversampleH = 2
        config.oversampleV = 1
        config.pixelSnapH = true
        val font = if (text != null) {
            // Latin + Cyrillic, so translated (e.g. Russian) labels render
            fonts.addFontFromMemoryTTF(text, size, config, textRanges)
        } else {
            config.sizePixels = size * 13f / FONT_SIZE
            fonts.addFontDefault(config)
        }
        config.destroy()

        val icons = iconFont
        if (icons != null) {
            val iconConfig = ImFontConfig()
            iconConfig.mergeMode = true
            iconConfig.pixelSnapH = true
            iconConfig.glyphMinAdvanceX = size // icons line up as a column
            fonts.addFontFromMemoryTTF(icons, size * (FONT_SIZE - 1f) / FONT_SIZE, iconConfig, iconRanges)
            iconConfig.destroy()
        }
        return font
    }

    /**
     * Uploading a texture with raw GL calls breaks unless the unpack state is the default one, but Minecraft leaves
     * row length / skip values behind after its own uploads, which turns the imgui font atlas into garbage
     * (no window backgrounds, dotted text). imgui also binds its texture behind GlStateManager's back.
     */
    private inline fun withCleanTextureUpload(upload: () -> Unit) {
        GlStateManager._pixelStore(GL11.GL_UNPACK_ROW_LENGTH, 0)
        GlStateManager._pixelStore(GL11.GL_UNPACK_SKIP_PIXELS, 0)
        GlStateManager._pixelStore(GL11.GL_UNPACK_SKIP_ROWS, 0)
        GlStateManager._pixelStore(GL11.GL_UNPACK_ALIGNMENT, 4)
        upload()
        // Leave texture 0 bound and make GlStateManager's cache agree with it
        GL11.glBindTexture(GL11.GL_TEXTURE_2D, 0)
        GlStateManager._bindTexture(-1)
        GlStateManager._bindTexture(0)
    }
}

/** Logical pixels to physical pixels, see [Gui.scale] **/
internal val Float.dp: Float get() = this * Gui.scale * Gui.contentZoom
internal val Int.dp: Float get() = this * Gui.scale * Gui.contentZoom

private val textSize = imgui.ImVec2()

/** Width of [text] in the current font **/
internal fun textWidth(text: String): Float {
    ImGui.calcTextSize(textSize, text)
    return textSize.x
}
