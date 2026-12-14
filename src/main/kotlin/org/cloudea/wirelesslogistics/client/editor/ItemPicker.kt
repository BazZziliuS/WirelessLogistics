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
    enum class Kind(val target: Target = Target.ITEMS) {
        ITEM_ID, ITEM_NAME, ITEM_TAG, ITEM_EXACT, ME,
        /** A Filter of an Extract Fluid node **/
        FLUID_ID(Target.FLUIDS), FLUID_NAME(Target.FLUIDS), FLUID_TAG(Target.FLUIDS),
        /** A Filter of an Extract Chemical node (Mekanism) **/
        CHEMICAL_ID(Target.CHEMICALS), CHEMICAL_NAME(Target.CHEMICALS), CHEMICAL_TAG(Target.CHEMICALS);

        val isTag get() = this == ITEM_TAG || this == FLUID_TAG || this == CHEMICAL_TAG
        val isName get() = this == ITEM_NAME || this == FLUID_NAME || this == CHEMICAL_NAME
    }

    enum class Target { ITEMS, FLUIDS, CHEMICALS }

    /** [names]: more words it is found by, a tag's items in the language of the game **/
    private class Entry(val item: Item, val value: String, val title: String, val subtitle: String, names: String = "") {
        val haystack = "$title $subtitle $names".lowercase()
        /** The mod of the item or tag, for "@mod" **/
        val namespace = value.removePrefix("#").substringBefore(':').takeIf { ':' in value } ?: BuiltInRegistries.ITEM.getKey(item).namespace
        // the parts of the id ("minecraft:coals" -> minecraft, coals), a whole part beats a piece of a word
        val parts = value.lowercase().removePrefix("#").split(':', '/', '_', '.').toSet()
        val head = "$title $subtitle".lowercase()
        /** In the player's inventory or a linked block: shown first among equals **/
        var near = false
    }

    /**
     * Whether [entry] has [word]: "@mod" is the mod (its id or name), "#tag" a tag of the item, else a piece of
     * the name, the id, or (for tags) of an item in it
     */
    private fun matches(entry: Entry, word: String): Boolean = when {
        word.startsWith("@") && word.length > 1 -> word.substring(1).let { mod -> mod in entry.namespace || mod in modName(entry.namespace) }
        word.startsWith("#") && word.length > 1 && !entry.value.startsWith("#") ->
            entry.item.builtInRegistryHolder().tags().anyMatch { word.substring(1) in it.location().toString() }
        else -> word in entry.haystack
    }

    private val modNames = HashMap<String, String>()

    private fun modName(namespace: String): String = modNames.getOrPut(namespace) {
        net.neoforged.fml.ModList.get().getModContainerById(namespace).map { it.modInfo.displayName.lowercase() }.orElse(namespace)
    }

    /** How well [entry] fits [words]: 0 best. A word that is a whole part of the id, then in the name, then elsewhere **/
    private fun score(entry: Entry, words: List<String>): Int = words.sumOf { word ->
        when {
            word.startsWith("@") || word.startsWith("#") -> 0
            word in entry.parts || word.removeSuffix("s") in entry.parts || "${word}s" in entry.parts -> 0
            word in entry.head -> 1
            else -> 2
        }.toInt()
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

    /** The last answer about the blocks linked to each node, by node id **/
    private val blockContents = HashMap<Int, org.cloudea.wirelesslogistics.network.packet.BlockContentsPacket>()

    /** For tests: what the blocks linked to node [nodeId] hold, as the server said **/
    internal fun blocksAnswer(nodeId: Int) = blockContents[nodeId]

    /** The server's answer to [requestBlockContents] **/
    fun receive(packet: org.cloudea.wirelesslogistics.network.packet.BlockContentsPacket) {
        blockContents[packet.nodeId] = packet
        sourceEntries = null
        shownQuery = null
    }

    private fun requestBlockContents(pin: VarPin) {
        val tile = pin.parent.graph.tile
        val level = tile.level ?: return
        net.neoforged.neoforge.network.PacketDistributor.sendToServer(
            org.cloudea.wirelesslogistics.network.packet.BlockContentsRequestPacket(level.dimension(), tile.blockPos, pin.parent.id))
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
            node is FilterNode && pin === node.NameRegex -> {
                // what the filter decides on: the node it is linked to takes items, fluids or chemicals
                val sources = node.FilterIn.links<org.cloudea.wirelesslogistics.graph.pin.Pin>().map { it.parent }
                when {
                    sources.any { it is org.cloudea.wirelesslogistics.graph.node.fluids.ExtractFluidNode } -> when (node.Match.choice) {
                        FilterNode.TAG -> Kind.FLUID_TAG
                        FilterNode.NAME -> Kind.FLUID_NAME
                        else -> Kind.FLUID_ID
                    }
                    sources.any { it.name == "Extract Chemical" } -> when (node.Match.choice) {
                        FilterNode.TAG -> Kind.CHEMICAL_TAG
                        FilterNode.NAME -> Kind.CHEMICAL_NAME
                        else -> Kind.CHEMICAL_ID
                    }
                    else -> when (node.Match.choice) {
                        FilterNode.ID -> Kind.ITEM_ID
                        FilterNode.TAG -> Kind.ITEM_TAG
                        FilterNode.ITEM -> Kind.ITEM_EXACT
                        else -> Kind.ITEM_NAME
                    }
                }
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
        if (ImGui.isItemHovered()) ImGui.setTooltip(EditorLang.text(when {
            kind.isTag -> "pick.tag"
            kind.target == Target.FLUIDS -> "pick.fluid"
            kind.target == Target.CHEMICALS -> "pick.chemical"
            else -> "pick.item"
        }))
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
        sourceEntries = null
        shownQuery = null
        if (kind == Kind.ME) requestMeContents(pin) else if (kind.target == Target.ITEMS) requestBlockContents(pin)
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
            Kind.ITEM_NAME, Kind.FLUID_NAME -> entries(kind).firstOrNull { it.value == value }?.item
            Kind.FLUID_ID -> net.minecraft.resources.ResourceLocation.tryParse(value)?.let { BuiltInRegistries.FLUID.getOptional(it).orElse(null) }?.bucket
            Kind.FLUID_TAG -> net.minecraft.resources.ResourceLocation.tryParse(value.removePrefix("#"))
                ?.let { BuiltInRegistries.FLUID.getTag(net.minecraft.tags.TagKey.create(net.minecraft.core.registries.Registries.FLUID, it)).orElse(null) }
                ?.firstOrNull()?.value()?.bucket
            // chemicals have no item to show
            Kind.CHEMICAL_ID, Kind.CHEMICAL_NAME, Kind.CHEMICAL_TAG -> null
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

    /** For tests: the values the picker of [kind] offers for [query], best first **/
    internal fun search(kind: Kind, query: String, nodeId: Int = -1): List<String> = results(kind, query, nodeId).map { it.value }

    /** The entries whose name or id contain every word of [query] **/
    private fun results(kind: Kind, query: String, nodeId: Int): List<Entry> {
        val network = if (kind == Kind.ME) meContents[nodeId] else null
        if (query == shownQuery && kind == shownKind && network === shownNetwork) return shown
        // what the player holds and the linked blocks hold first (after what an ME network holds), then the rest
        val near = sources(kind, nodeId)
        val nearValues = near.mapTo(HashSet()) { it.value }
        val rest = entries(kind).let { list -> if (near.isEmpty()) list else list.filter { it.value !in nearValues } }
        val all = (if (network != null && network.online) networkEntries(network) else emptyList()) + near + rest
        val words = query.lowercase().split(' ').filter { it.isNotBlank() }
        // the best matches first (a stable sort: the order of the list among equals)
        shown = if (words.isEmpty()) all else all.filter { entry -> words.all { matches(entry, it) } }
            // what an ME network holds stays first
            .let { found ->
                if (kind == Kind.ME) found
                // then what is at hand, then the shorter id: #minecraft:coals before #c:dusts/coal
                else found.sortedWith(compareBy({ score(it, words) }, { !it.near }, { it.parts.size }))
            }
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

    /** Every fluid tag, found by its id and the names of its fluids **/
    private fun fluidTags(): List<Entry> = BuiltInRegistries.FLUID.tags
        .toList()
        .mapNotNull { pair ->
            val key = pair.first
            val fluids = pair.second
            val sources = fluids.map { it.value() }.filter { it.isSource(it.defaultFluidState()) }
            val first = sources.firstOrNull() ?: fluids.firstOrNull()?.value() ?: return@mapNotNull null
            val names = sources.take(TAG_NAMES).joinToString(" ") { fluidName(it) }
            Entry(first.bucket, "#${key.location()}", "#${key.location()}", names.ifEmpty { EditorLang.count("pick.tag_items", fluids.size()) }, names)
        }
        .sortedBy { it.title }

    /** The chemicals of Mekanism, or their tags; nothing without Mekanism **/
    private fun chemicals(kind: Kind): List<Entry> {
        if (!net.neoforged.fml.ModList.get().isLoaded("mekanism")) return emptyList()
        val icon = "${Icons.category("mekanism")} "
        return if (kind == Kind.CHEMICAL_TAG) {
            org.cloudea.wirelesslogistics.integration.mekanism.ChemicalNames.tags().map { (id, names) ->
                Entry(Items.AIR, "#$id", "#$id", names, names)
            }.sortedBy { it.title }
        } else {
            org.cloudea.wirelesslogistics.integration.mekanism.ChemicalNames.all().map { (id, name) ->
                Entry(Items.AIR, if (kind == Kind.CHEMICAL_NAME) escape(name) else id, "$icon$name", id)
            }.sortedWith(compareBy({ it.subtitle.substringBefore(':') != "mekanism" }, { it.title.lowercase() }))
        }
    }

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
            Kind.ITEM_EXACT -> items(kind)
            Kind.ME -> items(kind) + fluids()
            Kind.FLUID_ID -> fluids()
            Kind.FLUID_NAME -> fluids().map { Entry(it.item, escape(it.title.substringAfter(' ')), it.title, it.subtitle) }
            Kind.FLUID_TAG -> fluidTags()
            Kind.CHEMICAL_ID, Kind.CHEMICAL_NAME, Kind.CHEMICAL_TAG -> chemicals(kind)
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

    /**
     * Every item tag, found by its id, its name (when a mod names it) and the names of its items: "coal" or
     * "уголь" finds #minecraft:coals.
     */
    private fun tags(): List<Entry> = BuiltInRegistries.ITEM.tags
        .toList()
        .mapNotNull { pair ->
            val key = pair.first
            val items = pair.second
            val first = items.firstOrNull()?.value() ?: return@mapNotNull null
            val id = "#${key.location()}"
            val translation = net.neoforged.neoforge.common.Tags.getTagTranslationKey(key)
            val name = if (net.minecraft.client.resources.language.I18n.exists(translation)) net.minecraft.client.resources.language.I18n.get(translation) else null
            val count = EditorLang.count("pick.tag_items", items.size())
            val names = items.take(TAG_NAMES).joinToString(" ") { runCatching { ItemStack(it.value()).hoverName.string }.getOrDefault("") }
            Entry(first, id, id, if (name != null) "$name · $count" else count, names)
        }
        .sortedBy { it.title }

    /** The items of a tag whose names it is found by: enough for the tags of a kind of item, not all of #c:ingots **/
    private const val TAG_NAMES = 16

    private var sourceEntries: Pair<Pair<Kind, Int>, List<Entry>>? = null

    /**
     * What the player carries and what the blocks linked to the node hold, as entries of [kind]: an item with its
     * data for an exact match, the tags of these items for a tag match.
     */
    private fun sources(kind: Kind, nodeId: Int): List<Entry> {
        // what the player and the linked blocks hold are items
        if (kind.target != Target.ITEMS) return emptyList()
        sourceEntries?.let { (key, list) -> if (key == kind to nodeId) return list }
        val player = Minecraft.getInstance().player ?: return emptyList()
        val registries = player.level().registryAccess()
        val stacks = ArrayList<Triple<ItemStack, String, Int>>()
        fun add(stack: ItemStack, icon: String, count: Int) {
            if (stack.isEmpty) return
            val index = stacks.indexOfFirst { it.second == icon && ItemStack.isSameItemSameComponents(it.first, stack) }
            if (index >= 0) stacks[index] = stacks[index].copy(third = stacks[index].third + count)
            else stacks += Triple(stack, icon, count)
        }
        for (stack in player.inventory.items + player.inventory.armor + player.inventory.offhand) add(stack, Icons.USER, stack.count)
        if (kind != Kind.ME) blockContents[nodeId]?.entries?.forEach { add(it.stack, Icons.ARCHIVE, it.count) }
        val seen = HashSet<String>()
        val list = ArrayList<Entry>()
        for ((stack, icon, count) in stacks) {
            val id = BuiltInRegistries.ITEM.getKey(stack.item).toString()
            val name = stack.hoverName.string
            if (kind == Kind.ITEM_TAG) {
                for (tag in stack.item.builtInRegistryHolder().tags().toList()) {
                    val value = "#${tag.location()}"
                    if (seen.add(value)) list += Entry(stack.item, value, value, "$icon $name", name)
                }
                continue
            }
            val value = when (kind) {
                Kind.ITEM_NAME -> escape(name)
                Kind.ITEM_EXACT -> FilterNode.describe(stack, registries) ?: id
                else -> id
            }
            if (!seen.add(value)) continue
            list += Entry(stack.item, value, "$icon  $name · ${"%,d".format(count)}", if (kind == Kind.ITEM_NAME) id else value)
        }
        list.forEach { it.near = true }
        sourceEntries = (kind to nodeId) to list
        return list
    }

    /** [text] as a regular expression that matches exactly it **/
    fun escape(text: String): String = text.replace(Regex("""[\\^$.|?*+()\[\]{}]"""), """\\$0""")
}
