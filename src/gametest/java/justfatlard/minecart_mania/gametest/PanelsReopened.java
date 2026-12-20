package justfatlard.minecart_mania.gametest;

import java.util.Map;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Function;
import justfatlard.minecart_mania.cart.FurnaceControls;
import justfatlard.minecart_mania.cart.WorkingCarts;
import justfatlard.pandorical.api.PandoricalApi;
import justfatlard.pandorical.gametest.Smoke;
import justfatlard.pandorical.protocol.ScreenActionC2S;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.vehicle.minecart.MinecartChest;
import net.minecraft.world.entity.vehicle.minecart.MinecartFurnace;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;

/**
 * A furnace cart's panel and a working cart's, each opened again while open, still answer a press
 * after the client's close of the panel they replaced arrives: that close is the old panel's, and
 * must not take the new one with it.
 */
public final class PanelsReopened implements FabricClientGameTest {
	private static final String MOD_ID = "minecart-mania-justfatlard";

	@Override
	public void runTest(ClientGameTestContext context) {
		Smoke.run(context, MOD_ID, session -> {
			String failure = ask(session, server -> {
				ServerLevel level = server.overworld();
				ServerPlayer player = session.player();
				BlockPos o = player.blockPosition().offset(3, 0, 0);

				MinecartFurnace furnace = EntityTypes.FURNACE_MINECART.create(level, EntitySpawnReason.COMMAND);
				furnace.setPos(Vec3.atBottomCenterOf(o));
				level.addFreshEntity(furnace);
				boolean on = FurnaceControls.of(furnace).on();
				String stale = reopenThenClose(player, () -> FurnaceControls.openScreen(player, furnace));
				if (stale != null) return "the furnace panel " + stale;
				press(player, "toggle");
				if (FurnaceControls.of(furnace).on() == on) return "a press on a furnace panel opened again went nowhere once the old panel's close arrived";
				player.closeContainer();

				BlockPos rail = o.offset(0, 0, 3);
				level.setBlock(rail.below(), Blocks.STONE.defaultBlockState(), Block.UPDATE_CLIENTS);
				level.setBlock(rail, Blocks.RAIL.defaultBlockState(), Block.UPDATE_CLIENTS);
				player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(WorkingCarts.ITEMS.get("dropper_minecart")));
				WorkingCarts.ITEMS.get("dropper_minecart").useOn(new UseOnContext(player, InteractionHand.MAIN_HAND,
					new BlockHitResult(Vec3.atCenterOf(rail), Direction.UP, rail, false)));
				MinecartChest dropper = level.getEntitiesOfClass(MinecartChest.class, new AABB(rail).inflate(1)).stream()
					.findFirst().orElse(null);
				if (dropper == null) return "the dropper cart item put no cart on the rail";
				int interval = WorkingCarts.workOf(dropper).interval();
				stale = reopenThenClose(player, () -> WorkingCarts.openScreen(player, dropper));
				if (stale != null) return "the working cart panel " + stale;
				press(player, "more");
				if (WorkingCarts.workOf(dropper).interval() == interval) return "a press on a working cart panel opened again went nowhere once the old panel's close arrived";
				player.closeContainer();
				return null;
			});
			if (failure != null) throw new AssertionError(failure);
		});
		System.out.println("[minecart-mania test] PASSED PanelsReopened");
	}

	/** Open, open again, then deliver the client's close for the first: the shape of a panel replaced while open. */
	private static String reopenThenClose(ServerPlayer player, Runnable open) {
		open.run();
		String first = PandoricalApi.screensImpl().openScreenId(player.getUUID());
		if (first == null) return "did not open";
		open.run();
		if (PandoricalApi.screensImpl().openScreenId(player.getUUID()) == null) return "did not open again";
		PandoricalApi.screensImpl().handleAction(player, new ScreenActionC2S(first, "_screen", "close", Map.of()));
		return null;
	}

	private static void press(ServerPlayer player, String component) {
		String screen = PandoricalApi.screensImpl().openScreenId(player.getUUID());
		if (screen == null) return;
		PandoricalApi.screensImpl().handleAction(player, new ScreenActionC2S(screen, component, "click", Map.of()));
	}

	private static <T> T ask(Smoke.Session session, Function<MinecraftServer, T> question) {
		AtomicReference<T> answer = new AtomicReference<>();
		AtomicReference<Throwable> thrown = new AtomicReference<>();
		session.onServer(server -> {
			try {
				answer.set(question.apply(server));
			} catch (Throwable e) {
				thrown.set(e);
			}
		});
		if (thrown.get() != null) throw new AssertionError(thrown.get());
		return answer.get();
	}
}
