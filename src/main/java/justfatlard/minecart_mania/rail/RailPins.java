package justfatlard.minecart_mania.rail;

import com.mojang.serialization.Codec;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.WeakHashMap;
import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import it.unimi.dsi.fastutil.longs.LongSet;
import justfatlard.minecart_mania.Main;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;

/**
 * Which rails a player has shaped by hand, per world.
 *
 * <p>Kept beside the world rather than in the block, because a vanilla rail's states are fixed
 * and every client knows them: one more property on {@code minecraft:rail} would renumber every
 * block state a vanilla client thinks it knows. A pin is dropped the moment the block there is
 * no longer a rail, floor or mounted, so a broken and relaid track starts unpinned.
 */
public final class RailPins {
	private RailPins() {}

	private static final AttachmentType<List<Long>> PINS = AttachmentRegistry.createPersistent(
		Identifier.fromNamespaceAndPath(Main.MOD_ID, "rail_pins"), Codec.LONG.listOf());

	/**
	 * Loads the class, which is what registers {@link #PINS}. It must happen at init: a world reads
	 * its attachments as it opens, long before a rail is next touched, and drops any it does not
	 * know, so every pin was forgotten at each restart.
	 */
	public static void init() {}

	/**
	 * The saved list as a set, built the first time a world is asked. Every rail that reshapes asks,
	 * and a scan of the list made that cost grow with every rail ever shaped by hand in the world.
	 */
	private static final Map<ServerLevel, LongSet> lookup = new WeakHashMap<>();

	private static synchronized LongSet lookup(ServerLevel level) {
		return lookup.computeIfAbsent(level, l -> new LongOpenHashSet(l.getAttachedOrElse(PINS, List.of())));
	}

	public static boolean isPinned(ServerLevel level, BlockPos pos) {
		if (!lookup(level).contains(pos.asLong())) return false;
		if (!MountedRails.isTrack(level.getBlockState(pos))) {
			unpin(level, pos);
			return false;
		}
		return true;
	}

	public static void pin(ServerLevel level, BlockPos pos) {
		if (!lookup(level).add(pos.asLong())) return;
		List<Long> pins = new ArrayList<>(level.getAttachedOrElse(PINS, List.of()));
		pins.add(pos.asLong());
		level.setAttached(PINS, pins);
	}

	public static void unpin(ServerLevel level, BlockPos pos) {
		if (!lookup(level).remove(pos.asLong())) return;
		List<Long> pins = new ArrayList<>(level.getAttachedOrElse(PINS, List.of()));
		pins.remove(Long.valueOf(pos.asLong()));
		level.setAttached(PINS, pins);
	}
}
