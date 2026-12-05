package justfatlard.minecart_mania.rail;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.block.BaseRailBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.level.block.state.properties.EnumProperty;
import net.minecraft.world.level.block.state.properties.Property;
import net.minecraft.world.level.block.state.properties.RailShape;

/**
 * A powered rail turned round a curve, or an activator rail; {@link CurvedDetectorRailBlock}
 * is the detector's.
 *
 * <p>These rails only lie straight or sloped, and their states are vanilla's: every client
 * knows them, so a curve cannot be added to them. Where one would curve, it is this block
 * instead, which takes every shape a plain rail does, and it goes back to the straight rail
 * when it straightens. It drops and picks as that rail and runs at its speed, the way a wall
 * rail stands for its floor rail.
 *
 * <p>Not a {@code PoweredRailBlock}: that class fixes its shape to the straight ones and reads
 * them everywhere. It takes power as {@link RailPower} says, along the line of track of its
 * kind.
 */
public class CurvedPoweredRailBlock extends BaseRailBlock {
	public static final EnumProperty<RailShape> SHAPE = BlockStateProperties.RAIL_SHAPE;
	public static final BooleanProperty POWERED = BlockStateProperties.POWERED;

	private final BaseRailBlock straight;

	public CurvedPoweredRailBlock(BaseRailBlock straight, Properties properties) {
		super(false, properties);
		this.straight = straight;
		registerDefaultState(stateDefinition.any().setValue(SHAPE, RailShape.NORTH_EAST).setValue(POWERED, false).setValue(WATERLOGGED, false));
	}

	/** The straight rail this one is. */
	public BaseRailBlock straight() {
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

	/** Set {@link #POWERED} to what it should be now. */
	protected void updatePower(BlockState state, Level level, BlockPos pos) {
		if (level.isClientSide() || !state.is(this)) return;
		boolean powered = RailPower.reaches(level, pos, RailPower.REACH);
		if (powered != state.getValue(POWERED)) {
			level.setBlockAndUpdate(pos, state.setValue(POWERED, powered));
			level.updateNeighborsAt(pos.below(), this);
		}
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
