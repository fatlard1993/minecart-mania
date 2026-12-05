package justfatlard.minecart_mania.rail;

import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.Container;
import net.minecraft.world.entity.EntitySelector;
import net.minecraft.world.entity.vehicle.minecart.AbstractMinecart;
import net.minecraft.world.entity.vehicle.minecart.MinecartCommandBlock;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.phys.AABB;

/**
 * A detector rail that is not vanilla's block: curved, or on a wall or a ceiling. It works as
 * vanilla's does. A cart on it powers it, it gives a full signal and powers strongly the block
 * it lies on, a comparator reads the cart's contents through it, and once lit it looks again
 * every second until the cart has gone.
 *
 * <p>Vanilla's detector powers the block under it; one of these powers every block it lies on,
 * which is the wall or the ceiling it hangs from.
 */
public final class RailDetection {
	private RailDetection() {}

	/** How often a lit detector looks for its cart, in ticks: vanilla's. */
	private static final int CHECK_PERIOD = 20;

	/** The full signal a lit detector gives every side. */
	public static int signal(BlockState state) {
		return state.getValue(BlockStateProperties.POWERED) ? 15 : 0;
	}

	/** The strong signal a lit detector gives the blocks it lies on, asked from {@code direction}. */
	public static int directSignal(BlockState state, Direction direction, Direction[] lyingOn) {
		if (!state.getValue(BlockStateProperties.POWERED)) return 0;
		for (Direction side : lyingOn) {
			if (side == direction.getOpposite()) return 15;
		}
		return 0;
	}

	/**
	 * Whether a cart is on the detector now, and if that has changed, light it or put it out and
	 * tell the blocks around it and around the blocks it lies on.
	 */
	public static void check(Level level, BlockPos pos, BlockState state, Direction[] lyingOn) {
		if (level.isClientSide() || !level.getBlockState(pos).is(state.getBlock())) return;
		boolean was = state.getValue(BlockStateProperties.POWERED);
		boolean now = !carts(level, pos, lyingOn, AbstractMinecart.class, false).isEmpty();
		Block block = state.getBlock();
		if (now != was) {
			BlockState next = state.setValue(BlockStateProperties.POWERED, now);
			level.setBlockAndUpdate(pos, next);
			updateAround(level, pos, block, lyingOn);
			level.setBlocksDirty(pos, state, next);
		}
		if (now) level.scheduleTick(pos, block, CHECK_PERIOD);
		level.updateNeighbourForOutputSignal(pos, block);
	}

	/** Tell the blocks around a detector, and around each block it lies on, that its signal changed. */
	public static void updateAround(Level level, BlockPos pos, Block block, Direction[] lyingOn) {
		level.updateNeighborsAt(pos, block);
		for (Direction side : lyingOn) level.updateNeighborsAt(pos.relative(side), block);
	}

	/** What a comparator reads from a lit detector: a command block cart's successes, or a container cart's fill. */
	public static int analog(BlockState state, Level level, BlockPos pos, Direction[] lyingOn) {
		if (!state.getValue(BlockStateProperties.POWERED)) return 0;
		List<MinecartCommandBlock> command = carts(level, pos, lyingOn, MinecartCommandBlock.class, false);
		if (!command.isEmpty()) return command.getFirst().getCommandBlock().getSuccessCount();
		List<AbstractMinecart> containers = carts(level, pos, lyingOn, AbstractMinecart.class, true);
		if (!containers.isEmpty()) return AbstractContainerMenu.getRedstoneSignalFromContainer((Container) containers.getFirst());
		return 0;
	}

	private static <T extends AbstractMinecart> List<T> carts(Level level, BlockPos pos, Direction[] lyingOn, Class<T> type, boolean containers) {
		return level.getEntitiesOfClass(type, searchBox(pos, lyingOn), containers ? EntitySelector.CONTAINER_ENTITY_SELECTOR : entity -> true);
	}

	/**
	 * Where a cart on the detector is: vanilla's box, the middle of the block drawn in by a fifth
	 * on every side, reaching out to each face the rail lies on. On a floor that is vanilla's
	 * exactly.
	 */
	static AABB searchBox(BlockPos pos, Direction[] lyingOn) {
		AABB box = new AABB(pos).deflate(0.2);
		for (Direction side : lyingOn) {
			box = box.expandTowards(side.getStepX() * 0.2, side.getStepY() * 0.2, side.getStepZ() * 0.2);
		}
		return box;
	}
}
