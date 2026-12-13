package org.cloudea.wirelesslogistics.graph.pin

import net.minecraft.core.HolderLookup
import net.minecraft.nbt.CompoundTag
import org.cloudea.wirelesslogistics.graph.Type
import org.cloudea.wirelesslogistics.util.deserialize
import org.cloudea.wirelesslogistics.util.getEnum
import org.cloudea.wirelesslogistics.util.getPrimitive
import org.cloudea.wirelesslogistics.util.putEnum
import org.cloudea.wirelesslogistics.util.putPrimitive
import org.cloudea.wirelesslogistics.util.serialize

/**
 * A value. With [choices] an INT pin is an option list: the value is the index of the chosen option and the editor
 * shows a combo box with the translated options (`gui.wirelesslogistics.choice.<option>`).
 */
class VarPin(
    name: String = "variable", var type: Type = Type.INT, var value: Any? = null, val choices: List<String>? = null
) : Pin(name) {

    /** The chosen option of a [choices] pin **/
    val choice: String?
        get() {
            val options = choices ?: return null
            return options.getOrNull(this<Int>(0)!!) ?: options.first()
        }

    /**
     * This makes it so that only var connectors can connect to var connectors
     */
    override fun validate(other: Pin): Boolean {
        return other is VarPin && (other.type == type || (type.isNumber && other.type.isNumber)) &&
            if (connectorType == ConnectorType.Input) !isLinked() else true
    }

    override fun CompoundTag.serialize(registries: HolderLookup.Provider) {
        putEnum("variable_type", this@VarPin.type)
        putPrimitive("value", value)
    }

    override fun CompoundTag.deserialize(registries: HolderLookup.Provider) {
        this@VarPin.type = getEnum("variable_type")
        value = getPrimitive("value")
    }

    override fun onLink(other: Pin) {
        if (connectorType == ConnectorType.Input && other is VarPin) {
            // an Int input linked to a Float output (or the other way round) keeps its own type
            this.value = convertNumber(other.value, type) ?: other.value
        }
    }
    inline operator fun <reified T : Any> invoke(defaultValue: T? = null): T? {
        if (connectorType == ConnectorType.Input && isLinked()) {
            val value = firstLink<VarPin>()?.value ?: this.value
            if (T::class.javaObjectType.isInstance(value)) return value as T
            // Int and Float pins link to each other: convert
            if (value is Number) numberAs(value, T::class.javaObjectType)?.let { return it as T }
        }
        if (T::class.javaObjectType.isInstance(value))
            return value as T
        val own = value
        if (own is Number) numberAs(own, T::class.javaObjectType)?.let { return it as T }
        return defaultValue
    }
}

/** [value] as an Int or a Float for [type], null when it is no number or the type no number type **/
fun convertNumber(value: Any?, type: Type): Any? = if (value is Number) numberAs(value, type.typeClass) else null

/**
 * A number as Int (rounded, NaN as 0, saturated at the Int range) or Float, null for other classes.
 * Public: the inline [VarPin.invoke] calls it.
 */
fun numberAs(value: Number, target: Class<*>): Any? = when (target) {
    Int::class.javaObjectType -> when (value) {
        is Int -> value
        else -> value.toDouble().let { if (it.isNaN()) 0 else kotlin.math.round(it).coerceIn(Int.MIN_VALUE.toDouble(), Int.MAX_VALUE.toDouble()).toInt() }
    }
    Float::class.javaObjectType -> value.toFloat()
    else -> null
}
