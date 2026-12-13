package org.cloudea.wirelesslogistics.client.editor

import imgui.ImGui
import imgui.ImGuiListClipper
import imgui.callback.ImListClipperCallback
import imgui.type.ImString
import net.minecraft.client.Minecraft
import net.minecraft.core.registries.BuiltInRegistries
import net.minecraft.world.item.Item
import net.minecraft.world.item.ItemStack
import net.minecraft.world.item.Items
import org.cloudea.wirelesslogistics.client.imgui.Gui
import org.cloudea.wirelesslogistics.client.imgui.Icons
import org.cloudea.wirelesslogistics.client.imgui.ItemIcons
import org.cloudea.wirelesslogistics.client.imgui.Theme
import imgui.flag.ImGuiInputTextFlags
import org.cloudea.wirelesslogistics.client.imgui.dp
import org.cloudea.wirelesslogistics.graph.node.items.FilterNode
import org.cloudea.wirelesslogistics.graph.pin.VarPin

/**
 * Item search for the text fields that name an item: the pattern of a Filter and the item of the ME nodes (count,
 * extract, autocraft). A button next to the field opens a list of every item (or, for a Filter matching tags, every
 * item tag) to search by name or id; picking one writes what that field expects.
 */
internal object ItemPicker {
    /** ME: the item (or fluid) of an ME node, what its network holds and can craft comes first **/
    enum class Kind { ITEM_ID, ITEM_NAME, ITEM_TAG, ITEM_EXACT, ME }

    private class Entry(val item: Item, val value: String, val title: String, val subtitle: String) {
        val haystack = "$title $subtitle".lowercase()
    }

    private val search = ImString(128)

    /** For tests: the pin whose picker opens on the next frame, with this search **/
    internal var openRequest = -1
    internal var openQuery = ""

    /** For tests: x, y, width, height of the last drawn picker **/
    internal var popupRect: FloatArray? = null
    private var entries: Map<Kind, List<Entry>> = emptyMap()
    private var entriesLanguage: String? = null
    private var shownQuery: String? = null
    private var shownKind: Kind? = null
    private var shownNetwork: Any? = null
    private var shown: List<Entry> = emptyList()

    /** The last answer about each ME node's network, by node id **/
    private val meContents = HashMap<Int, org.cloudea.wirelesslogistics.network.packet.MeContentsPacket>()
    private var meNetworkEntries: Pair<org.cloudea.wirelesslogistics.network.packet.MeContentsPacket, List<Entry>>? = null

    /** For tests: the last answer about the network of node [nodeId] **/
    internal fun networkAnswer(nodeId: Int) = meContents[nodeId]

    /** The server's answer to [requestMeContents] **/
    fun receive(packet: org.cloudea.wirelesslogistics.network.packet.MeContentsPacket) {
        meContents[packet.nodeId] = packet
        shownQuery = null
    }

    private fun requestMeContents(pin: VarPin) {
        val tile = pin.parent.graph.tile
        val level = tile.level ?: return
        meContents.remove(pin.parent.id)
        net.neoforged.neoforge.network.PacketDistributor.sendToServer(
            org.cloudea.wirelesslogistics.network.packet.MeContentsRequestPacket(level.dimension(), tile.blockPos, pin.parent.id))
    }

    /** What the field of [pin] names, null if it is not an item field **/
    fun kindOf(pin: VarPin): Kind? {
        val node = pin.parent
        return when {
            node is FilterNode && pin === node.NameRegex -> when (node.Match.choice) {
                FilterNode.ID -> Kind.ITEM_ID
                FilterNode.TAG -> Kind.ITEM_TAG
                FilterNode.ITEM -> Kind.ITEM_EXACT
                else -> Kind.ITEM_NAME
            }
            pin.name == "item in" -> Kind.ME
            else -> null
        }
    }

    /** The search button after the field of [pin] and its popup; the picked value, or null **/
    fun button(pin: VarPin, kind: Kind): String? {
        val popup = "item_picker_${pin.id}"
        ImGui.sameLine()
        if (ImGui.button("${Icons.SEARCH}##pick_${pin.id}")) {
            search.set("")
            open(popup, pin, kind)
        }
        if (openRequest == pin.id) {
            openRequest = -1
            search.set(openQuery)
            open(popup, pin, kind)
        }
        if (ImGui.isItemHovered()) ImGui.setTooltip(EditorLang.text(if (kind == Kind.ITEM_TAG) "pick.tag" else "pick.item"))
        if (!ImGui.beginPopup(popup)) return null
        // the list opens at the normal UI size, also inside a zoomed canvas
        ImGui.pushFont(Gui.uiFont)
        var picked: String? = null
        try {
            picked = drawList(kind, pin.parent.id)
            popupRect = floatArrayOf(ImGui.getWindowPosX(), ImGui.getWindowPosY(), ImGui.getWindowSizeX(), ImGui.getWindowSizeY())
            if (picked != null) ImGui.closeCurrentPopup()
        } finally {
            ImGui.popFont()
            ImGui.endPopup()
        }
        return picked
    }

    private fun open(popup: String, pin: VarPin, kind: Kind) {
        // the inventory may have changed since the last time
        entries = entries - Kind.ITEM_EXACT
        shownQuery = null
        if (kind == Kind.ME) requestMeContents(pin)
        ImGui.openPopup(popup)
    }

    /** The item a field of [kind] names now, for its icon; null if there is none **/
    fun iconOf(kind: Kind, text: String?): Item? {
        val value = text?.trim().orEmpty()
        if (value.isEmpty()) return null
        if (value == iconText && kind == iconKind) return iconItem
        iconText = value
        iconKind = kind
        iconItem = when (kind) {
            Kind.ITEM_ID, Kind.ITEM_EXACT -> net.minecraft.resources.ResourceLocation.tryParse(value.substringBefore('[').trim())
                ?.let { BuiltInRegistries.ITEM.getOptional(it).orElse(null) }
            // an item, else a fluid as its bucket, else the first item of a tag
            Kind.ME -> if (value.startsWith("#")) iconOf(Kind.ITEM_TAG, value).also { iconText = value; iconKind = kind }
                else net.minecraft.resources.ResourceLocation.tryParse(value)?.let { id ->
                    BuiltInRegistries.ITEM.getOptional(id).orElse(null)?.takeIf { it != Items.AIR }
                        ?: BuiltInRegistries.FLUID.getOptional(id).orElse(null)?.bucket
                }
            Kind.ITEM_TAG -> net.minecraft.resources.ResourceLocation.tryParse(value.removePrefix("#"))
                ?.let { BuiltInRegistries.ITEM.getTag(net.minecraft.tags.TagKey.create(net.minecraft.core.registries.Registries.ITEM, it)).orElse(null) }
                ?.firstOrNull()?.value()
            Kind.ITEM_NAME -> entries(Kind.ITEM_NAME).firstOrNull { it.value == value }?.item
        }?.takeIf { it != Items.AIR }
        return iconItem
    }

    private var iconText: String? = null
    private var iconKind: Kind? = null
    private var iconItem: Item? = null

    private fun drawList(kind: Kind, nodeId: Int): String? {
        if (ImGui.isWindowAppearing()) ImGui.setKeyboardFocusHere()
        ImGui.setNextItemWidth(340f.dp)
        val enter = ImGui.inputTextWithHint("##pick_search", "${Icons.SEARCH}  ${EditorLang.text("search")}", search,
            ImGuiInputTextFlags.EnterReturnsTrue)
        if (kind == Kind.ME) {
            // what the network said: still asking, not reachable, or how much it has
            val network = meContents[nodeId]
            // as wide as the search field, longer notes wrap
            ImGui.pushTextWrapPos(ImGui.getCursorPosX() + 340f.dp)
            when {
                network == null -> ImGui.textDisabled(EditorLang.text("pick.me.loading"))
                !network.online -> ImGui.textColored(Theme.rgba(Theme.WARNING), "${Icons.WARNING} ${EditorLang.text("pick.me.offline")}")
                else -> ImGui.textDisabled(EditorLang.count("pick.me.online", network.entries.size))
            }
            ImGui.popTextWrapPos()
        }
        val results = results(kind, search.get(), nodeId)
        if (enter && results.isNotEmpty()) return results.first().value
        if (results.isEmpty()) {
            ImGui.textDisabled(EditorLang.text("pick.empty"))
            return null
        }
        val row = ImGui.getFrameHeight() * 1.3f
        var picked: String? = null
        ImGui.beginChild("##pick_list", 340f.dp, minOf(results.size, 12) * row + ImGui.getStyle().windowPaddingY * 2, false)
        ImGuiListClipper.forEach(results.size, row.toInt(), object : ImListClipperCallback() {
            override fun accept(index: Int) {
                val entry = results[index]
                val y = ImGui.getCursorPosY()
                if (ImGui.selectable("##pick_$index", false, 0, 0f, row - ImGui.getStyle().itemSpacingY)) picked = entry.value
                if (ImGui.isItemHovered()) ImGui.setTooltip("${entry.title}\n${entry.subtitle}")
                ImGui.sameLine(ImGui.getStyle().framePaddingX)
                ImGui.setCursorPosY(y + (row - ImGui.getStyle().itemSpacingY - row * 0.8f) / 2)
                if (!ItemIcons.draw(entry.item, row * 0.8f)) ImGui.dummy(row * 0.8f, row * 0.8f)
                ImGui.sameLine()
                ImGui.setCursorPosY(y + (row - ImGui.getStyle().itemSpacingY - ImGui.getTextLineHeight()) / 2)
                ImGui.text(entry.title)
                ImGui.sameLine()
                ImGui.textColored(Theme.rgba(Theme.TEXT_DIM), entry.subtitle)
                ImGui.setCursorPosY(y + row)
            }
        })
        ImGui.endChild()
        return picked
    }

    /** The entries whose name or id contain every word of [query] **/
    private fun results(kind: Kind, query: String, nodeId: Int): List<Entry> {
        val network = if (kind == Kind.ME) meContents[nodeId] else null
        if (query == shownQuery && kind == shownKind && network === shownNetwork) return shown
        val all = if (network != null && network.online) networkEntries(network) + entries(kind) else entries(kind)
        val words = query.lowercase().split(' ').filter { it.isNotBlank() }
        shown = if (words.isEmpty()) all else all.filter { entry -> words.all { it in entry.haystack } }
        shownQuery = query
        shownKind = kind
        shownNetwork = network
        return shown
    }

    /** The network's items and fluids, most first, with the amount and whether it can be crafted **/
    private fun networkEntries(packet: org.cloudea.wirelesslogistics.network.packet.MeContentsPacket): List<Entry> {
        meNetworkEntries?.let { (from, list) -> if (from === packet) return list }
        val list = packet.entries.mapNotNull { entry ->
            val id = net.minecraft.resources.ResourceLocation.tryParse(entry.id) ?: return@mapNotNull null
            val (icon, name) = if (entry.fluid) {
                val fluid = BuiltInRegistries.FLUID.getOptional(id).orElse(null) ?: return@mapNotNull null
                fluid.bucket to fluidName(fluid)
            } else {
                val item = BuiltInRegistries.ITEM.getOptional(id).orElse(null) ?: return@mapNotNull null
                item to ItemStack(item).hoverName.string
            }
            val amount = if (entry.fluid) EditorLang.text("pick.me.mb", "%,d".format(entry.amount)) else "%,d".format(entry.amount)
            val craft = if (entry.craftable) "  ${Icons.CUBES} ${EditorLang.text("pick.me.craftable")}" else ""
            // the amount right after the name: a long id may be cut off, the amount must not
            Entry(icon, entry.id, "${Icons.DATABASE} $name · $amount$craft", entry.id)
        }
        meNetworkEntries = packet to list
        return list
    }

    private fun fluidName(fluid: net.minecraft.world.level.material.Fluid): String =
        runCatching { fluid.fluidType.description.string }.getOrDefault(BuiltInRegistries.FLUID.getKey(fluid).toString())

    /** Every source fluid, for the ME nodes (they move fluids too) **/
    private fun fluids(): List<Entry> = BuiltInRegistries.FLUID.entrySet()
        .filter { (_, fluid) -> fluid != net.minecraft.world.level.material.Fluids.EMPTY && fluid.isSource(fluid.defaultFluidState()) }
        .map { (key, fluid) ->
            val id = key.location().toString()
            Entry(fluid.bucket, id, "${Icons.category("fluids")} ${fluidName(fluid)}", id)
        }
        .sortedWith(compareBy({ it.subtitle.substringBefore(':') != "minecraft" }, { it.title.lowercase() }))

    private fun entries(kind: Kind): List<Entry> {
        val language = Minecraft.getInstance().languageManager.selected
        if (language != entriesLanguage) {
            entries = emptyMap()
            entriesLanguage = language
            shownQuery = null
        }
        entries[kind]?.let { return it }
        val list = when (kind) {
            Kind.ITEM_TAG -> tags()
            Kind.ITEM_EXACT -> inventory() + items(kind)
            Kind.ME -> items(kind) + fluids()
            else -> items(kind)
        }
        entries = entries + (kind to list)
        return list
    }

    private fun items(kind: Kind): List<Entry> = BuiltInRegistries.ITEM.entrySet()
        .filter { it.value != Items.AIR }
        .map { (key, item) ->
            val id = key.location().toString()
            val name = runCatching { ItemStack(item).hoverName.string }.getOrDefault(id)
            // a Filter matching names takes a regular expression
            val value = if (kind == Kind.ITEM_NAME) escape(name) else id
            Entry(item, value, name, id)
        }
        .sortedWith(compareBy({ it.subtitle.substringBefore(':') != "minecraft" }, { it.title.lowercase() }))

    private fun tags(): List<Entry> = BuiltInRegistries.ITEM.tags
        .toList()
        .mapNotNull { pair ->
            val key = pair.first
            val items = pair.second
            val first = items.firstOrNull()?.value() ?: return@mapNotNull null
            val id = "#${key.location()}"
            Entry(first, id, id, EditorLang.count("pick.tag_items", items.size()))
        }
        .sortedBy { it.title }

    /** The player's items that carry data (enchantments, names...), written out with it **/
    private fun inventory(): List<Entry> {
        val player = Minecraft.getInstance().player ?: return emptyList()
        val registries = player.level().registryAccess()
        val seen = HashSet<String>()
        return (player.inventory.items + player.inventory.armor + player.inventory.offhand)
            .filter { !it.isEmpty && !it.componentsPatch.isEmpty }
            .mapNotNull { stack ->
                val text = FilterNode.describe(stack, registries) ?: return@mapNotNull null
                if (!seen.add(text)) return@mapNotNull null
                Entry(stack.item, text, "${Icons.USER}  ${stack.hoverName.string}", text)
            }
    }

    /** [text] as a regular expression that matches exactly it **/
    fun escape(text: String): String = text.replace(Regex("""[\\^$.|?*+()\[\]{}]"""), """\\$0""")
}
