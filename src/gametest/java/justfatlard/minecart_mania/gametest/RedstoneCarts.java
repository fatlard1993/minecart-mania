package justfatlard.minecart_mania.gametest;

import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Function;
import justfatlard.minecart_mania.cart.WorkingCarts;
import justfatlard.pandorical.gametest.Smoke;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.vehicle.minecart.MinecartChest;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;

/**
 * A dispenser cart set to redstone works on a powered activator rail, once for each time it
 * comes under power, the way a dispenser fires once a pulse: two powered stretches crossed are
 * two arrows, however long each stretch, and the long run of plain rail and the unpowered
 * activator rails between and after them fire nothing.
 */
public final class RedstoneCarts implements FabricClientGameTest {
	private static final String MOD_ID = "minecart-mania-justfatlard";
	private static final int ARROWS = 16;
	private static final int RUN = 70;

	@Override
	public void runTest(ClientGameTestContext context) {
		Smoke.run(context, MOD_ID, session -> {
			BlockPos o = ask(session, server -> session.player().blockPosition().offset(-20, 12, 0));
			int cart = ask(session, server -> lay(server.overworld(), session.player(), o));
			session.waitTicks(220);
			int[] result = ask(session, server -> {
				if (!(server.overworld().getEntity(cart) instanceof MinecartChest dispenser)) throw new AssertionError("the dispenser cart is gone");
				return new int[] {ARROWS - dispenser.getItem(0).getCount(), (int) Math.floor(o.getZ() - dispenser.getZ())};
			});
			if (result[1] < 22) throw new AssertionError("the dispenser cart stopped " + result[1] + " blocks along, short of the last stretch of activator rail");
			if (result[0] != 2) throw new AssertionError("a dispenser cart set to redstone fired " + result[0] + " arrows crossing two powered stretches of activator rail; it should fire two");
		});
		System.out.println("[minecart-mania test] PASSED RedstoneCarts");
	}

	/**
	 * A level run north: plain rail, four activator rails on redstone blocks, plain rail, three
	 * more on redstone blocks, plain rail, three unpowered activator rails, and plain rail on.
	 * Plain rail between keeps each powered stretch's power to itself. A dispenser cart set to
	 * redstone and loaded with arrows rolls along it.
	 */
	private static int lay(ServerLevel level, ServerPlayer player, BlockPos o) {
		for (BlockPos pos : BlockPos.betweenClosed(o.offset(-2, -1, -RUN), o.offset(2, 4, 4))) {
			level.setBlock(pos, Blocks.AIR.defaultBlockState(), Block.UPDATE_CLIENTS);
		}
		for (int dz = -RUN; dz <= 4; dz++) {
			boolean powered = (dz <= -5 && dz >= -8) || (dz <= -12 && dz >= -14);
			boolean activator = powered || (dz <= -18 && dz >= -20);
			level.setBlock(o.offset(0, -1, dz), Blocks.STONE.defaultBlockState(), Block.UPDATE_CLIENTS);
			level.setBlock(o.offset(0, 0, dz), (activator ? Blocks.ACTIVATOR_RAIL : Blocks.RAIL).defaultBlockState(), Block.UPDATE_ALL);
			if (powered) level.setBlock(o.offset(0, -1, dz), Blocks.REDSTONE_BLOCK.defaultBlockState(), Block.UPDATE_ALL);
		}

		player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(WorkingCarts.ITEMS.get("dispenser_minecart")));
		WorkingCarts.ITEMS.get("dispenser_minecart").useOn(new UseOnContext(player, InteractionHand.MAIN_HAND,
			new BlockHitResult(Vec3.atCenterOf(o), Direction.UP, o, false)));
		MinecartChest cart = level.getEntitiesOfClass(MinecartChest.class, new AABB(o).inflate(1)).stream()
			.findFirst().orElseThrow(() -> new AssertionError("the dispenser cart item put no cart on the rail"));
		cart.setItem(0, new ItemStack(Items.ARROW, ARROWS));
		WorkingCarts.change(cart, w -> w.withTrigger(WorkingCarts.Trigger.REDSTONE));
		cart.setDeltaMovement(new Vec3(0, 0, -0.4));
		return cart.getId();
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
		if (thrown.get() != null) throw new AssertionError(thrown.get().getMessage(), thrown.get());
		return answer.get();
	}
}
