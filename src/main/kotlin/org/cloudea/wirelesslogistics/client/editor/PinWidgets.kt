package org.cloudea.wirelesslogistics.client.editor

import imgui.ImGui
import imgui.type.ImInt
import imgui.type.ImString
import net.minecraft.core.BlockPos
import net.minecraft.core.Direction
import net.minecraft.core.registries.BuiltInRegistries
import net.minecraft.resources.ResourceLocation
import net.minecraft.world.item.ItemStack
import net.minecraft.world.item.Items
import org.cloudea.wirelesslogistics.client.imgui.Gui
import org.cloudea.wirelesslogistics.client.imgui.Icons
import org.cloudea.wirelesslogistics.client.imgui.dp
import org.cloudea.wirelesslogistics.client.imgui.textWidth
import org.cloudea.wirelesslogistics.client.selection.BlockSelection
import org.cloudea.wirelesslogistics.graph.Type
import org.cloudea.wirelesslogistics.graph.node.Selectable
import org.cloudea.wirelesslogistics.graph.pin.CapabilityPin
import org.cloudea.wirelesslogistics.graph.pin.VarPin
import org.cloudea.wirelesslogistics.integration.jei.JeiCompat
import org.lwjgl.glfw.GLFW

/** Set when a value was edited in a widget, the editor sends the graph once the widget is released **/
internal object PendingEdits {
    @Volatile
    var changed = false
}

private val intBuffer = IntArray(1)
private val floatBuffer = FloatArray(1)
// room for an item with its data (a Filter matching items with NBT)
private val stringBuffer = ImString(1024)
private val blockPosBuffer = IntArray(3)
private val currentFace = ImInt()
private val currentChoice = ImInt()
private val faces: Array<String> get() = Direction.entries.map(EditorLang::face).toTypedArray()

/**
 * A combo box whose list opens at the normal UI size: inside the zoomed canvas the preview follows the zoom, but a
 * list at 200% (or 40%) would be awkward to use.
 */
internal fun comboBox(label: String, current: ImInt, items: Array<String>): Boolean {
    var changed = false
    // the field is as wide as its longest option with some room to spare: inside a node the node grows to fit,
    // in the properties panel up to the width there is
    val longest = items.maxOfOrNull { textWidth(it) } ?: 0f
    val needed = longest + ImGui.getFrameHeight() + ImGui.getStyle().framePaddingX * 4
    if (NodeRenderer.context.insideNode) ImGui.setNextItemWidth(maxOf(ImGui.calcItemWidth(), needed))
    else ImGui.setNextItemWidth(maxOf(ImGui.calcItemWidth(), minOf(needed, ImGui.getContentRegionAvailX())))
    // the list is at least as wide as its longest option at the UI size, no option gets cut off
    ImGui.pushFont(Gui.uiFont)
    val style = ImGui.getStyle()
    val listWidth = (items.maxOfOrNull { textWidth(it) } ?: 0f) + style.windowPaddingX * 2 + style.framePaddingX * 4 + style.scrollbarSize + 12.dp
    ImGui.popFont()
    ImGui.setNextWindowSize(maxOf(ImGui.calcItemWidth(), listWidth), 0f)
    if (ImGui.beginCombo(label, items.getOrElse(current.get()) { "" }, imgui.flag.ImGuiComboFlags.HeightLarge)) {
        ImGui.pushFont(Gui.uiFont)
        for ((index, item) in items.withIndex()) {
            if (ImGui.selectable(item, index == current.get())) {
                current.set(index)
                changed = true
            }
        }
        ImGui.popFont()
        ImGui.endCombo()
    }
    return changed
}

internal fun CapabilityPin.drawValue() {
    if (slots > 0) {
        if (ImGui.beginListBox("${EditorLang.text("inventory")}##inventory")) {
            for (i in 0 until slots) {
                val item = getStackInSlot(i)
                if (item.isEmpty) continue
                ImGui.text("${item.count} × ${item.hoverName.string}")
                recipeKeys(item)
            }
            ImGui.endListBox()
        }
    }
    if (maxEnergyStored > 0) ImGui.text(EditorLang.text("energy", this.energyStored))
    for (tank in 0 until tanks) {
        val fluid = getFluidInTank(tank)
        val name = if (fluid.isEmpty) EditorLang.text("empty") else fluid.hoverName.string
        ImGui.text(EditorLang.text("fluid", name, fluid.amount, getTankCapacity(tank)))
    }
}

/** The item a text names (`minecraft:iron_ingot`), null for anything else **/
private fun itemOf(text: String?): ItemStack? {
    if (text.isNullOrBlank() || !JeiCompat.isAvailable) return null
    val id = ResourceLocation.tryParse(text.trim()) ?: return null
    val item = BuiltInRegistries.ITEM.getOptional(id).orElse(null) ?: return null
    return if (item == Items.AIR) null else ItemStack(item)
}

/** While the last widget is hovered: R opens the recipes of [stack] in JEI, U its uses **/
private fun recipeKeys(stack: ItemStack) {
    if (!JeiCompat.isAvailable || !ImGui.isItemHovered()) return
    ImGui.setTooltip(EditorLang.text("jei.hint"))
    when {
        ImGui.isKeyPressed(GLFW.GLFW_KEY_R, false) -> JeiCompat.open(stack, uses = false)
        ImGui.isKeyPressed(GLFW.GLFW_KEY_U, false) -> JeiCompat.open(stack, uses = true)
    }
}

/** The display name of a value pin, without the " in" / " out" suffix **/
internal val VarPin.label: String get() = EditorLang.pin(name.replace(" in", "").replace(" out", ""))

/**
 * An editor widget for the value of a pin. With [showLabel] the name is drawn after the widget (inside nodes),
 * without it the widget has no label (the properties table has its own column for it).
 */
internal fun VarPin.drawValue(showLabel: Boolean = true, drawSelectable: Boolean = true) {
    val label = if (showLabel) "$label##$id" else "##$id"
    var updated = false
    when (type) {
        Type.NULL -> Unit
        Type.INT -> {
            val options = choices
            if (options != null) {
                currentChoice.set((value as? Int ?: 0).coerceIn(0, options.size - 1))
                if (comboBox(label, currentChoice, options.map(EditorLang::choice).toTypedArray())) {
                    value = currentChoice.get()
                    updated = true
                }
            } else {
                intBuffer[0] = value as? Int ?: 0
                if (ImGui.dragInt(label, intBuffer)) {
                    value = intBuffer[0]
                    updated = true
                }
            }
        }
        Type.FLOAT -> {
            floatBuffer[0] = value as? Float ?: 0f
            if (ImGui.dragFloat(label, floatBuffer, 0.05f)) {
                value = floatBuffer[0]
                updated = true
            }
        }
        Type.BOOLEAN -> {
            val current = value as? Boolean ?: false
            if (ImGui.checkbox(label, current)) {
                value = !current
                updated = true
            }
        }
        Type.STRING -> {
            // the item an item field names, as its picture
            ItemPicker.kindOf(this)?.let { ItemPicker.iconOf(it, value as? String) }?.let { item ->
                if (org.cloudea.wirelesslogistics.client.imgui.ItemIcons.draw(item, ImGui.getFrameHeight())) ImGui.sameLine()
            }
            stringBuffer.set(value as? String ?: "")
            // ids like minecraft:iron_ingot need room
            ImGui.setNextItemWidth(fieldWidth(150))
            if (ImGui.inputText(label, stringBuffer)) {
                value = stringBuffer.get()
                updated = true
            }
            // an item id (filters, ME nodes): R / U show its recipes, unless the field is being typed in
            if (!ImGui.isItemActive()) itemOf(value as? String)?.let(::recipeKeys)
            // and a search over every item for it
            ItemPicker.kindOf(this)?.let { kind ->
                ItemPicker.button(this, kind)?.let {
                    value = it
                    updated = true
                }
            }
        }
        Type.BLOCK_POS -> {
            val pos = value as? BlockPos ?: BlockPos.ZERO
            blockPosBuffer[0] = pos.x
            blockPosBuffer[1] = pos.y
            blockPosBuffer[2] = pos.z
            // three numbers need room: inside nodes the default width would squeeze them to the edge
            ImGui.setNextItemWidth(fieldWidth(156))
            // drag fields center their numbers, double click (or ctrl + click) types a value
            if (ImGui.dragInt3(label, blockPosBuffer, 0.1f)) {
                value = BlockPos(blockPosBuffer[0], blockPosBuffer[1], blockPosBuffer[2])
                updated = true
            }
            selectButton(drawSelectable)
        }
        Type.BLOCK_FACE -> {
            currentFace.set((value as? Direction ?: Direction.NORTH).ordinal)
            ImGui.setNextItemWidth(fieldWidth(110))
            if (comboBox(label, currentFace, faces)) {
                value = Direction.entries[currentFace.get()]
                updated = true
            }
            // the position row already has the button, it picks both
        }
    }

    if (updated) {
        PendingEdits.changed = true
        // linked value pins mirror this value
        links.values.mapNotNull { parent.graph.findByPin(it) }.filterIsInstance<VarPin>().forEach { it.value = value }
    }
}

/**
 * Width of a field that needs at least [min] pixels. Only inside a node, which grows to fit it: in the properties
 * panel the width it was given (the rest of the row) stays, a wider field would stick out of the panel.
 */
private fun fieldWidth(min: Int): Float {
    val width = ImGui.calcItemWidth()
    return if (NodeRenderer.context.insideNode) maxOf(width, min.dp) else width
}

private fun VarPin.selectButton(enabled: Boolean) {
    val node = parent as? Selectable ?: return
    if (enabled && ImGui.button("${Icons.CROSSHAIRS} ${EditorLang.text("select")}##select_$id")) BlockSelection.start(node)
}
