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
 * This mod loads, its mixins bind, and a world comes up with it installed.
 *
 * <p>Nothing is asserted beyond getting there, and getting there proves most of it: a mixin that no
 * longer applies refuses the mod outright, a registration that throws takes the client down, and a
 * datapack that will not parse fails the world. Anything this mod can only be caught doing with a
 * player in hand belongs in the body of {@link Smoke#run}, added here when there is something
 * worth watching for.
 */
public final class SmokeTest implements FabricClientGameTest {
	private static final String MOD_ID = "minecart-mania-justfatlard";

	@Override
	public void runTest(ClientGameTestContext context) {
		Smoke.run(context, "minecart-mania-justfatlard", session -> {
			Item[] rails = {item("wooden_rail"), item("copper_powered_rail"), item("cross_rail"), item("tee_rail")};
			Item[] carts = {item("dropper_minecart"), item("dispenser_minecart")};
			CreativePlacing.check(session, MOD_ID)
				.after(CreativeModeTabs.REDSTONE_BLOCKS, Items.ACTIVATOR_RAIL, rails)
				.after(CreativeModeTabs.REDSTONE_BLOCKS, Items.TNT_MINECART, carts)
				.after(CreativeModeTabs.TOOLS_AND_UTILITIES, Items.ACTIVATOR_RAIL, rails)
				.after(CreativeModeTabs.TOOLS_AND_UTILITIES, Items.TNT_MINECART, carts)
				.verify();
		});
	}

	private static Item item(String name) {
		return Main.ITEMS.get(name);
	}
}
