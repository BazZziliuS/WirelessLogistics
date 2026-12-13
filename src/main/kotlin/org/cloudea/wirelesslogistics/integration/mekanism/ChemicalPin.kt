package org.cloudea.wirelesslogistics.integration.mekanism

import mekanism.api.Action
import mekanism.api.chemical.ChemicalStack
import mekanism.api.chemical.IChemicalHandler
import net.minecraft.core.HolderLookup
import net.minecraft.nbt.CompoundTag
import org.cloudea.wirelesslogistics.graph.pin.Pin
import org.cloudea.wirelesslogistics.graph.pin.StatefulPin
import org.cloudea.wirelesslogistics.util.deserialize
import org.cloudea.wirelesslogistics.util.serialize

/** A chemical buffer of one tank. Chemical pins only link to chemical pins. **/
class ChemicalPin(name: String = "chemical", private val capacity: Long = 0) : Pin(name), IChemicalHandler, StatefulPin {
    private var stored: ChemicalStack = ChemicalStack.EMPTY

    val contents: ChemicalStack get() = stored

    override fun validate(other: Pin): Boolean = other is ChemicalPin

    override fun CompoundTag.serialize(registries: HolderLookup.Provider) {
        if (!stored.isEmpty) put("chemical", stored.saveOptional(registries))
    }

    override fun CompoundTag.deserialize(registries: HolderLookup.Provider) {
        stored = if (contains("chemical")) ChemicalStack.parseOptional(registries, getCompound("chemical")) else ChemicalStack.EMPTY
    }

    override fun copyStateFrom(other: StatefulPin, registries: HolderLookup.Provider) {
        if (other is ChemicalPin) stored = other.stored.copy()
    }

    override fun clearState(registries: HolderLookup.Provider) {
        stored = ChemicalStack.EMPTY
    }

    override fun getChemicalTanks(): Int = if (capacity > 0) 1 else 0

    override fun getChemicalInTank(tank: Int): ChemicalStack = stored

    override fun setChemicalInTank(tank: Int, stack: ChemicalStack) {
        stored = stack.copy()
    }

    override fun getChemicalTankCapacity(tank: Int): Long = capacity

    override fun isValid(tank: Int, stack: ChemicalStack): Boolean = capacity > 0

    override fun insertChemical(tank: Int, stack: ChemicalStack, action: Action): ChemicalStack {
        if (capacity <= 0 || stack.isEmpty) return stack
        if (!stored.isEmpty && !ChemicalStack.isSameChemical(stored, stack)) return stack
        val accepted = minOf(capacity - stored.amount, stack.amount)
        if (accepted <= 0) return stack
        if (action.execute()) {
            if (stored.isEmpty) stored = stack.copyWithAmount(accepted) else stored.grow(accepted)
        }
        return if (accepted == stack.amount) ChemicalStack.EMPTY else stack.copyWithAmount(stack.amount - accepted)
    }

    override fun extractChemical(tank: Int, amount: Long, action: Action): ChemicalStack {
        if (stored.isEmpty || amount <= 0) return ChemicalStack.EMPTY
        val taken = minOf(amount, stored.amount)
        val result = stored.copyWithAmount(taken)
        if (action.execute()) {
            stored.shrink(taken)
            if (stored.isEmpty) stored = ChemicalStack.EMPTY
        }
        return result
    }
}
