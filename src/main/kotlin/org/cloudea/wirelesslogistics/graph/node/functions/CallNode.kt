package org.cloudea.wirelesslogistics.graph.node.functions

import net.minecraft.core.HolderLookup
import net.minecraft.nbt.CompoundTag
import org.cloudea.wirelesslogistics.graph.Type
import org.cloudea.wirelesslogistics.graph.event.TickEvent
import org.cloudea.wirelesslogistics.graph.node.Node
import org.cloudea.wirelesslogistics.graph.pin.EventPin
import org.cloudea.wirelesslogistics.graph.pin.Pin
import org.cloudea.wirelesslogistics.graph.pin.VarPin
import org.cloudea.wirelesslogistics.util.deserialize
import org.cloudea.wirelesslogistics.util.getDeepList
import org.cloudea.wirelesslogistics.util.putDeepList
import org.cloudea.wirelesslogistics.util.serialize

class CallNode : Node("Call") {
    val EventIn by input(EventPin("event in", ::onEvent))
    val NameIn by input(VarPin("name in", Type.STRING, "unnamed"))
    val EventOut by output(EventPin("event out", TickEvent::class))
    private val parametersMap: MutableMap<String, VarPin> = HashMap()
    val parameters: Collection<VarPin> get() = parametersMap.values
    private var targetFunction: FunctionNode? = null

    fun addParameter(varPin: VarPin) {
        varPin.parent = this
        varPin.connectorType = Pin.ConnectorType.Input
        inputConnectors.add(varPin)
        parametersMap[varPin.name] = varPin
    }

    fun clearParameters() {
        parametersMap.values.forEach {
            graph.removePin(it.id)
            inputConnectors.remove(it)
        }
        parametersMap.clear()
    }

    private fun onEvent(actionEvent: TickEvent) {
        val name = NameIn("unnamed")!!
        val cached = targetFunction
        // the cached function may have been renamed or deleted since
        val function = if (cached != null && cached.NameIn<String>(null) == name && graph.findByNodeId(cached.id) === cached) cached
        else graph.findFunction(name)
        targetFunction = function
        function?.call(actionEvent, parameters)
        EventOut.callEvent(actionEvent)
    }


    override fun CompoundTag.serialize(registries: HolderLookup.Provider) {
        put("eventIn", EventIn.serializeNBT(registries))
        put("nameIn", NameIn.serializeNBT(registries))
        put("eventOut", EventOut.serializeNBT(registries))
        putDeepList("parameters", parameters.toList(), registries)

    }

    override fun CompoundTag.deserialize(registries: HolderLookup.Provider) {
        EventIn.deserializeNBT(registries, getCompound("eventIn"))
        NameIn.deserializeNBT(registries, getCompound("nameIn"))
        EventOut.deserializeNBT(registries, getCompound("eventOut"))
        val params = getDeepList<VarPin>("parameters", registries)
        params.forEach(::addParameter)
    }

}