package org.cloudea.wirelesslogistics.block

import net.minecraft.core.BlockPos
import net.minecraft.core.Direction
import net.minecraft.world.InteractionResult
import net.minecraft.world.entity.LivingEntity
import net.minecraft.world.entity.player.Player
import net.minecraft.world.item.ItemStack
import net.minecraft.world.level.BlockGetter
import net.minecraft.world.level.Level
import net.minecraft.world.level.block.Block
import net.minecraft.world.level.block.EntityBlock
import net.minecraft.world.level.block.RenderShape
import net.minecraft.world.level.block.SoundType
import net.minecraft.world.level.block.entity.BlockEntity
import net.minecraft.world.level.block.entity.BlockEntityTicker
import net.minecraft.world.level.block.entity.BlockEntityType
import net.minecraft.world.level.block.state.BlockState
import net.minecraft.world.level.material.MapColor
import net.minecraft.world.phys.BlockHitResult
import net.neoforged.neoforge.common.util.FakePlayer
import org.cloudea.wirelesslogistics.block.entity.ControllerBlockEntity
import org.cloudea.wirelesslogistics.block.entity.ControllerTicker
import org.cloudea.wirelesslogistics.client.ClientHooks
import org.cloudea.wirelesslogistics.registry.ModBlockEntities
import net.minecraft.world.level.block.state.properties.DirectionProperty
import net.minecraft.world.level.block.state.properties.BlockStateProperties
import net.minecraft.world.level.block.state.StateDefinition
import net.minecraft.world.level.block.Rotation
import net.minecraft.world.level.block.Mirror
import net.minecraft.world.item.context.BlockPlaceContext

/**
 * The logistics controller: right click opens the node editor of its [ControllerBlockEntity].
 */
/** Where the screen of the controller looks **/
val FACING: DirectionProperty = BlockStateProperties.HORIZONTAL_FACING

/** False while redstone has switched the controller off (see RedstoneMode), the signal waves stop then **/
val ENABLED: net.minecraft.world.level.block.state.properties.BooleanProperty = BlockStateProperties.ENABLED

class ControllerBlock : Block(
    Properties.of()
        .mapColor(MapColor.METAL)
        .sound(SoundType.METAL)
        .lightLevel { 0 }
        .strength(4f)
        .noOcclusion()
), EntityBlock {

    init {
        registerDefaultState(stateDefinition.any().setValue(FACING, Direction.NORTH).setValue(ENABLED, true))
    }

    override fun createBlockStateDefinition(builder: StateDefinition.Builder<Block, BlockState>) {
        builder.add(FACING, ENABLED)
    }

    // the screen faces whoever places it
    override fun getStateForPlacement(context: BlockPlaceContext): BlockState =
        defaultBlockState().setValue(FACING, context.horizontalDirection.opposite)

    override fun rotate(state: BlockState, rotation: Rotation): BlockState =
        state.setValue(FACING, rotation.rotate(state.getValue(FACING)))

    override fun mirror(state: BlockState, mirror: Mirror): BlockState =
        state.rotate(mirror.getRotation(state.getValue(FACING)))

    override fun newBlockEntity(pos: BlockPos, state: BlockState): BlockEntity =
        ControllerBlockEntity(pos, state)

    @Suppress("UNCHECKED_CAST")
    override fun <T : BlockEntity> getTicker(
        world: Level,
        state: BlockState,
        type: BlockEntityType<T>
    ): BlockEntityTicker<T>? {
        if (world.isClientSide || type != ModBlockEntities.CONTROLLER.get()) return null
        return ControllerTicker as BlockEntityTicker<T>
    }

    // a redstone signal may switch the controller off: the ticker looks again on its next tick
    override fun neighborChanged(state: BlockState, level: Level, pos: BlockPos, neighborBlock: Block, neighborPos: BlockPos, movedByPiston: Boolean) {
        super.neighborChanged(state, level, pos, neighborBlock, neighborPos, movedByPiston)
        (level.getBlockEntity(pos) as? ControllerBlockEntity)?.signalChanged()
    }

    // redstone output nodes make the controller a signal source
    override fun isSignalSource(state: BlockState): Boolean = true

    override fun getSignal(state: BlockState, level: BlockGetter, pos: BlockPos, direction: Direction): Int =
        (level.getBlockEntity(pos) as? ControllerBlockEntity)?.redstoneOutput ?: 0

    override fun getRenderShape(state: BlockState): RenderShape {
        return RenderShape.MODEL
    }

    override fun setPlacedBy(level: Level, pos: BlockPos, state: BlockState, placer: LivingEntity?, stack: ItemStack) {
        super.setPlacedBy(level, pos, state, placer, stack)
        // the graph on the item keeps no owner: whoever places it owns it
        if (!level.isClientSide && placer is Player && placer !is FakePlayer) {
            (level.getBlockEntity(pos) as? ControllerBlockEntity)?.owner = placer.gameProfile
        }
    }

    override fun useWithoutItem(
        state: BlockState,
        world: Level,
        pos: BlockPos,
        player: Player,
        result: BlockHitResult
    ): InteractionResult {
        if (!world.isClientSide) return InteractionResult.SUCCESS // on server side, don't do anything
        val tile = world.getBlockEntity(pos)
        if (tile is ControllerBlockEntity) {
            // sneaking: only show what it is linked to, without opening the editor
            // Ctrl: pick blocks in the world for new Block Links, without the editor
            when {
                ClientHooks.ctrlDown() -> ClientHooks.startLinking(tile)
                player.isShiftKeyDown -> ClientHooks.showLinks(tile)
                else -> ClientHooks.openControllerScreen(tile)
            }
        }
        return InteractionResult.SUCCESS
    }
}
