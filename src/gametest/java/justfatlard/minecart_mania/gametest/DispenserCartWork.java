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
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.vehicle.minecart.MinecartChest;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.CropBlock;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;

/**
 * A dispenser cart does what a dispenser does with what it carries, not only what it can shoot:
 * loaded with bone meal and set to work to its right, it rolls past a row of wheat just planted
 * and leaves it grown, with no bone meal lying about on the ground.
 */
public final class DispenserCartWork implements FabricClientGameTest {
	private static final String MOD_ID = "minecart-mania-justfatlard";
	private static final int BONE_MEAL = 16;
	private static final int ROW = 20;

	@Override
	public void runTest(ClientGameTestContext context) {
		Smoke.run(context, MOD_ID, session -> {
			BlockPos o = ask(session, server -> session.player().blockPosition().offset(-14, 12, 0));
			int cart = ask(session, server -> lay(server.overworld(), session.player(), o));
			session.waitTicks(120);
			String failure = ask(session, server -> {
				ServerLevel level = server.overworld();
				if (!(level.getEntity(cart) instanceof MinecartChest dispenser)) return "the dispenser cart is gone";
				if (dispenser.getItem(0).getCount() >= BONE_MEAL) return "the dispenser cart never used its bone meal";
				int grown = 0;
				for (int dz = 0; dz > -ROW; dz--) {
					var crop = level.getBlockState(o.offset(1, 0, dz));
					if (crop.getBlock() instanceof CropBlock && crop.getValue(CropBlock.AGE) > 0) grown++;
				}
				if (grown == 0) return "the dispenser cart used its bone meal and no wheat beside the line grew";
				AABB around = AABB.encapsulatingFullBlocks(o.offset(-3, -1, -ROW - 20), o.offset(3, 4, 4));
				if (!level.getEntitiesOfClass(ItemEntity.class, around, item -> item.getItem().is(Items.BONE_MEAL)).isEmpty()) {
					return "the dispenser cart threw its bone meal on the ground instead of using it";
				}
				return null;
			});
			if (failure != null) throw new AssertionError(failure);
		});
		System.out.println("[minecart-mania test] PASSED DispenserCartWork");
	}

	/**
	 * A level iron run north with a row of wheat just planted along its right, a dispenser cart
	 * put on it the way a player puts one, loaded with bone meal, set to its right and rolling.
	 */
	private static int lay(ServerLevel level, ServerPlayer player, BlockPos o) {
		for (BlockPos pos : BlockPos.betweenClosed(o.offset(-3, -1, -ROW - 30), o.offset(3, 4, 4))) {
			level.setBlock(pos, Blocks.AIR.defaultBlockState(), Block.UPDATE_CLIENTS);
		}
		for (int dz = -ROW - 30; dz <= 4; dz++) {
			level.setBlock(o.offset(0, -1, dz), Blocks.STONE.defaultBlockState(), Block.UPDATE_CLIENTS);
			level.setBlock(o.offset(0, 0, dz), Blocks.RAIL.defaultBlockState(), Block.UPDATE_CLIENTS);
		}
		for (int dz = 0; dz > -ROW; dz--) {
			level.setBlock(o.offset(1, -1, dz), Blocks.FARMLAND.defaultBlockState(), Block.UPDATE_CLIENTS);
			level.setBlock(o.offset(1, 0, dz), Blocks.WHEAT.defaultBlockState(), Block.UPDATE_CLIENTS);
		}

		player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(WorkingCarts.ITEMS.get("dispenser_minecart")));
		WorkingCarts.ITEMS.get("dispenser_minecart").useOn(new UseOnContext(player, InteractionHand.MAIN_HAND,
			new BlockHitResult(Vec3.atCenterOf(o), Direction.UP, o, false)));
		MinecartChest cart = level.getEntitiesOfClass(MinecartChest.class, new AABB(o).inflate(1)).stream()
			.findFirst().orElseThrow(() -> new AssertionError("the dispenser cart item put no cart on the rail"));
		cart.setItem(0, new ItemStack(Items.BONE_MEAL, BONE_MEAL));
		WorkingCarts.change(cart, w -> new WorkingCarts.Work(w.kind(), WorkingCarts.Side.RIGHT, 2));
		cart.setDeltaMovement(new Vec3(0, 0, -0.3));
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
