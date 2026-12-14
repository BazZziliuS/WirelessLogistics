package org.cloudea.wirelesslogistics.client.editor

import net.minecraft.client.Minecraft
import net.minecraft.core.BlockPos
import net.minecraft.nbt.CompoundTag
import net.minecraft.nbt.ListTag
import net.minecraft.nbt.NbtAccounter
import net.minecraft.nbt.NbtIo
import net.minecraft.nbt.Tag
import org.cloudea.wirelesslogistics.config.ServerConfig
import org.cloudea.wirelesslogistics.graph.Graph
import org.cloudea.wirelesslogistics.graph.node.Node
import org.cloudea.wirelesslogistics.graph.pin.VarPin
import org.cloudea.wirelesslogistics.registry.ModNodes
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.util.Base64

/**
 * Copies nodes (with their settings and the links between them) to the system clipboard as text, and pastes them
 * into any controller.
 *
 * The clipboard is text anybody can edit, so a paste is checked before anything reaches the graph: known format
 * and size, known and enabled node types only, data that loads into exactly that type, links that point at
 * existing pins and pass the editor's own link rules, the node and link limits of the server, and no contents
 * (items, fluids, energy) in any buffer. Whatever passes still goes through the server's own checks on upload.
 */
object GraphClipboard {
    private const val PREFIX = "wirelesslogistics:graph:1:"
    /** Text and data limits: a full graph of 128 nodes is far below them **/
    private const val MAX_TEXT = 4 * 1024 * 1024
    private const val MAX_NBT_BYTES = 8L * 1024 * 1024
    private const val MAX_STRING = 1024

    class Result(val ok: Boolean, val message: String, val nodes: List<Node> = emptyList())

    /** Encodes [nodes] of [graph] with the links among them, at positions relative to the first one **/
    fun encode(graph: Graph, nodes: List<Node>, position: (Node) -> Pair<Float, Float>): String {
        val registries = Minecraft.getInstance().level!!.registryAccess()
        val index = nodes.withIndex().associate { (i, node) -> node.id to i }
        val (originX, originY) = position(nodes.first())
        val list = ListTag()
        for (node in nodes) {
            val type = ModNodes.typeOf(node) ?: continue
            val (x, y) = position(node)
            list += CompoundTag().apply {
                putString("type", type.key)
                put("data", node.serializeNBT(registries))
                putFloat("x", x - originX)
                putFloat("y", y - originY)
            }
        }
        val links = ListTag()
        for ((input, output) in graph.links.values) {
            val inPin = graph.findByInputId(input) ?: continue
            val outPin = graph.findByOutputId(output) ?: continue
            val inNode = index[inPin.parent.id] ?: continue
            val outNode = index[outPin.parent.id] ?: continue
            links += CompoundTag().apply {
                putInt("in", inNode)
                putInt("inPin", inPin.parent.inputs.indexOf(inPin))
                putInt("out", outNode)
                putInt("outPin", outPin.parent.outputs.indexOf(outPin))
            }
        }
        val root = CompoundTag().apply {
            put("nodes", list)
            put("links", links)
        }
        val bytes = ByteArrayOutputStream()
        NbtIo.writeCompressed(root, bytes)
        return PREFIX + Base64.getEncoder().encodeToString(bytes.toByteArray())
    }

    /**
     * Decodes and validates [text] and adds its nodes to [graph]: nothing is added unless everything is valid.
     * [place] positions each new node from its offset to the first one.
     */
    fun paste(graph: Graph, text: String?, replace: Boolean = false, place: (Node, Float, Float) -> Unit): Result {
        val root = decode(text) ?: return fail("paste.invalid")
        val registries = Minecraft.getInstance().level?.registryAccess() ?: return fail("paste.invalid")
        val entries = root.getList("nodes", Tag.TAG_COMPOUND.toInt())
        val links = root.getList("links", Tag.TAG_COMPOUND.toInt())
        if (entries.isEmpty()) return fail("paste.invalid")
        if ((if (replace) 0 else graph.nodes.size) + entries.size > ServerConfig.maxNodes)
            return fail("limit.nodes", ServerConfig.maxNodes)
        if ((if (replace) 0 else graph.links.size) + links.size > ServerConfig.maxLinks)
            return fail("limit.links", ServerConfig.maxLinks)

        // build every node aside first, the graph is only touched once all of them are fine
        val nodes = ArrayList<Node>(entries.size)
        val offsets = ArrayList<Pair<Float, Float>>(entries.size)
        for (i in entries.indices) {
            val entry = entries.getCompound(i)
            val type = ModNodes.byKey(entry.getString("type")) ?: return fail("paste.unknown", entry.getString("type"))
            if (!ServerConfig.isEnabled(type)) return fail("paste.disabled", EditorLang.node(type.name))
            val node = type.create()
            try {
                node.deserializeNBT(registries, entry.getCompound("data"))
            } catch (e: Exception) {
                return fail("paste.invalid")
            }
            if (node::class != type.nodeClass) return fail("paste.invalid")
            // fresh ids, no links to the graph it came from, and never any contents
            node.id = -1
            (node.inputs + node.outputs).forEach { it.detach() }
            node.statefulPins().forEach { it.clearState(registries) }
            if (!valuesAreSane(node)) return fail("paste.invalid")
            val x = entry.getFloat("x")
            val y = entry.getFloat("y")
            if (!x.isFinite() || !y.isFinite()) return fail("paste.invalid")
            nodes += node
            offsets += x.coerceIn(-50_000f, 50_000f) to y.coerceIn(-50_000f, 50_000f)
        }
        // links must point at real pins of the pasted nodes
        val pairs = ArrayList<Pair<org.cloudea.wirelesslogistics.graph.pin.Pin, org.cloudea.wirelesslogistics.graph.pin.Pin>>()
        for (i in links.indices) {
            val link = links.getCompound(i)
            val input = nodes.getOrNull(link.getInt("in"))?.inputs?.getOrNull(link.getInt("inPin")) ?: return fail("paste.invalid")
            val output = nodes.getOrNull(link.getInt("out"))?.outputs?.getOrNull(link.getInt("outPin")) ?: return fail("paste.invalid")
            pairs += input to output
        }

        // everything checked: only now the old graph may go
        if (replace) {
            graph.nodes.map { it.id }.forEach(graph::removeNode)
            graph.frames.clear()
        }
        nodes.forEachIndexed { i, node ->
            graph.addNode(node)
            place(node, offsets[i].first, offsets[i].second)
        }
        var refused = 0
        for ((input, output) in pairs) {
            val before = graph.links.size
            graph.link(input, output)
            if (graph.links.size == before) refused++
        }
        val far = farLinks(graph, nodes)
        val message = buildString {
            append(EditorLang.count("paste.done", nodes.size))
            if (refused > 0) append(" · ").append(EditorLang.count("paste.links_refused", refused))
            if (far > 0) append(" · ").append(EditorLang.count("paste.far", far))
        }
        return Result(true, message, nodes)
    }

    private fun fail(key: String, vararg args: Any) = Result(false, EditorLang.text(key, *args))

    private fun decode(text: String?): CompoundTag? {
        val body = text?.trim() ?: return null
        if (!body.startsWith(PREFIX) || body.length > MAX_TEXT) return null
        return try {
            val bytes = Base64.getDecoder().decode(body.substring(PREFIX.length))
            NbtIo.readCompressed(ByteArrayInputStream(bytes), NbtAccounter.create(MAX_NBT_BYTES))
        } catch (e: Exception) {
            null
        }
    }

    /** Values a hand-edited clipboard could get wrong: huge strings, positions outside any world **/
    private fun valuesAreSane(node: Node): Boolean {
        for (pin in (node.inputs + node.outputs).filterIsInstance<VarPin>()) {
            when (val value = pin.value) {
                is String -> if (value.length > MAX_STRING) return false
                is BlockPos -> if (kotlin.math.abs(value.x) > 30_000_000 || kotlin.math.abs(value.z) > 30_000_000 ||
                    kotlin.math.abs(value.y) > 4096) return false
                is Float -> if (!value.isFinite()) return false
                is Double -> if (!value.isFinite()) return false
            }
        }
        return true
    }

    /** Block links of the pasted nodes beyond the range of this controller, worth a word to the player **/
    private fun farLinks(graph: Graph, nodes: List<Node>): Int {
        val range = ServerConfig.maxLinkDistance
        if (range <= 0) return 0
        val center = graph.tile.blockPos
        return nodes.filterIsInstance<org.cloudea.wirelesslogistics.graph.node.world.BlockNode>().count { node ->
            val pos = node.Position.value as? BlockPos ?: return@count false
            center.distSqr(pos) > range.toDouble() * range
        }
    }
}
