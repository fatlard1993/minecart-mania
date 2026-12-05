package justfatlard.minecart_mania.gametest;

import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Function;
import com.mojang.blaze3d.platform.InputConstants;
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
import net.minecraft.world.entity.vehicle.minecart.AbstractMinecart;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.Vec3;

/**
 * A chained train brakes as hard as a cart. The player rides a cart on a long level iron line,
 * holds the handbrake key and the cart is set rolling; then rides the second cart of a train of
 * four chained on a line beside it and does the same. Each tick under the brake the train keeps
 * no more of its speed than the single cart did, give or take the empty carts' own drag on the
 * rail. It used to brake only the rider's cart and share what that cart lost across the train, so
 * a train of four kept nearly all of its speed.
 */
public final class TrainHandbrake implements FabricClientGameTest {
	private static final String MOD_ID = "minecart-mania-justfatlard";
	private static final double LINK = 1.45;
	private static final double START = 0.5;
	/** Ticks of braking watched, once the brake has been held a while and the cart set rolling. */
	private static final int WATCHED = 6;
	/** Speed kept a tick under the brake that still counts as braked: the brake keeps 0.86. */
	private static final double BRAKED_MOST = 0.9;
	/** How much more of its speed a tick the train may keep than the single cart. */
	private static final double TRAIN_SLACK = 0.03;
	/** B, which Pandorical's second keybind slot is bound to unless rebound, and the handbrake claims. */
	private static final InputConstants.Key BRAKE_KEY = InputConstants.Type.KEYBOARD.getOrCreate(InputConstants.KEY_B);

	@Override
	public void runTest(ClientGameTestContext context) {
		Smoke.run(context, MOD_ID, session -> {
			BlockPos o = ask(session, server -> session.player().blockPosition().offset(6, 14, 20));
			BlockPos lone = o, line = o.offset(4, 0, 0);
			int[] ids = ask(session, server -> {
				ServerLevel level = server.overworld();
				ServerPlayer player = session.player();
				int[] single = lay(level, player, lone, 1);
				int[] train = lay(level, player, line, 4);
				return new int[] {single[0], train[0], train[1], train[2], train[3]};
			});
			int[] single = {ids[0]};
			int[] train = {ids[1], ids[2], ids[3], ids[4]};

			double singleKept = braked(context, session, single, 0);
			double trainKept = braked(context, session, train, 1);

			if (singleKept > BRAKED_MOST) {
				throw new AssertionError("the handbrake did not brake a single cart: it kept " + singleKept + " of its speed a tick");
			}
			if (trainKept > singleKept + TRAIN_SLACK) {
				throw new AssertionError("a chained train braked more gently than a cart: a tick under the brake the train kept "
					+ trainKept + " of its speed, the single cart " + singleKept);
			}
			String chained = ask(session, server -> {
				ServerLevel level = server.overworld();
				for (int k = 0; k + 1 < train.length; k++) {
					if (!(level.getEntity(train[k]) instanceof AbstractMinecart a) || !(level.getEntity(train[k + 1]) instanceof AbstractMinecart b) || !ChainLinks.linked(a, b)) {
						return "the chain between carts " + (k + 1) + " and " + (k + 2) + " of the braked train came apart";
					}
				}
				return "";
			});
			if (!chained.isEmpty()) throw new AssertionError(chained);
		});
		System.out.println("[minecart-mania test] PASSED TrainHandbrake");
	}

	/**
	 * The player in cart {@code seat} of these, the handbrake held, every cart set rolling north
	 * together: the share of its speed the train keeps a tick under the brake, over {@link #WATCHED}
	 * ticks.
	 */
	private static double braked(ClientGameTestContext context, Smoke.Session session, int[] carts, int seat) {
		ask(session, server -> {
			ServerPlayer player = session.player();
			player.stopRiding();
			var cart = server.overworld().getEntity(carts[seat]);
			if (cart == null || !player.startRiding(cart, true, true)) throw new AssertionError("the player would not get in the cart");
			return null;
		});
		session.waitTicks(5);
		context.getInput().holdKey(BRAKE_KEY);
		session.waitTicks(5);
		ask(session, server -> {
			for (int id : carts) server.overworld().getEntity(id).setDeltaMovement(new Vec3(0, 0, -START));
			return null;
		});
		double first = 0;
		double last = 0;
		for (int tick = 0; tick <= WATCHED; tick++) {
			session.waitTicks(1);
			double speed = ask(session, server -> server.overworld().getEntity(carts[seat]).getDeltaMovement().horizontalDistance());
			if (tick == 0) first = speed;
			last = speed;
		}
		context.getInput().releaseKey(BRAKE_KEY);
		session.waitTicks(2);
		ask(session, server -> {
			session.player().stopRiding();
			return null;
		});
		if (first < 1.0E-3) throw new AssertionError("the cart the player rode was not rolling when the brake was watched");
		return Math.pow(last / first, 1.0 / WATCHED);
	}

	/** A long level iron line north on stone, with {@code count} carts on it at rest, chained one to the next. */
	private static int[] lay(ServerLevel level, ServerPlayer player, BlockPos o, int count) {
		for (BlockPos pos : BlockPos.betweenClosed(o.offset(-1, -1, -70), o.offset(1, 2, 8))) {
			level.setBlock(pos, Blocks.AIR.defaultBlockState(), Block.UPDATE_CLIENTS);
		}
		for (int dz = -68; dz <= 7; dz++) {
			level.setBlock(o.offset(0, -1, dz), Blocks.STONE.defaultBlockState(), Block.UPDATE_CLIENTS);
			level.setBlock(o.offset(0, 0, dz), Blocks.RAIL.defaultBlockState(), Block.UPDATE_CLIENTS);
		}
		AbstractMinecart[] carts = new AbstractMinecart[count];
		int[] ids = new int[count];
		for (int k = 0; k < count; k++) {
			AbstractMinecart cart = EntityTypes.MINECART.create(level, EntitySpawnReason.COMMAND);
			if (cart == null) throw new AssertionError("could not make a minecart");
			Vec3 at = Vec3.atBottomCenterOf(o).add(0, 0, k * LINK);
			cart.snapTo(at.x, at.y, at.z, 0F, 0F);
			level.addFreshEntity(cart);
			carts[k] = cart;
			ids[k] = cart.getId();
		}
		player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.IRON_CHAIN, 64));
		for (int k = 0; k + 1 < count; k++) {
			click(level, player, carts[k]);
			click(level, player, carts[k + 1]);
			if (!ChainLinks.linked(carts[k], carts[k + 1])) throw new AssertionError("cart " + (k + 1) + " would not chain to cart " + (k + 2));
		}
		player.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY);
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
