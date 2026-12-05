package justfatlard.minecart_mania.gametest;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Function;
import justfatlard.minecart_mania.cart.ChainLinks;
import justfatlard.minecart_mania.cart.FurnaceControls;
import justfatlard.minecart_mania.cart.FurnaceFuel;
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
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.vehicle.minecart.AbstractMinecart;
import net.minecraft.world.entity.vehicle.minecart.MinecartChest;
import net.minecraft.world.entity.vehicle.minecart.MinecartFurnace;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.block.BaseRailBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.PoweredRailBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.Vec3;

/**
 * The recommended boring rig, end to end, against a solid stone face with only a short run of
 * rail before it: four TNT carts at the front, a dropper cart of rails working forward every
 * block, a dropper cart of torches working left every eight, and a furnace cart pushing from
 * the back on notch four, all chained. The lead goes over a powered activator rail at the face
 * and the four go off as one charge; the rest of the train is stopped. With the rail's power
 * switched off and the furnace set going again, the train runs into the bore laying its own
 * line and lighting it.
 *
 * <p>Then: a bore at least twenty-four long, the floor under the rail whole; rail all along
 * it; torches to the left eight blocks apart; and the three carts left still on the line,
 * unbroken, chained as they were, with nobody hurt.
 */
public final class BoringRig implements FabricClientGameTest {
	private static final String MOD_ID = "minecart-mania-justfatlard";
	/** How long the bore must run: the four-cart charge's twenty-eight at the rail's full pace, with room for a lead lit a little under it. */
	private static final int BORE = 24;
	private static final int FACE_DEPTH = 40;

	@Override
	public void runTest(ClientGameTestContext context) {
		Smoke.run(context, MOD_ID, session -> {
			BlockPos o = ask(session, server -> session.player().blockPosition().offset(40, 12, 0));
			float health = ask(session, server -> session.player().getHealth());
			int[] train = ask(session, server -> build(server.overworld(), session.player(), o));
			// Into the face, lit, and the fuse burnt down: eighty ticks of it, and the nod
			session.waitTicks(140);
			String lit = ask(session, server -> {
				ServerLevel level = server.overworld();
				if (dug(level, o) < BORE) return "the charge did not bore " + BORE + " into the face: " + dug(level, o);
				if (!(level.getEntity(train[2]) instanceof MinecartFurnace furnace)) return "the furnace cart is gone after the charge";
				if (FurnaceControls.of(furnace).on()) return "the charge did not stop the furnace cart pushing the rest of the train";
				// What a player does next: the activator's power off, so the furnace crossing it
				// is not switched off again, and the furnace set going
				level.setBlockAndUpdate(o.below(), Blocks.STONE.defaultBlockState());
				FurnaceControls.Settings s = FurnaceControls.of(furnace);
				FurnaceControls.set(furnace, new FurnaceControls.Settings(s.level(), true, s.reversed()));
				return null;
			});
			if (lit != null) throw new AssertionError(lit);
			session.waitTicks(200);

			List<String> failures = ask(session, server -> check(server.overworld(), o, train, session.player(), health));
			if (!failures.isEmpty()) throw new AssertionError(String.join("\n", failures));
		});
		System.out.println("[minecart-mania test] PASSED BoringRig");
	}

	/**
	 * A stone face north of {@code o}, rail from {@code o} back south a dozen blocks on a stone
	 * floor three wide, the rail at {@code o} a powered activator rail; the train on it rolling
	 * north at the rail's full pace. Its ids: the rail layer, the torch layer, the furnace.
	 */
	private static int[] build(ServerLevel level, ServerPlayer player, BlockPos o) {
		for (BlockPos pos : BlockPos.betweenClosed(o.offset(-7, -1, -FACE_DEPTH - 1), o.offset(7, 8, 16))) {
			level.setBlock(pos, Blocks.AIR.defaultBlockState(), Block.UPDATE_CLIENTS);
		}
		for (BlockPos pos : BlockPos.betweenClosed(o.offset(-7, -1, -FACE_DEPTH), o.offset(7, 7, -1))) {
			level.setBlock(pos, Blocks.STONE.defaultBlockState(), Block.UPDATE_CLIENTS);
		}
		for (BlockPos pos : BlockPos.betweenClosed(o.offset(-2, -1, 0), o.offset(2, -1, 15))) {
			level.setBlock(pos, Blocks.STONE.defaultBlockState(), Block.UPDATE_CLIENTS);
		}
		for (int dz = 1; dz <= 14; dz++) level.setBlock(o.offset(0, 0, dz), Blocks.RAIL.defaultBlockState(), Block.UPDATE_CLIENTS);
		level.setBlock(o.below(), Blocks.REDSTONE_BLOCK.defaultBlockState(), Block.UPDATE_CLIENTS);
		level.setBlock(o, Blocks.ACTIVATOR_RAIL.defaultBlockState().setValue(PoweredRailBlock.POWERED, true), Block.UPDATE_CLIENTS);

		// Set down facing north, the way the train is to go
		player.setYRot(180F);
		MinecartChest rails = place(level, player, o.offset(0, 0, 7));
		rails.setItem(0, new ItemStack(Items.RAIL, 64));
		MinecartChest torches = place(level, player, o.offset(0, 0, 9));
		torches.setItem(0, new ItemStack(Items.TORCH, 64));
		WorkingCarts.change(torches, w -> w.withSide(WorkingCarts.Side.LEFT).withInterval(8));
		if (WorkingCarts.workOf(rails).side() != WorkingCarts.Side.FRONT || WorkingCarts.workOf(rails).interval() != 1) {
			throw new AssertionError("a new dropper cart does not lay forward every block: " + WorkingCarts.workOf(rails));
		}

		List<AbstractMinecart> line = new ArrayList<>();
		for (int i = 0; i < 4; i++) line.add(cart(level, EntityTypes.TNT_MINECART, o, 1.5 + i * 1.5));
		line.add(rails);
		line.add(torches);
		MinecartFurnace furnace = (MinecartFurnace) cart(level, EntityTypes.FURNACE_MINECART, o, 11.0);
		FurnaceControls.setHeading(furnace, Direction.NORTH);
		FurnaceControls.set(furnace, new FurnaceControls.Settings(4, true, false));
		((FurnaceFuel) furnace).minecartMania$addFuel(FurnaceControls.FUEL_LIMIT);
		furnace.push = new Vec3(0, 0, -1);
		line.add(furnace);

		player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.IRON_CHAIN, 64));
		for (int i = 0; i + 1 < line.size(); i++) {
			click(level, player, line.get(i));
			click(level, player, line.get(i + 1));
			if (!ChainLinks.linked(line.get(i), line.get(i + 1))) throw new AssertionError("cart " + (i + 1) + " of the rig would not chain to cart " + (i + 2));
		}
		player.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY);
		for (AbstractMinecart cart : line) cart.setDeltaMovement(new Vec3(0, 0, -0.6));
		return new int[] {rails.getId(), torches.getId(), furnace.getId()};
	}

	private static List<String> check(ServerLevel level, BlockPos o, int[] train, ServerPlayer player, float health) {
		List<String> out = new ArrayList<>();
		int dug = dug(level, o);
		if (dug < BORE) out.add("the bore is only " + dug + " long");
		for (int dz = 1; dz <= dug; dz++) {
			if (!level.getBlockState(o.offset(0, -1, -dz)).is(Blocks.STONE)) {
				out.add("the floor under the rail was taken " + dz + " into the bore");
				break;
			}
		}
		for (int dz = 1; dz < dug; dz++) {
			if (!(level.getBlockState(o.offset(0, 0, -dz)).getBlock() instanceof BaseRailBlock)) {
				out.add("no rail laid " + dz + " into a bore " + dug + " long");
				break;
			}
		}
		List<Integer> torches = new ArrayList<>();
		for (int dz = 14; dz >= -dug; dz--) {
			BlockState state = level.getBlockState(o.offset(-1, 0, dz));
			if (state.is(Blocks.TORCH) || state.is(Blocks.WALL_TORCH)) torches.add(dz);
		}
		if (torches.stream().filter(dz -> dz < 0).count() < 2) out.add("fewer than two torches to the left in the bore: " + torches);
		for (int i = 0; i + 1 < torches.size(); i++) {
			if (torches.get(i) - torches.get(i + 1) != 8) {
				out.add("torches to the left are not eight apart: " + torches);
				break;
			}
		}

		String[] names = {"rail layer", "torch layer", "furnace cart"};
		AbstractMinecart[] carts = new AbstractMinecart[train.length];
		for (int i = 0; i < train.length; i++) {
			if (!(level.getEntity(train[i]) instanceof AbstractMinecart cart) || cart.isRemoved()) {
				out.add("the " + names[i] + " is gone");
				continue;
			}
			carts[i] = cart;
			if (cart.getDamage() > 0) out.add("the " + names[i] + " was damaged: " + cart.getDamage());
			if (!(level.getBlockState(cart.getCurrentBlockPosOrRailBelow()).getBlock() instanceof BaseRailBlock)) {
				out.add("the " + names[i] + " is off the line at " + cart.position());
			}
		}
		if (carts[0] != null && carts[0].getZ() > o.getZ() - BORE + 4) out.add("the rig did not run on into the bore: the rail layer is at " + carts[0].position());
		if (carts[0] != null && carts[1] != null && !ChainLinks.linked(carts[0], carts[1])) out.add("the rail layer and the torch layer came unchained");
		if (carts[1] != null && carts[2] != null && !ChainLinks.linked(carts[1], carts[2])) out.add("the torch layer and the furnace cart came unchained");
		if (player.getHealth() < health) out.add("the player was hurt: " + health + " to " + player.getHealth());
		return out;
	}

	/** How far north of {@code o} the way is open at rail level and the level above it. */
	private static int dug(ServerLevel level, BlockPos o) {
		int dz = 1;
		while (dz <= FACE_DEPTH && !level.getBlockState(o.offset(0, 0, -dz)).is(Blocks.STONE)
				&& !level.getBlockState(o.offset(0, 1, -dz)).is(Blocks.STONE)) dz++;
		return dz - 1;
	}

	private static AbstractMinecart cart(ServerLevel level, EntityType<? extends AbstractMinecart> type, BlockPos o, double south) {
		AbstractMinecart cart = type.create(level, EntitySpawnReason.COMMAND);
		if (cart == null) throw new AssertionError("could not make a " + type);
		Vec3 at = Vec3.atBottomCenterOf(o).add(0, 0, south);
		cart.snapTo(at.x, at.y, at.z, 180F, 0F);
		level.addFreshEntity(cart);
		return cart;
	}

	/** A dropper cart put on the rail at {@code pos} the way a player puts one. */
	private static MinecartChest place(ServerLevel level, ServerPlayer player, BlockPos pos) {
		player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(WorkingCarts.ITEMS.get("dropper_minecart")));
		WorkingCarts.ITEMS.get("dropper_minecart").useOn(new UseOnContext(player, InteractionHand.MAIN_HAND,
			new BlockHitResult(Vec3.atCenterOf(pos), Direction.UP, pos, false)));
		return level.getEntitiesOfClass(MinecartChest.class, new AABB(pos)).stream()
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
