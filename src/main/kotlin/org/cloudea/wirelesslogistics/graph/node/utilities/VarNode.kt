package org.cloudea.wirelesslogistics.graph.node.utilities

import net.minecraft.core.BlockPos
import net.minecraft.core.Direction
import net.minecraft.core.HolderLookup
import net.minecraft.nbt.CompoundTag
import org.cloudea.wirelesslogistics.graph.Type
import org.cloudea.wirelesslogistics.graph.node.Node
import org.cloudea.wirelesslogistics.graph.node.Selectable
import org.cloudea.wirelesslogistics.graph.pin.VarPin
import org.cloudea.wirelesslogistics.util.deserialize
import org.cloudea.wirelesslogistics.util.getEnum
import org.cloudea.wirelesslogistics.util.putEnum
import org.cloudea.wirelesslogistics.util.serialize

/**
 * A variable node is used to store a singular value, like an int, boolean, float, string, etc.
 */
class VarNode(
    var type: Type = Type.INT,
    value: Any? = null
) : Node("Variable"), Selectable {
    val output by output(VarPin("value", type, value))

    override fun CompoundTag.serialize(registries: HolderLookup.Provider) {
        putEnum("type", this@VarNode.type)
        put("value", output.serializeNBT(registries))
    }

    override fun CompoundTag.deserialize(registries: HolderLookup.Provider) {
        this@VarNode.type = getEnum("type")
        output.deserializeNBT(registries, getCompound("value"))
    }

    override fun finishSelection(block: BlockPos, face: Direction) {
        if (type == Type.BLOCK_POS)
            this.output.value = block
        else if (type == Type.BLOCK_FACE)
            this.output.value = face
    }

}