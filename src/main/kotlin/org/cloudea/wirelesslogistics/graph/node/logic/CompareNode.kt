package org.cloudea.wirelesslogistics.graph.node.logic

import net.minecraft.core.HolderLookup
import net.minecraft.nbt.CompoundTag
import org.cloudea.wirelesslogistics.graph.Type
import org.cloudea.wirelesslogistics.graph.event.TickEvent
import org.cloudea.wirelesslogistics.graph.node.Node
import org.cloudea.wirelesslogistics.graph.pin.EventPin
import org.cloudea.wirelesslogistics.graph.pin.VarPin
import org.cloudea.wirelesslogistics.util.deserialize
import org.cloudea.wirelesslogistics.util.serialize

/** Compares two numbers and sends the event on through "true" or "false", e.g. only extract while a sensor reads > 100 **/
class CompareNode : Node("Compare") {
    val DoAction by input(EventPin("event in", ::onEvent))
    val A by input(VarPin("a in", Type.INT, 0))
    val Operator by input(VarPin("operator in", Type.INT, 0, OPERATORS))
    val B by input(VarPin("b in", Type.INT, 0))
    val WhenTrue by output(EventPin("true out", TickEvent::class))
    val WhenFalse by output(EventPin("false out", TickEvent::class))
    val Result by output(VarPin("result out", Type.BOOLEAN, false))

    private fun onEvent(event: TickEvent) {
        val a = A(0)!!
        val b = B(0)!!
        val result = when (Operator.choice) {
            "ge" -> a >= b
            "lt" -> a < b
            "le" -> a <= b
            "eq" -> a == b
            "ne" -> a != b
            else -> a > b
        }
        Result.value = result
        val next = if (result) WhenTrue else WhenFalse
        event.sender = next
        next.callEvent(event)
    }

    override fun CompoundTag.serialize(registries: HolderLookup.Provider) {
        put("doAction", DoAction.serializeNBT(registries))
        put("a", A.serializeNBT(registries))
        put("operator", Operator.serializeNBT(registries))
        put("b", B.serializeNBT(registries))
        put("true", WhenTrue.serializeNBT(registries))
        put("false", WhenFalse.serializeNBT(registries))
        put("result", Result.serializeNBT(registries))
    }

    override fun CompoundTag.deserialize(registries: HolderLookup.Provider) {
        DoAction.deserializeNBT(registries, getCompound("doAction"))
        A.deserializeNBT(registries, getCompound("a"))
        Operator.deserializeNBT(registries, getCompound("operator"))
        B.deserializeNBT(registries, getCompound("b"))
        WhenTrue.deserializeNBT(registries, getCompound("true"))
        WhenFalse.deserializeNBT(registries, getCompound("false"))
        Result.deserializeNBT(registries, getCompound("result"))
    }

    companion object {
        val OPERATORS = listOf("gt", "ge", "lt", "le", "eq", "ne")
    }
}
