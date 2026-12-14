package org.cloudea.wirelesslogistics.graph

import net.minecraft.core.HolderLookup
import net.minecraft.nbt.CompoundTag
import net.minecraft.world.item.ItemStack
import org.cloudea.wirelesslogistics.block.entity.ControllerBlockEntity
import org.cloudea.wirelesslogistics.config.ServerConfig
import org.cloudea.wirelesslogistics.graph.node.Node
import org.cloudea.wirelesslogistics.graph.node.functions.FunctionNode
import org.cloudea.wirelesslogistics.graph.node.utilities.TickNode
import org.cloudea.wirelesslogistics.graph.pin.Pin
import org.cloudea.wirelesslogistics.util.Serial
import org.cloudea.wirelesslogistics.util.debug
import org.cloudea.wirelesslogistics.util.deserialize
import org.cloudea.wirelesslogistics.util.getDeepList
import org.cloudea.wirelesslogistics.util.putDeepList
import org.cloudea.wirelesslogistics.util.serialize

/**
 * A graph is a wrapper around all the nodes. While nodes do share their connections directly
 * via edges called "connectors", we still need to keep track of all nodes because unlike a programming
 * language where everything must always be linked up, in a node editor nodes are valid while unlinked (at least for rendering)
 */
class Graph(internal val tile: ControllerBlockEntity) : Serial {
    private val nodeMap: MutableMap<Int, Node> = HashMap()
    // looked up for every event and every link, keyed by plain ints (no boxing)
    private val inputToNode = it.unimi.dsi.fastutil.ints.Int2ObjectOpenHashMap<Pin>()
    private val outputToNode = it.unimi.dsi.fastutil.ints.Int2ObjectOpenHashMap<Pin>()
    private val linkMap: MutableMap<Int, Pair<Int, Int>> = HashMap()
    private val tickNodes: MutableSet<TickNode> = HashSet()
    private var nextNodeId = 1
    private var nextPinId = 1_000_000
    private var nextLinkId = 1
    internal val nodes: Collection<Node> get() = nodeMap.values
    internal val heads: Set<TickNode> get() = tickNodes
    internal val links: Map<Int, Pair<Int, Int>> get() = linkMap
    private var meta: String? = null

    /** Records what the graph does while an editor is open, see [org.cloudea.wirelesslogistics.graph.status.GraphActivity] **/
    @Transient
    var activity: org.cloudea.wirelesslogistics.graph.status.GraphActivity? = null

    /** Comment frames of the editor, see [GraphFrame] **/
    val frames: MutableList<GraphFrame> = ArrayList()

    /** How a redstone signal into the controller block affects the whole graph, see [RedstoneMode] **/
    var redstoneMode = RedstoneMode.DISABLES

    /** Paused in the editor: the Tick nodes do not fire, the editor's "step" fires them once (see ControllerTicker.step) **/
    var paused = false


    /** Physical pixels per logical pixel (UI scale x zoom) the node positions in [meta] were saved at, 0 if unknown **/
    private var metaScale = 0f

    internal fun setMeta(meta: String, scale: Float) {
        this.meta = meta
        this.metaScale = scale
    }

    /** Hands the editor layout (imnodes ini) and the scale it was saved at to the editor, once **/
    internal inline fun takeMeta(meta: (String, Float) -> Unit) {
        this.meta?.let { meta(it, metaScale) }
        this.meta = null
    }

    // Event limits, see EventPin.callEvent. Outside of a controller tick (tests, tools) nothing is limited.
    private var eventBudget = Int.MAX_VALUE
    private var eventDepth = 0
    private var maxEventDepth = Int.MAX_VALUE

    /** True when the last tick hit the event limits **/
    var throttled = false
        private set

    /** Called by the controller before it fires the tick nodes **/
    internal fun beginTick() {
        eventBudget = ServerConfig.maxEventsPerTick
        maxEventDepth = ServerConfig.maxEventDepth
        eventDepth = 0
        throttled = false
    }

    /** False when the event may not run: too many this tick or nested too deep **/
    internal fun enterEvent(): Boolean {
        if (eventBudget <= 0 || eventDepth >= maxEventDepth) {
            if (!throttled) debug { "Graph of ${tile.blockPos} hit the event limits" }
            throttled = true
            return false
        }
        eventBudget--
        eventDepth++
        return true
    }

    internal fun exitEvent() {
        eventDepth--
    }

    /**
     * Applies a graph a client uploaded. Everything the player can edit comes from [tag], but what the nodes store
     * (items, energy, fluids, tick counters) stays the server's: nodes that already existed keep their contents,
     * new nodes start empty. Returns the items of nodes that were removed, the caller drops them.
     */
    fun applyEdit(registries: HolderLookup.Provider, tag: CompoundTag): List<ItemStack> {
        val previous = HashMap(nodeMap)
        deserializeNBT(registries, tag)
        val orphaned = ArrayList<ItemStack>()
        for ((id, node) in nodeMap) {
            val old = previous.remove(id)
            if (old != null && old::class == node::class) node.takeServerState(old, registries)
            else node.statefulPins().forEach { it.clearState(registries) }
        }
        for (removed in previous.values) removed.statefulPins().forEach { orphaned += it.takeItems() }
        return orphaned
    }

    fun addPin(pin: Pin) {
        if (pin.id == -1) pin.id = nextPinId++
        if (pin.connectorType == Pin.ConnectorType.Output) outputToNode[pin.id] = pin
        else inputToNode[pin.id] = pin
    }

    internal fun findFunction(name: String): FunctionNode? {
        for (node in nodes.filterIsInstance<FunctionNode>()) {
            if ((node.NameIn.value as String) == name) return node
        }
        return null
    }


    fun addNode(node: Node) {
        if (node is TickNode) tickNodes.add(node)
        node.graph = this
        if (node.id == -1) node.id = nextNodeId++
        node.inputs.forEach(::addPin)
        node.outputs.forEach(::addPin)
        nodeMap[node.id] = node
    }

    fun link(input: Pin, output: Pin, linkId: Int = ++nextLinkId) {
        if (!input.linkTo(output, linkId)) return
        linkMap[linkId] = input.id to output.id
        output.linkTo(input, linkId)
    }

    fun unlink(linkId: Int) {
        for (node in nodes) {
            for (input in node.inputs) {
                if (input.links.containsKey(linkId)) {
                    val other = input.links[linkId]!!
                    input.unlink(linkId)
                    val link = findByOutputId(other) ?: continue
                    link.unlink(linkId)
                    linkMap.remove(linkId)
                }
            }
        }
    }

    fun findByPin(id: Int): Pin? = findByInputId(id) ?: findByOutputId(id)
    fun findByOutputId(id: Int): Pin? = outputToNode.get(id)
    fun findByInputId(id: Int): Pin? = inputToNode.get(id)
    fun findByNodeId(id: Int): Node? = nodeMap[id]

    fun removeNode(nodeId: Int) {
        val node = nodeMap.remove(nodeId) ?: return
        if (node is TickNode) tickNodes.remove(node)
        val pinIds = (node.inputs + node.outputs).mapTo(HashSet()) { it.id }
        linkMap.values.removeIf { (input, output) -> input in pinIds || output in pinIds }
        node.unattach()
        node.inputs.forEach {
            inputToNode.remove(it.id)
        }
        node.outputs.forEach {
            outputToNode.remove(it.id)
        }
    }

    internal inline fun iterateLinks(link: (Int, Pin, Pin) -> Unit) {
        for (node in nodes) {
            for (input in node.inputs) {
                for (links in input.links) {
                    link(links.key, input, findByOutputId(links.value) ?: continue)
                }
            }
        }
    }

    internal inline fun iterate(node: (Node) -> Unit) {
        nodes.forEach(node)
    }

    override fun CompoundTag.serialize(registries: HolderLookup.Provider) {
        putBoolean("hasMeta", meta != null)
        if (meta != null) {
            putString("meta", meta!!)
            putFloat("metaScale", metaScale)
        }
        putInt("redstoneMode", redstoneMode.ordinal)
        if (paused) putBoolean("paused", true)
        putInt("nextNodeId", nextNodeId)
        putInt("nextPinId", nextPinId)
        putInt("nextLinkId", nextLinkId)
        putDeepList("nodes", nodeMap.values.toList(), registries)
        val links = CompoundTag()
        links.putIntArray("keys", this@Graph.linkMap.keys.toList())
        for ((i, value) in this@Graph.linkMap.values.withIndex()) {
            links.putInt("input_${i}", value.first)
            links.putInt("output_${i}", value.second)
        }
        put("links", links)
        if (frames.isNotEmpty()) put("frames", net.minecraft.nbt.ListTag().apply { frames.forEach { add(it.save()) } })
    }


    override fun CompoundTag.deserialize(registries: HolderLookup.Provider) {
        if (getBoolean("hasMeta")) {
            meta = getString("meta")
            metaScale = getFloat("metaScale")
        }
        redstoneMode = if (contains("redstoneMode")) RedstoneMode.of(getInt("redstoneMode")) else RedstoneMode.DISABLES
        paused = getBoolean("paused")
        nextNodeId = getInt("nextNodeId")
        nextPinId = getInt("nextPinId")
        nextLinkId = getInt("nextLinkId")
        nodeMap.clear()
        tickNodes.clear()
        outputToNode.clear()
        inputToNode.clear()
        linkMap.clear()
        val nodes = getDeepList<Node>("nodes", registries)
        nodes.forEach(::addNode)
        val links = getCompound("links")
        val keys = links.getIntArray("keys")
        keys.forEachIndexed { index, linkId ->
            val input = findByInputId(links.getInt("input_$index")) ?: return@forEachIndexed
            val output = findByOutputId(links.getInt("output_$index")) ?: return@forEachIndexed
            // The pins restored their own side of the link already; re-validating would reject
            // single-link inputs (they look "already linked") and drop the link from this map.
            linkMap[linkId] = input.id to output.id
        }
        frames.clear()
        val savedFrames = getList("frames", net.minecraft.nbt.Tag.TAG_COMPOUND.toInt())
        for (i in 0 until minOf(savedFrames.size, GraphFrame.MAX_FRAMES)) frames += GraphFrame.load(savedFrames.getCompound(i))

    }

    fun removePin(id: Int) {
        outputToNode.remove(id)
        inputToNode.remove(id)
    }

}