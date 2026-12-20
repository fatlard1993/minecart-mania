package justfatlard.minecart_mania.gametest;

import justfatlard.minecart_mania.integration.Station;
import justfatlard.pandorical.api.PandoricalApi;
import justfatlard.pandorical.gametest.Pictures;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestServerConnection;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestServerContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Vec3i;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.phys.Vec3;

/**
 * The picture of the railway station for the village page: the plains station put up through
 * Village Builder's own placement beside a village house, a cart waiting at the platform, and the
 * mason on it.
 */
public final class StationShowcase implements FabricClientGameTest {
	private static final long SEED = 20261218L;
	private static final Identifier NEIGHBOUR = Identifier.withDefaultNamespace("village/plains/houses/plains_small_house_1");

	@Override
	public void runTest(ClientGameTestContext context) {
		// Only a picture comes of this, so without -Ppictures its world is not built at all.
		if (!Pictures.wanted()) return;
		try (TestSingleplayerContext world = Pictures.world(context, SEED)) {
			TestServerContext server = world.getServer();
			TestServerConnection connection = world.getConnection();
			connection.waitForChunksRender();
			// The copper powered rail is drawn by Pandorical's client.
			server.waitFor(s -> PandoricalApi.isAvailable(connection.getServerPlayer()));
			Pictures.stage(context, server, Pictures.MORNING);

			Vec3[] frame = server.computeOnServer(s -> {
				ServerLevel level = s.overworld();
				BlockPos spawn = connection.getServerPlayer().blockPosition();
				BlockPos site = Pictures.flattest(level, spawn, "minecraft:plains", 64, 24);
				if (site == null) site = Pictures.dryGround(level, spawn.getX(), spawn.getZ(), 24);
				if (site == null) throw new AssertionError("no ground for a station near spawn");
				site = Pictures.ground(level, site.getX(), site.getZ());
				Pictures.clearAround(level, site, 30, 16);
				Identifier station = Station.template("plains");
				Vec3i size = level.getStructureTemplateManager().get(station).orElseThrow().getSize();
				// Level grass all round, so the line and the houses stand on the ground.
				for (BlockPos pos : BlockPos.betweenClosed(site.offset(-16, -1, -14), site.offset(size.getX() + 10, -1, size.getZ() + 14))) {
					for (int down = 1; down <= 3; down++) level.setBlock(pos.below(down), Blocks.DIRT.defaultBlockState(), 2 | 16);
					level.setBlock(pos, Blocks.GRASS_BLOCK.defaultBlockState(), 2 | 16);
					for (int up = 1; up <= 20; up++) level.setBlock(pos.above(up), Blocks.AIR.defaultBlockState(), 2 | 16);
				}
				if (!justfatlard.village_builder.Main.BUILDING_MANAGER.placeTemplate(level, site, station, site, Rotation.NONE)) {
					throw new AssertionError("Village Builder could not build the station at " + site);
				}
				// A village house behind the platform, so the station stands in a village.
				BlockPos next = site.offset(-3, 0, size.getZ() + 3);
				if (!justfatlard.village_builder.Main.BUILDING_MANAGER.placeTemplate(level, next, NEIGHBOUR, site, Rotation.NONE)) {
					throw new AssertionError("the house behind the station was not built at " + next);
				}
				return new Vec3[] {
					Vec3.atBottomCenterOf(site.above()),
					new Vec3(site.getX() + size.getX() / 2.0, site.getY() + 1.5, site.getZ() + size.getZ() / 2.0)
				};
			});
			Vec3 corner = frame[0];
			// The cart waits on the copper rail, in the middle of the line, and the mason on the platform.
			server.runCommand("summon minecraft:minecart %s %s %s".formatted(corner.x + 5.0, corner.y, corner.z));
			villager(server, corner.add(3.0, 0, 2.0), "minecraft:mason", 220);
			villager(server, corner.add(7.0, 0, 1.6), "minecraft:none", 240);

			Pictures.look(server, frame[1].add(9.0, 4.0, -12.0), frame[1]);
			Pictures.shoot(context, connection, "station");
		}
	}

	private static void villager(TestServerContext server, Vec3 at, String profession, float yaw) {
		server.runCommand(("summon minecraft:villager %s %s %s {NoAI:1b,Rotation:[%sf,0f],"
			+ "VillagerData:{profession:\"%s\",level:2,type:\"minecraft:plains\"}}")
			.formatted(at.x, at.y, at.z, yaw, profession));
	}
}
