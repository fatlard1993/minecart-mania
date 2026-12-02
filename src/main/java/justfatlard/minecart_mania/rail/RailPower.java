package justfatlard.minecart_mania.rail;

import java.util.ArrayDeque;
import java.util.HashSet;
import java.util.Set;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.PoweredRailBlock;
import net.minecraft.world.level.block.state.BlockState;
import org.jspecify.annotations.Nullable;

/**
 * How power runs along powered track that is more than one block: a powered rail, its curved
 * form, and its wall and ceiling rails are one line of track to redstone, so power runs from
 * the floor up the wall and over the ceiling as it runs along the floor.
 *
 * <p>A rail is powered by redstone on it, or on a rail of its kind joined to it along the line
 * within {@link #REACH} rails, the reach vanilla gives a powered rail. Only redstone counts,
 * never a rail being lit, so a line cannot keep itself lit once the redstone is gone.
 */
public final class RailPower {
	private RailPower() {}

	public static final int REACH = 8;

	/** The powered rail a block of powered track is a kind of, or null if it takes no power. */
	public static @Nullable Block kind(BlockState state) {
		Block block = state.getBlock();
		if (block instanceof PoweredRailBlock) return block;
		if (block instanceof CurvedPoweredRailBlock curved) return curved.straight();
		if (block instanceof MountedRailBlock mounted && state.hasProperty(MountedRailBlock.POWERED)) return mounted.floor();
		return null;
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
