package org.cloudea.wirelesslogistics.graph.node.power

import net.minecraft.core.HolderLookup
import net.minecraft.nbt.CompoundTag
import org.cloudea.wirelesslogistics.graph.node.Node
import org.cloudea.wirelesslogistics.util.deserialize
import org.cloudea.wirelesslogistics.util.serialize

class BufferPowerNode : Node("Extract Power") {

    override fun CompoundTag.serialize(registries: HolderLookup.Provider) {

    }

    override fun CompoundTag.deserialize(registries: HolderLookup.Provider) {
    }
}