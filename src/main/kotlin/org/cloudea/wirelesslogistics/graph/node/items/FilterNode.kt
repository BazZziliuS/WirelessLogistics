package org.cloudea.wirelesslogistics.graph.node.items

import com.mojang.brigadier.StringReader
import net.minecraft.commands.arguments.item.ItemParser
import net.minecraft.core.HolderLookup
import net.minecraft.core.component.DataComponentType
import net.minecraft.core.registries.BuiltInRegistries
import net.minecraft.core.registries.Registries
import net.minecraft.nbt.CompoundTag
import net.minecraft.resources.ResourceLocation
import net.minecraft.tags.TagKey
import net.minecraft.world.item.Item
import net.minecraft.world.item.ItemStack
import org.cloudea.wirelesslogistics.graph.Type
import org.cloudea.wirelesslogistics.graph.event.FilterEvent
import org.cloudea.wirelesslogistics.graph.node.Node
import org.cloudea.wirelesslogistics.graph.pin.EventPin
import org.cloudea.wirelesslogistics.graph.pin.VarPin
import org.cloudea.wirelesslogistics.util.deserialize
import org.cloudea.wirelesslogistics.util.serialize

/**
 * Decides which items (fluids, chemicals) an extract node may take. The pattern is matched against the item's name or id (regular
 * expressions) or names an item tag; whitelist passes the matches, blacklist everything else (like XNet's filters).
 */
class FilterNode : Node("Filter") {
    val FilterIn by input(EventPin("filter in", ::onFilter))
    val NameRegex by input(VarPin("name regex in", Type.STRING, "(.*?)"))
    val Match by input(VarPin("match in", Type.INT, 0, MATCH_MODES))
    val Mode by input(VarPin("mode in", Type.INT, 0, LIST_MODES))

    // The pattern is compiled once, not for every item of every tick
    private var compiledFrom: String? = null
    private var regex: Regex? = null
    private var tag: TagKey<Item>? = null
    private var exact: ItemParser.ItemResult? = null

    private fun onFilter(event: FilterEvent) {
        event.subject?.let { subject ->
            event.accepted = matches(subject) != (Mode.choice == BLACKLIST)
            return
        }
        val stack = event.itemStack
        if (stack == null || stack.isEmpty) {
            event.accepted = false
            return
        }
        event.accepted = matches(stack) != (Mode.choice == BLACKLIST)
    }

    private fun matches(stack: ItemStack): Boolean {
        compile(NameRegex("")!!)
        return when (Match.choice) {
            ID -> regex?.matches(BuiltInRegistries.ITEM.getKey(stack.item).toString()) ?: false
            TAG -> tag?.let(stack::`is`) ?: false
            ITEM -> exact?.let { matchesExactly(stack, it) } ?: false
            else -> regex?.matches(stack.hoverName.string.replace("[", "").replace("]", "")) ?: false
        }
    }

    /** A fluid or a chemical: by its name, id or tag; the item mode compares the id as it is written **/
    private fun matches(subject: org.cloudea.wirelesslogistics.graph.event.FilterSubject): Boolean {
        val pattern = NameRegex("")!!
        compile(pattern)
        return when (Match.choice) {
            ID -> regex?.matches(subject.id) ?: false
            TAG -> ResourceLocation.tryParse(pattern.removePrefix("#").trim())?.let(subject.hasTag) ?: false
            ITEM -> pattern.trim() == subject.id
            else -> regex?.matches(subject.name) ?: false
        }
    }

    private fun compile(pattern: String) {
        if (pattern == compiledFrom) return
        compiledFrom = pattern
        // an invalid pattern matches nothing instead of throwing on the server thread
        regex = runCatching { pattern.toRegex() }.getOrNull()
        tag = ResourceLocation.tryParse(pattern.removePrefix("#").trim())?.let { TagKey.create(Registries.ITEM, it) }
        exact = parseItem(pattern, graph.tile.level?.registryAccess())
    }

    override fun CompoundTag.serialize(registries: HolderLookup.Provider) {
        put("filter", FilterIn.serializeNBT(registries))
        put("name", NameRegex.serializeNBT(registries))
        put("match", Match.serializeNBT(registries))
        put("mode", Mode.serializeNBT(registries))
    }

    override fun CompoundTag.deserialize(registries: HolderLookup.Provider) {
        FilterIn.deserializeNBT(registries, getCompound("filter"))
        NameRegex.deserializeNBT(registries, getCompound("name"))
        if (contains("match")) Match.deserializeNBT(registries, getCompound("match"))
        if (contains("mode")) Mode.deserializeNBT(registries, getCompound("mode"))
    }

    companion object {
        const val NAME = "name"
        const val ID = "id"
        const val TAG = "tag"
        const val WHITELIST = "whitelist"
        const val BLACKLIST = "blacklist"
        /** An item with data, in /give syntax: `minecraft:diamond_sword[minecraft:enchantments={...}]` **/
        const val ITEM = "item"
        val MATCH_MODES = listOf(NAME, ID, TAG, ITEM)

        /** [text] in /give syntax, null when it is not a valid item **/
        fun parseItem(text: String, registries: HolderLookup.Provider?): ItemParser.ItemResult? {
            if (registries == null || text.isBlank() || text.length > 4096) return null
            return runCatching { ItemParser(registries).parse(StringReader(text.trim())) }.getOrNull()
        }

        /** [stack] in /give syntax, with the components it differs from its item in **/
        @Suppress("UNCHECKED_CAST")
        fun describe(stack: ItemStack, registries: HolderLookup.Provider): String? {
            val id = BuiltInRegistries.ITEM.getKey(stack.item).toString()
            val ops = registries.createSerializationContext(net.minecraft.nbt.NbtOps.INSTANCE)
            val parts = stack.componentsPatch.entrySet().mapNotNull { (type, value) ->
                val key = BuiltInRegistries.DATA_COMPONENT_TYPE.getKey(type) ?: return@mapNotNull null
                if (value.isEmpty) return@mapNotNull "!$key"
                val codec = (type as DataComponentType<Any>).codec() ?: return@mapNotNull null
                codec.encodeStart(ops, value.get()).result().orElse(null)?.let { "$key=$it" }
            }
            return if (parts.isEmpty()) id else "$id[${parts.joinToString(",")}]"
        }

        /**
         * The same item, and every component the pattern lists has that value (a `!component` must be missing);
         * components the pattern does not list may be anything.
         */
        @Suppress("UNCHECKED_CAST")
        fun matchesExactly(stack: ItemStack, pattern: ItemParser.ItemResult): Boolean {
            if (!stack.`is`(pattern.item())) return false
            for ((type, value) in pattern.components().entrySet()) {
                val present = stack.get(type as DataComponentType<Any>)
                if (value.isPresent) {
                    if (present != value.get()) return false
                } else if (present != null) return false
            }
            return true
        }
        val LIST_MODES = listOf(WHITELIST, BLACKLIST)
    }
}
