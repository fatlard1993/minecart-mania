package justfatlard.minecart_mania.cart;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import justfatlard.minecart_mania.rail.TrackPath;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.MoverType;
import net.minecraft.world.entity.vehicle.minecart.AbstractMinecart;
import net.minecraft.world.level.block.BaseRailBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.RailShape;
import net.minecraft.world.level.gamerules.GameRules;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * A cart running fast off the sudden end of its track flies.
 *
 * <p>Off the rails vanilla holds a cart to the world's minecart speed across the ground, eight
 * metres a second, but not up or down: a gold-rail cart off the top of a slope lost three
 * quarters of its pace sideways while keeping all of it upward, popped nearly straight up and
 * came down on the ramp it left, and one off a level end dropped at a fraction of the pace it
 * had. Wall and ceiling track held a cart at its end at any speed. Here a cart going fast enough
 * off an end with air beyond it is let go along the track at the speed it had, and flies on
 * under gravity and the air's drag, held to no speed, until it comes down: onto rail, which it
 * rides on at the speed it came down with, or onto anything else, where it rolls free as any
 * cart off its rails does.
 *
 * <p>How fast is fast enough depends on the end. Off the top of a slope, five metres a second
 * ({@link #LEAST_SLOPE}). Off a level end, or the foot of a slope, faster than the world's
 * minecart speed: slower than that vanilla already lets the cart go at its own pace, and that
 * is already a jump of its own size. Off the end of wall or ceiling track, faster than the same
 * speed; slower, it stops there as at buffers, as it always has. Off the top of a climb the cart
 * is thrown up and a little out from the wall, not straight up to fall back down it.
 *
 * <p>Not a jump: an end that meets ground, which a cart rolls onto, the top of a climb onto a
 * ledge too; an end against a wall, which it runs into; a slope that goes on into more track,
 * which is never off the rails; and a train laying its own line ahead of itself, which stops at
 * the end of what it has laid as it always has.
 *
 * <p>A cart in the air comes down on wall or ceiling track it meets going along it, as on floor
 * rail: see {@link SurfaceRide#landOn}. It is never caught by track it crosses, nor by the end it
 * has just flown off.
 *
 * <p>A cart coming down on slime is thrown back up and flies on, not down: see {@link SlimeBounce}.
 *
 * <p>A chained train goes over as one: see {@link Flight}.
 */
public final class Jumps {
	private Jumps() {}

	/** Blocks a tick, across the ground, a cart must be making to jump off the top of a slope: five metres a second. */
	private static final double LEAST_SLOPE = 0.25;
	/** How much of its speed a cart off the top of a climb is thrown out from the wall with. */
	private static final double OUT_FROM_WALL = 0.25;
	/** How near where its train took off a cart must leave its own track to follow the train over. */
	private static final double JOIN_REACH = 2.0;
	/** The least room between one cart and the next of a train in the air, centre to centre, along its flight. */
	private static final double LEAST_GAP = 1.1;
	/** A train's flight lasting longer than this, in ticks, has gone wrong, and its carts are let go. */
	private static final int FLIGHT_MOST = 600;
	/** Ticks a train in the air may make no headway before its carts are let go to fall. */
	private static final int STALL_MOST = 20;

	/** The tick each cart flying on its own was last flown. */
	private static final Map<UUID, Long> FLIGHTS = new ConcurrentHashMap<>();
	/** Where each cart flying on its own left the ground or its track. */
	private static final Map<UUID, Vec3> TAKEOFFS = new ConcurrentHashMap<>();
	/** How far from where it took off a cart in the air must be before wall or ceiling track takes it on: never the line it left. */
	private static final double LAND_AWAY = 1.5;
	/** The flight of each cart of a chained train going over a jump, every cart of the train sharing one. */
	private static final Map<UUID, Flight> TRAINS = new ConcurrentHashMap<>();

	/**
	 * A chained train going over a jump, as one train.
	 *
	 * <p>Its first cart off the end flies free, and where it flies is kept, a point a tick: the
	 * train's path through the air. Every cart after it leaves the end in its turn and is carried
	 * along that path, as far behind the first as it was when it left, so the train holds its
	 * length in the air and every cart takes the same arc. The carts still on the track before
	 * the end are run at the speed the first is flying at, so they come off the end spaced as
	 * they were. Once the first comes down on rail the path goes on along the rail behind it,
	 * the train runs at the speed of the carts on the track, and each cart still in the air is
	 * set down on the rail where the first came down. The chain's own pull, a rod between carts on
	 * the track, is not worked between carts in the air, where it would haul them toward the ramp.
	 */
	public static final class Flight {
		final UUID lead;
		private final long began;
		private final List<Vec3> path = new ArrayList<>();
		private final List<Double> along = new ArrayList<>();
		/** Carts riding the path: how far behind the first along it. */
		private final Map<UUID, Double> behind = new ConcurrentHashMap<>();
		/** Carts come off the end this tick, in the order they came: how far along the path each is. */
		private final Map<UUID, Double> joining = new LinkedHashMap<>();
		/** Carts set down on the rail where the first came down. */
		private final Set<UUID> down = new HashSet<>();
		private double lastBehind;
		/** The point on the path where the first came down on rail; -1 while it is in the air. */
		private int landed = -1;
		private boolean broken;
		private int stalled;
		/** The train's speed along its path, blocks a tick. */
		double speed;

		private Flight(UUID lead, long began) {
			this.lead = lead;
			this.began = began;
		}

		boolean hasLanded() {
			return landed >= 0;
		}

		private void record(Vec3 at) {
			if (!path.isEmpty() && at.distanceToSqr(path.getLast()) < 1.0E-10) return;
			along.add(path.isEmpty() ? 0.0 : along.getLast() + at.distanceTo(path.getLast()));
			path.add(at);
		}

		private double reach() {
			return along.getLast();
		}

		/** The segment of the path a point {@code a} along it falls in, by its first point. */
		private int segment(double a) {
			int low = 0, high = path.size() - 2;
			while (low < high) {
				int mid = (low + high + 1) >>> 1;
				if (along.get(mid) <= a) low = mid;
				else high = mid - 1;
			}
			return low;
		}

		private Vec3 at(double a) {
			if (path.size() == 1) return path.getFirst();
			int i = segment(a);
			double length = along.get(i + 1) - along.get(i);
			double t = length < 1.0E-9 ? 1.0 : Math.clamp((a - along.get(i)) / length, 0.0, 1.0);
			return path.get(i).lerp(path.get(i + 1), t);
		}

		private Vec3 way(double a) {
			if (path.size() == 1) return Vec3.ZERO;
			int i = segment(a);
			return path.get(i + 1).subtract(path.get(i)).normalize();
		}
	}

	public static void register() {
		ServerTickEvents.END_LEVEL_TICK.register(Jumps::carry);
		ServerEntityEvents.ENTITY_UNLOAD.register((entity, level) -> {
			FLIGHTS.remove(entity.getUUID());
			TAKEOFFS.remove(entity.getUUID());
			TRAINS.remove(entity.getUUID());
		});
	}

	public static void clear() {
		FLIGHTS.clear();
		TAKEOFFS.clear();
		TRAINS.clear();
	}

	/**
	 * Flying on its own or leading its train, and far enough from where it took off that wall or
	 * ceiling track it meets is somewhere to land, not the end it has just flown off.
	 */
	public static boolean mayLand(AbstractMinecart cart) {
		if (!isFlying(cart)) return false;
		Vec3 from = TAKEOFFS.get(cart.getUUID());
		return from == null || cart.position().distanceTo(from) > LAND_AWAY;
	}

	/** Come down on wall or ceiling track: riding it from here, not flying. */
	public static void landed(AbstractMinecart cart) {
		FLIGHTS.remove(cart.getUUID());
		TAKEOFFS.remove(cart.getUUID());
	}

	/** Flying on its own, launched off an end this tick or the last. */
	public static boolean isFlying(AbstractMinecart cart) {
		Long last = FLIGHTS.get(cart.getUUID());
		return last != null && cart.level().getGameTime() - last <= 1;
	}

	/** In the air: flying on its own, or carried along its train's flight. */
	public static boolean isAloft(AbstractMinecart cart) {
		if (isFlying(cart)) return true;
		Flight flight = TRAINS.get(cart.getUUID());
		return flight != null && (flight.behind.containsKey(cart.getUUID()) || flight.joining.containsKey(cart.getUUID()));
	}

	/** One of a chained train going over a jump, in the air or not yet. */
	public static boolean inFlight(AbstractMinecart cart) {
		return TRAINS.containsKey(cart.getUUID());
	}

	/**
	 * The most a cart may go, given the most its track allows: while its train is going over a
	 * jump, never less than the train's own speed, so a cart on fast track behind the jump is not
	 * held back while the first cart flies on ahead of it and the chain between them stretches.
	 */
	public static double capFor(AbstractMinecart cart, double cap) {
		Flight flight = TRAINS.get(cart.getUUID());
		return flight == null ? cap : Math.max(cap, flight.speed);
	}

	public static @Nullable Flight flightOf(List<AbstractMinecart> train) {
		for (AbstractMinecart cart : train) {
			Flight flight = TRAINS.get(cart.getUUID());
			if (flight != null) return flight;
		}
		return null;
	}

	/**
	 * A cart off its rails this tick: launched off an end, flown on through the air, or carried
	 * along its train's flight. False where it is none of these, and vanilla's own handling of a
	 * cart off its rails goes ahead.
	 */
	public static boolean fly(AbstractMinecart cart, ServerLevel level, float drag) {
		long now = level.getGameTime();
		UUID id = cart.getUUID();
		Long last = FLIGHTS.get(id);
		if (last != null && last == now) return true;
		Flight flight = TRAINS.get(id);
		// Carried along the path once the whole train has moved, at the end of the tick
		if (flight != null && !id.equals(flight.lead)
				&& (flight.behind.containsKey(id) || flight.joining.containsKey(id) || !flight.down.contains(id) && join(flight, cart))) {
			return true;
		}
		boolean launched = false;
		if (!isFlying(cart)) {
			FLIGHTS.remove(id);
			if (launch(cart, level)) {
				launched = true;
				TAKEOFFS.put(id, cart.position());
				begin(cart, level);
			} else if (!SlimeBounce.rising(cart) || !ChainLinks.linksOf(cart).isEmpty()) {
				return false;
			}
			// Else thrown up off a bouncy block while rolling free: flies on at the speed it has
			TAKEOFFS.put(id, cart.position());
		} else if (cart.onGround() && !SlimeBounce.rising(cart)) {
			// Down off the rails: a cart that lands on rail is back on them before it gets here
			FLIGHTS.remove(id);
			if (flight != null) flight.broken = true;
			return false;
		}
		FLIGHTS.put(id, now);
		Vec3 motion = cart.getDeltaMovement();
		boolean ontoRail = !launched && railAlong(level, cart.position(), motion);
		// Coming down on rail is riding on, not a fall
		if (ontoRail) cart.resetFallDistance();
		// A chained cart taking off has already made part of this tick's move along its rail, and
		// flies only the rest: the whole of it put it most of a block too far from the cart behind
		cart.move(MoverType.SELF, launched && !ChainLinks.linksOf(cart).isEmpty() ? motion.scale(leftOf(cart, motion)) : motion);
		if (ontoRail && (cart.onGround() || BaseRailBlock.isRail(level.getBlockState(cart.getCurrentBlockPosOrRailBelow())))) {
			// Down on rail, riding on along it at the speed it came down with
			Vec3 across = motion.horizontal();
			if (across.lengthSqr() > 1.0E-8) cart.setDeltaMovement(across.normalize().scale(motion.length()));
			return true;
		}
		if (!cart.onGround() || launched) cart.setDeltaMovement(cart.getDeltaMovement().scale(drag));
		return true;
	}

	/** How much of {@code motion} is still to go this tick, after the way the cart has come since the tick began. */
	private static double leftOf(AbstractMinecart cart, Vec3 motion) {
		double length = motion.length();
		return length < 1.0E-6 ? 1.0 : Math.max(0.0, 1.0 - cart.position().distanceTo(cart.oldPosition()) / length);
	}

	/** Whether there is rail anywhere along a tick's flight from {@code from}, where the cart may come down on it. */
	private static boolean railAlong(ServerLevel level, Vec3 from, Vec3 motion) {
		for (int i = 1; i <= 4; i++) {
			BlockPos pos = BlockPos.containing(from.add(motion.scale(i / 4.0)));
			if (!level.hasChunkAt(pos)) continue;
			if (BaseRailBlock.isRail(level.getBlockState(pos)) || BaseRailBlock.isRail(level.getBlockState(pos.below()))) return true;
		}
		return false;
	}

	/**
	 * Whether the cart has just run off the end of floor track into the air, fast enough; if so it
	 * is set going the way the track left it. One run off the top of any slope onto ground is put
	 * on the level instead, so it rolls onto the ledge rather than being popped up off it by the
	 * climb's own motion.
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
			BlockPos beyond = pos.relative(heading);
			if (!level.hasChunkAt(beyond)) return false;
			if (Headings.riseOf(shape) == heading) {
				if (level.getBlockState(beyond).isFaceSturdy(level, beyond, Direction.UP)) {
					// Ground beyond the top is a ledge the cart rolls onto, not an edge to leave
					if (motion.y > 0) cart.setDeltaMovement(across.x, 0, across.z);
					return false;
				}
				if (BaseRailBlock.isRail(level.getBlockState(beyond)) || BaseRailBlock.isRail(level.getBlockState(beyond.above()))) return false;
				if (speed < LEAST_SLOPE || laysTrackAhead(level, cart)) return false;
				cart.setDeltaMovement(new Vec3(heading.getStepX() * speed, speed, heading.getStepZ() * speed));
				return true;
			}
			// Off a level end, or the foot of a slope run down: the cart is in the block past the rail
			if (!pos.equals(back)) return false;
			if (BaseRailBlock.isRail(level.getBlockState(beyond)) || BaseRailBlock.isRail(level.getBlockState(beyond.below()))) return false;
			if (!level.getBlockState(beyond).getCollisionShape(level, beyond).isEmpty()) return false;
			BlockPos under = beyond.below();
			if (level.getBlockState(under).isFaceSturdy(level, under, Direction.UP)) return false;
			if (speed <= offRailSpeed(level) || laysTrackAhead(level, cart)) return false;
			// Already going the way the track left it, down a slope's foot and all
			return true;
		}
		return false;
	}

	/**
	 * A cart on wall or ceiling track running off the end of its line at {@code speed}, blocks a
	 * tick: the way it flies off, or null where it stops there as at buffers. A cart whose train
	 * has gone over ahead of it follows at any speed.
	 */
	public static @Nullable Vec3 offMountedEnd(AbstractMinecart cart, ServerLevel level, TrackPath.End end, double speed) {
		Flight flight = TRAINS.get(cart.getUUID());
		boolean following = flight != null && !cart.getUUID().equals(flight.lead) && !flight.down.contains(cart.getUUID())
			&& end.point().distanceTo(flight.path.getFirst()) < JOIN_REACH;
		if (!following && (speed <= offRailSpeed(level) || laysTrackAhead(level, cart))) return null;
		BlockPos into = BlockPos.containing(end.point().add(end.up().scale(0.45)).add(end.out().scale(0.5)));
		if (!level.hasChunkAt(into) || !level.getBlockState(into).getCollisionShape(level, into).isEmpty()) return null;
		Vec3 away = end.out().scale(speed);
		// Off the top of a climb: up and out from the wall, not straight up to come back down it
		if (end.out().y > 0.5) away = away.add(end.up().scale(speed * OUT_FROM_WALL));
		return away;
	}

	/** A cart let go off the end of wall or ceiling track, already set where it leaves: in the air from here. */
	public static void takeOff(AbstractMinecart cart, ServerLevel level, Vec3 away) {
		cart.setDeltaMovement(away);
		// Still marked on rails from the floor it came up off, which would read as down already
		cart.setOnRails(false);
		Flight flight = TRAINS.get(cart.getUUID());
		if (flight != null && !cart.getUUID().equals(flight.lead) && join(flight, cart)) return;
		FLIGHTS.put(cart.getUUID(), level.getGameTime());
		TAKEOFFS.put(cart.getUUID(), cart.position());
		begin(cart, level);
	}

	/** The world's minecart speed, blocks a tick: what vanilla holds a cart to off its rails. */
	private static double offRailSpeed(ServerLevel level) {
		int perSecond = level.getGameRules().get(GameRules.MAX_MINECART_SPEED);
		return perSecond / 20.0;
	}

	/** Whether this cart, or its train, lays rail ahead of itself: it waits at the end of its line for the next rail. */
	private static boolean laysTrackAhead(ServerLevel level, AbstractMinecart cart) {
		if (ChainLinks.linksOf(cart).isEmpty()) return WorkingCarts.laysRailAhead(cart);
		for (AbstractMinecart member : ChainLinks.trainOf(level, cart)) {
			if (WorkingCarts.laysRailAhead(member)) return true;
		}
		return false;
	}

	/** A chained cart has just taken off: its train goes over after it. */
	private static void begin(AbstractMinecart cart, ServerLevel level) {
		if (ChainLinks.linksOf(cart).isEmpty() || TRAINS.containsKey(cart.getUUID())) return;
		Flight flight = new Flight(cart.getUUID(), level.getGameTime());
		flight.record(cart.position());
		for (AbstractMinecart member : ChainLinks.trainOf(level, cart)) TRAINS.put(member.getUUID(), flight);
	}

	/** A cart of the train come off the end where the first did: it rides the path from here. */
	private static boolean join(Flight flight, AbstractMinecart cart) {
		if (flight.path.isEmpty() || cart.position().distanceTo(flight.path.getFirst()) > JOIN_REACH) return false;
		flight.joining.put(cart.getUUID(), Math.max(0.0, cart.position().subtract(flight.path.getFirst()).dot(flight.way(0.0))));
		return true;
	}

	/**
	 * Every train going over a jump in this level, once all its carts have moved: the first
	 * cart's place added to the path, whether it has come down, and each cart in the air carried
	 * to its place behind it. Done here and not as each cart moves, since a cart moving before
	 * the first in the tick would be measured from where the first was a tick ago.
	 */
	private static void carry(ServerLevel level) {
		Set<Flight> seen = new HashSet<>();
		for (Flight flight : TRAINS.values()) {
			if (!seen.add(flight) || !(level.getEntity(flight.lead) instanceof AbstractMinecart lead) || !lead.isAlive()) continue;
			double before = flight.reach();
			flight.record(lead.position());
			double headway = flight.reach() - before;
			if (!flight.hasLanded()) {
				if ((lead.isOnRails() || SurfaceRide.isRiding(lead)) && flight.path.size() > 1) flight.landed = flight.path.size() - 1;
				// The tick it takes off the first cart flies only what its move along the rail left,
				// so that tick's headway is part of a tick and not its pace: taken for the pace, it
				// held the carts still on the track nearly still for a tick, and a train run up a ramp
				// at gold rail's 24 m/s came off it with the first two carts 2.85 apart
				else flight.speed = flight.path.size() == 2 ? Math.max(headway, lead.getDeltaMovement().length()) : headway;
			}
			for (Map.Entry<UUID, Double> joined : flight.joining.entrySet()) {
				// Never further back than its chain's length from the cart ahead: off the end of
				// its rail vanilla drops what was left of the cart's move, so a cart leaving the end
				// waits at it for the rest of the tick while the first flies on
				double behind = Math.clamp(flight.reach() - joined.getValue(), flight.lastBehind + LEAST_GAP, flight.lastBehind + ChainLinks.REST);
				flight.lastBehind = behind;
				flight.behind.put(joined.getKey(), behind);
			}
			flight.joining.clear();
			flight.stalled = !flight.behind.isEmpty() && headway < 0.01 ? flight.stalled + 1 : 0;
			// Front to back, so each cart moves out of the way of the one coming on behind it
			List<UUID> riding = new ArrayList<>(flight.behind.keySet());
			riding.sort(java.util.Comparator.comparingDouble(flight.behind::get));
			for (UUID id : riding) {
				if (level.getEntity(id) instanceof AbstractMinecart cart) follow(cart, flight);
			}
		}
	}

	/** A cart of a train in the air, carried on along the train's path; set down on the rail once it reaches where the first came down. */
	private static void follow(AbstractMinecart cart, Flight flight) {
		UUID id = cart.getUUID();
		double a = Math.max(0.0, flight.reach() - flight.behind.get(id));
		Vec3 step = flight.at(a).subtract(cart.position());
		cart.resetFallDistance();
		cart.move(MoverType.SELF, step);
		if (flight.hasLanded() && a >= flight.along.get(flight.landed)) {
			// Along floor rail the way runs level; along wall or ceiling track it runs the track's own way, up a climb and all
			Vec3 way = flight.way(a);
			Vec3 across = BaseRailBlock.isRail(cart.level().getBlockState(cart.getCurrentBlockPosOrRailBelow())) ? way.horizontal() : way;
			cart.setDeltaMovement(across.lengthSqr() > 1.0E-8 ? across.normalize().scale(flight.speed) : Vec3.ZERO);
			flight.behind.remove(id);
			flight.down.add(id);
			FLIGHTS.remove(id);
			return;
		}
		cart.setDeltaMovement(step);
	}

	/**
	 * A train going over a jump, at the start of a tick, before any of its carts move. False once
	 * the flight is over, every cart down on the rail beyond, or has gone wrong, the train lost
	 * its first cart or the first came down off the rails; the train is pulled as usual again,
	 * and any cart still in the air flies on as it is going.
	 */
	static boolean advance(ServerLevel level, Flight flight, List<AbstractMinecart> train) {
		AbstractMinecart lead = null;
		for (AbstractMinecart cart : train) if (cart.getUUID().equals(flight.lead)) lead = cart;
		if (lead == null || !lead.isAlive() || flight.broken || flight.stalled > STALL_MOST
				|| level.getGameTime() - flight.began > FLIGHT_MOST) {
			end(level, flight, true);
			return false;
		}
		if (flight.hasLanded() && flight.behind.isEmpty()) {
			boolean over = true;
			for (AbstractMinecart cart : train) {
				if (cart != lead && !flight.down.contains(cart.getUUID())) over = false;
			}
			if (over) {
				end(level, flight, false);
				return false;
			}
		}
		return true;
	}

	private static void end(ServerLevel level, Flight flight, boolean letGo) {
		TRAINS.values().removeIf(f -> f == flight);
		if (!letGo) return;
		for (UUID id : flight.behind.keySet()) FLIGHTS.put(id, level.getGameTime());
		for (UUID id : flight.joining.keySet()) FLIGHTS.put(id, level.getGameTime());
	}
}
