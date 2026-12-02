package justfatlard.minecart_mania.rail;

import java.util.ArrayDeque;
import java.util.HashSet;
import java.util.Set;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.block.BaseRailBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.PoweredRailBlock;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.level.block.state.properties.EnumProperty;
import net.minecraft.world.level.block.state.properties.Property;
import net.minecraft.world.level.block.state.properties.RailShape;

/**
 * A powered rail turned round a curve.
 *
 * <p>A powered rail only lies straight or sloped, and its states are vanilla's: every client
 * knows them, so a curve cannot be added to them. Where a powered rail would curve, it is this
 * block instead, which takes every shape a plain rail does, and it goes back to the powered
 * rail when it straightens. It drops and picks as that rail and runs at its speed, the way a
 * wall rail stands for its floor rail.
 *
 * <p>Not a {@code PoweredRailBlock}: that class fixes its shape to the straight ones and reads
 * them everywhere. It takes power the way one does, from redstone on it or along a line of
 * powered rail of its own kind, straight or curved, eight rails at most, passing only through
 * rails already powered.
 */
public class CurvedPoweredRailBlock extends BaseRailBlock {
	public static final EnumProperty<RailShape> SHAPE = BlockStateProperties.RAIL_SHAPE;
	public static final BooleanProperty POWERED = BlockStateProperties.POWERED;
	private static final int POWER_REACH = 8;

	private final PoweredRailBlock straight;

	public CurvedPoweredRailBlock(PoweredRailBlock straight, Properties properties) {
		super(false, properties);
		this.straight = straight;
		registerDefaultState(stateDefinition.any().setValue(SHAPE, RailShape.NORTH_EAST).setValue(POWERED, false).setValue(WATERLOGGED, false));
	}

	/** The powered rail this one is. */
	public PoweredRailBlock straight() {
		return straight;
	}

	@Override
	public Property<RailShape> getShapeProperty() {
		return SHAPE;
	}

	@Override
	protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
		builder.add(SHAPE, POWERED, WATERLOGGED);
	}

	@Override
	protected ItemStack getCloneItemStack(LevelReader level, BlockPos pos, BlockState state, boolean includeData) {
		return new ItemStack(straight);
	}

	@Override
	protected BlockState updateState(BlockState state, Level level, BlockPos pos, boolean movedByPiston) {
		BlockState placed = super.updateState(state, level, pos, movedByPiston);
		updatePower(level.getBlockState(pos), level, pos);
		return placed;
	}

	@Override
	protected void updateState(BlockState state, Level level, BlockPos pos, Block block) {
		updatePower(state, level, pos);
	}

	@Override
	protected void affectNeighborsAfterRemoval(BlockState state, ServerLevel level, BlockPos pos, boolean movedByPiston) {
		super.affectNeighborsAfterRemoval(state, level, pos, movedByPiston);
		if (!movedByPiston) {
			level.updateNeighborsAt(pos, this);
			level.updateNeighborsAt(pos.below(), this);
		}
	}

	private void updatePower(BlockState state, Level level, BlockPos pos) {
		if (level.isClientSide() || !state.is(this)) return;
		boolean powered = level.hasNeighborSignal(pos) || signalAlongLine(level, pos, POWER_REACH);
		if (powered != state.getValue(POWERED)) {
			level.setBlockAndUpdate(pos, state.setValue(POWERED, powered));
			level.updateNeighborsAt(pos.below(), this);
		}
	}

	/**
	 * Whether redstone reaches a powered rail of this kind joined to {@code start}, through
	 * joined rails of the kind that are powered, within {@code reach} rails.
	 */
	public boolean signalAlongLine(Level level, BlockPos start, int reach) {
		Set<BlockPos> seen = new HashSet<>();
		ArrayDeque<BlockPos> frontier = new ArrayDeque<>();
		seen.add(start);
		for (BlockPos joined : MountedRails.joinedNeighbours(level, start)) {
			if (seen.add(joined)) frontier.add(joined);
		}
		for (int depth = 1; depth <= reach && !frontier.isEmpty(); depth++) {
			ArrayDeque<BlockPos> next = new ArrayDeque<>();
			for (BlockPos pos : frontier) {
				BlockState state = level.getBlockState(pos);
				if (!sameKind(state) || !state.getValue(POWERED)) continue;
				if (level.hasNeighborSignal(pos)) return true;
				for (BlockPos joined : MountedRails.joinedNeighbours(level, pos)) {
					if (seen.add(joined)) next.add(joined);
				}
			}
			frontier = next;
		}
		return false;
	}

	/** A powered rail of the same kind as this one, straight or curved. */
	private boolean sameKind(BlockState state) {
		return state.is(this) || state.is(straight);
	}

	@Override
	protected BlockState rotate(BlockState state, Rotation rotation) {
		return state.setValue(SHAPE, rotate(state.getValue(SHAPE), rotation));
	}

	@Override
	protected BlockState mirror(BlockState state, Mirror mirror) {
		return state.setValue(SHAPE, mirror(state.getValue(SHAPE), mirror));
	}
}
