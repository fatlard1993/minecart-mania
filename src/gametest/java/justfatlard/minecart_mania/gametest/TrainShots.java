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
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.entity.projectile.arrow.Arrow;
import net.minecraft.world.entity.vehicle.minecart.AbstractMinecart;
import net.minecraft.world.entity.vehicle.minecart.MinecartChest;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.alchemy.PotionContents;
import net.minecraft.world.item.alchemy.Potions;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.Vec3;

/**
 * A dispenser cart loaded with arrows, set to fire forward, with a cart chained on in front of
 * it and a villager riding that one: the arrows leave as arrows, fly through the rider and the
 * cart without a scratch on either, and carry on past the front of the train. A splash potion
 * of harming fired to the left bursts on a wall beside the line without touching the rider, and
 * a lingering one leaves a cloud there that the rider sits in unharmed.
 */
public final class TrainShots implements FabricClientGameTest {
	private static final String MOD_ID = "minecart-mania-justfatlard";
	private static final int ARROWS = 16;

	@Override
	public void runTest(ClientGameTestContext context) {
		Smoke.run(context, MOD_ID, session -> {
			BlockPos o = ask(session, server -> session.player().blockPosition().offset(-8, 12, 0));
			int[] train = ask(session, server -> lay(server.overworld(), session.player(), o, new ItemStack(Items.ARROW, ARROWS)));
			boolean past = false;
			for (int tick = 0; tick < 100; tick++) {
				session.waitTicks(1);
				past |= ask(session, server -> arrowPastTheFront(server.overworld(), train[1], o));
			}
			float[] result = ask(session, server -> {
				ServerLevel level = server.overworld();
				if (!(level.getEntity(train[0]) instanceof MinecartChest shooter)) throw new AssertionError("the dispenser cart is gone");
				if (!(level.getEntity(train[1]) instanceof AbstractMinecart ahead)) throw new AssertionError("the cart in front was broken by its own train's arrows");
				if (!(level.getEntity(train[2]) instanceof Villager rider)) throw new AssertionError("the rider was killed by its own train's arrows");
				return new float[] {shooter.getItem(0).getCount(), ahead.getDamage(), rider.getMaxHealth() - rider.getHealth()};
			});
			if (result[0] >= ARROWS) throw new AssertionError("the dispenser cart never fired an arrow");
			if (result[1] > 0) throw new AssertionError("the cart in front was hit by its own train's arrows: damage " + result[1]);
			if (result[2] > 0) throw new AssertionError("the rider in front was hit by its own train's arrows: " + result[2] + " health lost");
			if (!past) throw new AssertionError("no arrow from the dispenser cart got past the front of its train");

			burstAhead(session, o.offset(6, 0, 0), Items.SPLASH_POTION, "splash potion");
			burstAhead(session, o.offset(12, 0, 0), Items.LINGERING_POTION, "lingering potion");
		});
		System.out.println("[minecart-mania test] PASSED TrainShots");
	}

	/**
	 * Potions of harming fired left from the train at a wall two blocks off the line, close
	 * enough that every burst reaches the rider in front, which none of them touches.
	 */
	private static void burstAhead(Smoke.Session session, BlockPos o, Item potion, String name) {
		int[] train = ask(session, server -> {
			ServerLevel level = server.overworld();
			int[] laid = lay(level, session.player(), o, PotionContents.createItemStack(potion, Potions.HARMING).copyWithCount(8));
			for (int dz = -60; dz <= 4; dz++) {
				for (int dy = 0; dy <= 2; dy++) level.setBlock(o.offset(-2, dy, dz), Blocks.STONE.defaultBlockState(), Block.UPDATE_CLIENTS);
			}
			WorkingCarts.change((MinecartChest) level.getEntity(laid[0]), w -> new WorkingCarts.Work(w.kind(), WorkingCarts.Side.LEFT, w.interval()));
			return laid;
		});
		session.waitTicks(140);
		float[] result = ask(session, server -> {
			ServerLevel level = server.overworld();
			if (!(level.getEntity(train[0]) instanceof MinecartChest shooter)) throw new AssertionError("the dispenser cart is gone");
			if (!(level.getEntity(train[2]) instanceof Villager rider)) throw new AssertionError("the rider was killed by its own train's " + name);
			return new float[] {shooter.getItem(0).getCount(), rider.getMaxHealth() - rider.getHealth()};
		});
		if (result[0] >= 8) throw new AssertionError("the dispenser cart never fired a " + name);
		if (result[1] > 0) throw new AssertionError("the rider in front was hurt by its own train's " + name + ": " + result[1] + " health lost");
	}

	/**
	 * A long level iron run north, a dispenser cart put on it the way a player puts one, a plain
	 * cart in front chained to it with a villager in it, both rolling north.
	 */
	private static int[] lay(ServerLevel level, ServerPlayer player, BlockPos o, ItemStack load) {
		for (BlockPos pos : BlockPos.betweenClosed(o.offset(-2, -1, -60), o.offset(2, 4, 4))) {
			level.setBlock(pos, Blocks.AIR.defaultBlockState(), Block.UPDATE_CLIENTS);
		}
		for (int dz = -60; dz <= 4; dz++) {
			level.setBlock(o.offset(0, -1, dz), Blocks.STONE.defaultBlockState(), Block.UPDATE_CLIENTS);
			level.setBlock(o.offset(0, 0, dz), Blocks.RAIL.defaultBlockState(), Block.UPDATE_CLIENTS);
		}

		player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(WorkingCarts.ITEMS.get("dispenser_minecart")));
		WorkingCarts.ITEMS.get("dispenser_minecart").useOn(new UseOnContext(player, InteractionHand.MAIN_HAND,
			new BlockHitResult(Vec3.atCenterOf(o), Direction.UP, o, false)));
		MinecartChest shooter = level.getEntitiesOfClass(MinecartChest.class, new AABB(o).inflate(1)).stream()
			.findFirst().orElseThrow(() -> new AssertionError("the dispenser cart item put no cart on the rail"));
		shooter.setItem(0, load);

		AbstractMinecart ahead = EntityTypes.MINECART.create(level, EntitySpawnReason.COMMAND);
		if (ahead == null) throw new AssertionError("could not make a minecart");
		Vec3 at = shooter.position().add(0, 0, -1.45);
		ahead.snapTo(at.x, at.y, at.z, 0F, 0F);
		level.addFreshEntity(ahead);
		Villager rider = EntityTypes.VILLAGER.create(level, EntitySpawnReason.COMMAND);
		if (rider == null) throw new AssertionError("could not make a villager");
		rider.snapTo(at.x, at.y, at.z, 0F, 0F);
		level.addFreshEntity(rider);
		if (!rider.startRiding(ahead)) throw new AssertionError("the villager would not ride the cart in front");

		player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.IRON_CHAIN, 4));
		click(level, player, shooter);
		click(level, player, ahead);
		if (!ChainLinks.linked(shooter, ahead)) throw new AssertionError("the dispenser cart would not chain to the cart in front");

		shooter.setDeltaMovement(new Vec3(0, 0, -0.3));
		ahead.setDeltaMovement(new Vec3(0, 0, -0.3));
		return new int[] {shooter.getId(), ahead.getId(), rider.getId()};
	}

	private static boolean arrowPastTheFront(ServerLevel level, int aheadId, BlockPos o) {
		if (!(level.getEntity(aheadId) instanceof AbstractMinecart ahead)) return false;
		AABB run = AABB.encapsulatingFullBlocks(o.offset(-2, -1, -60), o.offset(2, 4, 4));
		for (Arrow arrow : level.getEntitiesOfClass(Arrow.class, run)) {
			if (arrow.getZ() < ahead.getZ() - 1.0) return true;
		}
		return false;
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
