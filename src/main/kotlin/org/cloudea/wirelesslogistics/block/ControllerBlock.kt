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
import net.minecraft.world.level.LevelAccessor
import net.minecraft.world.level.LevelReader
import net.minecraft.world.level.block.Blocks
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf
import net.minecraft.world.level.block.state.properties.EnumProperty
import net.minecraft.world.level.material.PushReaction
import net.minecraft.world.phys.shapes.CollisionContext
import net.minecraft.world.phys.shapes.Shapes
import net.minecraft.world.phys.shapes.VoxelShape

/** Where the screen of the controller looks **/
val FACING: DirectionProperty = BlockStateProperties.HORIZONTAL_FACING

/** False while redstone has switched the controller off (see RedstoneMode), the signal waves stop then **/
val ENABLED: net.minecraft.world.level.block.state.properties.BooleanProperty = BlockStateProperties.ENABLED

/**
 * The top or the bottom of the controller. The controller is a rack two blocks tall: the bottom holds the
 * [ControllerBlockEntity] and does everything, the top is only its shape and passes clicks down. A controller
 * placed before it was two blocks tall gets its top when there is room above it (see ControllerTicker), and
 * draws without it otherwise.
 */
val HALF: EnumProperty<DoubleBlockHalf> = BlockStateProperties.DOUBLE_BLOCK_HALF

/**
 * The logistics controller: right click opens the node editor of its [ControllerBlockEntity].
 */
class ControllerBlock : Block(
    Properties.of()
        .mapColor(MapColor.METAL)
        .sound(SoundType.METAL)
        .lightLevel { 0 }
        .strength(4f)
        .noOcclusion()
        // the top has no block entity to keep it in place
        .pushReaction(PushReaction.BLOCK)
), EntityBlock {

    init {
        registerDefaultState(stateDefinition.any().setValue(FACING, Direction.NORTH).setValue(ENABLED, true).setValue(HALF, DoubleBlockHalf.LOWER))
    }

    override fun createBlockStateDefinition(builder: StateDefinition.Builder<Block, BlockState>) {
        builder.add(FACING, ENABLED, HALF)
    }

    // the screen faces whoever places it; the top needs room
    override fun getStateForPlacement(context: BlockPlaceContext): BlockState? {
        val above = context.clickedPos.above()
        val level = context.level
        if (above.y >= level.maxBuildHeight || !level.getBlockState(above).canBeReplaced(context)) return null
        return defaultBlockState().setValue(FACING, context.horizontalDirection.opposite)
    }

    override fun getShape(state: BlockState, level: BlockGetter, pos: BlockPos, context: CollisionContext): VoxelShape =
        if (state.getValue(HALF) == DoubleBlockHalf.UPPER) TOP_SHAPE else Shapes.block()

    // the top stands on the bottom
    override fun canSurvive(state: BlockState, level: LevelReader, pos: BlockPos): Boolean {
        if (state.getValue(HALF) == DoubleBlockHalf.LOWER) return true
        val below = level.getBlockState(pos.below())
        return below.`is`(this) && below.getValue(HALF) == DoubleBlockHalf.LOWER
    }

    /**
     * The top goes when the bottom goes. The bottom stays when the top goes: a controller that never had its top
     * (placed before it was two blocks tall) must not break when something is placed above it.
     */
    override fun updateShape(state: BlockState, direction: Direction, neighbor: BlockState, level: LevelAccessor, pos: BlockPos, neighborPos: BlockPos): BlockState {
        if (state.getValue(HALF) == DoubleBlockHalf.UPPER && direction == Direction.DOWN && !canSurvive(state, level, pos))
            return Blocks.AIR.defaultBlockState()
        // the top shows the same facing and running state as the bottom
        if (state.getValue(HALF) == DoubleBlockHalf.UPPER && direction == Direction.DOWN && neighbor.`is`(this))
            return state.setValue(FACING, neighbor.getValue(FACING)).setValue(ENABLED, neighbor.getValue(ENABLED))
        return super.updateShape(state, direction, neighbor, level, pos, neighborPos)
    }

    /** Breaking the top breaks the whole controller: the bottom drops it, with its graph (the top drops nothing) **/
    override fun playerWillDestroy(level: Level, pos: BlockPos, state: BlockState, player: Player): BlockState {
        if (!level.isClientSide && state.getValue(HALF) == DoubleBlockHalf.UPPER) {
            val below = pos.below()
            val bottom = level.getBlockState(below)
            if (bottom.`is`(this) && bottom.getValue(HALF) == DoubleBlockHalf.LOWER) {
                if (player.isCreative) {
                    level.setBlock(below, Blocks.AIR.defaultBlockState(), UPDATE_ALL or UPDATE_SUPPRESS_DROPS)
                    level.levelEvent(player, 2001, below, getId(bottom))
                } else {
                    level.destroyBlock(below, true, player)
                }
            }
        }
        return super.playerWillDestroy(level, pos, state, player)
    }

    override fun rotate(state: BlockState, rotation: Rotation): BlockState =
        state.setValue(FACING, rotation.rotate(state.getValue(FACING)))

    override fun mirror(state: BlockState, mirror: Mirror): BlockState =
        state.rotate(mirror.getRotation(state.getValue(FACING)))

    override fun newBlockEntity(pos: BlockPos, state: BlockState): BlockEntity? =
        if (state.getValue(HALF) == DoubleBlockHalf.LOWER) ControllerBlockEntity(pos, state) else null

    @Suppress("UNCHECKED_CAST")
    override fun <T : BlockEntity> getTicker(
        world: Level,
        state: BlockState,
        type: BlockEntityType<T>
    ): BlockEntityTicker<T>? {
        if (world.isClientSide || type != ModBlockEntities.CONTROLLER.get() || state.getValue(HALF) != DoubleBlockHalf.LOWER) return null
        return ControllerTicker as BlockEntityTicker<T>
    }

    // a redstone signal may switch the controller off: the ticker looks again on its next tick
    override fun neighborChanged(state: BlockState, level: Level, pos: BlockPos, neighborBlock: Block, neighborPos: BlockPos, movedByPiston: Boolean) {
        super.neighborChanged(state, level, pos, neighborBlock, neighborPos, movedByPiston)
        (level.getBlockEntity(bottom(state, pos)) as? ControllerBlockEntity)?.signalChanged()
    }

    // redstone output nodes make the controller a signal source
    override fun isSignalSource(state: BlockState): Boolean = true

    override fun getSignal(state: BlockState, level: BlockGetter, pos: BlockPos, direction: Direction): Int =
        (level.getBlockEntity(pos) as? ControllerBlockEntity)?.redstoneOutput ?: 0

    /** The model is GeckoLib's, drawn by the block entity renderer: it unfolds when placed and works **/
    override fun getRenderShape(state: BlockState): RenderShape {
        return RenderShape.ENTITYBLOCK_ANIMATED
    }

    override fun setPlacedBy(level: Level, pos: BlockPos, state: BlockState, placer: LivingEntity?, stack: ItemStack) {
        super.setPlacedBy(level, pos, state, placer, stack)
        level.setBlock(pos.above(), state.setValue(HALF, DoubleBlockHalf.UPPER), UPDATE_ALL)
        // the player who placed it sees it unfold (see ControllerBlockEntity.registerControllers)
        if (level.isClientSide) (level.getBlockEntity(pos) as? ControllerBlockEntity)?.placedAt = level.gameTime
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
        val tile = world.getBlockEntity(bottom(state, pos))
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

    private companion object {
        /** The top: the body, the cap and the emitter, a little narrower than the block **/
        val TOP_SHAPE: VoxelShape = box(1.0, 0.0, 1.0, 15.0, 16.0, 15.0)

        /** Where the block entity is: the bottom of the controller **/
        fun bottom(state: BlockState, pos: BlockPos): BlockPos =
            if (state.getValue(HALF) == DoubleBlockHalf.UPPER) pos.below() else pos
    }
}
