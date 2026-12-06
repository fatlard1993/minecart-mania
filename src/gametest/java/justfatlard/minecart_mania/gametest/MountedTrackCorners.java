package justfatlard.minecart_mania.gametest;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Function;
import justfatlard.minecart_mania.rail.MountedRails;
import justfatlard.minecart_mania.rail.WallRailBlock;
import justfatlard.minecart_mania.rail.WallTrack;
import justfatlard.pandorical.gametest.Smoke;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.event.player.UseBlockCallback;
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
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.PoweredRailBlock;
import net.minecraft.world.level.block.RailBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.RailShape;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;

/**
 * Where track turns a corner onto or off a wall: a floor curve straight into the bend up a
 * wall, the top corners of a loop as small as loops go, and track wrapping over the top of a
 * wall onto the floor up there, laid and ridden both ways.
 */
public final class MountedTrackCorners implements FabricClientGameTest {
	private static final String MOD_ID = "minecart-mania-justfatlard";

	@Override
	public void runTest(ClientGameTestContext context) {
		Smoke.run(context, MOD_ID, session -> {
			List<String> failures = ask(session, server -> {
				ServerLevel level = server.overworld();
				ServerPlayer player = session.player();
				BlockPos base = player.blockPosition().offset(6, 12, 0);
				List<String> out = new ArrayList<>();
				attempt(out, () -> curveIntoBend(level, base, false));
				attempt(out, () -> curveIntoBend(level, base.offset(5, 0, 0), true));
				attempt(out, () -> smallLoop(level, player, base.offset(10, 0, 0)));
				attempt(out, () -> overTheTopLays(level, player, base.offset(15, 0, 0)));
				attempt(out, () -> buildsOut(level, player, base.offset(20, 0, 0)));
				return out;
			});

			BlockPos origin = ask(session, server -> session.player().blockPosition().offset(6, 12, 12));
			int[] carts = ask(session, server -> new int[] {
				upAndOver(server.overworld(), origin),
				overAndDown(server.overworld(), origin.offset(6, 0, 0)),
			});
			boolean wentOver = false;
			boolean cameDown = false;
			for (int tick = 0; tick < 160; tick++) {
				session.waitTicks(1);
				Vec3[] at = ask(session, server -> positions(server.overworld(), carts));
				if (at[0].z < origin.getZ() - 1.5 && Math.abs(at[0].y - (origin.getY() + 4)) < 0.3) wentOver = true;
				BlockPos down = origin.offset(6, 0, 0);
				if (at[1].y < down.getY() + 0.3 && at[1].z > down.getZ() + 1.5) cameDown = true;
			}
			if (!wentOver) failures.add("a cart up a climb did not run on over the top onto the floor rail there");
			if (!cameDown) failures.add("a cart running off the floor at the top of a climb did not go over and down it");
			if (!failures.isEmpty()) throw new AssertionError(String.join("\n", failures));
		});
		System.out.println("[minecart-mania test] PASSED MountedTrackCorners");
	}

	/**
	 * A climb up a north wall with the bend at its foot, and a floor run coming in from the
	 * east, one block out from the wall: the rail at the corner curves into the bend, whichever
	 * of its two neighbours was laid first.
	 */
	private static void curveIntoBend(ServerLevel level, BlockPos foot, boolean bendSideFirst) {
		site(level, foot, 3, 3);
		update(level, foot.above(), wallRail(Direction.NORTH, WallTrack.CLIMB));
		update(level, foot, Blocks.RAIL.defaultBlockState());
		check(wall(level, foot, Direction.NORTH, WallTrack.FROM_FLOOR), "the floor rail under a climb is not the bend: " + level.getBlockState(foot));

		BlockPos corner = foot.south();
		BlockPos run = corner.east();
		if (bendSideFirst) {
			update(level, corner, Blocks.RAIL.defaultBlockState());
			update(level, run, Blocks.RAIL.defaultBlockState());
		} else {
			update(level, run, Blocks.RAIL.defaultBlockState());
			update(level, corner, Blocks.RAIL.defaultBlockState());
		}
		BlockState laid = level.getBlockState(corner);
		String order = bendSideFirst ? " (laid before the run)" : " (laid after the run)";
		check(laid.is(Blocks.RAIL) && laid.getValue(RailBlock.SHAPE) == RailShape.NORTH_EAST,
			"the floor rail between a run and the bend up a wall does not curve into the bend" + order + ": " + laid);
		List<BlockPos> joined = MountedRails.joinedNeighbours(level, corner);
		check(joined.contains(foot) && joined.contains(run), "the curve does not join both the bend and the run" + order + ": " + joined);
	}

	/**
	 * The smallest loop: two blocks wide and two high, no floor or ceiling rail between the
	 * bends. Two floor rails, then a rail against each wall looking up: the bends at both feet
	 * and both heads meet each other.
	 */
	private static void smallLoop(ServerLevel level, ServerPlayer player, BlockPos foot) {
		for (BlockPos pos : BlockPos.betweenClosed(foot.offset(-1, -2, -2), foot.offset(1, 3, 3))) {
			level.setBlockAndUpdate(pos, Blocks.AIR.defaultBlockState());
		}
		for (int dz = -1; dz <= 2; dz++) {
			level.setBlockAndUpdate(foot.offset(0, -1, dz), Blocks.STONE.defaultBlockState());
			level.setBlockAndUpdate(foot.offset(0, 2, dz), Blocks.STONE.defaultBlockState());
		}
		for (int dy = 0; dy <= 1; dy++) {
			level.setBlockAndUpdate(foot.offset(0, dy, -1), Blocks.STONE.defaultBlockState());
			level.setBlockAndUpdate(foot.offset(0, dy, 2), Blocks.STONE.defaultBlockState());
		}
		update(level, foot, Blocks.RAIL.defaultBlockState());
		update(level, foot.south(), Blocks.RAIL.defaultBlockState());

		player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.RAIL, 64));
		player.setXRot(-60);
		use(level, player, foot.offset(0, 1, -1), Direction.SOUTH);
		use(level, player, foot.offset(0, 1, 2), Direction.NORTH);

		check(wall(level, foot, Direction.NORTH, WallTrack.FROM_FLOOR), "small loop: the north foot is not a bend: " + level.getBlockState(foot));
		check(wall(level, foot.south(), Direction.SOUTH, WallTrack.FROM_FLOOR), "small loop: the south foot is not a bend: " + level.getBlockState(foot.south()));
		check(wall(level, foot.above(), Direction.NORTH, WallTrack.TO_CEILING), "small loop: the north top corner is not a bend: " + level.getBlockState(foot.above()));
		check(wall(level, foot.south().above(), Direction.SOUTH, WallTrack.TO_CEILING), "small loop: the south top corner is not a bend: " + level.getBlockState(foot.south().above()));
		List<BlockPos> ring = List.of(foot, foot.above(), foot.south().above(), foot.south());
		for (int i = 0; i < ring.size(); i++) {
			BlockPos next = ring.get((i + 1) % ring.size());
			check(MountedRails.joinedNeighbours(level, ring.get(i)).contains(next), "small loop: " + ring.get(i) + " does not join " + next);
		}
	}

	/**
	 * A climb up a north wall three blocks high, and a floor rail on top of the wall laid
	 * afterwards beside a run along the top: it curves to the head of the climb, and the two
	 * join over the edge.
	 */
	private static void overTheTopLays(ServerLevel level, ServerPlayer player, BlockPos foot) {
		site(level, foot, 3, 3);
		for (int dy = 0; dy <= 2; dy++) level.setBlockAndUpdate(foot.offset(1, dy, -1), Blocks.STONE.defaultBlockState());
		update(level, foot.south(), Blocks.RAIL.defaultBlockState());
		update(level, foot, Blocks.RAIL.defaultBlockState());
		player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.RAIL, 64));
		player.setXRot(-60);
		player.setYRot(180);
		for (int dy = 1; dy <= 2; dy++) use(level, player, foot.offset(0, dy, -1), Direction.SOUTH);
		check(wall(level, foot.above(2), Direction.NORTH, WallTrack.CLIMB), "the head of a climb to the top of a wall is not a climb: " + level.getBlockState(foot.above(2)));

		BlockPos top = foot.offset(0, 3, -1);
		update(level, top.east(), Blocks.RAIL.defaultBlockState());
		update(level, top, Blocks.RAIL.defaultBlockState());
		BlockState laid = level.getBlockState(top);
		check(laid.is(Blocks.RAIL) && laid.getValue(RailBlock.SHAPE) == RailShape.SOUTH_EAST,
			"a floor rail on top of a wall, at the head of a climb, does not curve over the edge to it: " + laid);
		check(MountedRails.joinedNeighbours(level, foot.above(2)).contains(top), "the head of a climb does not join the floor rail on top of the wall");
		check(MountedRails.joinedNeighbours(level, top).contains(foot.above(2)), "the floor rail on top of a wall does not join the head of the climb");
	}

	/**
	 * Wall and ceiling rail built on out past the end of the block behind it, the way a floor
	 * rail is built out from the last: a climb carried up above the top of its wall, by the top
	 * of the rail and by its open face near the top edge; a rail along a wall carried on sideways
	 * past the wall's end; a ceiling rail carried on past the ceiling's edge.
	 */
	private static void buildsOut(ServerLevel level, ServerPlayer player, BlockPos foot) {
		for (BlockPos pos : BlockPos.betweenClosed(foot.offset(-2, -1, -2), foot.offset(3, 6, 3))) level.setBlockAndUpdate(pos, Blocks.AIR.defaultBlockState());
		level.setBlockAndUpdate(foot.offset(0, 1, -1), Blocks.STONE.defaultBlockState());
		level.setBlockAndUpdate(foot.offset(0, 4, 1), Blocks.STONE.defaultBlockState());
		player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.RAIL, 64));
		player.setXRot(-60);
		use(level, player, foot.offset(0, 1, -1), Direction.SOUTH);
		check(wall(level, foot.above(), Direction.NORTH, WallTrack.CLIMB), "builds out: the first rail is not a climb: " + level.getBlockState(foot.above()));

		use(level, player, foot.above(), Direction.UP);
		check(wall(level, foot.above(2), Direction.NORTH, WallTrack.CLIMB), "a rail held against the top of a climb did not carry it on up: " + level.getBlockState(foot.above(2)));
		Vec3 nearTop = Vec3.atCenterOf(foot.above(2)).add(0, 0.4, -0.375);
		UseBlockCallback.EVENT.invoker().interact(player, level, InteractionHand.MAIN_HAND, new BlockHitResult(nearTop, Direction.SOUTH, foot.above(2), false));
		check(wall(level, foot.above(3), Direction.NORTH, WallTrack.CLIMB), "a rail held against a climb's face near its top did not carry it on up: " + level.getBlockState(foot.above(3)));
		check(MountedRails.joinedNeighbours(level, foot.above(2)).containsAll(List.of(foot.above(), foot.above(3))), "a climb built out past its wall does not join up");

		player.setXRot(0);
		use(level, player, foot.above(3), Direction.EAST);
		BlockState along = level.getBlockState(foot.above(3).east());
		check(along.getBlock() instanceof WallRailBlock && along.getValue(WallRailBlock.FACING) == Direction.NORTH,
			"a rail held against the side of a wall rail did not carry it on along the wall: " + along);

		use(level, player, foot.offset(0, 4, 1), Direction.DOWN);
		use(level, player, foot.offset(0, 3, 1), Direction.SOUTH);
		BlockState hung = level.getBlockState(foot.offset(0, 3, 2));
		check(hung.getBlock() instanceof justfatlard.minecart_mania.rail.CeilingRailBlock,
			"a rail held against the side of a ceiling rail did not carry it on past the ceiling: " + hung);
	}

	/**
	 * A redstone wall four blocks high with a floor on top running on north: powered rail along
	 * the floor, up the wall, and on along the top. A cart sent at the wall goes up and over.
	 */
	private static int upAndOver(ServerLevel level, BlockPos o) {
		overTheTopSite(level, o);
		return cart(level, Vec3.atBottomCenterOf(o.offset(0, 0, 2)), new Vec3(0, 0, -0.5));
	}

	/** The same, with the cart up on top running south, off the floor and down the wall. */
	private static int overAndDown(ServerLevel level, BlockPos o) {
		overTheTopSite(level, o);
		return cart(level, Vec3.atBottomCenterOf(o.offset(0, 4, -3)), new Vec3(0, 0, 0.5));
	}

	private static void overTheTopSite(ServerLevel level, BlockPos o) {
		for (BlockPos pos : BlockPos.betweenClosed(o.offset(-2, -2, -6), o.offset(2, 6, 6))) {
			level.setBlock(pos, Blocks.AIR.defaultBlockState(), Block.UPDATE_CLIENTS);
		}
		BlockState redstone = Blocks.REDSTONE_BLOCK.defaultBlockState();
		BlockState powered = Blocks.POWERED_RAIL.defaultBlockState().setValue(PoweredRailBlock.POWERED, true);
		WallRailBlock wall = MountedRails.kindOf(Blocks.POWERED_RAIL).wall();
		for (int dz = -1; dz <= 5; dz++) set(level, o.offset(0, -1, dz), redstone);
		for (int dz = -5; dz <= -1; dz++) for (int dy = 0; dy <= 3; dy++) set(level, o.offset(0, dy, dz), redstone);
		for (int dz = 1; dz <= 5; dz++) set(level, o.offset(0, 0, dz), powered);
		for (int dz = -5; dz <= -1; dz++) set(level, o.offset(0, 4, dz), powered);
		set(level, o, wall.defaultBlockState().setValue(WallRailBlock.FACING, Direction.NORTH).setValue(WallRailBlock.TRACK, WallTrack.FROM_FLOOR));
		for (int dy = 1; dy <= 3; dy++) {
			set(level, o.above(dy), wall.defaultBlockState().setValue(WallRailBlock.FACING, Direction.NORTH).setValue(WallRailBlock.TRACK, WallTrack.CLIMB));
		}
		for (BlockPos pos : BlockPos.betweenClosed(o.offset(0, 0, 0), o.offset(0, 4, 0))) {
			BlockState state = level.getBlockState(pos);
			if (MountedRails.isMounted(state)) level.neighborChanged(pos, state.getBlock(), null);
		}
	}

	/** Air around a floor run to a north wall at {@code foot}, with floor and wall {@code high} blocks up. */
	private static void site(ServerLevel level, BlockPos foot, int high, int south) {
		for (BlockPos pos : BlockPos.betweenClosed(foot.offset(-1, -1, -2), foot.offset(2, high + 2, south))) {
			level.setBlockAndUpdate(pos, Blocks.AIR.defaultBlockState());
		}
		for (int dx = -1; dx <= 2; dx++) {
			for (int dz = 0; dz <= south; dz++) level.setBlockAndUpdate(foot.offset(dx, -1, dz), Blocks.STONE.defaultBlockState());
			for (int dy = 0; dy < high; dy++) level.setBlockAndUpdate(foot.offset(0, dy, -1), Blocks.STONE.defaultBlockState());
		}
	}

	private static BlockState wallRail(Direction facing, WallTrack track) {
		return MountedRails.kindOf(Blocks.RAIL).wall().defaultBlockState().setValue(WallRailBlock.FACING, facing).setValue(WallRailBlock.TRACK, track);
	}

	/** Placed the way a player's rail is placed, so it and its neighbours shape themselves. */
	private static void update(ServerLevel level, BlockPos pos, BlockState state) {
		level.setBlockAndUpdate(pos, state);
	}

	/**
	 * Placed without telling its neighbours. That alone does not keep a rail as laid:
	 * setting a block runs its onPlace whatever the flags, short of UPDATE_SKIP_ON_PLACE, and a
	 * floor rail's onPlace (vanilla's, and RailMeetsWallMixin's) turns it and the track beside it
	 * to join what it can reach. Wall and ceiling track's own onPlace shapes nothing.
	 */
	private static void set(ServerLevel level, BlockPos pos, BlockState state) {
		level.setBlock(pos, state, Block.UPDATE_CLIENTS);
	}

	private static void use(ServerLevel level, ServerPlayer player, BlockPos against, Direction face) {
		Vec3 hit = Vec3.atCenterOf(against).add(Vec3.atLowerCornerOf(face.getUnitVec3i()).scale(0.5));
		var result = UseBlockCallback.EVENT.invoker().interact(player, level, InteractionHand.MAIN_HAND, new BlockHitResult(hit, face, against, false));
		check(result.consumesAction(), "a rail held against " + against + " was not laid on it");
	}

	private static boolean wall(ServerLevel level, BlockPos pos, Direction facing, WallTrack track) {
		BlockState state = level.getBlockState(pos);
		return state.getBlock() instanceof WallRailBlock && state.getValue(WallRailBlock.FACING) == facing
			&& state.getValue(WallRailBlock.TRACK) == track;
	}

	private static int cart(ServerLevel level, Vec3 at, Vec3 motion) {
		AbstractMinecart cart = EntityTypes.MINECART.create(level, EntitySpawnReason.COMMAND);
		if (cart == null) throw new AssertionError("could not make a minecart");
		cart.snapTo(at.x, at.y, at.z, 0F, 0F);
		cart.setDeltaMovement(motion);
		level.addFreshEntity(cart);
		return cart.getId();
	}

	private static Vec3[] positions(ServerLevel level, int[] carts) {
		Vec3[] out = new Vec3[carts.length];
		for (int i = 0; i < carts.length; i++) {
			var cart = level.getEntity(carts[i]);
			if (cart == null) throw new AssertionError("cart " + i + " is gone");
			out[i] = cart.position();
		}
		return out;
	}

	private static void attempt(List<String> failures, Runnable test) {
		try {
			test.run();
		} catch (AssertionError e) {
			failures.add(e.getMessage());
		}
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

	private static void check(boolean holds, String otherwise) {
		if (!holds) throw new AssertionError(otherwise);
	}
}
