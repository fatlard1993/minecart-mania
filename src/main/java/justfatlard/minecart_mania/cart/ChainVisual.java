package justfatlard.minecart_mania.cart;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import justfatlard.minecart_mania.Main;
import justfatlard.pandorical.api.BlockEntry;
import justfatlard.pandorical.api.PandoricalApi;
import justfatlard.pandorical.api.RelPos;
import justfatlard.pandorical.api.StructurePose;
import net.minecraft.core.Direction;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.vehicle.minecart.AbstractMinecart;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.phys.Vec3;

/**
 * The chain between two carts, drawn only while it is doing something.
 *
 * <p>A slack chain hangs inside the gap and there is nothing to see; a stretched one is a
 * line of chain links from one cart to the other. That line is a Pandorical structure
 * anchored to the leading cart, rebuilt when its length or direction changes and merely moved
 * otherwise. Vanilla clients see the carts hold their distance and nothing between them.
 */
final class ChainVisual {
	private ChainVisual() {}

	private record Shape(int links, Direction.Axis axis) {}

	private static final Map<String, Shape> shown = new ConcurrentHashMap<>();
	private static final Set<String> hidden = ConcurrentHashMap.newKeySet();
	/** Half a cart's height: its position is the middle of its underside, its middle this far above. */
	private static final double HALF_HEIGHT = 0.35;
	/** How far below a cart's middle, toward its track, the coupling is: on the floor, a quarter block above its underside. */
	private static final double UNDER = 0.1;
	private static final Vec3 UP = new Vec3(0, 1, 0);

	static void update(AbstractMinecart head, AbstractMinecart tail, double distance) {
		show(structureId(head.getUUID(), tail.getUUID()), head, coupling(head), coupling(tail), distance);
	}

	/** The chain from a cart to the hand holding it. */
	static void leash(AbstractMinecart cart, Entity holder, double distance) {
		Vec3 hand = holder.position().add(0.0, holder.getBbHeight() * 0.6, 0.0);
		show(leashId(cart.getUUID()), cart, coupling(cart), hand, distance);
	}

	/** Where a chain is hooked on a cart: under its middle, under being toward the wall or ceiling it rides on. */
	private static Vec3 coupling(AbstractMinecart cart) {
		Vec3 up = SurfaceRide.upOf(cart);
		return cart.position().add(0, HALF_HEIGHT, 0).subtract((up == null ? UP : up).scale(UNDER));
	}

	static void hideLeash(UUID cart) {
		String id = leashId(cart);
		if (shown.containsKey(id) && hidden.add(id)) PandoricalApi.structures().setVisible(id, false);
	}

	static void removeLeash(UUID cart) {
		drop(leashId(cart));
	}

	/**
	 * Every chain at this cart, as it leaves the world. Pandorical lets go of a structure whose
	 * cart has gone, so one remembered past an unload would come back only as poses sent to nothing.
	 */
	static void forget(UUID cart) {
		String end = cart.toString();
		for (String id : List.copyOf(shown.keySet())) {
			if (id.contains("/" + end)) drop(id);
		}
	}

	static void clear() {
		shown.clear();
		hidden.clear();
	}

	private static void drop(String id) {
		hidden.remove(id);
		if (shown.remove(id) != null) PandoricalApi.structures().despawn(id);
	}

	/**
	 * A line of chain from the head along the gap, always: a chain that only showed when it
	 * was pulled taut left a train looking like carts that happened to keep their distance.
	 * At rest there is one link, the carts close enough that it reaches both.
	 *
	 * <p>The links are laid along the structure's own x and the whole thing is turned to face
	 * the far end by its pose, which the client eases between updates; so a chain swings round
	 * smoothly after a hand walking a circle. It used to be laid out block by block along the
	 * line and only re-laid when the count changed, which left it pointing wherever it had first
	 * pointed, hanging in the air, until the count ticked over and it jumped.
	 *
	 * <p>The links are centred on the middle of the gap between the two couplings, so the chain
	 * sits between the carts and not in either. Laid from the head's own position, as it was,
	 * a chain standing upright between two carts on a climb filled the head cart from its floor
	 * up, through the face of whoever rode in it.
	 *
	 * <p>A block hangs off the origin by its corner, and a chain block runs its chain through
	 * the middle of the block, so the origin is set half a block to the side, turned with the
	 * rest, to put the chain on the line itself.
	 */
	private static void show(String id, Entity head, Vec3 from, Vec3 to, double distance) {
		Vec3 gap = to.subtract(from);
		Vec3 middle = from.add(gap.scale(0.5));
		Shape have = shown.get(id);
		Shape want = shapeFor(have, gap, distance);
		StructurePose pose;
		if (want.axis() == Direction.Axis.Y) {
			pose = new StructurePose(middle.x - 0.5, middle.y - want.links() / 2.0, middle.z - 0.5, 0.0F);
		} else {
			float yaw = (float) Math.toDegrees(Math.atan2(gap.z, gap.x));
			double rad = Math.toRadians(yaw);
			Vec3 start = middle.subtract(new Vec3(Math.cos(rad), 0, Math.sin(rad)).scale(want.links() / 2.0));
			pose = new StructurePose(start.x + 0.5 * Math.sin(rad), middle.y - 0.5, start.z - 0.5 * Math.cos(rad), yaw);
		}
		if (have == null || !have.equals(want)) {
			if (have != null) PandoricalApi.structures().despawn(id);
			PandoricalApi.structures().spawn(head, id, links(want), pose);
			shown.put(id, want);
			hidden.remove(id);
		} else {
			PandoricalApi.structures().updatePose(id, pose);
			if (hidden.remove(id)) PandoricalApi.structures().setVisible(id, true);
		}
	}

	/**
	 * How many links, and which way they lie. A new shape is a despawn and a spawn, so the shape
	 * already shown is held until the gap is clearly past where the next one starts: a chain riding
	 * at a whole number of blocks, or round the slant of a bend onto a wall, was rebuilt every tick
	 * it wobbled across the line, and flickered.
	 */
	private static Shape shapeFor(Shape have, Vec3 gap, double distance) {
		double steep = Math.abs(gap.y) / Math.max(gap.horizontalDistance(), 1.0E-9);
		boolean wasUpright = have != null && have.axis() == Direction.Axis.Y;
		boolean upright = have == null ? steep > 1.0 : steep > (wasUpright ? 1.0 / TURN_MARGIN : TURN_MARGIN);
		int links = Math.max(1, (int) Math.ceil(distance) - 1);
		if (have != null && Math.abs(links - have.links()) == 1
				&& distance > have.links() - LENGTH_MARGIN && distance <= have.links() + 1 + LENGTH_MARGIN) {
			links = have.links();
		}
		return new Shape(links, upright ? Direction.Axis.Y : Direction.Axis.X);
	}

	/** How far past a whole block the gap must go before the chain gains or loses a link. */
	private static final double LENGTH_MARGIN = 0.25;
	/** How much steeper than level, or shallower than upright, before the chain turns. */
	private static final double TURN_MARGIN = 1.25;

	private static String leashId(UUID cart) {
		return Main.MOD_ID + ":leash/" + cart;
	}

	/** The chain between these two, whichever way round it was drawn. */
	static void remove(UUID one, UUID other) {
		drop(structureId(one, other));
		drop(structureId(other, one));
	}

	/** One chain per link, named for both ends: a cart in the middle of a train heads one and tails another. */
	private static String structureId(UUID head, UUID tail) {
		return Main.MOD_ID + ":chain/" + head + "/" + tail;
	}

	/** One chain block per block of gap, along the structure's x, or straight up. */
	private static List<BlockEntry> links(Shape shape) {
		BlockState chain = Blocks.IRON_CHAIN.defaultBlockState().setValue(BlockStateProperties.AXIS, shape.axis());
		List<BlockEntry> out = new ArrayList<>();
		for (int i = 0; i < shape.links(); i++) {
			RelPos at = shape.axis() == Direction.Axis.Y ? new RelPos(0, i, 0) : new RelPos(i, 0, 0);
			out.add(new BlockEntry(at, chain));
		}
		return out;
	}
}
