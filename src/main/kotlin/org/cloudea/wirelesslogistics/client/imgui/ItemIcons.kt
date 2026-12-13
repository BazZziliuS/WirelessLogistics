package org.cloudea.wirelesslogistics.client.imgui

import com.mojang.blaze3d.pipeline.TextureTarget
import com.mojang.blaze3d.platform.Lighting
import com.mojang.blaze3d.systems.RenderSystem
import com.mojang.blaze3d.vertex.VertexSorting
import imgui.ImGui
import net.minecraft.client.Minecraft
import net.minecraft.client.gui.GuiGraphics
import net.minecraft.world.item.Item
import net.minecraft.world.item.ItemStack
import net.minecraft.world.item.Items
import org.joml.Matrix4f

/**
 * Minecraft item icons for imgui: each item is drawn once into its own small texture, imgui shows that texture.
 *
 * Drawing happens between imgui frames ([renderPending]): asking for an icon in the middle of a frame only queues
 * it, the frame shows nothing for it yet and the next one has it.
 */
object ItemIcons {
    /** Pixels of a cached icon: sharp up to 4K with zoom **/
    private const val SIZE = 64
    private const val MAX_CACHED = 768

    /** In access order: the least recently drawn icon goes first when the cache is full **/
    private val icons = LinkedHashMap<Item, TextureTarget>(64, 0.75f, true)
    private val pending = LinkedHashSet<Item>()

    /** Draws the icon of [item] as a [size] x [size] imgui image; false while it is not ready (or there is none) **/
    fun draw(item: Item, size: Float): Boolean {
        if (item == Items.AIR) return false
        val target = icons[item]
        if (target == null) {
            pending += item
            return false
        }
        // framebuffer textures are upside down for imgui
        ImGui.image(target.colorTextureId, size, size, 0f, 1f, 1f, 0f)
        return true
    }

    /** Renders the queued icons, called right before an imgui frame starts **/
    fun renderPending() {
        if (pending.isEmpty()) return
        val mc = Minecraft.getInstance()
        RenderSystem.backupProjectionMatrix()
        val modelView = RenderSystem.getModelViewStack()
        modelView.pushMatrix()
        try {
            RenderSystem.setProjectionMatrix(Matrix4f().setOrtho(0f, 16f, 16f, 0f, 1000f, 21000f), VertexSorting.ORTHOGRAPHIC_Z)
            modelView.translation(0f, 0f, -11000f)
            RenderSystem.applyModelViewMatrix()
            Lighting.setupFor3DItems()
            for (item in pending) {
                if (icons.size >= MAX_CACHED) {
                    val eldest = icons.entries.iterator()
                    eldest.next().value.destroyBuffers()
                    eldest.remove()
                }
                val target = TextureTarget(SIZE, SIZE, true, Minecraft.ON_OSX)
                target.setClearColor(0f, 0f, 0f, 0f)
                target.clear(Minecraft.ON_OSX)
                target.bindWrite(true)
                val graphics = GuiGraphics(mc, mc.renderBuffers().bufferSource())
                graphics.renderItem(ItemStack(item), 0, 0)
                graphics.flush()
                icons[item] = target
            }
        } finally {
            pending.clear()
            modelView.popMatrix()
            RenderSystem.applyModelViewMatrix()
            RenderSystem.restoreProjectionMatrix()
            mc.mainRenderTarget.bindWrite(true)
        }
    }

    /** Frees every texture (the editor closed) **/
    fun clear() {
        icons.values.forEach { it.destroyBuffers() }
        icons.clear()
    }
}
