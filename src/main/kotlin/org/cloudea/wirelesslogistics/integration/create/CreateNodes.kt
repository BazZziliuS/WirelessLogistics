package org.cloudea.wirelesslogistics.integration.create

import com.simibubi.create.content.kinetics.base.KineticBlockEntity
import com.simibubi.create.foundation.blockEntity.behaviour.scrollValue.ScrollValueBehaviour
import net.minecraft.core.HolderLookup
import net.minecraft.nbt.CompoundTag
import net.neoforged.fml.ModList
import org.cloudea.wirelesslogistics.graph.Type
import org.cloudea.wirelesslogistics.graph.event.TickEvent
import org.cloudea.wirelesslogistics.graph.node.Node
import org.cloudea.wirelesslogistics.graph.pin.EventPin
import org.cloudea.wirelesslogistics.graph.pin.LinkedPin
import org.cloudea.wirelesslogistics.graph.pin.StorePin
import org.cloudea.wirelesslogistics.graph.pin.VarPin
import kotlin.math.abs

/** Create is optional: its classes are only touched through the nodes in this file **/
object CreateCompat {
    val isLoaded: Boolean by lazy { ModList.get()?.isLoaded("create") ?: false }
}

/**
 * Reads the kinetic block a Block Link points at (a shaft, a cog, a machine): its speed in RPM, and the stress of
 * its network against the capacity, in stress units, like the engineer's goggles show it.
 */
class KineticsNode : Node("Kinetics") {
    val DoAction by input(EventPin("event in", ::onEvent))
    val Block by input(StorePin("block in", 0))
    val PassEvent by output(EventPin("event out", TickEvent::class))
    val Speed by output(VarPin("speed out", Type.FLOAT, 0f))
    val Stress by output(VarPin("stress out", Type.FLOAT, 0f))
    val Capacity by output(VarPin("capacity out", Type.FLOAT, 0f))
    val Overstressed by output(VarPin("overstressed out", Type.BOOLEAN, false))

    private fun onEvent(event: TickEvent) {
        val kinetic = Block.links<LinkedPin>().firstNotNullOfOrNull { it.blockEntity() as? KineticBlockEntity }
        if (kinetic == null) {
            Speed.value = 0f
            Stress.value = 0f
            Capacity.value = 0f
            Overstressed.value = false
        } else {
            // the direction is a matter of the axis, only how fast counts
            Speed.value = abs(kinetic.speed)
            val network = if (kinetic.hasNetwork()) kinetic.orCreateNetwork else null
            Stress.value = network?.calculateStress() ?: 0f
            Capacity.value = network?.calculateCapacity() ?: 0f
            Overstressed.value = kinetic.isOverStressed
        }
        event.sender = PassEvent
        PassEvent.callEvent(event)
    }

    override fun CompoundTag.serialize(registries: HolderLookup.Provider) {
        put("doAction", DoAction.serializeNBT(registries))
        put("block", Block.serializeNBT(registries))
        put("pass", PassEvent.serializeNBT(registries))
        put("speed", Speed.serializeNBT(registries))
        put("stress", Stress.serializeNBT(registries))
        put("capacity", Capacity.serializeNBT(registries))
        put("overstressed", Overstressed.serializeNBT(registries))
    }

    override fun CompoundTag.deserialize(registries: HolderLookup.Provider) {
        DoAction.deserializeNBT(registries, getCompound("doAction"))
        Block.deserializeNBT(registries, getCompound("block"))
        PassEvent.deserializeNBT(registries, getCompound("pass"))
        Speed.deserializeNBT(registries, getCompound("speed"))
        Stress.deserializeNBT(registries, getCompound("stress"))
        Capacity.deserializeNBT(registries, getCompound("capacity"))
        Overstressed.deserializeNBT(registries, getCompound("overstressed"))
    }
}

/**
 * Sets the speed of a Rotational Speed Controller or a Creative Motor, like a player scrolling its value. Create keeps the value in its own limits, -256 to 256 RPM.
 */
class SetSpeedNode : Node("Set Speed") {
    val DoAction by input(EventPin("event in", ::onEvent))
    val Block by input(StorePin("block in", 0))
    val Speed by input(VarPin("speed in", Type.INT, 64))
    val PassEvent by output(EventPin("event out", TickEvent::class))

    private fun onEvent(event: TickEvent) {
        val speed = Speed(0)!!.coerceIn(-MAX_SPEED, MAX_SPEED)
        for (link in Block.links<LinkedPin>()) {
            // only kinetic blocks: a speed controller, a creative motor, not the filter amount of a funnel
            val tile = link.blockEntity() as? KineticBlockEntity ?: continue
            val setting = tile.getBehaviour(ScrollValueBehaviour.TYPE) ?: continue
            // setting the same value again would restart the network for nothing
            if (setting.value != speed) setting.setValue(speed)
        }
        event.sender = PassEvent
        PassEvent.callEvent(event)
    }

    override fun CompoundTag.serialize(registries: HolderLookup.Provider) {
        put("doAction", DoAction.serializeNBT(registries))
        put("block", Block.serializeNBT(registries))
        put("speed", Speed.serializeNBT(registries))
        put("pass", PassEvent.serializeNBT(registries))
    }

    override fun CompoundTag.deserialize(registries: HolderLookup.Provider) {
        DoAction.deserializeNBT(registries, getCompound("doAction"))
        Block.deserializeNBT(registries, getCompound("block"))
        Speed.deserializeNBT(registries, getCompound("speed"))
        PassEvent.deserializeNBT(registries, getCompound("pass"))
    }

    companion object {
        const val MAX_SPEED = 256
    }
}

/** Factories for [org.cloudea.wirelesslogistics.registry.ModNodes], only called when Create is installed **/
internal object CreateNodeFactories {
    fun kinetics(): Node = KineticsNode()
    fun setSpeed(): Node = SetSpeedNode()
}
