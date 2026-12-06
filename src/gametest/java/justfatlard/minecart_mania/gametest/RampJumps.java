package justfatlard.minecart_mania.gametest;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Function;
import justfatlard.minecart_mania.cart.ChainLinks;
import justfatlard.pandorical.gametest.Smoke;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.event.player.UseEntityCallback;
import net.minecraft.core.BlockPos;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.vehicle.minecart.AbstractMinecart;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.BaseRailBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.PoweredRailBlock;
import net.minecraft.world.level.block.RailBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.RailShape;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.Vec3;

/**
 * Jumps off the top of a slope. A cart driven along lit gold rail east and up a lit powered slope
 * that ends in the air flies off the top, high and on, and comes down on the rail laid beyond the
 * gap, riding on along it, never back toward the ramp. The same slope with ground beyond its top
 * is a climb onto a ledge, and the cart rolls onto the ledge without leaving it; with rail beyond
 * its top it is a climb that levels off, and the cart stays on its rails.
 *
 * <p>The same three again with a chained train of four, a pig riding the second cart: over the
 * gap every cart flies, none is hauled back toward the ramp, the chain holds its length in the
 * air, and the whole train comes down on the rail beyond still chained, the pig unhurt and still
 * aboard. Onto a ledge and up a climb that levels off no cart of the train leaves the track.
 */
public final class RampJumps implements FabricClientGameTest {
	private static final String MOD_ID = "minecart-mania-justfatlard";
	private static final int RAMP = 8;
	private static final int GAP = 3;
	private static final int LENGTH = 70;
	private static final int RUN_IN = 8;
	private static final int TRAIN = 4;
	private static final double LINK = 1.45;

	@Override
	public void runTest(ClientGameTestContext context) {
		Smoke.run(context, MOD_ID, session -> {
			BlockPos o = ask(session, server -> session.player().blockPosition().offset(-40, 14, -40));
			BlockPos[] origins = new BlockPos[6];
			for (int i = 0; i < origins.length; i++) origins[i] = o.offset(0, 0, 6 * i);
			Beyond[] beyonds = {Beyond.GAP, Beyond.GROUND, Beyond.RAIL, Beyond.GAP, Beyond.GROUND, Beyond.RAIL};
			int[][] carts = ask(session, server -> {
				ServerLevel level = server.overworld();
				int[][] out = new int[origins.length][];
				for (int i = 0; i < origins.length; i++) out[i] = site(level, session.player(), origins[i], beyonds[i], i < 3 ? 1 : TRAIN);
				return out;
			});
			int pig = ask(session, server -> {
				var cart = server.overworld().getEntity(carts[3][1]);
				var rider = cart == null ? null : cart.getFirstPassenger();
				return rider == null ? -1 : rider.getId();
			});
			if (pig < 0) throw new AssertionError("the pig would not ride the chained train");

			double[][] highest = new double[origins.length][];
			double[][] furthest = new double[origins.length][];
			boolean[][] backed = new boolean[origins.length][];
			for (int i = 0; i < origins.length; i++) {
				highest[i] = new double[carts[i].length];
				furthest[i] = new double[carts[i].length];
				backed[i] = new boolean[carts[i].length];
				java.util.Arrays.fill(highest[i], Double.NEGATIVE_INFINITY);
				java.util.Arrays.fill(furthest[i], Double.NEGATIVE_INFINITY);
			}
			double shortest = Double.POSITIVE_INFINITY, longest = 0;
			for (int tick = 0; tick < 200; tick++) {
				session.waitTicks(1);
				Vec3[][] at = ask(session, server -> {
					Vec3[][] out = new Vec3[carts.length][];
					for (int i = 0; i < carts.length; i++) {
						out[i] = new Vec3[carts[i].length];
						for (int k = 0; k < carts[i].length; k++) {
							var cart = server.overworld().getEntity(carts[i][k]);
							out[i][k] = cart == null ? null : cart.position();
						}
					}
					return out;
				});
				for (int i = 0; i < at.length; i++) {
					for (int k = 0; k < at[i].length; k++) {
						if (at[i][k] == null) continue;
						highest[i][k] = Math.max(highest[i][k], at[i][k].y);
						if (furthest[i][k] > o.getX() + RAMP + 1 && at[i][k].x < furthest[i][k] - 1) backed[i][k] = true;
						furthest[i][k] = Math.max(furthest[i][k], at[i][k].x);
					}
				}
				// The train over the gap: once its first cart is off the top, every link holds its length
				if (furthest[3][0] > o.getX() + RAMP + 1) {
					for (int k = 0; k + 1 < at[3].length; k++) {
						if (at[3][k] == null || at[3][k + 1] == null) continue;
						double d = at[3][k].distanceTo(at[3][k + 1]);
						shortest = Math.min(shortest, d);
						longest = Math.max(longest, d);
					}
				}
			}

			double top = o.getY() + 1;
			List<String> failures = new ArrayList<>();
			if (highest[0][0] < top + 1.5) failures.add("a cart driven fast up a lit powered slope ending in the air did not jump: highest " + (highest[0][0] - top) + " over the top");
			if (backed[0][0]) failures.add("a jumping cart came back toward the ramp");
			failures.addAll(ask(session, server -> landed(server.overworld(), o, carts[0], "the jumping cart")));
			if (highest[1][0] > top + 1.0) failures.add("a cart climbing onto a ledge jumped off it: highest " + (highest[1][0] - top) + " over the top");
			if (highest[2][0] > top + 1.0) failures.add("a cart on a climb that levels off left its rails: highest " + (highest[2][0] - top) + " over the top");

			for (int k = 0; k < TRAIN; k++) {
				if (highest[3][k] < top + 1.5) failures.add("cart " + (k + 1) + " of a chained train did not jump with it: highest " + (highest[3][k] - top) + " over the top");
				if (backed[3][k]) failures.add("cart " + (k + 1) + " of a chained train in the air was hauled back toward the ramp");
				if (highest[4][k] > top + 1.0) failures.add("cart " + (k + 1) + " of a chained train climbing onto a ledge jumped off it: highest " + (highest[4][k] - top) + " over the top");
				if (highest[5][k] > top + 1.0) failures.add("cart " + (k + 1) + " of a chained train on a climb that levels off left its rails: highest " + (highest[5][k] - top) + " over the top");
			}
			if (shortest < 1.0) failures.add("a chained train going over a jump piled up: two carts came within " + shortest);
			if (longest > 2.3) failures.add("a chained train going over a jump stretched: two carts went " + longest + " apart");
			failures.addAll(ask(session, server -> {
				ServerLevel level = server.overworld();
				List<String> out = new ArrayList<>(landed(level, o, carts[3], "the chained train's cart"));
				for (int k = 0; k + 1 < TRAIN; k++) {
					if (level.getEntity(carts[3][k]) instanceof AbstractMinecart a && level.getEntity(carts[3][k + 1]) instanceof AbstractMinecart b && !ChainLinks.linked(a, b)) {
						out.add("the chain between carts " + (k + 1) + " and " + (k + 2) + " of a train that jumped came apart");
					}
				}
				if (!(level.getEntity(pig) instanceof LivingEntity rider)) out.add("the pig riding the jump is gone");
				else {
					if (rider.getHealth() < rider.getMaxHealth()) out.add("the pig riding the jump was hurt: " + rider.getHealth() + " of " + rider.getMaxHealth());
					if (rider.getVehicle() == null || rider.getVehicle().getId() != carts[3][1]) out.add("the pig riding the jump came out of its cart");
				}
				return out;
			}));
			if (!failures.isEmpty()) throw new AssertionError(String.join("\n", failures));
		});
		System.out.println("[minecart-mania test] PASSED RampJumps");
	}

	/** Every cart past the gap and on the rail beyond it. */
	private static List<String> landed(ServerLevel level, BlockPos o, int[] carts, String what) {
		List<String> out = new ArrayList<>();
		for (int k = 0; k < carts.length; k++) {
			String name = carts.length > 1 ? what + " " + (k + 1) : what;
			if (!(level.getEntity(carts[k]) instanceof AbstractMinecart cart)) {
				out.add(name + " is gone");
				continue;
			}
			if (cart.getX() < o.getX() + RAMP + GAP + 2) out.add(name + " did not clear the gap: it is at " + cart.position());
			else if (!(level.getBlockState(cart.getCurrentBlockPosOrRailBelow()).getBlock() instanceof BaseRailBlock)) {
				out.add(name + " did not come down on the rail beyond the gap: it is at " + cart.position());
			}
		}
		return out;
	}

	private enum Beyond { GAP, GROUND, RAIL }

	/**
	 * Lit gold rail east to {@code o} on redstone and on, rising one block at the end; beyond its
	 * top a gap and then rail a level higher, or ground, or rail running straight on. Minecarts on
	 * it going east fast, chained one to the next where there is more than one, with a pig in the
	 * second.
	 */
	private static int[] site(ServerLevel level, ServerPlayer player, BlockPos o, Beyond beyond, int count) {
		for (BlockPos pos : BlockPos.betweenClosed(o.offset(-RUN_IN - 2, -1, -2), o.offset(LENGTH + 2, 20, 2))) {
			level.setBlock(pos, Blocks.AIR.defaultBlockState(), Block.UPDATE_CLIENTS);
		}
		// Laid as given, not shaped by vanilla on placement: with no rail one up past its top, vanilla laid
		// the ramp flat, and a plain rail lies north-south until shaped, so the rail beyond is turned by hand.
		BlockState lit = Blocks.POWERED_RAIL.defaultBlockState().setValue(PoweredRailBlock.POWERED, true);
		for (int dx = -RUN_IN; dx <= RAMP; dx++) {
			level.setBlock(o.offset(dx, -1, 0), Blocks.REDSTONE_BLOCK.defaultBlockState(), Block.UPDATE_CLIENTS);
			level.setBlock(o.offset(dx, 0, 0), lit.setValue(PoweredRailBlock.SHAPE, dx == RAMP ? RailShape.ASCENDING_EAST : RailShape.EAST_WEST), Block.UPDATE_CLIENTS | Block.UPDATE_SKIP_ON_PLACE);
		}
		int from = beyond == Beyond.GAP ? RAMP + 1 + GAP : RAMP + 1;
		for (int dx = from; dx <= LENGTH; dx++) {
			level.setBlock(o.offset(dx, 0, 0), Blocks.STONE.defaultBlockState(), Block.UPDATE_CLIENTS);
			if (beyond != Beyond.GROUND) level.setBlock(o.offset(dx, 1, 0), Blocks.RAIL.defaultBlockState().setValue(RailBlock.SHAPE, RailShape.EAST_WEST).setValue(BaseRailBlock.WATERLOGGED, false), Block.UPDATE_CLIENTS | Block.UPDATE_SKIP_ON_PLACE);
		}
		AbstractMinecart[] carts = new AbstractMinecart[count];
		int[] ids = new int[count];
		for (int k = 0; k < count; k++) {
			AbstractMinecart cart = EntityTypes.MINECART.create(level, EntitySpawnReason.COMMAND);
			if (cart == null) throw new AssertionError("could not make a minecart");
			Vec3 at = Vec3.atBottomCenterOf(o).subtract(k * LINK, 0, 0);
			cart.snapTo(at.x, at.y, at.z, 0F, 0F);
			level.addFreshEntity(cart);
			carts[k] = cart;
			ids[k] = cart.getId();
		}
		if (count > 1) {
			player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.IRON_CHAIN, 64));
			for (int k = 0; k + 1 < count; k++) {
				click(level, player, carts[k]);
				click(level, player, carts[k + 1]);
				if (!ChainLinks.linked(carts[k], carts[k + 1])) throw new AssertionError("cart " + (k + 1) + " would not chain to cart " + (k + 2));
			}
			var pig = EntityTypes.PIG.create(level, EntitySpawnReason.COMMAND);
			if (pig == null) throw new AssertionError("could not make a pig");
			pig.setNoAi(true);
			pig.snapTo(carts[1].getX(), carts[1].getY() + 0.5, carts[1].getZ(), 0F, 0F);
			level.addFreshEntity(pig);
			pig.startRiding(carts[1], true, true);
		}
		for (AbstractMinecart cart : carts) cart.setDeltaMovement(new Vec3(1.2, 0, 0));
		return ids;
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
