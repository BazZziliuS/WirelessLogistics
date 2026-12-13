package org.cloudea.wirelesslogistics.config

import net.neoforged.fml.event.config.ModConfigEvent
import net.neoforged.neoforge.common.ModConfigSpec
import org.cloudea.wirelesslogistics.graph.node.Node
import org.cloudea.wirelesslogistics.registry.ModNodes
import org.cloudea.wirelesslogistics.registry.NodeType
import kotlin.reflect.KClass

/**
 * Limits of the logistics controller, per world (`<world>/serverconfig/wirelesslogistics-server.toml`).
 * NeoForge sends this config to every client that joins, so the editor can show and respect the same limits.
 */
object ServerConfig {
    const val PERMISSION_INTERACT = "interact"
    const val PERMISSION_BREAK = "break"
    const val PERMISSION_NONE = "none"

    private val builder = ModConfigSpec.Builder()

    // graph
    private val maxNodesValue: ModConfigSpec.IntValue
    private val maxLinksValue: ModConfigSpec.IntValue
    private val maxGraphKiBValue: ModConfigSpec.IntValue
    private val disabledNodesValue: ModConfigSpec.ConfigValue<List<String>>

    // access
    private val maxEditDistanceValue: ModConfigSpec.IntValue
    private val maxLinkDistanceValue: ModConfigSpec.IntValue
    private val permissionCheckValue: ModConfigSpec.ConfigValue<String>

    // execution
    private val minTickIntervalValue: ModConfigSpec.IntValue
    private val maxEventsPerTickValue: ModConfigSpec.IntValue
    private val maxEventDepthValue: ModConfigSpec.IntValue

    // transfer
    private val maxItemsValue: ModConfigSpec.IntValue
    private val maxFluidValue: ModConfigSpec.IntValue
    private val maxEnergyValue: ModConfigSpec.IntValue
    private val maxOpValue: ModConfigSpec.LongValue

    val SPEC: ModConfigSpec

    init {
        builder.push("graph")
        maxNodesValue = builder.comment("Most nodes one controller may hold")
            .defineInRange("maxNodes", 128, 1, 4096)
        maxLinksValue = builder.comment("Most links one controller may hold")
            .defineInRange("maxLinks", 512, 1, 16384)
        maxGraphKiBValue = builder.comment(
            "Largest graph (in KiB of uncompressed NBT) a player may upload, about 4 KiB per node. It is sent compressed."
        ).defineInRange("maxGraphKiB", 2048, 16, 16384)
        disabledNodesValue = builder.comment(
            "Node types players cannot place and that do nothing, e.g. [\"extract_power\", \"insert_power\"].",
            "Keys: " + ModNodes.all.joinToString { it.key }
        ).defineListAllowEmpty("disabledNodes", emptyList(), { "" }) { it is String }
        builder.pop()

        builder.push("access")
        maxEditDistanceValue = builder.comment("How far (in blocks) a player may be from a controller and still edit it")
            .defineInRange("maxEditDistance", 64, 4, 512)
        maxLinkDistanceValue = builder.comment("How far (in blocks) a block link may reach from its controller, 0 for no limit")
            .defineInRange("maxLinkDistance", 64, 0, 30_000_000)
        permissionCheckValue = builder.comment(
            "Whether the owner of a controller (who placed it) must be allowed to use the blocks it links to, as",
            "claim / protection mods decide: 'interact' asks if the owner may right click the block (open a chest),",
            "'break' if they may break it, 'none' turns the check off."
        ).defineInList("permissionCheck", PERMISSION_INTERACT, listOf(PERMISSION_INTERACT, PERMISSION_BREAK, PERMISSION_NONE))
        builder.pop()

        builder.push("execution")
        minTickIntervalValue = builder.comment("Smallest rate (ticks between two events) of a tick node.",
            "Fewer, bigger transfers load the server less: a node moves up to maxItemsPerOperation in one event.")
            .defineInRange("minTickInterval", 5, 1, 1200)
        maxEventsPerTickValue = builder.comment("Most events one controller may process in a game tick, the rest waits for the next tick")
            .defineInRange("maxEventsPerTick", 1024, 16, 1_000_000)
        maxEventDepthValue = builder.comment("Longest chain of events, stops graphs that loop into themselves")
            .defineInRange("maxEventDepth", 64, 4, 512)
        builder.pop()

        builder.push("transfer")
        maxItemsValue = builder.comment("Most items one node moves per event")
            .defineInRange("maxItemsPerOperation", 1024, 1, 1_000_000)
        maxFluidValue = builder.comment("Most fluid (mB) one node moves per event")
            .defineInRange("maxFluidPerOperation", 64_000, 1, Int.MAX_VALUE)
        maxEnergyValue = builder.comment("Most energy (FE) one node moves per event")
            .defineInRange("maxEnergyPerOperation", 1_000_000, 1, Int.MAX_VALUE)
        maxOpValue = builder.comment("Most Draconic Evolution energy (OP) a Move OP node moves per event")
            .defineInRange("maxOpPerOperation", 1_000_000_000L, 1L, Long.MAX_VALUE)
        builder.pop()

        SPEC = builder.build()
    }

    /** Values before the config is loaded (main menu, early game tests) are the defaults **/
    private fun <T : Any> ModConfigSpec.ConfigValue<T>.value(): T = if (SPEC.isLoaded) get() else default

    val maxNodes: Int get() = maxNodesValue.value()
    val maxLinks: Int get() = maxLinksValue.value()
    val maxGraphBytes: Int get() = maxGraphKiBValue.value() * 1024
    val maxEditDistance: Double get() = maxEditDistanceValue.value().toDouble()
    val maxLinkDistance: Int get() = maxLinkDistanceValue.value()
    val permissionCheck: String get() = permissionCheckValue.value()
    val minTickInterval: Int get() = minTickIntervalValue.value()
    val maxEventsPerTick: Int get() = maxEventsPerTickValue.value()
    val maxEventDepth: Int get() = maxEventDepthValue.value()
    val maxItemsPerOperation: Int get() = maxItemsValue.value()
    val maxFluidPerOperation: Int get() = maxFluidValue.value()
    val maxEnergyPerOperation: Int get() = maxEnergyValue.value()
    val maxOpPerOperation: Long get() = maxOpValue.value()

    @Volatile
    private var disabled: Set<KClass<*>>? = null

    /** Classes of the disabled node types, cached because events ask on every call **/
    private val disabledClasses: Set<KClass<*>>
        get() = disabled ?: ModNodes.all.filter { it.key in disabledNodesValue.value() }.mapTo(HashSet()) { it.nodeClass }
            .also { disabled = it }

    fun isEnabled(type: NodeType<*>): Boolean = type.nodeClass !in disabledClasses

    fun isEnabled(node: Node): Boolean = disabledClasses.isEmpty() || node::class !in disabledClasses

    /** Mod bus listener, drops the cached values when the file changes or arrives from the server **/
    fun onConfigChanged(event: ModConfigEvent) {
        if (event.config.spec === SPEC) disabled = null
    }
}
