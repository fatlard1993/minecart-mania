package justfatlard.minecart_mania.gametest;

import java.util.concurrent.atomic.AtomicBoolean;
import justfatlard.pandorical.gametest.Smoke;
import net.minecraft.core.BlockPos;
import net.minecraft.core.SectionPos;

/** Ground to build on, loaded and kept loaded, for tests that put buildings up away from the player. */
final class Sites {
	private Sites() {}

	/** Force-loads the chunks between two corners, and waits until every one of them is in. */
	static void load(Smoke.Session session, BlockPos from, BlockPos to) {
		int x0 = Math.min(from.getX(), to.getX()) - 16, x1 = Math.max(from.getX(), to.getX()) + 16;
		int z0 = Math.min(from.getZ(), to.getZ()) - 16, z1 = Math.max(from.getZ(), to.getZ()) + 16;
		session.onServer(server -> {
			for (int cx = SectionPos.blockToSectionCoord(x0); cx <= SectionPos.blockToSectionCoord(x1); cx++) {
				for (int cz = SectionPos.blockToSectionCoord(z0); cz <= SectionPos.blockToSectionCoord(z1); cz++) {
					server.overworld().setChunkForced(cx, cz, true);
				}
			}
		});
		AtomicBoolean ready = new AtomicBoolean();
		for (int tries = 0; tries < 120 && !ready.get(); tries++) {
			session.waitTicks(10);
			session.onServer(server -> {
				boolean all = true;
				for (int cx = SectionPos.blockToSectionCoord(x0); cx <= SectionPos.blockToSectionCoord(x1) && all; cx++) {
					for (int cz = SectionPos.blockToSectionCoord(z0); cz <= SectionPos.blockToSectionCoord(z1) && all; cz++) {
						all = server.overworld().hasChunk(cx, cz);
					}
				}
				ready.set(all);
			});
		}
		if (!ready.get()) throw new AssertionError("the ground at " + from + " to " + to + " never loaded");
	}
}
