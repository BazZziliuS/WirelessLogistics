package org.cloudea.wirelesslogistics.registry

import org.cloudea.wirelesslogistics.graph.node.Node
import org.cloudea.wirelesslogistics.graph.node.fluids.ExtractFluidNode
import org.cloudea.wirelesslogistics.graph.node.fluids.InsertFluidNode
import org.cloudea.wirelesslogistics.graph.node.functions.CallNode
import org.cloudea.wirelesslogistics.graph.node.functions.FunctionNode
import org.cloudea.wirelesslogistics.graph.node.items.BufferNode
import org.cloudea.wirelesslogistics.graph.node.items.ExtractNode
import org.cloudea.wirelesslogistics.graph.node.items.FilterNode
import org.cloudea.wirelesslogistics.graph.node.items.InsertNode
import org.cloudea.wirelesslogistics.graph.node.logic.CompareNode
import org.cloudea.wirelesslogistics.graph.node.logic.RedstoneOutputNode
import org.cloudea.wirelesslogistics.graph.node.logic.SensorNode
import org.cloudea.wirelesslogistics.graph.node.power.ExtractPowerNode
import org.cloudea.wirelesslogistics.graph.node.power.InsertPowerNode
import org.cloudea.wirelesslogistics.graph.node.utilities.RedstoneNode
import org.cloudea.wirelesslogistics.graph.node.utilities.TickNode
import org.cloudea.wirelesslogistics.graph.node.utilities.VarNode
import org.cloudea.wirelesslogistics.graph.node.world.BlockNode
import org.cloudea.wirelesslogistics.integration.ae2.AE2Compat
import org.cloudea.wirelesslogistics.integration.ae2.MeNodeFactories
import org.cloudea.wirelesslogistics.integration.computercraft.ComputerCraftCompat
import org.cloudea.wirelesslogistics.integration.computercraft.ComputerEventNode
import org.cloudea.wirelesslogistics.integration.mekanism.ChemicalNodeFactories
import org.cloudea.wirelesslogistics.integration.mekanism.MekanismCompat
import kotlin.reflect.KClass

/** A kind of node the player can place in the editor **/
class NodeType<T : Node>(val category: String, private val factory: () -> T, val alsoIn: List<String> = emptyList()) {
    /** An unattached instance, to look at the name and pins of this type **/
    val prototype: T by lazy(factory)

    /** The node's name, e.g. `Block Link` **/
    val name: String get() = prototype.name

    /** Stable key of this type, e.g. `block_link`, used for translations **/
    val key: String get() = name.lowercase().replace(Regex("[^a-z0-9]+"), "_").trim('_')

    val nodeClass: KClass<out T> get() = prototype::class

    fun create(): T = factory()
}

/**
 * Every node that can be created from the editor, grouped by category.
 */
object ModNodes {
    private val types = ArrayList<NodeType<*>>()
    private val RS get() = org.cloudea.wirelesslogistics.integration.refinedstorage.RsCompat.isLoaded
    private val CREATE get() = org.cloudea.wirelesslogistics.integration.create.CreateCompat.isLoaded

    val BLOCK_LINK = register("world") { BlockNode() }
    val TIME_WEATHER = register("world") { org.cloudea.wirelesslogistics.graph.node.world.TimeWeatherNode() }
    val EXTRACT_ITEMS = register("items") { ExtractNode() }
    val INSERT_ITEMS = register("items") { InsertNode() }
    // a Filter decides on fluids and chemicals as well: the palette shows it in their categories too
    val FILTER: NodeType<FilterNode> = NodeType("items", { FilterNode() }, listOfNotNull("fluids", "mekanism".takeIf { MekanismCompat.isLoaded }))
        .also(types::add)
    val EXTRACT_FLUID = register("fluids") { ExtractFluidNode() }
    val INSERT_FLUID = register("fluids") { InsertFluidNode() }
    val EXTRACT_POWER = register("power") { ExtractPowerNode() }
    val INSERT_POWER = register("power") { InsertPowerNode() }

    // Mekanism: chemicals (with Mekanism), fission reactors (with Mekanism Generators), in one category. The lambdas keep its classes from loading otherwise.
    val EXTRACT_CHEMICAL: NodeType<Node>? = if (MekanismCompat.isLoaded) register("mekanism") { ChemicalNodeFactories.extract() } else null
    val INSERT_CHEMICAL: NodeType<Node>? = if (MekanismCompat.isLoaded) register("mekanism") { ChemicalNodeFactories.insert() } else null

    // Mekanism Generators fission reactors, only when Mekanism Generators is installed
    val FISSION_REACTOR: NodeType<Node>? = if (org.cloudea.wirelesslogistics.integration.mekanism.MekanismGeneratorsCompat.isLoaded)
        register("mekanism") { org.cloudea.wirelesslogistics.integration.mekanism.FissionNodeFactories.reactor() } else null
    val FISSION_CONTROL: NodeType<Node>? = if (org.cloudea.wirelesslogistics.integration.mekanism.MekanismGeneratorsCompat.isLoaded)
        register("mekanism") { org.cloudea.wirelesslogistics.integration.mekanism.FissionNodeFactories.control() } else null

    // AE2 networks, only when AE2 is installed
    val ME_COUNT: NodeType<Node>? = if (AE2Compat.isLoaded) register("me") { MeNodeFactories.count() } else null
    val ME_EXTRACT: NodeType<Node>? = if (AE2Compat.isLoaded) register("me") { MeNodeFactories.extract() } else null
    val ME_INSERT: NodeType<Node>? = if (AE2Compat.isLoaded) register("me") { MeNodeFactories.insert() } else null
    val ME_CRAFT: NodeType<Node>? = if (AE2Compat.isLoaded) register("me") { MeNodeFactories.craft() } else null

    // Refined Storage 2 networks, only when Refined Storage is installed
    val RS_COUNT: NodeType<Node>? = if (RS) register("rs") { org.cloudea.wirelesslogistics.integration.refinedstorage.RsNodeFactories.count() } else null
    val RS_EXTRACT: NodeType<Node>? = if (RS) register("rs") { org.cloudea.wirelesslogistics.integration.refinedstorage.RsNodeFactories.extract() } else null
    val RS_INSERT: NodeType<Node>? = if (RS) register("rs") { org.cloudea.wirelesslogistics.integration.refinedstorage.RsNodeFactories.insert() } else null
    val RS_CRAFT: NodeType<Node>? = if (RS) register("rs") { org.cloudea.wirelesslogistics.integration.refinedstorage.RsNodeFactories.craft() } else null

    // Create kinetics, only when Create is installed
    val KINETICS: NodeType<Node>? = if (CREATE) register("create") { org.cloudea.wirelesslogistics.integration.create.CreateNodeFactories.kinetics() } else null
    val SET_SPEED: NodeType<Node>? = if (CREATE) register("create") { org.cloudea.wirelesslogistics.integration.create.CreateNodeFactories.setSpeed() } else null

    // Draconic Evolution energy (OP), only when Draconic Evolution is installed
    val ENERGY_CORE: NodeType<Node>? = if (org.cloudea.wirelesslogistics.integration.draconic.DraconicCompat.isLoaded)
        register("draconic") { org.cloudea.wirelesslogistics.integration.draconic.DraconicNodeFactories.energyCore() } else null
    val MOVE_OP: NodeType<Node>? = if (org.cloudea.wirelesslogistics.integration.draconic.DraconicCompat.isLoaded)
        register("draconic") { org.cloudea.wirelesslogistics.integration.draconic.DraconicNodeFactories.moveOp() } else null
    val REACTOR: NodeType<Node>? = if (org.cloudea.wirelesslogistics.integration.draconic.DraconicCompat.isLoaded)
        register("draconic") { org.cloudea.wirelesslogistics.integration.draconic.DraconicNodeFactories.reactor() } else null
    val REACTOR_CONTROL: NodeType<Node>? = if (org.cloudea.wirelesslogistics.integration.draconic.DraconicCompat.isLoaded)
        register("draconic") { org.cloudea.wirelesslogistics.integration.draconic.DraconicNodeFactories.reactorControl() } else null

    val REDSTONE = register("logic") { RedstoneNode() }
    val SENSOR = register("logic") { SensorNode() }
    val COMPARE = register("logic") { CompareNode() }
    val MATH = register("logic") { org.cloudea.wirelesslogistics.graph.node.logic.MathNode() }
    val REDSTONE_OUTPUT = register("logic") { RedstoneOutputNode() }
    val NOTIFY = register("logic") { org.cloudea.wirelesslogistics.graph.node.logic.NotifyNode() }
    // CC: Tweaked computers (the node itself has no CC classes)
    val COMPUTER_EVENT: NodeType<ComputerEventNode>? = if (ComputerCraftCompat.isLoaded) register("computers") { ComputerEventNode() } else null

    val VARIABLE = register("utilities") { VarNode() }
    val TICK = register("utilities") { TickNode() }
    val BUFFER = register("utilities") { BufferNode() }
    val FUNCTION = register("functions") { FunctionNode() }
    val CALL = register("functions") { CallNode() }

    val all: List<NodeType<*>> get() = types

    /** The node type saved under [key], null for unknown keys **/
    fun byKey(key: String): NodeType<*>? = types.firstOrNull { it.key == key }

    /** Node types by category, in registration order **/
    val byCategory: Map<String, List<NodeType<*>>> by lazy { group(types) }

    /** [list] by category, in the order of the categories; a type is also listed (last) in its [NodeType.alsoIn] **/
    fun group(list: List<NodeType<*>>): Map<String, List<NodeType<*>>> {
        val grouped = LinkedHashMap<String, MutableList<NodeType<*>>>()
        for (type in list) grouped.getOrPut(type.category) { ArrayList() } += type
        for (type in list) for (other in type.alsoIn) grouped[other]?.add(type)
        return grouped
    }

    private val byClass: Map<KClass<*>, NodeType<*>> by lazy { types.associateBy { it.nodeClass } }

    /** The type of a node in a graph, null for nodes that can't be created from the editor **/
    fun typeOf(node: Node): NodeType<*>? = byClass[node::class]

    private fun <T : Node> register(category: String, factory: () -> T): NodeType<T> =
        NodeType(category, factory).also(types::add)
}
