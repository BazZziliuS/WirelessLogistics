package org.cloudea.wirelesslogistics.graph.node

import net.minecraft.core.BlockPos
import net.minecraft.core.Direction

interface Selectable {
    fun startSelection() {

    }

    fun finishSelection(block: BlockPos, face: Direction)
}