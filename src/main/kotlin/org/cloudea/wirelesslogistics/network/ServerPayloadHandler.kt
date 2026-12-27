package org.cloudea.wirelesslogistics.network

import net.minecraft.core.BlockPos
import net.minecraft.core.GlobalPos
import net.minecraft.nbt.CompoundTag
import net.minecraft.network.chat.Component
import net.minecraft.network.protocol.game.ClientboundContainerClosePacket
import net.minecraft.resources.ResourceKey
import net.minecraft.server.level.ServerLevel
import net.minecraft.server.level.ServerPlayer
import net.minecraft.world.Containers
import net.minecraft.world.level.Level
import net.neoforged.neoforge.network.PacketDistributor
import net.neoforged.neoforge.network.handling.IPayloadContext
import org.cloudea.wirelesslogistics.access.OwnerPermissions
import org.cloudea.wirelesslogistics.block.entity.ControllerBlockEntity
import org.cloudea.wirelesslogistics.config.ServerConfig
import org.cloudea.wirelesslogistics.graph.Graph
import org.cloudea.wirelesslogistics.network.packet.EditorClosedPacket
import org.cloudea.wirelesslogistics.network.packet.EditorMessagePacket
import org.cloudea.wirelesslogistics.network.packet.GraphRequestPacket
import org.cloudea.wirelesslogistics.network.packet.GraphUpdatePacket
import org.cloudea.wirelesslogistics.network.packet.SelectionPacket
import org.cloudea.wirelesslogistics.registry.ModNodes
import org.cloudea.wirelesslogistics.selection.ServerSelections
import org.cloudea.wirelesslogistics.util.debug

/** Handles the packets clients send. NeoForge calls these on the server thread. **/
object ServerPayloadHandler {
    fun handleGraphUpdate(packet: GraphUpdatePacket, context: IPayloadContext) {
        val player = context.player() as? ServerPlayer ?: return
        val (level, entity) = findEditable(player, packet.dimension, packet.pos) ?: return
        val registries = level.registryAccess()
        val problem = validate(entity, packet.graph)
        if (problem != null) {
            debug { "Refused a graph from ${player.gameProfile.name}: ${problem.key} ${problem.args}" }
            context.reply(problem)
            // put the player's editor back to what the controller really runs
            context.reply(GraphUpdatePacket(packet.dimension, packet.pos, entity.graph.serializeNBT(registries)))
            return
        }
        val orphaned = entity.graph.applyEdit(registries, packet.graph)
        entity.signalChanged()
        // items in the buffers of deleted nodes are not destroyed
        val pos = packet.pos
        for (stack in orphaned) Containers.dropItemStack(level, pos.x + 0.5, pos.y + 1.0, pos.z + 0.5, stack)
        entity.setChanged()
        debug { "Graph update from ${player.gameProfile.name}: $packet" }

        // The sender already has this graph, echoing it back would rebuild its editor mid-edit
        val viewers = EditorSessions.viewers(player, GlobalPos.of(packet.dimension, pos))
            .filter { canEdit(it, level, pos) }
        if (viewers.isNotEmpty()) {
            val update = GraphUpdatePacket(packet.dimension, pos, entity.graph.serializeNBT(registries))
            viewers.forEach { PacketDistributor.sendToPlayer(it, update) }
        }
    }

    fun handleGraphRequest(packet: GraphRequestPacket, context: IPayloadContext) {
        val player = context.player() as? ServerPlayer ?: return
        val (level, entity) = findEditable(player, packet.dimension, packet.pos) ?: return
        EditorSessions.opened(player, GlobalPos.of(packet.dimension, packet.pos))
        context.reply(GraphUpdatePacket(packet.dimension, packet.pos, entity.graph.serializeNBT(level.registryAccess())))
    }

    /** When each player last asked for ME contents: a network is read at most once a second per player **/
    private val lastMeRequest = java.util.WeakHashMap<ServerPlayer, Long>()

    fun handleMeContentsRequest(packet: org.cloudea.wirelesslogistics.network.packet.MeContentsRequestPacket, context: IPayloadContext) {
        val player = context.player() as? ServerPlayer ?: return
        if (!org.cloudea.wirelesslogistics.integration.ae2.AE2Compat.isLoaded) return
        val (level, entity) = findEditable(player, packet.dimension, packet.pos) ?: return
        val now = level.gameTime
        if (now - (lastMeRequest[player] ?: Long.MIN_VALUE / 2) < 20) return
        lastMeRequest[player] = now
        val node = entity.graph.findByNodeId(packet.nodeId) ?: return
        val entries = org.cloudea.wirelesslogistics.integration.ae2.MeContents.of(node)
        context.reply(org.cloudea.wirelesslogistics.network.packet.MeContentsPacket(packet.nodeId, entries != null, entries.orEmpty()))
    }

    private val lastBlockRequest = java.util.WeakHashMap<ServerPlayer, Long>()

    /** What the blocks linked to a node hold, for the item search: once a second at most per player **/
    fun handleBlockContentsRequest(packet: org.cloudea.wirelesslogistics.network.packet.BlockContentsRequestPacket, context: IPayloadContext) {
        val player = context.player() as? ServerPlayer ?: return
        val (level, entity) = findEditable(player, packet.dimension, packet.pos) ?: return
        val now = level.gameTime
        if (now - (lastBlockRequest[player] ?: Long.MIN_VALUE / 2) < 20) return
        lastBlockRequest[player] = now
        val node = entity.graph.findByNodeId(packet.nodeId) ?: return
        context.reply(org.cloudea.wirelesslogistics.network.packet.BlockContentsPacket(packet.nodeId,
            org.cloudea.wirelesslogistics.graph.BlockContents.of(node)))
    }

    /** The editor's step of a paused graph: only when it is paused, at most twice a second per player **/
    fun handleStep(packet: org.cloudea.wirelesslogistics.network.packet.GraphStepPacket, context: IPayloadContext) {
        val player = context.player() as? ServerPlayer ?: return
        val (level, entity) = findEditable(player, packet.dimension, packet.pos) ?: return
        val now = level.gameTime
        if (now - (lastStep[player] ?: Long.MIN_VALUE / 2) < 10) return
        lastStep[player] = now
        if (!entity.graph.paused) return
        org.cloudea.wirelesslogistics.block.entity.ControllerTicker.step(entity)
        // what the step did, without waiting for the next status
        entity.sendStatus(force = true)
    }

    private val lastStep = java.util.WeakHashMap<ServerPlayer, Long>()

    /**
     * Blocks picked in the world: a Block Link for each block the graph does not link yet, within the node limit.
     * Reach and permissions are checked when the links are used, like for links made in the editor.
     */
    fun handleAddBlockLinks(packet: org.cloudea.wirelesslogistics.network.packet.AddBlockLinksPacket, context: IPayloadContext) {
        val player = context.player() as? ServerPlayer ?: return
        val (level, entity) = findEditable(player, packet.dimension, packet.pos) ?: return
        val (added, full) = org.cloudea.wirelesslogistics.graph.BlockLinks.add(entity, packet.blocks)
        if (added > 0) entity.syncToEditors()
        player.displayClientMessage(net.minecraft.network.chat.Component.translatable(
            if (full) "message.wirelesslogistics.links_added.full" else "message.wirelesslogistics.links_added", added), true)
    }

    fun handleEditorClosed(packet: EditorClosedPacket, context: IPayloadContext) {
        val player = context.player() as? ServerPlayer ?: return
        EditorSessions.closed(player, GlobalPos.of(packet.dimension, packet.pos))
    }

    fun handleSelection(packet: SelectionPacket, context: IPayloadContext) {
        // Only the sender's own state, a client must not be able to toggle this for somebody else
        val player = context.player() as? ServerPlayer ?: return
        ServerSelections.setSelecting(player, packet.active)
    }

    /**
     * Checks an uploaded graph against the server limits. Limits only stop a graph from growing: a controller that
     * is over a limit (the config was lowered later) can still be edited and cleaned up.
     */
    internal fun validate(entity: ControllerBlockEntity, tag: CompoundTag): EditorMessagePacket? {
        val size = tag.sizeInBytes()
        if (size > ServerConfig.maxGraphBytes) {
            return EditorMessagePacket("message.wirelesslogistics.limit.size", listOf("${size / 1024}", "${ServerConfig.maxGraphBytes / 1024}"))
        }
        val level = entity.level ?: return null
        val current = entity.graph
        val uploaded = Graph(entity)
        uploaded.deserializeNBT(level.registryAccess(), tag)
        val nodes = uploaded.nodes.size
        if (nodes > ServerConfig.maxNodes && nodes > current.nodes.size) {
            return EditorMessagePacket("message.wirelesslogistics.limit.nodes", listOf("${ServerConfig.maxNodes}"))
        }
        val links = uploaded.links.size
        if (links > ServerConfig.maxLinks && links > current.links.size) {
            return EditorMessagePacket("message.wirelesslogistics.limit.links", listOf("${ServerConfig.maxLinks}"))
        }
        // only the registered node types: an edited upload must not name other classes
        uploaded.nodes.firstOrNull { ModNodes.typeOf(it) == null }?.let {
            return EditorMessagePacket("message.wirelesslogistics.limit.disabled", listOf(it::class.simpleName ?: "?"))
        }
        for (type in ModNodes.all) {
            if (ServerConfig.isEnabled(type)) continue
            val before = current.nodes.count { it::class == type.nodeClass }
            val after = uploaded.nodes.count { it::class == type.nodeClass }
            if (after > before) return EditorMessagePacket("message.wirelesslogistics.limit.disabled", listOf(type.key))
        }
        return null
    }

    /**
     * The logistics controller a player is allowed to read / change: in the player's dimension, loaded (we never
     * load chunks on behalf of a client), close enough and not in somebody else's claim.
     */
    private fun findEditable(
        player: ServerPlayer,
        dimension: ResourceKey<Level>,
        pos: BlockPos
    ): Pair<ServerLevel, ControllerBlockEntity>? {
        val level = player.serverLevel()
        if (level.dimension() != dimension || !inReach(player, level, pos)) return null
        val entity = level.getBlockEntity(pos) as? ControllerBlockEntity ?: return null
        if (!OwnerPermissions.mayEdit(player, level, pos)) {
            // the client opened the editor on its own, a vanilla packet closes it again
            EditorSessions.closed(player, GlobalPos.of(dimension, pos))
            player.connection.send(ClientboundContainerClosePacket(0))
            player.displayClientMessage(Component.translatableWithFallback(
                "message.wirelesslogistics.not_allowed", "You may not use this controller"), true)
            return null
        }
        return level to entity
    }

    internal fun canEdit(player: ServerPlayer, level: ServerLevel, pos: BlockPos): Boolean =
        inReach(player, level, pos) && OwnerPermissions.mayEdit(player, level, pos)

    private fun inReach(player: ServerPlayer, level: ServerLevel, pos: BlockPos): Boolean {
        if (player.serverLevel() != level || !level.isLoaded(pos) || player.isSpectator) return false
        val distance = ServerConfig.maxEditDistance
        return player.distanceToSqr(pos.center) <= distance * distance
    }
}
