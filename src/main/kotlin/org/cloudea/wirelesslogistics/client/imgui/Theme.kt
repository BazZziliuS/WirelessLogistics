package org.cloudea.wirelesslogistics.client.imgui

import imgui.ImGui
import imgui.ImGuiStyle
import imgui.extension.imnodes.ImNodes
import imgui.extension.imnodes.flag.ImNodesColorStyle
import imgui.flag.ImGuiCol

/**
 * Colors of the editor, close to the dark "New UI" theme of IntelliJ IDEA.
 * Colors are `0xRRGGBB`, [rgba] turns them into the packed ABGR ints imgui wants.
 */
object Theme {
    const val CANVAS = 0x1E1F22
    const val PANEL = 0x2B2D30
    const val PANEL_BORDER = 0x1E1F22
    const val SEPARATOR = 0x393B40
    const val INPUT = 0x1E1F22
    const val INPUT_BORDER = 0x4E5157
    const val HOVER = 0x393B40
    const val PRESSED = 0x43454A
    const val TEXT = 0xDFE1E5
    const val TEXT_DIM = 0x868A91
    const val ACCENT = 0x3574F0
    const val ACCENT_HOVER = 0x4682FA
    const val SELECTION = 0x2E436E
    const val NODE = 0x2B2D30
    const val NODE_HOVER = 0x313337
    const val GRID = 0x26282B
    const val ERROR = 0xDB5C5C
    const val WARNING = 0xE5A445
    const val SUCCESS = 0x5FB865

    /** Node categories, the colors IDEA uses for its icons **/
    private val categoryColors = mapOf(
        "world" to 0x5FB865,
        "items" to 0x548AF7,
        "fluids" to 0x3FA9D9,
        "chemicals" to 0x7CC47A,
        "logic" to 0xE06C6C,
        "me" to 0x8C7CE0,
        "rs" to 0x4FA3A0,
        "create" to 0xC98A4B,
        "draconic" to 0xB45CE6,
        "computers" to 0xC9A15A,
        "power" to 0xE0B04C,
        "utilities" to 0xA571E6,
        "functions" to 0x3FB6B6,
    )

    fun categoryColor(category: String?): Int = categoryColors[category] ?: 0x6F737A

    /** Packs `0xRRGGBB` with an alpha into imgui's ABGR int **/
    fun rgba(rgb: Int, alpha: Float = 1f): Int {
        val r = rgb shr 16 and 0xFF
        val g = rgb shr 8 and 0xFF
        val b = rgb and 0xFF
        val a = (alpha.coerceIn(0f, 1f) * 255).toInt()
        return (a shl 24) or (b shl 16) or (g shl 8) or r
    }

    /** Mixes [rgb] towards [with], `amount` 0 keeps [rgb] **/
    fun mix(rgb: Int, with: Int, amount: Float): Int {
        fun channel(shift: Int): Int {
            val a = rgb shr shift and 0xFF
            val b = with shr shift and 0xFF
            return (a + (b - a) * amount).toInt().coerceIn(0, 255) shl shift
        }
        return channel(16) or channel(8) or channel(0)
    }

    /** Sizes in logical pixels, [Gui] scales them for the screen **/
    fun applyStyle(style: ImGuiStyle) {
        style.windowPadding.set(10f, 8f)
        style.framePadding.set(8f, 4f)
        style.itemSpacing.set(8f, 6f)
        style.itemInnerSpacing.set(6f, 4f)
        style.cellPadding.set(6f, 4f)
        style.indentSpacing = 16f
        style.scrollbarSize = 10f
        style.grabMinSize = 8f
        style.windowBorderSize = 0f
        style.childBorderSize = 0f
        style.popupBorderSize = 1f
        style.frameBorderSize = 1f
        style.tabBorderSize = 0f
        style.windowRounding = 0f
        style.childRounding = 0f
        style.frameRounding = 4f
        style.popupRounding = 6f
        style.scrollbarRounding = 6f
        style.grabRounding = 4f
        style.tabRounding = 4f

        color(ImGuiCol.Text, TEXT)
        color(ImGuiCol.TextDisabled, TEXT_DIM)
        color(ImGuiCol.WindowBg, PANEL)
        color(ImGuiCol.ChildBg, PANEL)
        color(ImGuiCol.PopupBg, PANEL)
        color(ImGuiCol.Border, SEPARATOR)
        color(ImGuiCol.BorderShadow, 0, 0f)
        color(ImGuiCol.FrameBg, INPUT)
        color(ImGuiCol.FrameBgHovered, INPUT)
        color(ImGuiCol.FrameBgActive, INPUT)
        color(ImGuiCol.TitleBg, PANEL)
        color(ImGuiCol.TitleBgActive, PANEL)
        color(ImGuiCol.TitleBgCollapsed, PANEL)
        color(ImGuiCol.MenuBarBg, PANEL)
        color(ImGuiCol.ScrollbarBg, PANEL, 0f)
        color(ImGuiCol.ScrollbarGrab, 0x5A5D63, 0.6f)
        color(ImGuiCol.ScrollbarGrabHovered, 0x5A5D63)
        color(ImGuiCol.ScrollbarGrabActive, 0x6F737A)
        color(ImGuiCol.CheckMark, ACCENT)
        color(ImGuiCol.SliderGrab, ACCENT)
        color(ImGuiCol.SliderGrabActive, ACCENT_HOVER)
        color(ImGuiCol.Button, PANEL)
        color(ImGuiCol.ButtonHovered, HOVER)
        color(ImGuiCol.ButtonActive, PRESSED)
        color(ImGuiCol.Header, SELECTION)
        color(ImGuiCol.HeaderHovered, HOVER)
        color(ImGuiCol.HeaderActive, SELECTION)
        color(ImGuiCol.Separator, SEPARATOR)
        color(ImGuiCol.SeparatorHovered, ACCENT)
        color(ImGuiCol.SeparatorActive, ACCENT)
        color(ImGuiCol.ResizeGrip, 0, 0f)
        color(ImGuiCol.ResizeGripHovered, ACCENT)
        color(ImGuiCol.ResizeGripActive, ACCENT)
        color(ImGuiCol.Tab, PANEL)
        color(ImGuiCol.TabHovered, HOVER)
        color(ImGuiCol.TabActive, SELECTION)
        color(ImGuiCol.TextSelectedBg, ACCENT, 0.45f)
        color(ImGuiCol.NavHighlight, ACCENT)
        color(ImGuiCol.ModalWindowDimBg, 0, 0.4f)
    }

    private fun color(index: Int, rgb: Int, alpha: Float = 1f) {
        ImGui.getStyle().setColor(index, rgb shr 16 and 0xFF, rgb shr 8 and 0xFF, rgb and 0xFF, (alpha * 255).toInt())
    }

    private val nodeColors = listOf(
        ImNodesColorStyle.NodeBackground to rgba(NODE),
        ImNodesColorStyle.NodeBackgroundHovered to rgba(NODE_HOVER),
        ImNodesColorStyle.NodeBackgroundSelected to rgba(NODE_HOVER),
        ImNodesColorStyle.NodeOutline to rgba(0x43454A),
        ImNodesColorStyle.Link to rgba(0x6F737A),
        ImNodesColorStyle.LinkHovered to rgba(ACCENT_HOVER),
        ImNodesColorStyle.LinkSelected to rgba(ACCENT),
        ImNodesColorStyle.Pin to rgba(0x868A91),
        ImNodesColorStyle.PinHovered to rgba(TEXT),
        ImNodesColorStyle.BoxSelector to rgba(ACCENT, 0.15f),
        ImNodesColorStyle.BoxSelectorOutline to rgba(ACCENT, 0.8f),
        ImNodesColorStyle.GridBackground to rgba(CANVAS),
        ImNodesColorStyle.GridLine to rgba(GRID),
        ImNodesColorStyle.MiniMapBackground to rgba(PANEL, 0.85f),
        ImNodesColorStyle.MiniMapBackgroundHovered to rgba(PANEL, 0.95f),
        ImNodesColorStyle.MiniMapOutline to rgba(SEPARATOR),
        ImNodesColorStyle.MiniMapOutlineHovered to rgba(INPUT_BORDER),
        ImNodesColorStyle.MiniMapNodeBackground to rgba(0x4E5157),
        ImNodesColorStyle.MiniMapNodeBackgroundHovered to rgba(0x6F737A),
        ImNodesColorStyle.MiniMapNodeBackgroundSelected to rgba(ACCENT),
        ImNodesColorStyle.MiniMapNodeOutline to rgba(0x6F737A),
        ImNodesColorStyle.MiniMapLink to rgba(0x6F737A),
        ImNodesColorStyle.MiniMapLinkSelected to rgba(ACCENT),
        ImNodesColorStyle.MiniMapCanvas to rgba(CANVAS, 0.5f),
        ImNodesColorStyle.MiniMapCanvasOutline to rgba(SEPARATOR),
    )

    /** Node editor colors, pushed around a node editor and popped with [popNodeColors] **/
    fun pushNodeColors() = nodeColors.forEach { (index, color) -> ImNodes.pushColorStyle(index, color) }

    fun popNodeColors() = repeat(nodeColors.size) { ImNodes.popColorStyle() }
}
