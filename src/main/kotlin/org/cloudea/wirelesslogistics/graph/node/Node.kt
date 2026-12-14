package org.cloudea.wirelesslogistics.graph.node

import net.minecraft.core.HolderLookup
import net.minecraft.nbt.CompoundTag
import org.cloudea.wirelesslogistics.graph.Graph
import org.cloudea.wirelesslogistics.graph.pin.Pin
import org.cloudea.wirelesslogistics.graph.pin.StatefulPin
import org.cloudea.wirelesslogistics.util.Serial
import java.util.function.Supplier
import kotlin.properties.ReadOnlyProperty
import kotlin.reflect.KProperty

abstract class Node(val name: String) : Serial {
    protected val inputConnectors: MutableList<Pin> = ArrayList()
    protected  val outputConnectors: MutableList<Pin> = ArrayList()
    val inputs: List<Pin> get() = inputConnectors
    val outputs: List<Pin> get() = outputConnectors
    lateinit var graph: Graph
        internal set
    var id: Int = -1
        internal set

    /**
     * Switched off in the editor without deleting it: it does nothing, the events that reach it go on through its
     * event outputs, a filter lets everything through, a Tick does not fire.
     */
    var disabled = false

    /** A note the player wrote on the node, shown when the mouse is over it **/
    var note = ""
        set(value) {
            field = value.take(MAX_NOTE)
        }


    @Suppress("UNCHECKED_CAST")
    protected fun <T : Pin> output(
        connector: T
    ): ReadOnlyProperty<Any?, T> {
        connector.parent = this
        connector.connectorType = Pin.ConnectorType.Output
        outputConnectors.add(connector)
        return object : ReadOnlyProperty<Any?, T>, Supplier<T> {
            override fun getValue(thisRef: Any?, property: KProperty<*>) = connector
            override fun get() = connector
        }
    }

    @Suppress("UNCHECKED_CAST")
    protected fun <T : Pin> input(
        connector: T
    ): ReadOnlyProperty<Any?, T> {
        connector.parent = this
        connector.connectorType = Pin.ConnectorType.Input
        inputConnectors.add(connector)
        return object : ReadOnlyProperty<Any?, T>, Supplier<T> {
            override fun getValue(thisRef: Any?, property: KProperty<*>) = connector
            override fun get() = connector
        }
    }

    fun isLinked(): Boolean {
        for (input in inputs) if (input.isLinked()) return true
        for (output in outputs) if (output.isLinked()) return true
        return false
    }

    fun unattach() {
        inputs.forEach(Pin::unlink)
        outputs.forEach(Pin::unlink)
    }

    override fun serializeNBT(registries: HolderLookup.Provider): CompoundTag =
        with(super.serializeNBT(registries)) {
            putInt("nodeId", this@Node.id)
            if (disabled) putBoolean("disabled", true)
            if (note.isNotEmpty()) putString("note", note)
            this
        }

    override fun deserializeNBT(registries: HolderLookup.Provider, nbt: CompoundTag) {
        super.deserializeNBT(registries, nbt)
        with(nbt) {
            this@Node.id = getInt("nodeId")
            disabled = getBoolean("disabled")
            note = getString("note")
        }
    }

    /** Pins that hold server side contents, see [StatefulPin] **/
    fun statefulPins(): List<StatefulPin> = (inputs + outputs).filterIsInstance<StatefulPin>()

    /**
     * Takes over what [old] (the same node before a client edit) holds on the server. Pins are matched by position
     * and name, subclasses add their own state (counters, timers).
     */
    open fun takeServerState(old: Node, registries: HolderLookup.Provider) {
        fun match(now: List<Pin>, before: List<Pin>) {
            for ((index, pin) in now.withIndex()) {
                val previous = before.getOrNull(index) ?: continue
                if (pin is StatefulPin && previous is StatefulPin && pin.name == previous.name) pin.copyStateFrom(previous, registries)
                else if (pin is StatefulPin) pin.clearState(registries)
            }
        }
        match(inputs, old.inputs)
        match(outputs, old.outputs)
    }

    /**
     * This is called from the child connector,
     */
    open fun onLink(from: Pin, to: Pin) = Unit



    companion object {
        /** The longest note a node keeps **/
        const val MAX_NOTE = 512
    }
}
