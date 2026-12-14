package org.cloudea.wirelesslogistics.block.entity

import com.mojang.authlib.GameProfile
import net.minecraft.core.BlockPos
import net.minecraft.core.HolderLookup
import net.minecraft.core.component.DataComponentMap
import net.minecraft.core.component.DataComponents
import net.minecraft.nbt.CompoundTag
import net.minecraft.network.chat.Component
import net.minecraft.world.Nameable
import net.minecraft.world.item.component.CustomData
import net.minecraft.world.level.block.entity.BlockEntity
import net.minecraft.world.level.block.state.BlockState
import net.neoforged.neoforge.network.PacketDistributor
import org.cloudea.wirelesslogistics.access.OwnerPermissions
import org.cloudea.wirelesslogistics.graph.Graph
import org.cloudea.wirelesslogistics.graph.node.functions.FunctionNode
import org.cloudea.wirelesslogistics.network.packet.EditorClosedPacket
import org.cloudea.wirelesslogistics.network.packet.GraphRequestPacket
import org.cloudea.wirelesslogistics.network.packet.GraphUpdatePacket
import org.cloudea.wirelesslogistics.registry.ModBlockEntities
import org.cloudea.wirelesslogistics.util.putPrimitive

/**
 * Holds the node graph of a logistics controller. The graph is ticked on the server by [ControllerTicker].
 */
class ControllerBlockEntity(pos: BlockPos, state: BlockState) :
    BlockEntity(ModBlockEntities.CONTROLLER.get(), pos, state), Nameable {

    var graph: Graph = Graph(this)
        private set

    /** Who placed the controller: its links reach only blocks they may use themselves (see OwnerPermissions) **/
    var owner: GameProfile? = null
        set(value) {
            field = value
            OwnerPermissions.forget()
            setChanged()
        }

    private var signalDirty = true

    /** Redstone signal (0-15) the block emits to all sides, set by redstone output nodes **/
    var redstoneOutput = 0
        set(value) {
            if (field == value) return
            field = value
            signalDirty = true
            val level = level ?: return
            setChanged()
            level.updateNeighborsAt(worldPosition, blockState.block)
        }

    /** Whether redstone reaches the controller, from the last check (see [refreshSignal]) **/
    var powered = false
        private set

    /** A neighbour changed or the redstone mode was edited: check the signal again on the next tick **/
    fun signalChanged() {
        signalDirty = true
    }

    /** True while the graph may run: what the redstone mode says about the current signal **/
    val active: Boolean get() = graph.redstoneMode.active(powered)

    /**
     * Server side, every tick (cheap unless something changed): reads the signal into the block, switches the
     * ENABLED block state the clients see.
     */
    fun refreshSignal() {
        if (!signalDirty) return
        signalDirty = false
        val level = level ?: return
        powered = incomingSignal(level)
        val enabled = active
        if (blockState.getValue(org.cloudea.wirelesslogistics.block.ENABLED) != enabled) {
            level.setBlock(worldPosition, blockState.setValue(org.cloudea.wirelesslogistics.block.ENABLED, enabled), net.minecraft.world.level.block.Block.UPDATE_CLIENTS)
        }
    }

    /**
     * Redstone coming from outside. The controller's own output (redstone output nodes) would come straight back
     * through the dust next to it and switch it off for good, so dust carrying no more than our own signal
     * does not count.
     */
    private fun incomingSignal(level: net.minecraft.world.level.Level): Boolean {
        for (direction in net.minecraft.core.Direction.entries) {
            val from = worldPosition.relative(direction)
            val signal = level.getSignal(from, direction)
            if (signal <= 0) continue
            val neighbour = level.getBlockState(from)
            if (redstoneOutput > 0 && neighbour.block is net.minecraft.world.level.block.RedStoneWireBlock && signal <= redstoneOutput) continue
            return true
        }
        return false
    }

    /**
     * Computers (CC: Tweaked) attached to this controller as a peripheral: each gets the events of the
     * Computer Event nodes. Keys are the computers, values queue an event on them.
     */
    internal val computers = java.util.concurrent.ConcurrentHashMap<Any, (Array<Any?>) -> Unit>()

    fun queueComputerEvent(vararg arguments: Any?) {
        for (queue in computers.values) queue(arrayOf(*arguments))
    }

    /**
     * Server side, once a second: the problems of the nodes and what the graph did, to the players that have its
     * editor open. Activity is only recorded while somebody looks.
     */
    fun sendStatus(force: Boolean = false) {
        val level = level as? net.minecraft.server.level.ServerLevel ?: return
        val sessions = org.cloudea.wirelesslogistics.network.EditorSessions
        val at = net.minecraft.core.GlobalPos.of(level.dimension(), worldPosition)
        if (!force && !sessions.isWatched(at)) {
            graph.activity = null
            return
        }
        val viewers = sessions.viewers(level.server, at)
        if (viewers.isEmpty()) return
        val activity = graph.activity ?: org.cloudea.wirelesslogistics.graph.status.GraphActivity().also { graph.activity = it }
        val problems = org.cloudea.wirelesslogistics.graph.status.GraphProblems.of(graph)
            .flatMap { (node, list) -> list.flatMap { listOf(node, it.ordinal) } }.toIntArray()
        fun pairs(map: it.unimi.dsi.fastutil.ints.Int2IntOpenHashMap) =
            IntArray(map.size * 2).also { out -> var i = 0; for (e in map.int2IntEntrySet()) { out[i++] = e.intKey; out[i++] = e.intValue } }
        val moved = LongArray(activity.moved.size * 2).also { out ->
            var i = 0
            for (e in activity.moved.int2LongEntrySet()) { out[i++] = e.intKey.toLong(); out[i++] = e.longValue }
        }
        val packet = org.cloudea.wirelesslogistics.network.packet.GraphStatusPacket(
            level.dimension(), worldPosition, active, graph.throttled, problems, pairs(activity.links), pairs(activity.events), moved,
            liveValues()
        )
        // a status sent early (after a step) leaves the activity for the regular one, that shows it a whole second
        if (!force) activity.clear()
        viewers.forEach { PacketDistributor.sendToPlayer(it, packet) }
    }

    /** What the value outputs hold right now on the server, by pin id, for the editor's tooltips and readings **/
    private fun liveValues(): CompoundTag {
        val values = CompoundTag()
        for (node in graph.nodes) for (pin in node.outputs) {
            if (pin !is org.cloudea.wirelesslogistics.graph.pin.VarPin) continue
            val value = pin.value ?: continue
            if (value is String && value.length > 256) continue
            values.putPrimitive(pin.id.toString(), value)
        }
        return values
    }

    /** Server side: the graph changed without an editor (a computer set a value), show it in open editors **/
    fun syncToEditors() {
        val level = level as? net.minecraft.server.level.ServerLevel ?: return
        setChanged()
        val viewers = org.cloudea.wirelesslogistics.network.EditorSessions.viewers(level.server, net.minecraft.core.GlobalPos.of(level.dimension(), worldPosition))
        if (viewers.isEmpty()) return
        val update = GraphUpdatePacket(level.dimension(), worldPosition, graph.serializeNBT(level.registryAccess()))
        viewers.forEach { PacketDistributor.sendToPlayer(it, update) }
    }

    /** Sends the graph edited on this client to the server **/
    fun pushGraph(tag: CompoundTag? = null) {
        val level = level ?: return
        if (level.isClientSide) {
            PacketDistributor.sendToServer(GraphUpdatePacket(level.dimension(), worldPosition, tag ?: graph.serializeNBT(level.registryAccess())))
        }
    }

    /** Asks the server for the current graph, it arrives as a [GraphUpdatePacket] **/
    fun requestGraph() {
        val level = level ?: return
        if (level.isClientSide) PacketDistributor.sendToServer(GraphRequestPacket(level.dimension(), worldPosition))
    }

    /** Tells the server this client closed the editor, it stops sending graph changes **/
    fun closeEditor() {
        val level = level ?: return
        if (level.isClientSide) PacketDistributor.sendToServer(EditorClosedPacket(level.dimension(), worldPosition))
    }

    override fun saveAdditional(tag: CompoundTag, registries: HolderLookup.Provider) {
        super.saveAdditional(tag, registries)
        tag.put("graph", graph.serializeNBT(registries))
        if (redstoneOutput != 0) tag.putInt("redstone", redstoneOutput)
        owner?.let { tag.putUUID("owner", it.id); tag.putString("owner_name", it.name) }
    }

    override fun loadAdditional(tag: CompoundTag, registries: HolderLookup.Provider) {
        super.loadAdditional(tag, registries)
        graph.deserializeNBT(registries, tag.getCompound("graph"))
        redstoneOutput = tag.getInt("redstone")
        owner = if (tag.hasUUID("owner")) GameProfile(tag.getUUID("owner"), tag.getString("owner_name")) else null
    }

    /**
     * Keeps the graph on the item when the block is broken (see the loot table), like the old BlockEntityTag did.
     */
    override fun collectImplicitComponents(components: DataComponentMap.Builder) {
        super.collectImplicitComponents(components)
        val registries = level?.registryAccess() ?: return
        val tag = saveCustomOnly(registries)
        addEntityType(tag, type)
        components.set(DataComponents.BLOCK_ENTITY_DATA, CustomData.of(tag))
    }

    override fun getCustomName(): Component {
        val baseName = name.string
        val nodeCount = graph.nodes.size
        val linkCount = graph.links.size
        val functionCount = graph.nodes.count { it is FunctionNode }
        return Component.literal("$baseName [nodes: $nodeCount, links: $linkCount, functions: $functionCount]")
    }

    override fun getDisplayName(): Component = customName

    override fun getName(): Component {
        return blockState.block.name
    }
}
