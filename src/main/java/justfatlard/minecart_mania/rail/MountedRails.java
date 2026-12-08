package justfatlard.minecart_mania.rail;

import com.mojang.datafixers.util.Pair;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import justfatlard.minecart_mania.Main;
import net.fabricmc.fabric.api.event.player.UseBlockCallback;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Vec3i;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.vehicle.minecart.AbstractMinecart;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.BaseRailBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.Property;
import net.minecraft.world.level.block.state.properties.RailShape;
import net.minecraft.world.level.gameevent.GameEvent;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

import net.minecraft.world.level.block.sounds.BlockSoundSets;
import net.minecraft.world.level.block.sounds.BlockSoundSet;
/**
 * Rails on walls and ceilings: which there are, how track joins from block to block whatever
 * it is laid on, and laying it.
 *
 * <p>Joining is one rule for every rail, floor or mounted: two blocks of track join where an
 * end of one is the same point as an end of the other, with the cart on the same side of
 * both. That is what keeps a ceiling rail from joining the floor rail on the block above it,
 * whose ends sit at exactly the same points.
 */
public final class MountedRails {
	private MountedRails() {}

	/** A floor rail's two mounted forms. */
	public record Kind(Block floor, CeilingRailBlock ceiling, WallRailBlock wall) {}

	private static final Map<Block, Kind> BY_FLOOR = new LinkedHashMap<>();
	/** Every mounted block, by registry name. */
	public static final Map<String, MountedRailBlock> BLOCKS = new LinkedHashMap<>();

	static {
		kind("rail", Blocks.RAIL, false, BlockSoundSets.METAL, 0.7F);
		kind("powered_rail", Blocks.POWERED_RAIL, true, BlockSoundSets.METAL, 0.7F);
		kind("wooden_rail", Rails.WOODEN_RAIL, false, BlockSoundSets.WOOD, 0.5F);
		kind("copper_powered_rail", Rails.COPPER_POWERED_RAIL, true, BlockSoundSets.COPPER, 0.7F);
		kind("detector_rail", Blocks.DETECTOR_RAIL, true, BlockSoundSets.METAL, 0.7F);
		kind("activator_rail", Blocks.ACTIVATOR_RAIL, true, BlockSoundSets.METAL, 0.7F);
	}

	/** {@code powered}: whether the floor rail lights up, by redstone or, for the detector, by a cart. */
	private static void kind(String name, Block floor, boolean powered, ResourceKey<BlockSoundSet> sound, float strength) {
		CeilingRailBlock ceiling = powered
			? new CeilingRailBlock.Powered(floor, properties("ceiling_" + name, sound, strength))
			: new CeilingRailBlock(floor, properties("ceiling_" + name, sound, strength));
		WallRailBlock wall = powered
			? new WallRailBlock.Powered(floor, properties("wall_" + name, sound, strength))
			: new WallRailBlock(floor, properties("wall_" + name, sound, strength));
		Kind made = new Kind(floor, ceiling, wall);
		BY_FLOOR.put(floor, made);
		CurvedPoweredRailBlock curved = Rails.CURVED.get(floor);
		if (curved != null) BY_FLOOR.put(curved, made);
		BLOCKS.put("ceiling_" + name, ceiling);
		BLOCKS.put("wall_" + name, wall);
	}

	private static BlockBehaviour.Properties properties(String name, ResourceKey<BlockSoundSet> sound, float strength) {
		return BlockBehaviour.Properties.of()
			.setId(ResourceKey.create(Registries.BLOCK, Main.id(name)))
			.noCollision().strength(strength).sound(sound);
	}

	public static void register() {
		UseBlockCallback.EVENT.register(MountedRails::onUse);
	}

	public static boolean isMounted(BlockState state) {
		return state.getBlock() instanceof MountedRailBlock;
	}

	/** Whether this is any rail at all, floor or mounted. */
	public static boolean isTrack(BlockState state) {
		return Rails.isRail(state) || isMounted(state);
	}

	// ---- Joining ----

	/** The ends of the track at {@code pos}, in world coordinates, or none if there is no track. */
	public static List<TrackPath.End> ends(BlockState state, BlockPos pos) {
		if (state.getBlock() instanceof MountedRailBlock mounted) {
			return mounted.path(state).offset(pos).ends();
		}
		if (state.getBlock() instanceof BaseRailBlock rail) {
			RailShape shape = state.getValue(rail.getShapeProperty());
			Pair<Vec3i, Vec3i> exits = AbstractMinecart.exits(shape);
			// Vanilla gives a slope's exits from the block below it: low end down one, high end level.
			int lift = shape.isSlope() ? 1 : 0;
			return List.of(floorEnd(exits.getFirst(), lift).offset(pos), floorEnd(exits.getSecond(), lift).offset(pos));
		}
		return List.of();
	}

	private static final Vec3 FLOOR_UP = new Vec3(0, 1, 0);

	/** A floor rail's end: the middle of a face's bottom edge, or its top edge going uphill. */
	private static TrackPath.End floorEnd(Vec3i exit, int lift) {
		Vec3 out = new Vec3(exit.getX(), 0, exit.getZ()).normalize();
		return new TrackPath.End(new Vec3(0.5 + exit.getX() * 0.5, exit.getY() + lift, 0.5 + exit.getZ() * 0.5), FLOOR_UP, out);
	}

	/** Every block whose corner or face this point lies on, which is every block an end there could join. */
	static List<BlockPos> touching(Vec3 point) {
		List<BlockPos> out = new ArrayList<>(8);
		int[][] axes = {options(point.x), options(point.y), options(point.z)};
		for (int x : axes[0]) for (int y : axes[1]) for (int z : axes[2]) out.add(new BlockPos(x, y, z));
		return out;
	}

	private static int[] options(double v) {
		long whole = Math.round(v);
		if (Math.abs(v - whole) < 1.0E-6) return new int[] {(int) whole - 1, (int) whole};
		return new int[] {(int) Math.floor(v)};
	}

	/** The block of track this end runs on into, as it stands now, or null if it runs off the end. */
	public static @Nullable BlockPos joinedAt(Level level, BlockPos pos, TrackPath.End end) {
		for (BlockPos there : touching(end.point())) {
			if (there.equals(pos)) continue;
			for (TrackPath.End theirs : ends(level.getBlockState(there), there)) {
				if (theirs.meets(end)) return there;
			}
		}
		return null;
	}

	/** The blocks of track this one runs on into. */
	public static List<BlockPos> joinedNeighbours(Level level, BlockPos pos) {
		List<BlockPos> out = new ArrayList<>(2);
		for (TrackPath.End end : ends(level.getBlockState(pos), pos)) {
			BlockPos there = joinedAt(level, pos, end);
			if (there != null) out.add(there);
		}
		return out;
	}

	private static int joinedCount(Level level, BlockPos pos, BlockState state) {
		int count = 0;
		for (TrackPath.End end : ends(state, pos)) {
			if (joinedAt(level, pos, end) != null) count++;
		}
		return count;
	}

	/** Whether some neighbour could be turned to meet this end, whatever shape it holds now. */
	static boolean couldJoin(Level level, BlockPos pos, TrackPath.End end) {
		for (BlockPos there : touching(end.point())) {
			if (there.equals(pos)) continue;
			for (BlockState shape : turnings(level.getBlockState(there))) {
				for (TrackPath.End theirs : ends(shape, there)) {
					if (theirs.meets(end)) return true;
				}
			}
		}
		return false;
	}

	/** Every shape this block of track could be turned to without moving it to another face. */
	public static List<BlockState> shapes(BlockState state) {
		List<BlockState> out = new ArrayList<>();
		if (state.getBlock() instanceof CeilingRailBlock) {
			for (RailShape shape : CeilingRailBlock.TRACK.getPossibleValues()) out.add(state.setValue(CeilingRailBlock.TRACK, shape));
		} else if (state.getBlock() instanceof WallRailBlock) {
			for (WallTrack track : WallTrack.values()) out.add(state.setValue(WallRailBlock.TRACK, track));
		} else if (state.getBlock() instanceof BaseRailBlock rail) {
			Block straight = Rails.straightOf(rail);
			CurvedPoweredRailBlock curved = Rails.CURVED.get(straight);
			if (curved == null) {
				for (RailShape shape : rail.getShapeProperty().getPossibleValues()) out.add(state.setValue(rail.getShapeProperty(), shape));
			} else {
				// A rail that only lies straight (powered, detector, activator) lies straight as
				// itself and curves as its curved form
				Property<RailShape> straightShape = curved.straight().getShapeProperty();
				boolean powered = state.getValue(CurvedPoweredRailBlock.POWERED);
				boolean wet = state.getValue(BaseRailBlock.WATERLOGGED);
				for (RailShape shape : straightShape.getPossibleValues()) {
					out.add(straight.defaultBlockState().setValue(straightShape, shape)
						.setValue(CurvedPoweredRailBlock.POWERED, powered).setValue(BaseRailBlock.WATERLOGGED, wet));
				}
				for (RailShape shape : CurvedPoweredRailBlock.SHAPE.getPossibleValues()) {
					if (!straightShape.getPossibleValues().contains(shape)) {
						out.add(curved.defaultBlockState().setValue(CurvedPoweredRailBlock.SHAPE, shape)
							.setValue(CurvedPoweredRailBlock.POWERED, powered).setValue(BaseRailBlock.WATERLOGGED, wet));
					}
				}
			}
		}
		return out;
	}

	/** Every shape laying track beside this block could turn it to. A junction keeps its own. */
	private static List<BlockState> turnings(BlockState state) {
		if (state.getBlock() instanceof SwitchingRailBlock) return List.of(state);
		List<BlockState> out = shapes(state);
		out.addAll(bends(state));
		return out;
	}

	/** The bends up onto a wall a floor rail could become, one per side; none for anything else. */
	private static List<BlockState> bends(BlockState state) {
		Kind kind = BY_FLOOR.get(state.getBlock());
		if (kind == null || state.getBlock() instanceof SwitchingRailBlock) return List.of();
		List<BlockState> out = new ArrayList<>(4);
		for (Direction facing : Direction.Plane.HORIZONTAL) {
			out.add(kind.wall().defaultBlockState().setValue(WallRailBlock.FACING, facing).setValue(WallRailBlock.TRACK, WallTrack.FROM_FLOOR));
		}
		return out;
	}

	// ---- Laying ----

	/**
	 * A rail held against the underside or the side of a solid block goes on it. Against a wall
	 * or ceiling rail it carries that rail's line on into the next block, wall or no wall behind
	 * it. Against a floor rail, or a face a torch could not stand on, it is laid as before: a
	 * floor rail floating there, which is how a bridge is built out from its last span.
	 */
	private static InteractionResult onUse(Player player, Level level, InteractionHand hand, BlockHitResult hit) {
		if (!(level instanceof ServerLevel server) || player.isSpectator()) return InteractionResult.PASS;
		ItemStack stack = player.getItemInHand(hand);
		if (!(stack.getItem() instanceof BlockItem item)) return InteractionResult.PASS;
		Kind kind = BY_FLOOR.get(item.getBlock());
		if (kind == null) return InteractionResult.PASS;
		Direction face = hit.getDirection();
		BlockPos clicked = hit.getBlockPos();
		BlockState against = level.getBlockState(clicked);

		BlockPos at;
		List<BlockState> preferences;
		if (against.getBlock() instanceof MountedRailBlock) {
			// Held against wall or ceiling track, a rail carries its line on into the next block,
			// with nothing behind it, as a floor rail held against a rail floats out from it
			Direction lying = against.getBlock() instanceof WallRailBlock ? against.getValue(WallRailBlock.FACING) : Direction.UP;
			Direction onward = face.getAxis() != lying.getAxis() ? face : nearestEdge(hit, clicked, lying);
			at = clicked.relative(onward);
			preferences = lying == Direction.UP
				? ceilingPreferences(kind, onward)
				: cornerFirst(level, kind, at, lying, onward, wallPreferences(kind, lying, onward.getAxis() == Direction.Axis.Y));
		} else {
			if (face == Direction.UP || isTrack(against) || !against.isFaceSturdy(level, clicked, face)) return InteractionResult.PASS;
			at = clicked.relative(face);
			preferences = face == Direction.DOWN
				? ceilingPreferences(kind, player.getDirection())
				: wallPreferences(kind, face.getOpposite(), Math.abs(player.getXRot()) > 45);
		}
		if (!level.getBlockState(at).canBeReplaced() || !level.mayInteract(player, at) || !player.mayUseItemAt(at, face, stack)) {
			return InteractionResult.PASS;
		}

		BlockState laid = best(level, at, preferences);
		level.setBlock(at, laid, Block.UPDATE_ALL);
		joinNeighbours(server, at);

		BlockSoundSet sound = laid.getSounds(level);
		sound.placeSound().ifPresent(place -> level.playSound(null, at, place.value(), SoundSource.BLOCKS, (sound.volume() + 1) / 2, sound.pitch() * 0.8F));
		level.gameEvent(player, GameEvent.BLOCK_PLACE, at);
		stack.consume(1, player);
		return InteractionResult.SUCCESS;
	}

	/**
	 * Lay a block of {@code rail}'s wall or ceiling track on past the free end {@code end} of the
	 * mounted track at {@code from}, carrying its line on as a player's rail held against it
	 * does; where it was laid, or null if nothing was. Nothing is laid where the block beyond is
	 * not free or not loaded, for a rail with no wall or ceiling form, for an end that comes
	 * down onto the floor (a floor rail is laid by its own rules), or where no shape there would
	 * meet the end.
	 */
	public static @Nullable BlockPos extend(ServerLevel level, BlockPos from, TrackPath.End end, Block rail) {
		Kind kind = BY_FLOOR.get(rail);
		if (kind == null) return null;
		// Across the end, and half a block in from the face the end lies on
		BlockPos at = BlockPos.containing(end.point().add(end.out().scale(0.5)).add(end.up().scale(0.5)));
		if (at.equals(from) || !level.hasChunkAt(at) || !level.getBlockState(at).canBeReplaced()) return null;
		Direction lying = Direction.getApproximateNearest(end.up().reverse());
		if (lying == Direction.DOWN) return null;
		Direction onward = Direction.getApproximateNearest(end.out());
		List<BlockState> preferences;
		if (lying == Direction.UP) {
			Vec3 flat = end.out().horizontal();
			if (flat.lengthSqr() < 1.0E-6) return null;
			preferences = ceilingPreferences(kind, Direction.getApproximateNearest(flat));
		} else {
			preferences = cornerFirst(level, kind, at, lying, onward, wallPreferences(kind, lying, onward.getAxis() == Direction.Axis.Y));
		}
		BlockState laid = best(level, at, preferences);
		if (ends(laid, at).stream().noneMatch(theirs -> theirs.meets(end))) return null;
		level.setBlock(at, laid, Block.UPDATE_ALL);
		joinNeighbours(level, at);
		BlockSoundSet sound = laid.getSounds(level);
		sound.placeSound().ifPresent(place -> level.playSound(null, at, place.value(), SoundSource.BLOCKS, (sound.volume() + 1) / 2, sound.pitch() * 0.8F));
		level.gameEvent(null, GameEvent.BLOCK_PLACE, at);
		return at;
	}

	/**
	 * Which way along the face it lies on a block of mounted track was aimed at, clicked on its
	 * open face: toward the edge of the block the click was nearest, the way a slab is placed
	 * by the half of the face clicked.
	 */
	private static Direction nearestEdge(BlockHitResult hit, BlockPos clicked, Direction lying) {
		Vec3 off = hit.getLocation().subtract(Vec3.atCenterOf(clicked));
		Direction best = null;
		double bestReach = -1;
		for (Direction side : Direction.values()) {
			if (side.getAxis() == lying.getAxis()) continue;
			double reach = off.dot(Vec3.atLowerCornerOf(side.getUnitVec3i()));
			if (reach > bestReach) {
				best = side;
				bestReach = reach;
			}
		}
		return best;
	}

	/** Every shape a ceiling rail could take, the straight along the player's facing first. */
	private static List<BlockState> ceilingPreferences(Kind kind, Direction looking) {
		List<BlockState> out = new ArrayList<>();
		BlockState base = kind.ceiling().defaultBlockState();
		out.add(base.setValue(CeilingRailBlock.TRACK, looking.getAxis() == Direction.Axis.X ? RailShape.EAST_WEST : RailShape.NORTH_SOUTH));
		out.addAll(shapes(base));
		return out;
	}

	/** Every shape a wall rail could take, up the wall first when the player looks steeply, along it otherwise. */
	private static List<BlockState> wallPreferences(Kind kind, Direction facing, boolean steep) {
		List<BlockState> out = new ArrayList<>();
		BlockState base = kind.wall().defaultBlockState().setValue(WallRailBlock.FACING, facing);
		out.add(base.setValue(WallRailBlock.TRACK, steep ? WallTrack.CLIMB : WallTrack.ALONG));
		out.add(base.setValue(WallRailBlock.TRACK, steep ? WallTrack.ALONG : WallTrack.CLIMB));
		out.addAll(shapes(base));
		return out;
	}

	/**
	 * Wall track carried on along a wall into a corner, a wall standing across its way: the turn
	 * round onto that wall comes first, so the line follows the corner rather than running on
	 * into the wall.
	 */
	private static List<BlockState> cornerFirst(Level level, Kind kind, BlockPos at, Direction lying, Direction onward, List<BlockState> preferences) {
		WallTrack turn = onward == lying.getClockWise() ? WallTrack.RIGHT_CORNER : onward == lying.getCounterClockWise() ? WallTrack.LEFT_CORNER : null;
		BlockPos ahead = at.relative(onward);
		if (turn == null || !level.hasChunkAt(ahead) || !level.getBlockState(ahead).isFaceSturdy(level, ahead, onward.getOpposite())) return preferences;
		List<BlockState> out = new ArrayList<>(preferences.size() + 1);
		out.add(kind.wall().defaultBlockState().setValue(WallRailBlock.FACING, lying).setValue(WallRailBlock.TRACK, turn));
		out.addAll(preferences);
		return out;
	}

	/**
	 * The shape that meets the most track: an end that meets a neighbour as it lies counts
	 * double one that meets a neighbour which could be turned to it. Ties go to the earliest in
	 * {@code preferences}.
	 */
	private static BlockState best(Level level, BlockPos pos, List<BlockState> preferences) {
		BlockState best = preferences.getFirst();
		int bestScore = -1;
		for (BlockState option : preferences) {
			int score = 0;
			for (TrackPath.End end : ends(option, pos)) {
				if (joinedAt(level, pos, end) != null) score += 2;
				else if (couldJoin(level, pos, end)) score += 1;
			}
			if (score > bestScore) {
				best = option;
				bestScore = score;
			}
		}
		return best;
	}

	/**
	 * Turn the track around a newly laid rail to meet it, where that joins a neighbour up more
	 * than it was, and so on along the line from each one turned. A pinned rail keeps its shape.
	 * A floor rail turns among its own shapes, which is how one curves into the bend up a wall
	 * that vanilla's shaping cannot see, and below the foot of a climb it is turned into the bend
	 * itself, the one way a floor rail changes block.
	 */
	public static void joinNeighbours(ServerLevel level, BlockPos laid) {
		Set<BlockPos> turned = new LinkedHashSet<>();
		reshaping++;
		try {
			joinNeighbours(level, laid, RESHAPE_REACH, turned);
		} finally {
			reshaping--;
		}
		if (reshaping > 0) return;
		for (BlockPos pos : turned) level.updateNeighborsAt(pos, level.getBlockState(pos).getBlock());
	}

	/** How far one rail laid turns the track along from it: a climb laid top down, and then some. */
	private static final int RESHAPE_REACH = 16;

	/** How deep in turning track to meet a rail laid the server thread is. */
	private static int reshaping;

	/**
	 * Whether track is being turned to meet a rail laid. Partway through, a bend can look as if
	 * it leads nowhere only because the rail it leads to has not been turned yet; whether it
	 * really does is asked again of every block beside the turned ones once the turning is done.
	 */
	public static boolean reshaping() {
		return reshaping > 0;
	}

	private static void joinNeighbours(ServerLevel level, BlockPos laid, int reach, Set<BlockPos> turned) {
		if (reach <= 0) return;
		for (TrackPath.End end : ends(level.getBlockState(laid), laid)) {
			for (BlockPos there : touching(end.point())) {
				if (!there.equals(laid) && reshape(level, there)) {
					turned.add(there.immutable());
					joinNeighbours(level, there, reach - 1, turned);
				}
			}
		}
	}

	/** Turn this block of track to the shape that joins most, if that joins more than it does now; whether it turned. */
	public static boolean reshape(ServerLevel level, BlockPos pos) {
		BlockState state = level.getBlockState(pos);
		if (!isTrack(state) || RailPins.isPinned(level, pos)) return false;
		int now = joinedCount(level, pos, state);
		BlockState best = state;
		int bestCount = now;
		for (BlockState option : turnings(state)) {
			int count = joinedCount(level, pos, option);
			if (count > bestCount) {
				best = option;
				bestCount = count;
			}
		}
		if (best == state) return false;
		level.setBlock(pos, best, Block.UPDATE_ALL);
		return true;
	}

	/** How a mounted shape reads in a message: "up the wall", "ceiling north_south". */
	public static String shapeName(BlockState state) {
		if (state.getBlock() instanceof CeilingRailBlock) return "ceiling " + state.getValue(CeilingRailBlock.TRACK).getSerializedName();
		return switch (state.getValue(WallRailBlock.TRACK)) {
			case ALONG -> "along the wall";
			case CLIMB -> "up the wall";
			case UP_LEFT -> "left to up";
			case UP_RIGHT -> "right to up";
			case DOWN_LEFT -> "left to down";
			case DOWN_RIGHT -> "right to down";
			case FROM_FLOOR -> "floor to wall";
			case TO_CEILING -> "wall to ceiling";
			case LEFT_CORNER -> "round the corner to the left";
			case RIGHT_CORNER -> "round the corner to the right";
		};
	}

	/** The mounted forms of a floor rail, or null if it has none. */
	public static @Nullable Kind kindOf(Block floor) {
		return BY_FLOOR.get(floor);
	}
}
