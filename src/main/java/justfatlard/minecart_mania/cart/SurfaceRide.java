package justfatlard.minecart_mania.cart;

import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import justfatlard.minecart_mania.rail.CurvedPoweredRailBlock;
import justfatlard.minecart_mania.rail.MountedRailBlock;
import justfatlard.minecart_mania.rail.MountedRails;
import justfatlard.minecart_mania.rail.Rails;
import justfatlard.minecart_mania.rail.TrackPath;
import justfatlard.pandorical.api.PandoricalApi;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerEntityEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.MoverType;
import net.minecraft.world.entity.vehicle.minecart.AbstractMinecart;
import net.minecraft.world.entity.vehicle.minecart.MinecartFurnace;
import net.minecraft.world.entity.vehicle.minecart.NewMinecartBehavior;
import net.minecraft.world.level.block.BaseRailBlock;
import net.minecraft.world.level.block.PoweredRailBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix3f;
import org.joml.Quaternionf;
import org.joml.Vector3f;
import org.jspecify.annotations.Nullable;

/**
 * Carts on wall and ceiling track.
 *
 * <p>Vanilla's movement only rolls along a floor: it budgets a tick's travel in horizontal
 * distance and works out height from the slope. Up a wall there is no horizontal distance and
 * under a ceiling there is no falling onto the rail, so on mounted track the cart is driven here
 * instead: as a speed along the block's path, with gravity pulling along the path, so a climb
 * slows it and a drop speeds it, and level track on a wall or a ceiling neither. The speed is
 * spent on the way the cart's middle goes, so it takes a bend at the pace it came in at. A cart never
 * falls off mounted track: under a ceiling it holds on at any speed, and one that stalls on a
 * climb rolls back down.
 *
 * <p>A cart is taken on when vanilla finds no floor rail under it and there is mounted track
 * where it is, which is how a cart rolling off a floor rail onto the bend up a wall comes in.
 * It is handed back on reaching a floor rail, moving along it. Where the track wraps over the
 * edge of a block, the top of a climb onto a floor rail on top of the wall, the cart turns over
 * the edge and runs on level; one running off a floor rail there is taken over and down. At the
 * end of a line it stops, as at buffers, unless it is going fast enough to fly off it: see
 * {@link Jumps}.
 *
 * <p>Whatever else changes the cart's motion in its tick (the handbrake, a chain, a furnace) has
 * done so before this runs; the part of that motion along the track is the cart's speed.
 */
public final class SurfaceRide {
	private SurfaceRide() {}

	/**
	 * Where along which block's path a cart is, and for a furnace cart which way along the path
	 * it pushes: 1 toward the path's far end, -1 back toward its start.
	 */
	private record Ride(BlockPos block, double t, int push) {}

	private static final Map<UUID, Ride> RIDES = new ConcurrentHashMap<>();

	/** How far a cart's middle stands off the track, the same as vanilla's cart above a floor rail. */
	private static final double STANDOFF = 0.45;
	/** Half the cart's height: its position is its bottom, its middle is this far above. */
	private static final double HALF_HEIGHT = 0.35;
	/** How near a cart's middle must be to mounted track for the track to take it on. */
	private static final double CATCH = 0.3;
	/** Points along a tick's flight looked at for track to land on: a fast cart crosses a block in a tick. */
	private static final int LANDING_SAMPLES = 4;
	/** How much of its speed a cart in the air must have along a line of mounted track to land on it. */
	private static final double ALONG_TO_LAND = 0.7;
	/** A powered rail's push per tick, vanilla's. */
	private static final double BOOST = 0.06;
	/** Below this a braking powered rail holds a cart still, enough to hold it against gravity on a climb. */
	private static final double HOLD = 0.06;
	private static final Vec3 UP = new Vec3(0, 1, 0);

	public static boolean isRiding(AbstractMinecart cart) {
		return RIDES.containsKey(cart.getUUID());
	}

	/**
	 * Which way along the track a furnace cart pushes. Once on the track, the way it was already
	 * pushing: its floor push is the way it pushed when it got on, and along a loop's ceiling,
	 * which runs back over the way in, that points against the train, so read afresh each tick
	 * it turned the push round there and the cart came off the far wall pushing back into the
	 * loop. Just taken on, its floor push where that points along the track at all; up a wall
	 * it points across the floor, which is no way, so then the way it is going, or uphill from
	 * a standstill: at rest on a climb it has already picked up a tick of gravity, and taking
	 * that for the way it was going drove it down the wall.
	 */
	private static int pushSense(MinecartFurnace furnace, Vec3 tangent, int had) {
		if (had != 0) return had;
		double along = furnace.push.dot(tangent);
		if (Math.abs(along) > 0.3) return along > 0 ? 1 : -1;
		double moving = furnace.getDeltaMovement().dot(tangent);
		if (Math.abs(moving) > furnace.getGravity() + 0.01) return moving < 0 ? -1 : 1;
		return tangent.y < 0 ? -1 : 1;
	}

	/** Which way a furnace cart on mounted track pushes, along the track; null off it. */
	public static @Nullable Vec3 pushAlong(AbstractMinecart cart) {
		Ride ride = RIDES.get(cart.getUUID());
		if (ride == null || ride.push() == 0) return null;
		TrackPath path = pathAt(cart, ride);
		return path == null ? null : path.tangent(ride.t()).scale(ride.push());
	}

	/** The way the track runs under a cart on mounted track, toward its path's far end; null off it. */
	public static @Nullable Vec3 tangentOf(AbstractMinecart cart) {
		Ride ride = RIDES.get(cart.getUUID());
		TrackPath path = ride == null ? null : pathAt(cart, ride);
		return path == null ? null : path.tangent(ride.t());
	}

	/** The block of mounted track a cart is riding; null off it. */
	public static @Nullable BlockPos blockOf(AbstractMinecart cart) {
		Ride ride = RIDES.get(cart.getUUID());
		return ride == null ? null : ride.block();
	}

	/** Which way the top of a cart on mounted track faces; null off it. */
	public static @Nullable Vec3 upOf(AbstractMinecart cart) {
		Ride ride = RIDES.get(cart.getUUID());
		TrackPath path = ride == null ? null : pathAt(cart, ride);
		return path == null ? null : path.up(ride.t());
	}

	private static @Nullable TrackPath pathAt(AbstractMinecart cart, Ride ride) {
		BlockState state = cart.level().getBlockState(ride.block());
		if (!(state.getBlock() instanceof MountedRailBlock mounted)) return null;
		return mounted.path(state).offset(ride.block());
	}

	/** The furnace's Turn around: on mounted track the push it keeps turns too. */
	public static void turnAround(AbstractMinecart cart) {
		RIDES.computeIfPresent(cart.getUUID(), (id, ride) -> new Ride(ride.block(), ride.t(), -ride.push()));
	}

	/** Where a cart set down on this block of mounted track stands: halfway along it. */
	public static Vec3 restingSpot(BlockState state, BlockPos pos) {
		TrackPath path = ((MountedRailBlock) state.getBlock()).path(state).offset(pos);
		return middleAt(path, 0.5).subtract(0, HALF_HEIGHT, 0);
	}

	/**
	 * The cart vanilla is moving along floor rail this tick, and how much of the tick's travel it
	 * had left after its last step. A cart that rolls off a floor rail onto mounted track is
	 * taken on partway through vanilla's own move, and spends only what that move left it: given
	 * its whole speed again, a cart going into a bend went a good part of the tick twice and leapt
	 * ahead of the cart chained behind it.
	 */
	private static @Nullable AbstractMinecart stepping;
	private static double steppingLeft;

	/** Vanilla has just moved a cart a step along floor rail, with this much of the tick's travel left. */
	public static void stepped(AbstractMinecart cart, double left) {
		stepping = cart;
		steppingLeft = left;
	}

	/** Vanilla's move along floor rail is over, or starting afresh. */
	public static void doneStepping() {
		stepping = null;
	}

	/** Drive a cart already on mounted track for this tick; false if it is not on any. */
	public static boolean continueRide(AbstractMinecart cart, ServerLevel level) {
		Ride ride = RIDES.get(cart.getUUID());
		if (ride == null) return false;
		if (!MountedRails.isMounted(level.getBlockState(ride.block()))) {
			RIDES.remove(cart.getUUID());
			return false;
		}
		drive(cart, level, ride, Double.POSITIVE_INFINITY);
		return true;
	}

	/** Take a cart vanilla has found off its rails onto mounted track, if there is some where it is. */
	public static boolean catchCart(AbstractMinecart cart, ServerLevel level) {
		if (continueRide(cart, level)) return true;
		Ride ride = locate(cart, level);
		if (ride == null) ride = overTheEdge(cart, level);
		if (ride == null) return false;
		drive(cart, level, ride, stepping == cart ? Math.max(0.0, steppingLeft) : Double.POSITIVE_INFINITY);
		return true;
	}

	/**
	 * A cart that has just run off the end of a floor rail where the track wraps over the edge of
	 * the block, down its side: it is put at the top of the mounted track there, its speed turned
	 * to run down it. Found from where it was a tick ago, since a fast cart is well past the edge.
	 */
	private static @Nullable Ride overTheEdge(AbstractMinecart cart, ServerLevel level) {
		Vec3 moving = cart.getDeltaMovement();
		if (moving.horizontalDistanceSqr() < 1.0E-6) return null;
		BlockPos was = BlockPos.containing(cart.position().subtract(moving));
		for (BlockPos pos : new BlockPos[] {was, was.below()}) {
			BlockState state = level.getBlockState(pos);
			if (!(state.getBlock() instanceof BaseRailBlock)) continue;
			for (TrackPath.End end : MountedRails.ends(state, pos)) {
				if (moving.dot(end.out()) <= 0) continue;
				BlockPos next = MountedRails.joinedAt(level, pos, end);
				BlockState nextState = next == null ? null : level.getBlockState(next);
				if (nextState == null || !(nextState.getBlock() instanceof MountedRailBlock mounted)) continue;
				TrackPath path = mounted.path(nextState).offset(next);
				List<TrackPath.End> ends = path.ends();
				int at = ends.getFirst().wrapsOver(end) ? 0 : ends.getLast().wrapsOver(end) ? 1 : -1;
				if (at < 0) continue;
				Vec3 inward = ends.get(at).out().reverse();
				cart.setDeltaMovement(inward.scale(moving.horizontalDistance()));
				return new Ride(next.immutable(), at, 0);
			}
		}
		return null;
	}

	/** A cart gone, broken or unloaded, is let go; one loaded again finds its place from where it stands. */
	public static void register() {
		ServerEntityEvents.ENTITY_UNLOAD.register((entity, level) -> RIDES.remove(entity.getUUID()));
	}

	public static void clear() {
		RIDES.clear();
		stepping = null;
	}

	/**
	 * A cart in the air off a jump, taken on by wall or ceiling track it comes down onto along
	 * the track's own line: the first point of this tick's flight where its middle is on the track
	 * and it is going mostly along it, so a cart flying across a line of track, into the face of
	 * a climb or past a ceiling, is not snatched sideways onto it. It rides on from there with the
	 * part of its speed that runs along the track, for what is left of the tick.
	 */
	public static boolean landOn(AbstractMinecart cart, ServerLevel level) {
		Vec3 motion = cart.getDeltaMovement();
		double speed = motion.length();
		if (speed < 1.0E-4) return false;
		for (int i = 0; i <= LANDING_SAMPLES; i++) {
			double done = i / (double) LANDING_SAMPLES;
			Vec3 at = cart.position().add(motion.scale(done));
			Ride ride = locate(level, at);
			if (ride == null) continue;
			BlockState state = level.getBlockState(ride.block());
			TrackPath path = ((MountedRailBlock) state.getBlock()).path(state).offset(ride.block());
			if (Math.abs(motion.dot(path.tangent(ride.t()))) < ALONG_TO_LAND * speed) continue;
			cart.setPos(at);
			cart.resetFallDistance();
			drive(cart, level, ride, speed * (1 - done));
			return true;
		}
		return false;
	}

	/** The mounted track the cart is on, found from where it stands: the block it is in, or the one its middle is in. */
	private static @Nullable Ride locate(AbstractMinecart cart, ServerLevel level) {
		return locate(level, cart.position());
	}

	/** The mounted track a cart standing at {@code at} would be on. */
	private static @Nullable Ride locate(ServerLevel level, Vec3 at) {
		Vec3 middle = at.add(0, HALF_HEIGHT, 0);
		Ride best = null;
		double bestDistance = CATCH * CATCH;
		for (BlockPos pos : new BlockPos[] {BlockPos.containing(at), BlockPos.containing(middle)}) {
			BlockState state = level.getBlockState(pos);
			if (!(state.getBlock() instanceof MountedRailBlock mounted)) continue;
			TrackPath path = mounted.path(state).offset(pos);
			for (int i = 0; i <= 20; i++) {
				double t = i / 20.0;
				double distance = middleAt(path, t).distanceToSqr(middle);
				if (distance < bestDistance) {
					best = new Ride(pos.immutable(), t, 0);
					bestDistance = distance;
				}
			}
		}
		return best;
	}

	private static Vec3 middleAt(TrackPath path, double t) {
		return path.at(t).add(path.up(t).scale(STANDOFF));
	}

	/**
	 * How far the cart's middle goes from one end of the path to the other, which is what its
	 * speed is spent on. On a straight that is the track's own length. On a bend, the cart rides
	 * on the inside of the arc, its middle STANDOFF nearer the centre than the track, so it goes
	 * a shorter way round: spending its speed on the track's longer arc, a cart in a bend fell
	 * behind the carts on the straights by most of a block, and a chained train coming fast
	 * into a loop ran the cart behind half into it before the chain could push them apart.
	 */
	private static double travel(TrackPath path) {
		if (path.centre() == null) return path.length();
		return Math.max(path.from().distanceTo(path.centre()) - STANDOFF, 1.0E-3) * Math.PI / 2;
	}

	/** Drive the cart along the track at its speed, travelling no further than {@code most} this tick. */
	private static void drive(AbstractMinecart cart, ServerLevel level, Ride ride, double most) {
		BlockPos block = ride.block();
		double t = ride.t();
		BlockState state = level.getBlockState(block);
		TrackPath path = ((MountedRailBlock) state.getBlock()).path(state).offset(block);
		int push = cart instanceof MinecartFurnace furnace ? pushSense(furnace, path.tangent(t), ride.push()) : 0;

		// The speed is the motion along the track: gravity, which vanilla has already added this
		// tick, and whatever the cart's other systems did to it, less what points off the track.
		double speed = cart.getDeltaMovement().dot(path.tangent(t));
		speed *= cart.getBehavior().getSlowdownFactor() * (cart.isInWater() ? 0.95 : 1.0);
		activate(cart, level, block, state);
		if (Rails.isPowered(state)) {
			if (state.getValue(MountedRailBlock.POWERED)) {
				// From a standstill a powered rail pushes uphill, which is what makes a powered climb
				// a lift; on the level it has no way to choose, so it waits for a nudge. On a climb a
				// cart at rest has already picked up a tick of gravity, so up to that much is rest.
				double rise = path.tangent(t).y;
				boolean climb = Math.abs(rise) > 0.1;
				if (Math.abs(speed) > (climb ? cart.getGravity() + 0.01 : 0.01)) {
					speed += Math.signum(speed) * BOOST;
				} else if (climb) {
					speed = Math.signum(rise) * BOOST;
				}
			} else {
				speed = Math.abs(speed) < HOLD ? 0 : speed * 0.5;
			}
		}
		double max = Jumps.capFor(cart, Rails.maxSpeed(state) / 20.0 * (cart.isInWater() ? 0.5 : 1.0));
		speed = Math.clamp(speed, -max, max);

		NewMinecartBehavior behavior = cart.getBehavior() instanceof NewMinecartBehavior n ? n : null;
		Vec3 start = cart.position();
		double left = Math.min(Math.abs(speed), most);
		int direction = speed >= 0 ? 1 : -1;
		Vec3 handOff = null;
		// The floor rail it is handed onto, from the end it comes in at to its far end
		Vec3 floorFrom = null;
		Vec3 floorTo = null;
		Vec3 away = null;
		while (left > 1.0E-7) {
			double length = travel(path);
			double reach = direction > 0 ? (1 - t) * length : t * length;
			if (left < reach) {
				t += direction * left / length;
				break;
			}
			left -= reach;
			t = direction > 0 ? 1 : 0;
			TrackPath.End end = path.ends().get(direction > 0 ? 1 : 0);
			BlockPos next = MountedRails.joinedAt(level, block, end);
			BlockState nextState = next == null ? null : level.getBlockState(next);
			if (nextState != null && nextState.getBlock() instanceof MountedRailBlock mounted) {
				step(cart, behavior, path, t, start);
				start = cart.position();
				TrackPath nextPath = mounted.path(nextState).offset(next);
				boolean fromStart = nextPath.ends().getFirst().meets(end);
				int nextDirection = fromStart ? 1 : -1;
				// The push carries on the same way along the track, whichever way the next block runs
				push *= direction * nextDirection;
				block = next;
				path = nextPath;
				t = fromStart ? 0 : 1;
				direction = nextDirection;
				state = nextState;
				activate(cart, level, block, state);
			} else if (nextState != null && nextState.getBlock() instanceof BaseRailBlock) {
				// Into the floor rail the way its own end points in, which over the top of a wall
				// is level though the climb was going straight up
				List<TrackPath.End> floorEnds = MountedRails.ends(nextState, next);
				for (TrackPath.End theirs : floorEnds) {
					if (!theirs.meets(end)) continue;
					handOff = theirs.out().reverse();
					floorFrom = theirs.point();
					for (TrackPath.End other : floorEnds) if (other != theirs) floorTo = other.point();
				}
				break;
			} else {
				// The end of the line: the cart stops there, as at buffers, or flies off it fast
				away = Jumps.offMountedEnd(cart, level, end, Math.abs(speed));
				if (away != null) break;
				speed = 0;
				left = 0;
			}
		}

		if (away != null) {
			step(cart, behavior, path, t, start);
			// Clear of the face it rode, which a cart's box reaches a hair into on a wall
			cart.noPhysics = true;
			cart.move(MoverType.SELF, path.up(t).scale(0.06));
			cart.noPhysics = false;
			RIDES.remove(cart.getUUID());
			PandoricalApi.entityOrientations().clear(cart);
			Jumps.takeOff(cart, level, away);
			return;
		}

		if (handOff != null) {
			// Onto a floor rail, moving along it, a hair inside its block so vanilla finds it there,
			// and on along the floor track by what is left of the tick's travel. Put at the rail's
			// near end whatever was left, a cart lost up to a tick's travel coming
			// off a wall, and two chained carts handed off on the same tick landed on the very same
			// spot, where the chain had no line to push them apart along.
			Vec3 at = path.at(t).add(0, 0.1, 0).add(handOff.scale(1.0E-3));
			double rest = 0.0;
			if (floorFrom != null && floorTo != null) {
				Vec3 run = floorTo.subtract(floorFrom);
				double room = run.length() - 1.0E-3;
				if (room > 1.0E-3) {
					double along = Math.clamp(left, 1.0E-3, room);
					at = floorFrom.add(run.scale(along / run.length())).add(0, 0.1, 0);
					rest = left - along;
				}
			}
			cart.noPhysics = true;
			cart.move(MoverType.SELF, at.subtract(cart.position()));
			cart.noPhysics = false;
			cart.setDeltaMovement(handOff.scale(Math.abs(speed)));
			// Past the first rail, on along the floor track by vanilla's own stepping, rail by rail:
			// a fast cart has more than a block of the tick left, and stopped at the first rail's end
			// it still fell behind the cart chained behind it
			for (int i = 0; behavior != null && rest > 1.0E-5 && i < 4; i++) {
				BlockPos railAt = cart.getCurrentBlockPosOrRailBelow();
				BlockState railState = level.getBlockState(railAt);
				if (!(railState.getBlock() instanceof BaseRailBlock rail)) break;
				// An unpowered powered rail is a stop, and vanilla brakes on it ahead of the step:
				// stepped over here, a cart would run through it unbraked, so it waits on it for the
				// next tick. A lit one is stepped on through, losing at most one boost, since a loop's
				// way out is lit and holding a cart at it put the cart behind on its heels.
				if ((rail instanceof PoweredRailBlock || rail instanceof CurvedPoweredRailBlock)
					&& !railState.getValue(BlockStateProperties.POWERED)) break;
				rest = behavior.stepAlongTrack(railAt, railState.getValue(rail.getShapeProperty()), rest);
			}
			if (cart instanceof MinecartFurnace furnace && push != 0) {
				// Off onto the floor pushing the way it was pushing along the track, which after a
				// climb and a ceiling may be nothing like the way it was pushing when it got on
				furnace.push = handOff.scale(push * direction);
			}
			// Level along the floor rail before the step is recorded, so clients turn it over the
			// edge rather than swinging it round from the way it faced on the wall
			face(cart, handOff, UP);
			RIDES.remove(cart.getUUID());
			PandoricalApi.entityOrientations().clear(cart);
			if (behavior != null) addStep(behavior, cart, start);
			return;
		}

		step(cart, behavior, path, t, start);
		cart.setDeltaMovement(path.tangent(t).scale(direction * Math.abs(speed)));
		face(cart, path.tangent(t).scale(direction), path.up(t));
		PandoricalApi.entityOrientations().orient(cart, orientation(cart, path.tangent(t).scale(direction), path.up(t)));
		cart.resetFallDistance();
		cart.applyEffectsFromBlocks();
		RIDES.put(cart.getUUID(), new Ride(block.immutable(), t, push));
	}

	/**
	 * A cart on an activator rail on a wall or ceiling is activated as on the floor: once a tick
	 * on the block it starts on, and once on each it rolls onto, the way vanilla's own stepping
	 * activates it at each block it starts a step from. All but a TNT cart: its charge bores
	 * ahead from the floor, and set off on a wall or a ceiling it would bore through the track
	 * it hangs on, so it is not lit there.
	 */
	private static void activate(AbstractMinecart cart, ServerLevel level, BlockPos block, BlockState state) {
		if (Rails.isActivator(state) && !(cart instanceof net.minecraft.world.entity.vehicle.minecart.MinecartTNT)) {
			cart.activateMinecart(level, block.getX(), block.getY(), block.getZ(), state.getValue(MountedRailBlock.POWERED));
		}
	}

	/** Put the cart at {@code t} along the path, pushing what it meets, and tell watching clients the way it went. */
	private static void step(AbstractMinecart cart, @Nullable NewMinecartBehavior behavior, TrackPath path, double t, Vec3 from) {
		Vec3 to = middleAt(path, t).subtract(0, HALF_HEIGHT, 0);
		cart.noPhysics = true;
		cart.move(MoverType.SELF, to.subtract(cart.position()));
		cart.noPhysics = false;
		if (behavior != null) addStep(behavior, cart, from);
	}

	private static void addStep(NewMinecartBehavior behavior, AbstractMinecart cart, Vec3 from) {
		float weight = (float) cart.position().distanceTo(from);
		if (weight > 1.0E-5F) {
			behavior.lerpSteps.add(new NewMinecartBehavior.MinecartStep(cart.position(), cart.getDeltaMovement(),
				cart.getYRot(), cart.getXRot(), weight));
		}
	}

	/**
	 * The cart turned to lie along the track with its top toward {@code up}. A cart's length runs
	 * along x and vanilla draws it heading down -x, or +x once it has flipped, so the turn keeps
	 * the end vanilla would draw in front, and nothing spins round where the cart comes back onto
	 * a floor rail.
	 */
	private static Quaternionf orientation(AbstractMinecart cart, Vec3 heading, Vec3 up) {
		Vector3f length = new Vector3f((float) heading.x, (float) heading.y, (float) heading.z).mul(cart.isFlipped() ? 1F : -1F);
		Vector3f top = new Vector3f((float) up.x, (float) up.y, (float) up.z);
		Vector3f side = new Vector3f(length).cross(top);
		return new Matrix3f(length, top, side).getNormalizedRotation(new Quaternionf());
	}

	/**
	 * Yaw and pitch along the way it is going, for clients that draw a cart only by those two.
	 * Straight up or down a wall the heading has no compass direction, so the yaw is the one the
	 * cart's top tips it toward: into the wall going up, away from it going down.
	 */
	private static void face(AbstractMinecart cart, Vec3 heading, Vec3 up) {
		Vec3 compass = heading.horizontalDistanceSqr() > 1.0E-4 ? heading : up.scale(-Math.signum(heading.y));
		if (compass.horizontalDistanceSqr() > 1.0E-4) {
			cart.setYRot((float) (180.0 - Math.toDegrees(Math.atan2(compass.z, compass.x))) + (cart.isFlipped() ? 180F : 0F));
		}
		cart.setXRot((float) Math.toDegrees(Math.asin(Math.clamp(heading.y, -1, 1))) * (cart.isFlipped() ? -1F : 1F));
	}
}
