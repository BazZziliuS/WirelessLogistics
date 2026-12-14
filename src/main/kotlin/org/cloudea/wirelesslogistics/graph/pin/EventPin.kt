package org.cloudea.wirelesslogistics.graph.pin

import net.minecraft.core.HolderLookup
import net.minecraft.nbt.CompoundTag
import org.cloudea.wirelesslogistics.config.ServerConfig
import org.cloudea.wirelesslogistics.graph.event.GraphEvent
import org.cloudea.wirelesslogistics.util.deserialize
import org.cloudea.wirelesslogistics.util.serialize
import kotlin.reflect.KClass
import kotlin.reflect.full.isSuperclassOf

interface NodeEvent

class EventPin<T : GraphEvent>(
    name: String = "event",
    private val type: KClass<T>,
    private val eventReceiver: (T) -> Unit = {},
) :
    Pin(name) {

    // plain Java checks: kotlin-reflect's KClass.isInstance was a third of the graph's tick time
    private val javaType: Class<T> = type.javaObjectType

    override fun validate(other: Pin): Boolean {
        return other is EventPin<*> && (type.isSuperclassOf(other.type) || type == other.type)
    }

    private fun receiveEvent(event: Any) {
        if (!javaType.isInstance(event)) return
        val node = parent
        if (node.disabled) {
            // switched off in the editor: a filter lets everything through, the events go on unchanged
            if (event is org.cloudea.wirelesslogistics.graph.event.FilterEvent) event.accepted = true
            for (output in node.outputs) if (output is EventPin<*>) output.callEvent(event)
            return
        }
        // disabled node types (server config) swallow their events
        if (ServerConfig.isEnabled(node)) eventReceiver(javaType.cast(event))
    }

    /**
     * Sends [event] to every linked input. The graph limits how many events run per tick and how deep they nest,
     * so a graph that loops into itself can't freeze or crash the server.
     */
    fun callEvent(event: Any) {
        if (!javaType.isInstance(event) || links.isEmpty()) return
        val graph = parent.graph
        val activity = graph.activity
        for ((linkId, pinId) in links) {
            val target = graph.findByInputId(pinId) as? EventPin<*> ?: continue
            if (!graph.enterEvent()) return
            activity?.link(linkId, target.parent.id)
            try {
                target.receiveEvent(event)
            } finally {
                graph.exitEvent()
            }
        }
    }

    override fun CompoundTag.serialize(registries: HolderLookup.Provider) = Unit

    override fun CompoundTag.deserialize(registries: HolderLookup.Provider) = Unit

    companion object {
        inline operator fun <reified T : GraphEvent> invoke(
            name: String,
            noinline eventReceiver: (T) -> Unit = {}
        ): EventPin<T> = EventPin(name, T::class, eventReceiver)
    }

}