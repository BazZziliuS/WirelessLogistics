package org.cloudea.wirelesslogistics.integration.computercraft

import dan200.computercraft.api.lua.LuaException
import dan200.computercraft.api.lua.LuaFunction
import dan200.computercraft.api.peripheral.IComputerAccess
import dan200.computercraft.api.peripheral.IPeripheral
import dan200.computercraft.api.peripheral.PeripheralCapability
import net.minecraft.core.BlockPos
import net.minecraft.core.Direction
import net.neoforged.neoforge.capabilities.RegisterCapabilitiesEvent
import org.cloudea.wirelesslogistics.block.entity.ControllerBlockEntity
import org.cloudea.wirelesslogistics.config.ServerConfig
import org.cloudea.wirelesslogistics.graph.Type
import org.cloudea.wirelesslogistics.graph.event.TickEvent
import org.cloudea.wirelesslogistics.graph.node.Node
import org.cloudea.wirelesslogistics.graph.pin.VarPin
import org.cloudea.wirelesslogistics.registry.ModBlockEntities
import org.cloudea.wirelesslogistics.registry.ModNodes

internal object PeripheralRegistration {
    fun register(event: RegisterCapabilitiesEvent) {
        event.registerBlockEntity(PeripheralCapability.get(), ModBlockEntities.CONTROLLER.get()) { tile, _ -> ControllerPeripheral(tile) }
    }
}

/**
 * The logistics controller as a CC: Tweaked peripheral (`peripheral.find("wireless_logistics")`): read what the
 * graph measures, change its values and run its functions from Lua. Every method runs on the server thread.
 */
class ControllerPeripheral(private val tile: ControllerBlockEntity) : IPeripheral {
    override fun getType(): String = TYPE

    override fun getTarget(): Any = tile

    override fun equals(other: IPeripheral?): Boolean = other is ControllerPeripheral && other.tile == tile

    override fun attach(computer: IComputerAccess) {
        tile.computers[computer] = { arguments -> computer.queueEvent(ComputerEventNode.EVENT, computer.attachmentName, *arguments) }
    }

    override fun detach(computer: IComputerAccess) {
        tile.computers.remove(computer)
    }

    /** Nodes, links, redstone output and whether the graph hit the event limits this tick **/
    @LuaFunction(mainThread = true)
    fun getStatus(): Map<String, Any> {
        val graph = tile.graph
        return mapOf(
            "nodes" to graph.nodes.size,
            "links" to graph.links.size,
            "maxNodes" to ServerConfig.maxNodes,
            "maxLinks" to ServerConfig.maxLinks,
            "redstone" to tile.redstoneOutput,
            "throttled" to graph.throttled,
        )
    }

    /** Every node: `{ id = 3, type = "sensor", category = "logic" }` **/
    @LuaFunction(mainThread = true)
    fun getNodes(): List<Map<String, Any>> = tile.graph.nodes.map { node ->
        val type = ModNodes.typeOf(node)
        mapOf("id" to node.id, "type" to (type?.key ?: node.name), "category" to (type?.category ?: ""))
    }

    /** The values of a node's settings and outputs, by pin name: `getValues(3)["value"]` is what a sensor read **/
    @LuaFunction(mainThread = true)
    fun getValues(id: Int): Map<String, Any> {
        val node = node(id)
        return valuePins(node).mapNotNull { pin -> lua(pin.value)?.let { pinName(pin) to it } }.toMap()
    }

    /** Changes a setting of a node (`setValue(3, "rate", 16)`), returns false when the pin is linked **/
    @LuaFunction(mainThread = true)
    fun setValue(id: Int, name: String, value: Any): Boolean {
        val node = node(id)
        val pin = valuePins(node).firstOrNull { pinName(it) == name || it.name == name }
            ?: throw LuaException("node $id has no value \"$name\"")
        if (pin.connectorType == org.cloudea.wirelesslogistics.graph.pin.Pin.ConnectorType.Input && pin.isLinked()) return false
        pin.value = convert(pin.type, value) ?: throw LuaException("\"$name\" needs a ${pin.type.typeName}")
        tile.syncToEditors()
        return true
    }

    /** Runs the Function node with this name, like a Call node: false when there is none **/
    @LuaFunction(mainThread = true)
    fun call(name: String): Boolean {
        val function = tile.graph.findFunction(name) ?: return false
        if (!ServerConfig.isEnabled(function)) return false
        tile.graph.beginTick()
        function.call(TickEvent(owner = tile), emptyList())
        tile.setChanged()
        return true
    }

    private fun node(id: Int): Node = tile.graph.findByNodeId(id) ?: throw LuaException("no node $id")

    private fun valuePins(node: Node): List<VarPin> = (node.inputs + node.outputs).filterIsInstance<VarPin>()

    /** `rate in` and `value out` are called `rate` and `value` **/
    private fun pinName(pin: VarPin): String = pin.name.removeSuffix(" in").removeSuffix(" out").replace(' ', '_')

    private fun lua(value: Any?): Any? = when (value) {
        is Number, is Boolean, is String -> value
        is BlockPos -> mapOf("x" to value.x, "y" to value.y, "z" to value.z)
        is Direction -> value.serializedName
        else -> null
    }

    private fun convert(type: Type, value: Any): Any? = when (type) {
        Type.INT -> (value as? Number)?.toInt()
        Type.FLOAT -> (value as? Number)?.toFloat()
        Type.BOOLEAN -> value as? Boolean
        Type.STRING -> value.toString()
        Type.BLOCK_FACE -> Direction.byName(value.toString())
        Type.BLOCK_POS -> (value as? Map<*, *>)?.let { map ->
            val x = (map["x"] as? Number)?.toInt() ?: return null
            val y = (map["y"] as? Number)?.toInt() ?: return null
            val z = (map["z"] as? Number)?.toInt() ?: return null
            BlockPos(x, y, z)
        }
        Type.NULL -> null
    }

    companion object {
        const val TYPE = "wireless_logistics"
    }
}
