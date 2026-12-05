package justfatlard.minecart_mania.rail;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.EnumProperty;
import net.minecraft.world.level.redstone.Orientation;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * A rail on a wall: along it, up it, turning between the two, bending onto it from the floor
 * and off it onto the ceiling, or round the inside corner onto the wall beside it.
 *
 * <p>{@code facing} is the side of this block the wall is on.
 *
 * <p>A bend whose far end loses its track straightens back: off the floor into the floor rail it
 * was, onto the ceiling into a plain climb. A pinned bend stays.
 */
public class WallRailBlock extends MountedRailBlock {
	public static final EnumProperty<Direction> FACING = BlockStateProperties.HORIZONTAL_FACING;
	public static final EnumProperty<WallTrack> TRACK = EnumProperty.create("track", WallTrack.class);
	private static final Vec3 CENTRE = new Vec3(0.5, 0.5, 0.5);
	private static final Vec3 UP = new Vec3(0, 1, 0);

	public WallRailBlock(Block floor, Properties properties) {
		super(floor, properties);
		registerDefaultState(stateDefinition.any().setValue(FACING, Direction.NORTH).setValue(TRACK, WallTrack.ALONG));
	}

	@Override
	protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
		builder.add(FACING, TRACK);
	}

	@Override
	public TrackPath path(BlockState state) {
		return path(state.getValue(FACING), state.getValue(TRACK));
	}

	static TrackPath path(Direction facing, WallTrack track) {
		Vec3 wall = Vec3.atLowerCornerOf(facing.getUnitVec3i());
		Vec3 right = Vec3.atLowerCornerOf(facing.getClockWise().getUnitVec3i()).scale(0.5);
		Vec3 up = UP.scale(0.5);
		Vec3 face = CENTRE.add(wall.scale(0.5));
		Vec3 out = wall.reverse();
		Vec3 floorEdge = new Vec3(0.5, 0, 0.5).subtract(wall.scale(0.5));
		Vec3 ceilingEdge = new Vec3(0.5, 1, 0.5).subtract(wall.scale(0.5));
		// The corner of the block opposite the two walls' corner, which a turn onto the next wall curves about
		Vec3 behindRight = CENTRE.subtract(wall.scale(0.5)).subtract(right);
		Vec3 behindLeft = CENTRE.subtract(wall.scale(0.5)).add(right);
		return switch (track) {
			case ALONG -> TrackPath.line(face.subtract(right), face.add(right), out);
			case CLIMB -> TrackPath.line(face.subtract(up), face.add(up), out);
			case UP_LEFT -> TrackPath.line(face.subtract(right), face.add(up), out);
			case UP_RIGHT -> TrackPath.line(face.add(right), face.add(up), out);
			case DOWN_LEFT -> TrackPath.line(face.subtract(right), face.subtract(up), out);
			case DOWN_RIGHT -> TrackPath.line(face.add(right), face.subtract(up), out);
			case FROM_FLOOR -> TrackPath.arc(floorEdge, face.add(up), ceilingEdge);
			case TO_CEILING -> TrackPath.arc(face.subtract(up), ceilingEdge, floorEdge);
			case RIGHT_CORNER -> TrackPath.arc(face.subtract(right), CENTRE.add(right).subtract(wall.scale(0.5)), behindRight);
			case LEFT_CORNER -> TrackPath.arc(face.add(right), CENTRE.subtract(right).subtract(wall.scale(0.5)), behindLeft);
		};
	}

	@Override
	protected void neighborChanged(BlockState state, Level level, BlockPos pos, Block block, @Nullable Orientation orientation, boolean movedByPiston) {
		if (level instanceof ServerLevel server && straighten(state, server, pos)) return;
		super.neighborChanged(state, level, pos, block, orientation, movedByPiston);
	}

	/** Straighten a bend that leads nowhere; whether it did. */
	private boolean straighten(BlockState state, ServerLevel level, BlockPos pos) {
		WallTrack track = state.getValue(TRACK);
		if (track != WallTrack.FROM_FLOOR && track != WallTrack.TO_CEILING) return false;
		if (RailPins.isPinned(level, pos) || MountedRails.reshaping()) return false;
		TrackPath.End bentTo = path(state).offset(pos).ends().getLast();
		if (MountedRails.joinedAt(level, pos, bentTo) != null) return false;
		level.setBlock(pos, track == WallTrack.FROM_FLOOR ? floor().defaultBlockState() : state.setValue(TRACK, WallTrack.CLIMB), Block.UPDATE_ALL);
		return true;
	}

	@Override
	protected Direction[] lyingOn(BlockState state) {
		Direction facing = state.getValue(FACING);
		return switch (state.getValue(TRACK)) {
			case FROM_FLOOR -> new Direction[] {Direction.DOWN, facing};
			case TO_CEILING -> new Direction[] {facing, Direction.UP};
			case RIGHT_CORNER -> new Direction[] {facing, facing.getClockWise()};
			case LEFT_CORNER -> new Direction[] {facing, facing.getCounterClockWise()};
			default -> new Direction[] {facing};
		};
	}

	/** A wall rail with redstone, for the powered rails. */
	public static class Powered extends WallRailBlock {
		public Powered(Block floor, Properties properties) {
			super(floor, properties);
			registerDefaultState(defaultBlockState().setValue(POWERED, false));
		}

		@Override
		protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
			builder.add(FACING, TRACK, POWERED);
		}
	}
}
