package justfatlard.minecart_mania.cart;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.entity.vehicle.minecart.AbstractMinecart;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * A cart bounces off slime, and anything else the game makes bouncy.
 *
 * <p>Vanilla throws any entity back up off a slime block it comes down on, something not alive
 * at four fifths of the speed it fell at, but a cart off its rails lost the bounce the next tick,
 * halved for touching the ground and held to the world's minecart speed, and a cart in flight
 * off a jump took the touch for its landing. A cart rising off the ground is bouncing, not down
 * ({@link #rising}), and flies on. Side-on vanilla bounces nothing that is not alive; here a cart
 * that runs into a bouncy block, in the air, rolling free, or at the end of a line of track laid
 * up to one, is thrown back off it at the same share of its speed ({@link #offWalls}).
 */
public final class SlimeBounce {
	private SlimeBounce() {}

	/** How much of a block's bounce a cart keeps: vanilla's share for anything not alive. */
	private static final double CART_SHARE = 0.8;
	/** Blocks a tick upward a cart on the ground must be making to be bouncing off it, not resting on it. */
	private static final double LEAST_RISE = 0.1;
	/** Blocks a tick into a block below which a cart touching it rests against it. */
	private static final double LEAST_HIT = 0.02;
	/** How far past the cart's side a block it ran into is looked for. */
	private static final double REACH = 0.05;

	private record Hit(BlockPos pos, BlockState state, double share) {}

	/** On the ground and going up off it: thrown up by the block under it this tick or the last. */
	public static boolean rising(AbstractMinecart cart) {
		return cart.onGround() && cart.getDeltaMovement().y > LEAST_RISE;
	}

	/**
	 * After a move made at {@code before}, blocks a tick: thrown back off any bouncy block the cart
	 * ran into side-on, and a squelch for that or for coming down on one. Whether it bounced side-on.
	 */
	public static boolean afterMove(AbstractMinecart cart, Vec3 before) {
		if (!(cart.level() instanceof ServerLevel level)) return false;
		if (before.y < -LEAST_RISE && cart.verticalCollisionBelow && cart.getDeltaMovement().y > 0) {
			BlockPos under = cart.getBlockPosBelowThatAffectsMyMovement();
			squelch(level, under, level.getBlockState(under), -before.y);
		}
		return offWalls(cart, level, before);
	}

	private static boolean offWalls(AbstractMinecart cart, ServerLevel level, Vec3 before) {
		if (!cart.horizontalCollision) return false;
		Hit x = struck(level, cart, Direction.Axis.X, before.x);
		Hit z = struck(level, cart, Direction.Axis.Z, before.z);
		if (x == null && z == null) return false;
		Vec3 after = cart.getDeltaMovement();
		cart.setDeltaMovement(x == null ? after.x : -before.x * x.share, after.y, z == null ? after.z : -before.z * z.share);
		Hit loudest = x == null ? z : z == null || Math.abs(before.x) >= Math.abs(before.z) ? x : z;
		squelch(level, loudest.pos, loudest.state, before.horizontalDistance());
		return true;
	}

	/** The bounciest block the cart's side is up against, going {@code speed} along {@code axis}; null where none. */
	private static @Nullable Hit struck(ServerLevel level, AbstractMinecart cart, Direction.Axis axis, double speed) {
		if (Math.abs(speed) < LEAST_HIT) return null;
		// Lifted off the floor it rides on and in from the sides, so only what is ahead counts
		AABB box = cart.getBoundingBox().deflate(0.01);
		AABB probe = axis == Direction.Axis.X
			? speed > 0 ? new AABB(box.maxX, box.minY, box.minZ, box.maxX + REACH, box.maxY, box.maxZ)
				: new AABB(box.minX - REACH, box.minY, box.minZ, box.minX, box.maxY, box.maxZ)
			: speed > 0 ? new AABB(box.minX, box.minY, box.maxZ, box.maxX, box.maxY, box.maxZ + REACH)
				: new AABB(box.minX, box.minY, box.minZ - REACH, box.maxX, box.maxY, box.minZ);
		Hit best = null;
		for (BlockPos at : BlockPos.betweenClosed(BlockPos.containing(probe.minX, probe.minY, probe.minZ), BlockPos.containing(probe.maxX, probe.maxY, probe.maxZ))) {
			BlockState state = level.getBlockState(at);
			double share = state.getBlock().getBounceRestitution() * CART_SHARE;
			if (share <= 0 || state.is(BlockTags.SUPPRESSES_BOUNCE) || best != null && share <= best.share) continue;
			BlockPos pos = at.immutable();
			for (AABB part : state.getCollisionShape(level, pos).toAabbs()) {
				if (part.move(pos).intersects(probe)) {
					best = new Hit(pos, state, share);
					break;
				}
			}
		}
		return best;
	}

	private static void squelch(ServerLevel level, BlockPos pos, BlockState state, double speed) {
		if (state.getBlock().getBounceRestitution() <= 0) return;
		state.getSounds(level).fallSound().ifPresent(sound -> level.playSound(null, pos, sound.value(), SoundSource.BLOCKS, (float) Math.min(1.0, 0.3 + speed), 1.0F));
	}
}
