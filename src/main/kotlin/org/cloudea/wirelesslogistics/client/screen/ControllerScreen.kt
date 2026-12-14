package org.cloudea.wirelesslogistics.client.screen

import imgui.extension.imnodes.ImNodes
import imgui.extension.imnodes.ImNodesContext
import net.minecraft.client.gui.GuiGraphics
import net.minecraft.client.gui.screens.Screen
import net.minecraft.network.chat.Component
import org.cloudea.wirelesslogistics.block.entity.ControllerBlockEntity
import org.cloudea.wirelesslogistics.client.ClientHooks
import org.cloudea.wirelesslogistics.client.editor.EditorWindow
import org.cloudea.wirelesslogistics.client.editor.GraphEditor
import org.cloudea.wirelesslogistics.client.imgui.Gui

class ControllerScreen(val tile: ControllerBlockEntity) : Screen(Component.literal("Logistics Controller")) {
    init {
        // imgui must exist before we can create the node editor context
        Gui.init()
    }

    private val nodeContext = ImNodesContext()
    internal val editor = GraphEditor(tile, nodeContext)
    val window = EditorWindow(tile, editor)
    private var closed = false

    // init() runs again on every window resize, the graph only needs to be fetched once
    override fun added() {
        super.added()
        if (closed) {
            // back from another screen that remembered this one (JEI's recipes): its editor is gone, open a new one
            minecraft?.tell { ClientHooks.openControllerScreen(tile) }
            return
        }
        tile.requestGraph()
    }

    override fun init() {
        minecraft?.mouseHandler?.releaseMouse()
    }

    // the world keeps running in single player while the editor is open: the graph works and its activity shows
    override fun isPauseScreen(): Boolean = false

    // imgui is drawn on top of the whole frame in renderImGui (after toasts and overlays), not here
    override fun render(graphics: GuiGraphics, mouseX: Int, mouseY: Int, partialTick: Float) = Unit

    // imgui draws the whole screen, the vanilla blurred background would only waste time
    override fun renderBackground(graphics: GuiGraphics, mouseX: Int, mouseY: Int, partialTick: Float) = Unit

    /**
     * Draws the editor. Called at the very end of the frame, so nothing vanilla renders over it.
     */
    fun renderImGui() {
        if (closed) return
        minecraft?.mainRenderTarget?.bindWrite(true)
        org.cloudea.wirelesslogistics.client.imgui.ItemIcons.renderPending()
        minecraft?.mainRenderTarget?.bindWrite(true)
        ImNodes.editorContextSet(nodeContext)
        Gui.frame(window::render)
    }

    /**
     * Called whenever the screen goes away: closed with escape, or replaced when a block selection starts.
     */
    override fun removed() {
        if (!closed) {
            closed = true
            // another screen may take over in the middle of our frame (a mod opening its own screen from a
            // button): the node editor context is still in use until the frame ends
            Gui.afterFrame {
                ImNodes.editorContextSet(nodeContext)
                editor.pushUpdate()
                window.saveLayout()
                tile.closeEditor()
                nodeContext.destroy()
                org.cloudea.wirelesslogistics.client.imgui.ItemIcons.clear()
            }
        }
        super.removed()
    }
}
