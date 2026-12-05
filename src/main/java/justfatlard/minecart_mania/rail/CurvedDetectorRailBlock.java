package justfatlard.minecart_mania.rail;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.InsideBlockEffectApplier;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.BaseRailBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;

/**
 * A detector rail turned round a curve. It is lit by a cart on it, not by redstone, and gives
 * its signal as vanilla's detector does: to every side, strongly to the block under it, and its
 * cart's contents to a comparator.
 */
public class CurvedDetectorRailBlock extends CurvedPoweredRailBlock {
	private static final Direction[] LYING_ON = {Direction.DOWN};

	public CurvedDetectorRailBlock(BaseRailBlock straight, Properties properties) {
		super(straight, properties);
	}

	/** Lit by a cart rather than by redstone: whether one is on it is looked at again. */
	@Override
	protected void updatePower(BlockState state, Level level, BlockPos pos) {
		if (state.is(this)) RailDetection.check(level, pos, state, LYING_ON);
	}

	@Override
	protected void updateState(BlockState state, Level level, BlockPos pos, Block block) {
		// Redstone around it changes nothing; only a cart lights it
	}

	@Override
	protected boolean isSignalSource(BlockState state) {
		return true;
	}

	@Override
	protected int ownSignal(BlockState state, BlockGetter level, BlockPos pos) {
		return RailDetection.signal(state);
	}

	@Override
	protected int getDirectSignal(BlockState state, BlockGetter level, BlockPos pos, Direction direction) {
		return RailDetection.directSignal(state, direction, LYING_ON);
	}

	@Override
	protected void entityInside(BlockState state, Level level, BlockPos pos, Entity entity, InsideBlockEffectApplier effects, boolean isPrecise) {
		if (!state.getValue(POWERED)) RailDetection.check(level, pos, state, LYING_ON);
	}

	@Override
	protected void tick(BlockState state, ServerLevel level, BlockPos pos, RandomSource random) {
		if (state.getValue(POWERED)) RailDetection.check(level, pos, state, LYING_ON);
	}

	@Override
	protected boolean hasAnalogOutputSignal(BlockState state) {
		return true;
	}

	@Override
	protected int getAnalogOutputSignal(BlockState state, Level level, BlockPos pos, Direction direction) {
		return RailDetection.analog(state, level, pos, LYING_ON);
	}
}
