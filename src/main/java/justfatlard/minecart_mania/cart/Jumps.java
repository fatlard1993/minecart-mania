package justfatlard.minecart_mania.cart;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import justfatlard.minecart_mania.rail.Rails;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerEntityEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.MoverType;
import net.minecraft.world.entity.vehicle.minecart.AbstractMinecart;
import net.minecraft.world.level.block.BaseRailBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.RailShape;
import net.minecraft.world.phys.Vec3;

/**
 * A cart driven fast up a powered slope that ends in the air jumps.
 *
 * <p>The new movement already sends a cart off the top of a slope with nothing beyond it moving
 * up the slope, but the moment it is off the rails it is held to the world's minecart speed, a
 * vanilla eight metres a second, across the ground and not up: a gold-rail cart lost three
 * quarters of its pace sideways while keeping all of it upward, popped nearly straight up and
 * came down on the ramp it left. Here a cart leaving the top of a lit powered slope at speed is
 * let go along the slope at the speed it had, and flies on under gravity and the air's drag,
 * held to no speed, until it comes down: onto rail, which it rides on from there, or onto
 * anything else, where it rolls free as any cart off its rails does.
 *
 * <p>Not a jump: a slope whose top meets ground, since a climb onto a ledge rolls onto the
 * ledge; a slope that goes on into more track, which is never off the rails; a slow cart; an
 * unlit or unpowered slope; a cart on wall or ceiling track, which its own ride keeps hold of;
 * a chained cart, whose chain holds it to its train; and a furnace cart, whose throttle caps
 * its motion up as well as along.
 */
public final class Jumps {
	private Jumps() {}

	/** Blocks a tick, across the ground, a cart must be making to jump: five metres a second. */
	private static final double LEAST = 0.25;

	/** The tick each cart in the air was last flown. */
	private static final Map<UUID, Long> FLIGHTS = new ConcurrentHashMap<>();

	public static void register() {
		ServerEntityEvents.ENTITY_UNLOAD.register((entity, level) -> FLIGHTS.remove(entity.getUUID()));
	}

	public static void clear() {
		FLIGHTS.clear();
	}

	public static boolean isFlying(AbstractMinecart cart) {
		Long last = FLIGHTS.get(cart.getUUID());
		return last != null && cart.level().getGameTime() - last <= 1;
	}

	/**
	 * A cart off its rails this tick: launched off a slope, or flown on through the air. False
	 * where it is neither, and vanilla's own handling of a cart off its rails goes ahead.
	 */
	public static boolean fly(AbstractMinecart cart, ServerLevel level, float drag) {
		long now = level.getGameTime();
		Long last = FLIGHTS.get(cart.getUUID());
		if (last != null && last == now) return true;
		boolean launched = false;
		if (!isFlying(cart)) {
			FLIGHTS.remove(cart.getUUID());
			if (!launch(cart, level)) return false;
			launched = true;
		} else if (cart.onGround()) {
			// Down off the rails: a cart that lands on rail is back on them before it gets here
			FLIGHTS.remove(cart.getUUID());
			return false;
		}
		FLIGHTS.put(cart.getUUID(), now);
		cart.move(MoverType.SELF, cart.getDeltaMovement());
		if (!cart.onGround() || launched) cart.setDeltaMovement(cart.getDeltaMovement().scale(drag));
		return true;
	}

	/**
	 * Whether the cart has just run off the top of a lit powered slope into the air, fast; if so
	 * it is set going along the slope. One run off the top of any slope onto ground is put on the
	 * level instead, so it rolls onto the ledge rather than being popped up off it by the climb's
	 * own motion.
	 */
	private static boolean launch(AbstractMinecart cart, ServerLevel level) {
		if (SurfaceRide.isRiding(cart)) return false;
		Vec3 motion = cart.getDeltaMovement();
		Vec3 across = motion.horizontal();
		double speed = across.length();
		if (speed < 1.0E-4) return false;
		Direction heading = Direction.getApproximateNearest(across.x, 0, across.z);
		BlockPos back = BlockPos.containing(cart.position().subtract(across.normalize().scale(0.5)));
		for (BlockPos pos : new BlockPos[] {back, back.below()}) {
			BlockState state = level.getBlockState(pos);
			if (!(state.getBlock() instanceof BaseRailBlock rail)) continue;
			RailShape shape = state.getValue(rail.getShapeProperty());
			if (Headings.riseOf(shape) != heading) return false;
			BlockPos beyond = pos.relative(heading);
			if (level.getBlockState(beyond).isFaceSturdy(level, beyond, Direction.UP)) {
				// Ground beyond the top is a ledge the cart rolls onto, not an edge to leave
				if (motion.y > 0) cart.setDeltaMovement(across.x, 0, across.z);
				return false;
			}
			if (BaseRailBlock.isRail(level.getBlockState(beyond)) || BaseRailBlock.isRail(level.getBlockState(beyond.above()))) return false;
			if (speed < LEAST || !ChainLinks.linksOf(cart).isEmpty()) return false;
			// A furnace cart's throttle caps its whole motion, up and all, every tick
			if (cart instanceof net.minecraft.world.entity.vehicle.minecart.MinecartFurnace) return false;
			if (!Rails.isPowered(state) || !state.getValue(BlockStateProperties.POWERED)) return false;
			cart.setDeltaMovement(new Vec3(heading.getStepX() * speed, speed, heading.getStepZ() * speed));
			return true;
		}
		return false;
	}
}
