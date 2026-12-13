package org.cloudea.wirelesslogistics.graph.node.world

import net.minecraft.core.BlockPos
import net.minecraft.core.Direction
import net.minecraft.core.HolderLookup
import net.minecraft.nbt.CompoundTag
import org.cloudea.wirelesslogistics.graph.Type
import org.cloudea.wirelesslogistics.graph.node.Node
import org.cloudea.wirelesslogistics.graph.node.Selectable
import org.cloudea.wirelesslogistics.graph.pin.LinkedPin
import org.cloudea.wirelesslogistics.graph.pin.VarPin
import org.cloudea.wirelesslogistics.util.deserialize
import org.cloudea.wirelesslogistics.util.serialize

class BlockNode : Node("Block Link"), Selectable {
    val Position by input(VarPin("pos", Type.BLOCK_POS, BlockPos.ZERO))
    val Face by input(VarPin("face", Type.BLOCK_FACE, Direction.NORTH))
    val Link by output(LinkedPin("block out", Position, Face))

    val BlockName: String
        get() {
            val level = graph.tile.level ?: return "air"
            val block = level.getBlockState(Position(BlockPos.ZERO)!!)
            return block.block.name.string
        }

    override fun CompoundTag.serialize(registries: HolderLookup.Provider) {
        put("position", Position.serializeNBT(registries))
        put("face", Face.serializeNBT(registries))
        put("link", Link.serializeNBT(registries))
    }

    override fun CompoundTag.deserialize(registries: HolderLookup.Provider) {
        Position.deserializeNBT(registries, getCompound("position"))
        Face.deserializeNBT(registries, getCompound("face"))
        Link.deserializeNBT(registries, getCompound("link"))
    }

    override fun finishSelection(block: BlockPos, face: Direction) {
        Position.value = block
        Face.value = face
    }

}