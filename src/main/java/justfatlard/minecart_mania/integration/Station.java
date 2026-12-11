package justfatlard.minecart_mania.integration;

import java.lang.reflect.Constructor;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import justfatlard.minecart_mania.Main;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;

/**
 * A railway station for Village Builder's villages to build: a covered platform beside a short
 * stretch of line open at both ends, a copper powered rail in it worked by a lever on the platform,
 * benches, a chest of railway stores, and the stonecutter of the mason who teaches the railway.
 *
 * <p>One template per village biome ({@code generate_station.py} writes them), each tied to its
 * biome so a village builds the station that matches its houses. All five share one limit group,
 * so a village builds one station whatever its biome. The stonecutter is a mason's job site, so it
 * answers a village that is short of professions.
 *
 * <p>Reflection, as lets-cook's smokehouse and village-mail's post office register theirs: nothing
 * here names a Village Builder type, so the mod builds and runs without it. The surface reached:
 * <ul>
 *   <li>{@code VillageBuilderAPI#registerStructurePersistent(Identifier, String, Set, List, Set, int, String, int)},
 *       the limited overload; a template id is placed as a template</li>
 *   <li>{@code VillageNeedsAnalyzer$VillageNeed}</li>
 *   <li>{@code StructureType$MaterialRequirement(Item, int)}</li>
 * </ul>
 */
public final class Station {
	private Station() {}

	public static final String[] BIOMES = {"plains", "taiga", "snowy", "savanna", "desert"};

	/** Every station counts against this, so a village has one. */
	public static final String LIMIT_GROUP = Main.MOD_ID + ":station";

	/** The template is 11 by 6; a building turned a quarter needs the longer side both ways. */
	private static final int CLEARANCE = 11;

	public static Identifier template(String biome) {
		return Main.id("station_" + biome);
	}

	public static void register() {
		if (!FabricLoader.getInstance().isModLoaded("village-builder")) return;

		try {
			Class<?> api = Class.forName("justfatlard.village_builder.api.VillageBuilderAPI");
			@SuppressWarnings({"unchecked", "rawtypes"})
			Class<Enum> need = (Class<Enum>) Class.forName("justfatlard.village_builder.village.VillageNeedsAnalyzer$VillageNeed");
			@SuppressWarnings("unchecked")
			Set<Object> needs = Set.of(Enum.valueOf(need, "PROFESSION"), Enum.valueOf(need, "UTILITY"));
			Constructor<?> requirement = Class.forName(
				"justfatlard.village_builder.building.StructureType$MaterialRequirement")
				.getDeclaredConstructor(Item.class, int.class);
			Method registerLimited = api.getMethod("registerStructurePersistent",
				Identifier.class, String.class, Set.class, List.class, Set.class, int.class, String.class, int.class);

			for (String biome : BIOMES) {
				List<Object> requirements = new ArrayList<>();
				for (Map.Entry<Item, Integer> each : materials(biome).entrySet()) {
					requirements.add(requirement.newInstance(each.getKey(), each.getValue()));
				}
				registerLimited.invoke(null, template(biome), "Railway Station", needs,
					requirements, Set.of(biome), CLEARANCE, LIMIT_GROUP, 1);
			}
			Main.LOGGER.info("[{}] Registered the railway station with Village Builder, {} biomes", Main.MOD_ID, BIOMES.length);
		} catch (ReflectiveOperationException e) {
			Main.LOGGER.warn("[{}] Village Builder is installed but its structure API is not the one expected; "
				+ "villages will not build railway stations ({})", Main.MOD_ID, e.toString());
		}
	}

	/**
	 * What the builders gather, roughly what each biome's template is made of: the stairs and slabs
	 * of the canopy counted as the planks they are cut from, the rails and lanterns as their iron,
	 * the ballast and the stonecutter as cobblestone.
	 */
	static Map<Item, Integer> materials(String biome) {
		Map<Item, Integer> m = new LinkedHashMap<>();
		switch (biome) {
			case "taiga" -> {
				m.put(Items.SPRUCE_PLANKS, 130);
				m.put(Items.SPRUCE_LOG, 34);
				m.put(Items.COBBLESTONE, 24);
			}
			case "snowy" -> {
				m.put(Items.SPRUCE_PLANKS, 130);
				m.put(Items.SPRUCE_LOG, 34);
				m.put(Items.COBBLESTONE, 14);
			}
			case "savanna" -> {
				m.put(Items.ACACIA_PLANKS, 130);
				m.put(Items.ACACIA_LOG, 34);
				m.put(Items.TERRACOTTA, 9);
				m.put(Items.COBBLESTONE, 14);
			}
			case "desert" -> {
				m.put(Items.SANDSTONE, 170);
				m.put(Items.COBBLESTONE, 14);
			}
			default -> {
				m.put(Items.OAK_PLANKS, 130);
				m.put(Items.OAK_LOG, 34);
				m.put(Items.COBBLESTONE, 24);
			}
		}
		if (!biome.equals("desert")) m.put(Items.GLASS_PANE, 2);
		m.put(Items.IRON_INGOT, 6);
		return m;
	}
}
