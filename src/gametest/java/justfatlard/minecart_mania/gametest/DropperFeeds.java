package justfatlard.minecart_mania.gametest;

import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Function;
import justfatlard.minecart_mania.cart.ChainLinks;
import justfatlard.minecart_mania.cart.WorkingCarts;
import justfatlard.pandorical.gametest.Smoke;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.event.player.UseEntityCallback;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.vehicle.minecart.AbstractMinecart;
import net.minecraft.world.entity.vehicle.minecart.MinecartChest;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.ChestBlockEntity;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.Vec3;

/**
 * A dropper cart drops into a container the way a dropper does: set to its left and rolling past
 * a row of chests, it fills them. A chest cart chained in front of a rail layer is its own train
 * and not a container to fill: the layer lays its rail past the end of the line, and the chest
 * cart stays empty.
 */
public final class DropperFeeds implements FabricClientGameTest {
	private static final String MOD_ID = "minecart-mania-justfatlard";
	private static final int ROW = 10;

	@Override
	public void runTest(ClientGameTestContext context) {
		Smoke.run(context, MOD_ID, session -> {
			BlockPos o = ask(session, server -> session.player().blockPosition().offset(-26, 12, 0));
			int feeder = ask(session, server -> feedChests(server.overworld(), session.player(), o));
			BlockPos line = o.offset(6, 0, 0);
			int[] train = ask(session, server -> layBehindChest(server.overworld(), session.player(), line));
			session.waitTicks(120);
			String failure = ask(session, server -> {
				ServerLevel level = server.overworld();
				if (!(level.getEntity(feeder) instanceof MinecartChest)) return "the dropper cart feeding chests is gone";
				int fed = 0;
				for (int dz = 0; dz > -ROW; dz--) {
					if (level.getBlockEntity(o.offset(-1, 0, dz)) instanceof ChestBlockEntity box) fed += box.countItem(Items.COBBLESTONE);
				}
				if (fed == 0) return "a dropper cart rolling past a row of chests put nothing in them";
				if (!(level.getEntity(train[1]) instanceof MinecartChest ahead)) return "the chest cart in front of the rail layer is gone";
				if (!ahead.isEmpty()) return "the rail layer filled the chest cart of its own train instead of laying rail";
				if (!level.getBlockState(line.offset(0, 0, -6)).is(Blocks.RAIL)) return "the rail layer behind a chest cart laid no rail past the end of the line";
				return null;
			});
			if (failure != null) throw new AssertionError(failure);
		});
		System.out.println("[minecart-mania test] PASSED DropperFeeds");
	}

	/** A level run north with a row of chests along its left, a dropper cart of cobblestone set to its left and rolling. */
	private static int feedChests(ServerLevel level, ServerPlayer player, BlockPos o) {
		clear(level, o);
		for (int dz = -50; dz <= 4; dz++) {
			level.setBlock(o.offset(0, -1, dz), Blocks.STONE.defaultBlockState(), Block.UPDATE_CLIENTS);
			level.setBlock(o.offset(0, 0, dz), Blocks.RAIL.defaultBlockState(), Block.UPDATE_CLIENTS);
		}
		for (int dz = 0; dz > -ROW; dz--) {
			level.setBlock(o.offset(-1, -1, dz), Blocks.STONE.defaultBlockState(), Block.UPDATE_CLIENTS);
			level.setBlock(o.offset(-1, 0, dz), Blocks.CHEST.defaultBlockState(), Block.UPDATE_CLIENTS);
		}
		MinecartChest cart = place(level, player, o);
		cart.setItem(0, new ItemStack(Items.COBBLESTONE, 32));
		WorkingCarts.change(cart, w -> w.withSide(WorkingCarts.Side.LEFT));
		cart.setDeltaMovement(new Vec3(0, 0, -0.3));
		return cart.getId();
	}

	/**
	 * A short run north that ends four rails ahead of a chest cart, a dropper cart of rails
	 * chained behind the chest cart, working forward, both rolling at the end of the line.
	 */
	private static int[] layBehindChest(ServerLevel level, ServerPlayer player, BlockPos o) {
		clear(level, o);
		for (int dz = -50; dz <= 4; dz++) level.setBlock(o.offset(0, -1, dz), Blocks.STONE.defaultBlockState(), Block.UPDATE_CLIENTS);
		for (int dz = -4; dz <= 4; dz++) level.setBlock(o.offset(0, 0, dz), Blocks.RAIL.defaultBlockState(), Block.UPDATE_CLIENTS);
		MinecartChest layer = place(level, player, o);
		layer.setItem(0, new ItemStack(Items.RAIL, 32));

		MinecartChest ahead = EntityTypes.CHEST_MINECART.create(level, EntitySpawnReason.COMMAND);
		if (ahead == null) throw new AssertionError("could not make a chest cart");
		Vec3 at = layer.position().add(0, 0, -1.45);
		ahead.snapTo(at.x, at.y, at.z, 0F, 0F);
		level.addFreshEntity(ahead);
		player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.IRON_CHAIN, 4));
		click(level, player, layer);
		click(level, player, ahead);
		if (!ChainLinks.linked(layer, ahead)) throw new AssertionError("the rail layer would not chain to the chest cart in front");
		layer.setDeltaMovement(new Vec3(0, 0, -0.2));
		ahead.setDeltaMovement(new Vec3(0, 0, -0.2));
		return new int[] {layer.getId(), ahead.getId()};
	}

	private static void clear(ServerLevel level, BlockPos o) {
		for (BlockPos pos : BlockPos.betweenClosed(o.offset(-2, -1, -50), o.offset(2, 4, 4))) {
			level.setBlock(pos, Blocks.AIR.defaultBlockState(), Block.UPDATE_CLIENTS);
		}
	}

	/** A dropper cart put on the rail at {@code o} the way a player puts one. */
	private static MinecartChest place(ServerLevel level, ServerPlayer player, BlockPos o) {
		player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(WorkingCarts.ITEMS.get("dropper_minecart")));
		WorkingCarts.ITEMS.get("dropper_minecart").useOn(new UseOnContext(player, InteractionHand.MAIN_HAND,
			new BlockHitResult(Vec3.atCenterOf(o), Direction.UP, o, false)));
		return level.getEntitiesOfClass(MinecartChest.class, new AABB(o).inflate(1)).stream()
			.findFirst().orElseThrow(() -> new AssertionError("the dropper cart item put no cart on the rail"));
	}

	private static void click(ServerLevel level, ServerPlayer player, AbstractMinecart cart) {
		UseEntityCallback.EVENT.invoker().interact(player, level, InteractionHand.MAIN_HAND, cart, new EntityHitResult(cart));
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
