package org.cloudea.wirelesslogistics.graph.node.functions

import net.minecraft.core.HolderLookup
import net.minecraft.nbt.CompoundTag
import org.cloudea.wirelesslogistics.graph.Type
import org.cloudea.wirelesslogistics.graph.event.GraphEvent
import org.cloudea.wirelesslogistics.graph.event.TickEvent
import org.cloudea.wirelesslogistics.graph.node.Node
import org.cloudea.wirelesslogistics.graph.pin.EventPin
import org.cloudea.wirelesslogistics.graph.pin.Pin
import org.cloudea.wirelesslogistics.graph.pin.VarPin
import org.cloudea.wirelesslogistics.util.deserialize
import org.cloudea.wirelesslogistics.util.getDeepList
import org.cloudea.wirelesslogistics.util.putDeepList
import org.cloudea.wirelesslogistics.util.serialize

class FunctionNode : Node("Function") {
    val NameIn by input(VarPin("name in", Type.STRING, "unnamed"))
    val EventOut by output(EventPin("event out", TickEvent::class))
    private val parametersMap: MutableMap<String, VarPin> = HashMap()
    val parameters: Collection<VarPin> get() = parametersMap.values
    var varType: Type = Type.BOOLEAN
    var varName: String = "param0"

    fun addParameter(varPin: VarPin) {
        varPin.parent = this
        varPin.connectorType = Pin.ConnectorType.Output
        outputConnectors.add(varPin)
        parametersMap[varPin.name] = varPin
    }

    fun call(event: GraphEvent, pins: Collection<VarPin>) {
        pins.forEach {
            val target = parametersMap[it.name]
            if (target != null && target.validate(it)) target.value = it(target.value)
        }
        EventOut.callEvent(event)
    }

    fun getParameter(name: String): VarPin? = parametersMap[name]

    override fun CompoundTag.serialize(registries: HolderLookup.Provider) {
        put("nameIn", NameIn.serializeNBT(registries))
        put("eventOut", EventOut.serializeNBT(registries))
        putDeepList("parameters", parameters.toList(), registries)
    }

    override fun CompoundTag.deserialize(registries: HolderLookup.Provider) {
        NameIn.deserializeNBT(registries, getCompound("nameIn"))
        EventOut.deserializeNBT(registries, getCompound("eventOut"))
        val params = getDeepList<VarPin>("parameters", registries)
        params.forEach(::addParameter)
    }

}