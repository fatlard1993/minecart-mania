package justfatlard.minecart_mania.gametest;

import java.util.List;
import justfatlard.minecart_mania.Main;
import justfatlard.minecart_mania.cart.DirectionMarkers;
import justfatlard.pandorical.gametest.Smoke;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Display;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.AABB;

/** Carts with arrows go out of reach with the land they stand on, the server goes on, and each has one arrow on coming back. */
public final class CartsLeftBehind implements FabricClientGameTest {
	private static final int CARTS = 4;

	@Override
	public void runTest(ClientGameTestContext context) {
		Smoke.run(context, Main.MOD_ID, session -> {
			BlockPos[] at = new BlockPos[1];
			session.onServer(server -> {
				ServerLevel level = server.overworld();
				BlockPos far = session.player().blockPosition().offset(1600, 0, 0);
				at[0] = new BlockPos((far.getX() >> 4 << 4) + 3, 200, (far.getZ() >> 4 << 4) + 3);
				level.setChunkForced(far.getX() >> 4, far.getZ() >> 4, true);
				for (int i = 0; i < CARTS; i++) {
					BlockPos rail = at[0].offset(i * 2, 0, 0);
					level.setBlockAndUpdate(rail.below(), Blocks.STONE.defaultBlockState());
					level.setBlockAndUpdate(rail, Blocks.RAIL.defaultBlockState());
				}
			});
			session.waitTicks(20);
			session.onServer(server -> {
				ServerLevel level = server.overworld();
				for (int i = 0; i < CARTS; i++) {
					Entity cart = EntityTypes.FURNACE_MINECART.create(level, EntitySpawnReason.COMMAND);
					cart.setPos(at[0].getX() + i * 2 + 0.5, at[0].getY() + 0.1, at[0].getZ() + 0.5);
					level.addFreshEntity(cart);
				}
			});
			session.waitTicks(20);
			session.onServer(server -> {
				int arrows = arrows(server.overworld(), at[0]).size();
				if (arrows != CARTS) throw new AssertionError(CARTS + " furnace carts wear " + arrows + " arrows, so this shows nothing");
				server.overworld().setChunkForced(at[0].getX() >> 4, at[0].getZ() >> 4, false);
			});
			session.waitTicks(60);
			session.onServer(server -> {
				if (!arrows(server.overworld(), at[0]).isEmpty()) throw new AssertionError("the carts are still within reach, so this shows nothing");
				server.overworld().setChunkForced(at[0].getX() >> 4, at[0].getZ() >> 4, true);
			});
			session.waitTicks(40);
			session.onServer(server -> {
				int arrows = arrows(server.overworld(), at[0]).size();
				if (arrows != CARTS) throw new AssertionError(CARTS + " furnace carts came back with " + arrows + " arrows");
				server.overworld().setChunkForced(at[0].getX() >> 4, at[0].getZ() >> 4, false);
			});
		});
	}

	private static List<Display.ItemDisplay> arrows(ServerLevel level, BlockPos at) {
		return level.getEntitiesOfClass(Display.ItemDisplay.class, new AABB(at).inflate(12), one -> one.entityTags().contains(DirectionMarkers.TAG));
	}
}
