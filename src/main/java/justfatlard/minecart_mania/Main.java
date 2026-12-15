package justfatlard.minecart_mania;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import justfatlard.minecart_mania.cart.ChainLinks;
import justfatlard.minecart_mania.cart.FurnaceControls;
import justfatlard.minecart_mania.cart.WorkingCarts;
import justfatlard.minecart_mania.cart.Handbrake;
import justfatlard.minecart_mania.rail.MountedRails;
import justfatlard.minecart_mania.rail.RailCycling;
import justfatlard.minecart_mania.rail.Rails;
import justfatlard.pandorical.api.BlockRegistration;
import justfatlard.pandorical.api.ItemRegistration;
import justfatlard.pandorical.api.PandoricalApi;
import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.creativetab.v1.CreativeModeTabEvents;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.CreativeModeTab;
import net.minecraft.world.item.CreativeModeTabs;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.PoweredRailBlock;

public class Main implements ModInitializer {
	public static final String MOD_ID = "minecart-mania-justfatlard";
	public static final org.slf4j.Logger LOGGER = org.slf4j.LoggerFactory.getLogger(MOD_ID);

	/** Every block this mod adds, by name, with the vanilla block a Pandorical client stands in with. */
	private static final Map<String, Block> BLOCKS = new LinkedHashMap<>();
	private static final Map<String, String> BASES = new LinkedHashMap<>();
	public static final Map<String, Item> ITEMS = new LinkedHashMap<>();

	public static Identifier id(String path) {
		return Identifier.fromNamespaceAndPath(MOD_ID, path);
	}

	@Override
	public void onInitialize() {
		// A rail a player can stand on. Floating track is only worth laying if you can walk it,
		// and vanilla's rails have no collision at all: a bridge of rail was a bridge you fell
		// through. Pandorical carries the rule to the client, which is what makes standing on
		// one predict right; without it the server would hold a player up and the client would
		// keep dropping them.
		if (PandoricalApi.isAvailable()) PandoricalApi.content().solidRails();

		block("wooden_rail", Rails.WOODEN_RAIL, "minecraft:rail");
		block("copper_powered_rail", Rails.COPPER_POWERED_RAIL, "minecraft:powered_rail");
		block("cross_rail", Rails.CROSS_RAIL, "minecraft:rail");
		block("tee_rail", Rails.TEE_RAIL, "minecraft:rail");

		for (var entry : BLOCKS.entrySet()) {
			String name = entry.getKey();
			Block block = entry.getValue();
			Registry.register(BuiltInRegistries.BLOCK, id(name), block);
			BlockItem item = new BlockItem(block, new Item.Properties()
				.setId(ResourceKey.create(Registries.ITEM, id(name)))
				.useBlockDescriptionPrefix());
			Registry.register(BuiltInRegistries.ITEM, id(name), item);
			// What vanilla's own registration does for a block item and Registry.register does
			// not: without it the block answers asItem() with air and pick-block gives nothing.
			item.registerBlocks(Item.BY_BLOCK, item);
			ITEMS.put(name, item);

			PandoricalApi.content().registerBlock(MOD_ID + ":" + name, new BlockRegistration()
				.baseBlock(BASES.get(name))
				.interactive()
				.model(MOD_ID + ":block/" + name));
			PandoricalApi.content().registerItem(MOD_ID + ":" + name, new ItemRegistration()
				.model(MOD_ID + ":item/" + name));
		}
		// Powered, detector and activator rails round a curve: blocks with no item of their own,
		// which the straight rail turns into where it curves and drops as again. The plain rail
		// stands in for them because its shape is the only vanilla one with the curves; with any
		// other the client rebuilds shape as bare numbers, which nothing reading rail shapes can read.
		for (var curved : Rails.CURVED_BY_NAME.entrySet()) {
			Registry.register(BuiltInRegistries.BLOCK, id(curved.getKey()), curved.getValue());
			PandoricalApi.content().registerBlock(MOD_ID + ":" + curved.getKey(), new BlockRegistration()
				.baseBlock("minecraft:rail"));
		}
		// Rails on walls and ceilings: blocks with no item of their own, laid by the floor rail's
		// item against a wall or a ceiling and dropping it again
		for (var entry : MountedRails.BLOCKS.entrySet()) {
			Registry.register(BuiltInRegistries.BLOCK, id(entry.getKey()), entry.getValue());
			PandoricalApi.content().registerBlock(MOD_ID + ":" + entry.getKey(), new BlockRegistration()
				.baseBlock(standIn(entry.getValue().floor())));
		}
		// The carts: plain items, each placing a vanilla cart entity with a note on it
		Map<String, Item> carts = new LinkedHashMap<>(WorkingCarts.ITEMS);
		for (var entry : carts.entrySet()) {
			Registry.register(BuiltInRegistries.ITEM, id(entry.getKey()), entry.getValue());
			ITEMS.put(entry.getKey(), entry.getValue());
			PandoricalApi.content().registerItem(MOD_ID + ":" + entry.getKey(), new ItemRegistration()
				.model(MOD_ID + ":item/" + entry.getKey()));
		}
		// The mod's own assets, and the vanilla rail models it redraws in three dimensions.
		PandoricalApi.content().registerModAssets(MOD_ID);

		// Its attachment must be registered before a world opens and reads its pins back.
		justfatlard.minecart_mania.rail.RailPins.init();
		RailCycling.register();
		MountedRails.register();
		justfatlard.minecart_mania.cart.SurfaceRide.register();
		justfatlard.minecart_mania.cart.Jumps.register();
		Handbrake.register();
		ChainLinks.register();
		FurnaceControls.register();
		WorkingCarts.register();
		justfatlard.minecart_mania.cart.DirectionMarkers.register();
		if (net.fabricmc.loader.api.FabricLoader.getInstance().isModLoaded("block-tip")) {
			justfatlard.minecart_mania.integration.WorkingCartTips.register();
		}
		// Isolated in its own class and only reached from here: it refers to Village Quests types
		// directly, so it must not load without that mod.
		if (net.fabricmc.loader.api.FabricLoader.getInstance().isModLoaded("village-quests-justfatlard")) {
			justfatlard.minecart_mania.integration.MasonLessons.register();
		}
		justfatlard.minecart_mania.integration.Station.register();
		net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> {
			Handbrake.forget(handler.getPlayer().getUUID());
			FurnaceControls.forgetPlayer(handler.getPlayer().getUUID());
			WorkingCarts.forgetPlayer(handler.getPlayer().getUUID());
		});
		// A singleplayer world opened after this one starts with none of this one's carts.
		net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents.SERVER_STOPPED.register(server -> {
			justfatlard.minecart_mania.cart.Headings.clear();
			FurnaceControls.clear();
			WorkingCarts.clear();
			justfatlard.minecart_mania.cart.DirectionMarkers.clear();
			justfatlard.minecart_mania.cart.TntVolley.clear();
			justfatlard.minecart_mania.cart.SurfaceRide.clear();
			justfatlard.minecart_mania.cart.Jumps.clear();
		});

		// Beside vanilla's rails and carts, in both tabs that list them
		for (ResourceKey<CreativeModeTab> tab : List.of(CreativeModeTabs.REDSTONE_BLOCKS, CreativeModeTabs.TOOLS_AND_UTILITIES)) {
			CreativeModeTabEvents.modifyOutputEvent(tab).register(output -> {
				output.insertAfter(Items.ACTIVATOR_RAIL, BLOCKS.keySet().stream().map(name -> new ItemStack(ITEMS.get(name))).toList());
				output.insertAfter(Items.TNT_MINECART, WorkingCarts.ITEMS.values().stream().map(ItemStack::new).toList());
			});
		}

		LOGGER.info("Loaded");
	}

	/** The vanilla rail a curved or mounted form of this floor rail stands in with on a Pandorical client. */
	private static String standIn(Block floor) {
		if (floor == Blocks.DETECTOR_RAIL) return "minecraft:detector_rail";
		if (floor == Blocks.ACTIVATOR_RAIL) return "minecraft:activator_rail";
		if (floor instanceof PoweredRailBlock) return "minecraft:powered_rail";
		return "minecraft:rail";
	}

	private static void block(String name, Block block, String base) {
		BLOCKS.put(name, block);
		BASES.put(name, base);
	}
}
