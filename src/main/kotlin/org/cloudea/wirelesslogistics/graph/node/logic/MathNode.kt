package org.cloudea.wirelesslogistics.graph.node.logic

import net.minecraft.core.HolderLookup
import net.minecraft.nbt.CompoundTag
import org.cloudea.wirelesslogistics.graph.Type
import org.cloudea.wirelesslogistics.graph.event.TickEvent
import org.cloudea.wirelesslogistics.graph.node.Node
import org.cloudea.wirelesslogistics.graph.pin.EventPin
import org.cloudea.wirelesslogistics.graph.pin.VarPin
import kotlin.math.abs
import kotlin.math.round

/**
 * Calculates with two numbers when its event comes, e.g. a rate from a sensor value. Int and Float pins both link.
 *
 * The result keeps its value between events, so a Math node whose "a" is linked to its own result (or to the
 * result of a later node) adds up: "a + 10" on every event is a counter, a rate that slowly grows.
 */
class MathNode : Node("Math") {
    val DoAction by input(EventPin("event in", ::onEvent))
    val A by input(VarPin("a in", Type.FLOAT, 0f))
    val Operator by input(VarPin("operator in", Type.INT, 0, OPERATORS))
    val B by input(VarPin("b in", Type.FLOAT, 0f))
    val PassEvent by output(EventPin("event out", TickEvent::class))
    val Result by output(VarPin("result out", Type.FLOAT, 0f))

    private fun onEvent(event: TickEvent) {
        Result.value = calculate(Operator.choice, A(0f)!!, B(0f)!!)
        event.sender = PassEvent
        PassEvent.callEvent(event)
    }

    override fun CompoundTag.serialize(registries: HolderLookup.Provider) {
        put("doAction", DoAction.serializeNBT(registries))
        put("a", A.serializeNBT(registries))
        put("operator", Operator.serializeNBT(registries))
        put("b", B.serializeNBT(registries))
        put("pass", PassEvent.serializeNBT(registries))
        put("result", Result.serializeNBT(registries))
    }

    override fun CompoundTag.deserialize(registries: HolderLookup.Provider) {
        DoAction.deserializeNBT(registries, getCompound("doAction"))
        A.deserializeNBT(registries, getCompound("a"))
        Operator.deserializeNBT(registries, getCompound("operator"))
        B.deserializeNBT(registries, getCompound("b"))
        PassEvent.deserializeNBT(registries, getCompound("pass"))
        Result.deserializeNBT(registries, getCompound("result"))
    }

    companion object {
        val OPERATORS = listOf("add", "sub", "mul", "div", "min", "max", "mod", "abs", "round")

        /** Never NaN or infinite: a division by zero gives 0, an overflow the largest float **/
        fun calculate(operator: String?, a: Float, b: Float): Float {
            val result = when (operator) {
                "sub" -> a - b
                "mul" -> a * b
                "div" -> if (b == 0f) 0f else a / b
                "min" -> minOf(a, b)
                "max" -> maxOf(a, b)
                "mod" -> if (b == 0f) 0f else a % b
                "abs" -> abs(a)
                "round" -> round(a)
                else -> a + b
            }
            return when {
                result.isNaN() -> 0f
                result == Float.POSITIVE_INFINITY -> Float.MAX_VALUE
                result == Float.NEGATIVE_INFINITY -> -Float.MAX_VALUE
                else -> result
            }
        }
    }
}
