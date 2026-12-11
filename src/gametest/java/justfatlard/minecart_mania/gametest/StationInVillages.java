package justfatlard.minecart_mania.gametest;

import justfatlard.minecart_mania.Main;
import justfatlard.minecart_mania.integration.Station;
import justfatlard.minecart_mania.rail.Rails;
import justfatlard.pandorical.gametest.Smoke;
import justfatlard.village_builder.building.StructureEntry;
import justfatlard.village_builder.village.VillageNeedsAnalyzer;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.LeverBlock;
import net.minecraft.world.level.block.PoweredRailBlock;
import net.minecraft.world.level.block.entity.ChestBlockEntity;
import net.minecraft.world.level.block.state.BlockState;

/**
 * A village with Village Builder can build a railway station: one per biome is in its build list,
 * all of them one per village and answering a village short of professions, and each goes up
 * through Village Builder's own placement with its mason's stonecutter, its stores chest, a line of
 * rail, and a brake rail its lever really works.
 */
public final class StationInVillages implements FabricClientGameTest {
	@Override
	public void runTest(ClientGameTestContext context) {
		Smoke.run(context, Main.MOD_ID, session -> {
			if (!FabricLoader.getInstance().isModLoaded("village-builder")) {
				throw new AssertionError("village-builder is not loaded beside the mod: the station is not tested");
			}
			BlockPos[] standing = new BlockPos[1];
			// The player is the server's, and only to be asked on its thread.
			session.onServer(server -> standing[0] = session.player().blockPosition());
			BlockPos spawn = standing[0];
			Sites.load(session, spawn.offset(-80, 0, 24), spawn.offset(80, 0, 24));
			BlockPos[] levers = new BlockPos[Station.BIOMES.length];
			session.onServer(server -> {
				ServerLevel level = server.overworld();
				for (int index = 0; index < Station.BIOMES.length; index++) {
					String biome = Station.BIOMES[index];
					Identifier id = Station.template(biome);
					StructureEntry entry = justfatlard.village_builder.Main.STRUCTURE_REGISTRY.get(id);
					if (entry == null) throw new AssertionError("the " + biome + " station is not in Village Builder's list");
					if (!entry.fitsInBiome(biome) || entry.biomePreferences().size() != 1) {
						throw new AssertionError("the " + biome + " station is offered in " + entry.biomePreferences());
					}
					if (!entry.limitGroup().equals(Station.LIMIT_GROUP) || entry.maxPerVillage() != 1) {
						throw new AssertionError("the " + biome + " station is not one per village: "
							+ entry.limitGroup() + " x" + entry.maxPerVillage());
					}
					if (!entry.satisfiesNeed(VillageNeedsAnalyzer.VillageNeed.PROFESSION)) {
						throw new AssertionError("the " + biome + " station does not answer a need for work");
					}

					BlockPos at = spawn.offset(-64 + 32 * index, 0, 24);
					if (!justfatlard.village_builder.Main.BUILDING_MANAGER.placeTemplate(level, at, id, at)) {
						throw new AssertionError("Village Builder could not place the " + biome + " station");
					}
					levers[index] = expectBuilt(level, at, biome);
					BlockPos lever = levers[index];
					level.setBlock(lever, level.getBlockState(lever).setValue(LeverBlock.POWERED, true), 3);
				}
			});
			session.waitTicks(2);
			session.onServer(server -> {
				ServerLevel level = server.overworld();
				for (int index = 0; index < Station.BIOMES.length; index++) {
					if (!brakeBeside(level, levers[index]).getValue(PoweredRailBlock.POWERED)) {
						throw new AssertionError("the " + Station.BIOMES[index] + " station's lever does not power its brake rail");
					}
				}
			});
		});
	}

	/** One stonecutter, a chest of railway stores, a line of rail, and the lever by its brake. */
	private static BlockPos expectBuilt(ServerLevel level, BlockPos at, String biome) {
		int stonecutters = 0;
		int rails = 0;
		boolean stores = false;
		BlockPos lever = null;
		for (BlockPos pos : BlockPos.betweenClosed(at.offset(-12, -4, -12), at.offset(12, 16, 12))) {
			BlockState state = level.getBlockState(pos);
			if (state.is(Blocks.STONECUTTER)) stonecutters++;
			if (state.is(Blocks.RAIL)) rails++;
			if (state.is(Blocks.LEVER)) lever = pos.immutable();
			if (level.getBlockEntity(pos) instanceof ChestBlockEntity chest && chest.getLootTable() != null
					&& chest.getLootTable().identifier().equals(Main.id("chests/station"))) {
				stores = true;
			}
		}
		if (stonecutters != 1) throw new AssertionError("the " + biome + " station has " + stonecutters + " stonecutters");
		if (!stores) throw new AssertionError("the " + biome + " station has no chest of railway stores");
		if (rails < 10) throw new AssertionError("the " + biome + " station has " + rails + " rails, not a line of them");
		if (lever == null) throw new AssertionError("the " + biome + " station has no lever");
		if (brakeBeside(level, lever).getValue(PoweredRailBlock.POWERED)) {
			throw new AssertionError("the " + biome + " station's brake rail is powered before its lever is pulled");
		}
		return lever;
	}

	private static BlockState brakeBeside(ServerLevel level, BlockPos lever) {
		for (Direction side : Direction.Plane.HORIZONTAL) {
			BlockState state = level.getBlockState(lever.relative(side));
			if (state.is(Rails.COPPER_POWERED_RAIL)) return state;
		}
		throw new AssertionError("there is no copper powered rail beside the station's lever at " + lever);
	}
}
