package org.cloudea.wirelesslogistics.access

import com.mojang.authlib.GameProfile
import net.minecraft.core.BlockPos
import net.minecraft.core.Direction
import net.minecraft.server.level.ServerLevel
import net.minecraft.world.InteractionHand
import net.minecraft.world.level.GameType
import net.minecraft.world.phys.BlockHitResult
import net.minecraft.world.phys.Vec3
import net.neoforged.neoforge.common.CommonHooks
import net.neoforged.neoforge.common.util.FakePlayerFactory
import net.neoforged.neoforge.common.util.TriState
import org.cloudea.wirelesslogistics.config.ServerConfig
import java.util.UUID

/**
 * Whether the owner of a controller may use a block, as claim and protection mods (FTB Chunks, Open Parties and
 * Claims, ...) decide. Asked like the owner were there in person: a fake player with the owner's profile fires the
 * same event a real right click (or block break, see [ServerConfig.permissionCheck]) would, and if any mod cancels
 * it the link is refused. Answers are remembered for a few seconds, the events are not cheap and claims rarely change.
 */
object OwnerPermissions {
    private const val CACHE_TICKS = 100L

    private data class Key(val owner: UUID, val level: ServerLevel, val pos: BlockPos, val mode: String)
    private class Answer(val allowed: Boolean, val until: Long)

    private val answers = HashMap<Key, Answer>()

    /** True if [owner] may use the block at [pos]. Unowned controllers (placed by a machine, or before 1.1) may use anything **/
    fun allowed(level: ServerLevel, owner: GameProfile?, pos: BlockPos, face: Direction?): Boolean {
        val mode = ServerConfig.permissionCheck
        if (owner == null || mode == ServerConfig.PERMISSION_NONE) return true
        val now = level.gameTime
        val key = Key(owner.id, level, pos.immutable(), mode)
        answers[key]?.let { if (it.until > now) return it.allowed }
        if (answers.size > 4096) answers.entries.removeIf { it.value.until <= now }
        val allowed = ask(level, owner, pos, face ?: Direction.UP, mode)
        answers[key] = Answer(allowed, now + CACHE_TICKS)
        return allowed
    }

    /** Forgets every answer, e.g. after a controller changed hands **/
    fun forget() = answers.clear()

    private fun ask(level: ServerLevel, owner: GameProfile, pos: BlockPos, face: Direction, mode: String): Boolean {
        val player = FakePlayerFactory.get(level, owner)
        // where the owner would stand to click the face, some protections check the reach
        val center = Vec3.atCenterOf(pos)
        val standing = center.add(face.stepX * 1.5, face.stepY * 1.5 - 1.0, face.stepZ * 1.5)
        player.setPos(standing.x, standing.y, standing.z)
        return try {
            when (mode) {
                ServerConfig.PERMISSION_BREAK ->
                    !CommonHooks.fireBlockBreak(level, GameType.SURVIVAL, player, pos, level.getBlockState(pos)).isCanceled
                else -> {
                    val hit = BlockHitResult(center.relative(face, 0.5), face, pos, false)
                    val event = CommonHooks.onRightClickBlock(player, InteractionHand.MAIN_HAND, pos, hit)
                    !event.isCanceled && event.useBlock != TriState.FALSE
                }
            }
        } catch (e: Exception) {
            // a protection mod that can't handle fake players: don't let it break the graph, but don't allow either
            false
        }
    }
}
