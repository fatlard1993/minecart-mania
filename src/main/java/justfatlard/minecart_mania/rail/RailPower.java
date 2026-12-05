package justfatlard.minecart_mania.rail;

import java.util.ArrayDeque;
import java.util.HashSet;
import java.util.Set;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.PoweredRailBlock;
import net.minecraft.world.level.block.state.BlockState;
import org.jspecify.annotations.Nullable;

/**
 * How power runs along powered track that is more than one block: a powered rail, its curved
 * form, and its wall and ceiling rails are one line of track to redstone, so power runs from
 * the floor up the wall and over the ceiling as it runs along the floor. An activator rail's
 * forms are one line the same way.
 *
 * <p>A rail is powered by redstone on it, or on a rail of its kind joined to it along the line
 * within {@link #REACH} rails, the reach vanilla gives a powered rail. Only redstone counts,
 * never a rail being lit, so a line cannot keep itself lit once the redstone is gone.
 */
public final class RailPower {
	private RailPower() {}

	public static final int REACH = 8;

	/**
	 * The line of track taking redstone power a block is part of, or null if it takes none: a
	 * powered or activator rail, straight, curved, or on a wall or ceiling. Gold and copper
	 * powered rails are one line, so power runs from one onto the other; an activator rail is a
	 * line of its own, as in vanilla. A detector is lit by carts, not redstone, and is none.
	 */
	public static @Nullable Block kind(BlockState state) {
		Block rail = Rails.railOf(state);
		if (rail == Rails.COPPER_POWERED_RAIL) return Blocks.POWERED_RAIL;
		return rail instanceof PoweredRailBlock ? rail : null;
	}

	/** Whether redstone reaches {@code start}: on it, or on joined track of the same kind within {@code reach} rails of it. */
	public static boolean reaches(Level level, BlockPos start, int reach) {
		Block kind = kind(level.getBlockState(start));
		if (kind == null) return false;
		Set<BlockPos> seen = new HashSet<>();
		ArrayDeque<BlockPos> frontier = new ArrayDeque<>();
		frontier.add(start);
		seen.add(start);
		for (int depth = 0; depth <= reach && !frontier.isEmpty(); depth++) {
			ArrayDeque<BlockPos> next = new ArrayDeque<>();
			for (BlockPos pos : frontier) {
				if (kind(level.getBlockState(pos)) != kind) continue;
				if (level.hasNeighborSignal(pos)) return true;
				for (BlockPos joined : MountedRails.joinedNeighbours(level, pos)) {
					if (seen.add(joined)) next.add(joined);
				}
			}
			frontier = next;
		}
		return false;
	}
}
