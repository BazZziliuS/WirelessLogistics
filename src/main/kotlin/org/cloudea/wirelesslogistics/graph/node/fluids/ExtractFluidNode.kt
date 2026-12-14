package org.cloudea.wirelesslogistics.graph.node.fluids

import net.minecraft.core.HolderLookup
import net.minecraft.nbt.CompoundTag
import org.cloudea.wirelesslogistics.graph.Type
import org.cloudea.wirelesslogistics.graph.event.FilterEvent
import org.cloudea.wirelesslogistics.graph.event.TickEvent
import org.cloudea.wirelesslogistics.graph.node.Node
import org.cloudea.wirelesslogistics.graph.pin.CapabilityPin
import org.cloudea.wirelesslogistics.graph.pin.EventPin
import org.cloudea.wirelesslogistics.graph.pin.StorePin
import org.cloudea.wirelesslogistics.graph.pin.VarPin
import org.cloudea.wirelesslogistics.util.deserialize
import org.cloudea.wirelesslogistics.util.serialize

/** Drains fluid (mB per event) from the linked blocks into the linked "Insert Fluid" nodes, through a Filter if one is linked **/
class ExtractFluidNode : Node("Extract Fluid") {
    val DoAction by input(EventPin("event in", ::onEvent))
    val InputBlock by input(StorePin("block in", 0))
    val Rate by input(VarPin("rate in", Type.INT, 1000))
    val PassEvent by output(EventPin("event out", TickEvent::class))
    val Filter by output(EventPin("filter out", FilterEvent::class))
    val Output by output(StorePin("out", 0))

    private fun onEvent(event: TickEvent) {
        val rate = Rate(1000)!!
        var moved = 0
        Output.links<StorePin>().forEach { tank ->
            InputBlock.links<CapabilityPin>().forEach {
                moved += if (Filter.isLinked()) it.extractFluidToFiltered(Filter, tank, rate) else it.extractFluidTo(tank, rate)
            }
        }
        graph.activity?.moved(id, moved)
        event.sender = PassEvent
        PassEvent.callEvent(event)
    }

    override fun CompoundTag.serialize(registries: HolderLookup.Provider) {
        put("doAction", DoAction.serializeNBT(registries))
        put("inputBlock", InputBlock.serializeNBT(registries))
        put("rate", Rate.serializeNBT(registries))
        put("pass", PassEvent.serializeNBT(registries))
        put("filter", Filter.serializeNBT(registries))
        put("out", Output.serializeNBT(registries))
    }

    override fun CompoundTag.deserialize(registries: HolderLookup.Provider) {
        DoAction.deserializeNBT(registries, getCompound("doAction"))
        InputBlock.deserializeNBT(registries, getCompound("inputBlock"))
        Rate.deserializeNBT(registries, getCompound("rate"))
        PassEvent.deserializeNBT(registries, getCompound("pass"))
        // graphs saved before the filter had none
        if (contains("filter")) Filter.deserializeNBT(registries, getCompound("filter"))
        Output.deserializeNBT(registries, getCompound("out"))
    }
}
