package justfatlard.minecart_mania.gametest;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Function;
import justfatlard.minecart_mania.cart.ChainLinks;
import justfatlard.minecart_mania.cart.SurfaceRide;
import justfatlard.minecart_mania.rail.CeilingRailBlock;
import justfatlard.minecart_mania.rail.MountedRails;
import justfatlard.minecart_mania.rail.WallRailBlock;
import justfatlard.minecart_mania.rail.WallTrack;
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
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.BaseRailBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.PoweredRailBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.RailShape;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.Vec3;

/**
 * Jumps off the sudden end of any track, not only a slope's top.
 *
 * <p>A cart run fast along lit gold rail off a level end flies the gap and comes down on the rail
 * laid beyond it a block lower; a train of three chained carts does the same, a chain's length
 * apart the whole way, and lands still chained; a cart rolling slowly off the same end drops into the gap. A cart driven up a lit
 * powered climb that ends at the top of its wall is thrown up and out from the wall and comes
 * down on the rails on the floor in front of it. A cart running fast along a ceiling that ends
 * flies on off the end and falls away from it onto rail below; one running slowly stops at the
 * end and hangs there, as at buffers.
 */
public final class EdgeJumps implements FabricClientGameTest {
	private static final String MOD_ID = "minecart-mania-justfatlard";
	private static final int END = 8;
	private static final int GAP = 3;
	private static final int LENGTH = 50;

	@Override
	public void runTest(ClientGameTestContext context) {
		Smoke.run(context, MOD_ID, session -> {
			BlockPos o = ask(session, server -> session.player().blockPosition().offset(40, 14, -40));
			BlockPos fast = o, train = o.offset(0, 0, 6), slow = o.offset(0, 0, 12);
			BlockPos climb = o.offset(0, 0, 20), ceiling = o.offset(0, 0, 36), hang = o.offset(0, 0, 42);
			int[][] carts = ask(session, server -> {
				ServerLevel level = server.overworld();
				ServerPlayer player = session.player();
				return new int[][] {
					flat(level, player, fast, 1, 1.2, true),
					flat(level, player, train, 3, 1.2, true),
					flat(level, player, slow, 1, 0.25, false),
					{climb(level, climb)},
					{ceiling(level, ceiling, END - 3, 0.6)},
					{ceiling(level, hang, 0, 0.2)}};
			});

			double climbHighest = Double.NEGATIVE_INFINITY, climbOut = Double.NEGATIVE_INFINITY;
			double ceilingLowest = Double.POSITIVE_INFINITY, fastLowest = Double.POSITIVE_INFINITY;
			double shortest = Double.POSITIVE_INFINITY, longest = 0;
			for (int tick = 0; tick < 160; tick++) {
				session.waitTicks(1);
				Vec3[] at = ask(session, server -> new Vec3[] {
					position(server, carts[3][0]), position(server, carts[4][0]), position(server, carts[0][0])});
				if (at[0] != null) {
					climbHighest = Math.max(climbHighest, at[0].y);
					climbOut = Math.max(climbOut, at[0].z);
				}
				if (at[1] != null) ceilingLowest = Math.min(ceilingLowest, at[1].y);
				if (at[2] != null && at[2].x < fast.getX() + END + GAP + 1) fastLowest = Math.min(fastLowest, at[2].y);
				// The train off the end: once its first cart has left the rail, every link holds its length
				Vec3[] train3 = ask(session, server -> new Vec3[] {
					position(server, carts[1][0]), position(server, carts[1][1]), position(server, carts[1][2])});
				if (train3[0] != null && train3[0].x > train.getX() + END) {
					for (int k = 0; k + 1 < train3.length; k++) {
						if (train3[k] == null || train3[k + 1] == null) continue;
						double d = train3[k].distanceTo(train3[k + 1]);
						shortest = Math.min(shortest, d);
						longest = Math.max(longest, d);
					}
				}
			}

			List<String> failures = new ArrayList<>();
			if (shortest < 1.0) failures.add("a chained train run off a level end piled up: two carts came within " + shortest);
			if (longest > 2.3) failures.add("a chained train run off a level end stretched: two carts went " + longest + " apart");
			if (fastLowest < fast.getY() - 1.5) failures.add("a cart run fast off a level end dropped into the gap: lowest " + (fastLowest - fast.getY()));
			if (climbHighest < climb.getY() + 7 + 1) failures.add("a cart driven up a climb that ends did not fly off its top: highest " + (climbHighest - climb.getY() - 7) + " over the end");
			if (climbOut < climb.getZ() + 1.5) failures.add("a cart off the top of a climb did not go out from the wall: " + (climbOut - climb.getZ()));
			if (ceilingLowest > ceiling.getY() - 2) failures.add("a cart run fast off the end of a ceiling did not fall away from it: lowest " + (ceilingLowest - ceiling.getY()));
			double climbTopAt = climbHighest, ceilingLow = ceilingLowest;
			failures.addAll(ask(session, server -> {
				ServerLevel level = server.overworld();
				List<String> out = new ArrayList<>();
				for (int k = 0; k < carts[0].length; k++) beyond(level, fast, carts[0][k], "a cart run fast off a level end", out);
				for (int k = 0; k < carts[1].length; k++) beyond(level, train, carts[1][k], "cart " + (k + 1) + " of a chained train run off a level end", out);
				for (int k = 0; k + 1 < carts[1].length; k++) {
					if (level.getEntity(carts[1][k]) instanceof AbstractMinecart a && level.getEntity(carts[1][k + 1]) instanceof AbstractMinecart b && !ChainLinks.linked(a, b)) {
						out.add("the chain between carts " + (k + 1) + " and " + (k + 2) + " of a train off a level end came apart");
					}
				}
				if (level.getEntity(carts[2][0]) instanceof AbstractMinecart cart && cart.getX() > slow.getX() + END + GAP + 1 && cart.getY() > slow.getY() - 1.5) {
					out.add("a cart rolling slowly off a level end jumped the gap: it is at " + cart.position());
				}
				if (!(level.getEntity(carts[3][0]) instanceof AbstractMinecart up)) out.add("the cart off the climb is gone");
				else {
					if (SurfaceRide.isRiding(up)) out.add("a cart driven up a climb that ends is still on the wall: highest " + climbTopAt);
					if (!(level.getBlockState(up.getCurrentBlockPosOrRailBelow()).getBlock() instanceof BaseRailBlock)) out.add("a cart off the top of a climb did not come down on the rail below: it is at " + up.position());
				}
				if (!(level.getEntity(carts[4][0]) instanceof AbstractMinecart off)) out.add("the cart off the ceiling is gone");
				else {
					if (SurfaceRide.isRiding(off)) out.add("a cart run fast off a ceiling's end is still on the ceiling: lowest " + ceilingLow);
					if (off.getX() < ceiling.getX() + END + 1) out.add("a cart run fast off a ceiling's end did not fly on along it: it is at " + off.position());
					if (!(level.getBlockState(off.getCurrentBlockPosOrRailBelow()).getBlock() instanceof BaseRailBlock)) out.add("a cart off a ceiling's end did not come down on the rail below: it is at " + off.position());
				}
				if (!(level.getEntity(carts[5][0]) instanceof AbstractMinecart held)) out.add("the slow ceiling cart is gone");
				else if (!SurfaceRide.isRiding(held) || Math.abs(held.getY() - (hang.getY() + 0.2)) > 0.05) {
					out.add("a cart rolling slowly to a ceiling's end did not stop and hang there: it is at " + held.position());
				}
				return out;
			}));
			if (!failures.isEmpty()) throw new AssertionError(String.join("\n", failures));
		});
		System.out.println("[minecart-mania test] PASSED EdgeJumps");
	}

	private static void beyond(ServerLevel level, BlockPos o, int id, String what, List<String> out) {
		if (!(level.getEntity(id) instanceof AbstractMinecart cart)) {
			out.add(what + " is gone");
			return;
		}
		if (cart.getX() < o.getX() + END + GAP + 1) out.add(what + " did not clear the gap: it is at " + cart.position());
		else if (!(level.getBlockState(cart.getCurrentBlockPosOrRailBelow()).getBlock() instanceof BaseRailBlock)) {
			out.add(what + " did not come down on the rail beyond the gap: it is at " + cart.position());
		}
	}

	/**
	 * Rail east to a level end at {@code END}, lit gold on redstone or plain iron; a gap of air
	 * five deep, then rail a block lower running on. Carts at the west end going east, chained one
	 * to the next where there is more than one.
	 */
	private static int[] flat(ServerLevel level, ServerPlayer player, BlockPos o, int count, double speed, boolean lit) {
		clear(level, o.offset(-6, -6, -2), o.offset(LENGTH + 2, 4, 2));
		BlockState rail = lit
			? Blocks.POWERED_RAIL.defaultBlockState().setValue(PoweredRailBlock.POWERED, true).setValue(PoweredRailBlock.SHAPE, RailShape.EAST_WEST)
			: Blocks.RAIL.defaultBlockState().setValue(BaseRailBlock.WATERLOGGED, false).setValue(net.minecraft.world.level.block.RailBlock.SHAPE, RailShape.EAST_WEST);
		for (int dx = -5; dx <= END; dx++) {
			set(level, o.offset(dx, -1, 0), lit ? Blocks.REDSTONE_BLOCK.defaultBlockState() : Blocks.STONE.defaultBlockState());
			set(level, o.offset(dx, 0, 0), rail);
		}
		for (int dx = END + 1; dx <= LENGTH; dx++) set(level, o.offset(dx, -6, 0), Blocks.STONE.defaultBlockState());
		for (int dx = END + 1 + GAP; dx <= LENGTH; dx++) {
			set(level, o.offset(dx, -2, 0), Blocks.STONE.defaultBlockState());
			set(level, o.offset(dx, -1, 0), Blocks.RAIL.defaultBlockState().setValue(BaseRailBlock.WATERLOGGED, false));
		}
		AbstractMinecart[] carts = new AbstractMinecart[count];
		int[] ids = new int[count];
		for (int k = 0; k < count; k++) {
			carts[k] = cart(level, Vec3.atBottomCenterOf(o).subtract(k * 1.45, 0, 0), Vec3.ZERO);
			ids[k] = carts[k].getId();
		}
		if (count > 1) {
			player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.IRON_CHAIN, 64));
			for (int k = 0; k + 1 < count; k++) {
				click(level, player, carts[k]);
				click(level, player, carts[k + 1]);
				if (!ChainLinks.linked(carts[k], carts[k + 1])) throw new AssertionError("cart " + (k + 1) + " would not chain to cart " + (k + 2));
			}
		}
		for (AbstractMinecart cart : carts) cart.setDeltaMovement(new Vec3(speed, 0, 0));
		return ids;
	}

	/**
	 * A redstone wall seven high, a lit powered climb up its south face ending at its top with
	 * nothing above, and a floor of rail running south from its foot to a block at its far end. A
	 * cart on the climb going up.
	 */
	private static int climb(ServerLevel level, BlockPos o) {
		clear(level, o.offset(-2, -2, -2), o.offset(2, 24, 13));
		WallRailBlock wall = MountedRails.kindOf(Blocks.POWERED_RAIL).wall();
		BlockState up = wall.defaultBlockState().setValue(WallRailBlock.FACING, Direction.NORTH).setValue(WallRailBlock.TRACK, WallTrack.CLIMB);
		for (int dy = 0; dy <= 6; dy++) {
			set(level, o.offset(0, dy, -1), Blocks.REDSTONE_BLOCK.defaultBlockState());
			set(level, o.above(dy), up);
		}
		for (int dy = 0; dy <= 6; dy++) level.neighborChanged(o.above(dy), wall, null);
		// Three lines laid side by side, as given: shaped on placement, each line's first rail curved
		// into the line beside it, so the front row was a bend rather than three straight runs
		for (int dx = -1; dx <= 1; dx++) {
			for (int dz = 1; dz <= 12; dz++) {
				set(level, o.offset(dx, -1, dz), Blocks.STONE.defaultBlockState());
				lay(level, o.offset(dx, 0, dz), Blocks.RAIL.defaultBlockState().setValue(net.minecraft.world.level.block.RailBlock.SHAPE, RailShape.NORTH_SOUTH)
					.setValue(BaseRailBlock.WATERLOGGED, false));
			}
			// Straight lines run the cart that lands on them off their far end, a level end it falls from
			set(level, o.offset(dx, 0, 13), Blocks.STONE.defaultBlockState());
		}
		return cart(level, new Vec3(o.getX() + 0.5, o.getY() + 0.65 - 0.35, o.getZ() + 0.45), new Vec3(0, 0.6, 0)).getId();
	}

	/**
	 * A stone ceiling with iron ceiling rail under it east to an end at {@code END}, rail on a floor
	 * five below running on past it. A cart on it {@code start} blocks along, going east. Along the
	 * ceiling a cart slows as on floor rail, so one meant to leave the end fast starts near it.
	 */
	private static int ceiling(ServerLevel level, BlockPos o, int start, double speed) {
		clear(level, o.offset(-2, -6, -2), o.offset(LENGTH + 2, 2, 2));
		BlockState rail = MountedRails.kindOf(Blocks.RAIL).ceiling().defaultBlockState().setValue(CeilingRailBlock.TRACK, RailShape.EAST_WEST);
		for (int dx = -1; dx <= END; dx++) {
			set(level, o.offset(dx, 1, 0), Blocks.STONE.defaultBlockState());
			set(level, o.offset(dx, 0, 0), rail);
		}
		for (int dx = 0; dx <= LENGTH; dx++) {
			set(level, o.offset(dx, -5, 0), Blocks.STONE.defaultBlockState());
			set(level, o.offset(dx, -4, 0), Blocks.RAIL.defaultBlockState().setValue(BaseRailBlock.WATERLOGGED, false));
		}
		return cart(level, SurfaceRide.restingSpot(rail, o.offset(start, 0, 0)), new Vec3(speed, 0, 0)).getId();
	}

	private static AbstractMinecart cart(ServerLevel level, Vec3 at, Vec3 motion) {
		AbstractMinecart cart = EntityTypes.MINECART.create(level, EntitySpawnReason.COMMAND);
		if (cart == null) throw new AssertionError("could not make a minecart");
		cart.snapTo(at.x, at.y, at.z, 0F, 0F);
		cart.setDeltaMovement(motion);
		level.addFreshEntity(cart);
		return cart;
	}

	private static Vec3 position(MinecraftServer server, int id) {
		var cart = server.overworld().getEntity(id);
		return cart == null ? null : cart.position();
	}

	private static void clear(ServerLevel level, BlockPos from, BlockPos to) {
		for (BlockPos pos : BlockPos.betweenClosed(from, to)) level.setBlock(pos, Blocks.AIR.defaultBlockState(), Block.UPDATE_CLIENTS);
	}

	/**
	 * Track is set without its neighbours being told. That alone does not keep a rail as laid:
	 * setting a block runs its onPlace whatever the flags, short of UPDATE_SKIP_ON_PLACE, and a
	 * floor rail's onPlace (vanilla's, and RailMeetsWallMixin's) turns it and the track beside it
	 * to join what it can reach. Wall and ceiling track's own onPlace shapes nothing.
	 */
	private static void set(ServerLevel level, BlockPos pos, BlockState state) {
		level.setBlock(pos, state, Block.UPDATE_CLIENTS);
	}

	/** A floor rail set exactly as given: skipping onPlace skips the shaping, and its power updates with it. */
	private static void lay(ServerLevel level, BlockPos pos, BlockState state) {
		level.setBlock(pos, state, Block.UPDATE_CLIENTS | Block.UPDATE_SKIP_ON_PLACE);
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
