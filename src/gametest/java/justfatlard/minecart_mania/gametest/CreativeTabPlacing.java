package justfatlard.minecart_mania.gametest;

import justfatlard.minecart_mania.Main;
import justfatlard.pandorical.gametest.CreativePlacing;
import justfatlard.pandorical.gametest.Smoke;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.minecraft.world.item.CreativeModeTabs;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;

/**
 * The mod's rails and carts sit beside vanilla's in the creative tabs that list them, Redstone
 * Blocks and Tools and Utilities: the rails straight after the activator rail, the carts straight
 * after the minecart with TNT.
 */
public final class CreativeTabPlacing implements FabricClientGameTest {
	private static final String MOD_ID = "minecart-mania-justfatlard";

	@Override
	public void runTest(ClientGameTestContext context) {
		Smoke.run(context, MOD_ID, session -> {
			Item[] rails = {item("wooden_rail"), item("copper_powered_rail"), item("cross_rail"), item("tee_rail")};
			Item[] carts = {item("dropper_minecart"), item("dispenser_minecart")};
			CreativePlacing.check(session, MOD_ID)
				.after(CreativeModeTabs.REDSTONE_BLOCKS, Items.ACTIVATOR_RAIL, rails)
				.after(CreativeModeTabs.REDSTONE_BLOCKS, Items.TNT_MINECART, carts)
				.after(CreativeModeTabs.TOOLS_AND_UTILITIES, Items.ACTIVATOR_RAIL, rails)
				.after(CreativeModeTabs.TOOLS_AND_UTILITIES, Items.TNT_MINECART, carts)
				.verify();
		});
		System.out.println("[minecart-mania test] PASSED CreativeTabPlacing");
	}

	private static Item item(String name) {
		return Main.ITEMS.get(name);
	}
}
