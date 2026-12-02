package justfatlard.minecart_mania.gametest;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Function;
import justfatlard.minecart_mania.rail.CurvedPoweredRailBlock;
import justfatlard.minecart_mania.rail.MountedRails;
import justfatlard.minecart_mania.rail.Rails;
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
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.PoweredRailBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.RailShape;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;

/**
 * Powered rail round a curve: laid between two runs it curves, whichever is laid last; power
 * runs through the curve both ways and is gone again when the redstone is; a cart is pushed
 * round it; and a straight one shift-clicked between two runs at a corner turns to the curve.
 */
public final class PoweredCurves implements FabricClientGameTest {
	private static final String MOD_ID = "minecart-mania-justfatlard";

	@Override
	public void runTest(ClientGameTestContext context) {
		Smoke.run(context, MOD_ID, session -> {
			List<String> failures = ask(session, server -> {
				ServerLevel level = server.overworld();
				ServerPlayer player = session.player();
				BlockPos base = player.blockPosition().offset(6, 12, 0);
				List<String> out = new ArrayList<>();
				attempt(out, () -> curves(level, base, false));
				attempt(out, () -> curves(level, base.offset(4, 0, 0), true));
				attempt(out, () -> power(level, base.offset(8, 0, 0)));
				attempt(out, () -> cycle(level, player, base.offset(16, 0, 0)));
				return out;
			});

			BlockPos ride = ask(session, server -> session.player().blockPosition().offset(6, 12, 12));
			int cart = ask(session, server -> rideSite(server.overworld(), ride));
			boolean round = false;
			double fastest = 0;
			for (int tick = 0; tick < 100; tick++) {
				session.waitTicks(1);
				Vec3[] at = ask(session, server -> {
					var c = server.overworld().getEntity(cart);
					return c == null ? null : new Vec3[] {c.position(), c.getDeltaMovement()};
				});
				if (at == null) break;
				if (at[0].z < ride.getZ() - 3) round = true;
				fastest = Math.max(fastest, at[1].horizontalDistance());
			}
			if (!round) failures.add("a cart on a powered run did not go round the powered curve and on along the far run");
			if (fastest < 0.4) failures.add("a cart round a powered curve was not pushed along: fastest " + fastest);
			if (!failures.isEmpty()) throw new AssertionError(String.join("\n", failures));
		});
		System.out.println("[minecart-mania test] PASSED PoweredCurves");
	}

	/** Gold powered rail running in from the east to {@code o}, and away north from it: the rail at {@code o} curves. */
	private static void curves(ServerLevel level, BlockPos o, boolean cornerBeforeNorth) {
		floor(level, o, 2);
		BlockState gold = Blocks.POWERED_RAIL.defaultBlockState();
		update(level, o.east(), gold);
		update(level, o.east(2), gold);
		if (cornerBeforeNorth) {
			update(level, o, gold);
			update(level, o.north(), gold);
		} else {
			update(level, o.north(), gold);
			update(level, o, gold);
		}
		BlockState corner = level.getBlockState(o);
		String order = cornerBeforeNorth ? " (laid before the north run)" : " (laid after it)";
		check(corner.is(Rails.CURVED_POWERED_RAIL) && corner.getValue(CurvedPoweredRailBlock.SHAPE) == RailShape.NORTH_EAST,
			"a powered rail between an east run and a north run does not curve" + order + ": " + corner);
		List<BlockPos> joined = MountedRails.joinedNeighbours(level, o);
		check(joined.contains(o.east()) && joined.contains(o.north()), "the powered curve does not join both runs" + order + ": " + joined);
		check(level.getBlockState(o.north()).is(Blocks.POWERED_RAIL) && level.getBlockState(o.east()).is(Blocks.POWERED_RAIL),
			"the straight runs either side of a powered curve are not plain powered rail" + order);
	}

	/** Redstone under the east run powers it, the curve, and the north run beyond; taken away, all of it goes dark. */
	private static void power(ServerLevel level, BlockPos o) {
		floor(level, o, 3);
		BlockState gold = Blocks.POWERED_RAIL.defaultBlockState();
		update(level, o.east(2), gold);
		update(level, o.east(), gold);
		update(level, o.north(), gold);
		update(level, o.north(2), gold);
		update(level, o, gold);
		check(level.getBlockState(o).is(Rails.CURVED_POWERED_RAIL), "power site: the corner did not curve: " + level.getBlockState(o));

		level.setBlockAndUpdate(o.east(2).below(), Blocks.REDSTONE_BLOCK.defaultBlockState());
		for (BlockPos pos : List.of(o.east(2), o.east(), o, o.north(), o.north(2))) {
			check(level.getBlockState(pos).getValue(PoweredRailBlock.POWERED), "power does not reach " + pos + " through a powered curve: " + level.getBlockState(pos));
		}
		level.setBlockAndUpdate(o.east(2).below(), Blocks.STONE.defaultBlockState());
		for (BlockPos pos : List.of(o.east(2), o.east(), o, o.north(), o.north(2))) {
			check(!level.getBlockState(pos).getValue(PoweredRailBlock.POWERED), "a powered curve's line kept itself lit with the redstone gone, at " + pos);
		}
	}

	/** A straight powered rail at a corner, set without shaping, shift-clicked: it steps to the curve. */
	private static void cycle(ServerLevel level, ServerPlayer player, BlockPos o) {
		floor(level, o, 2);
		BlockState gold = Blocks.POWERED_RAIL.defaultBlockState();
		set(level, o.east(), gold.setValue(PoweredRailBlock.SHAPE, RailShape.EAST_WEST));
		set(level, o.north(), gold.setValue(PoweredRailBlock.SHAPE, RailShape.NORTH_SOUTH));
		set(level, o, gold.setValue(PoweredRailBlock.SHAPE, RailShape.NORTH_SOUTH));
		player.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY);
		player.setShiftKeyDown(true);
		for (int i = 0; i < 4 && !level.getBlockState(o).is(Rails.CURVED_POWERED_RAIL); i++) {
			UseBlockCallback.EVENT.invoker().interact(player, level, InteractionHand.MAIN_HAND, new BlockHitResult(Vec3.atCenterOf(o), Direction.UP, o, false));
		}
		player.setShiftKeyDown(false);
		BlockState after = level.getBlockState(o);
		check(after.is(Rails.CURVED_POWERED_RAIL) && after.getValue(CurvedPoweredRailBlock.SHAPE) == RailShape.NORTH_EAST,
			"shift-clicking a powered rail at a corner never offered the curve: " + after);
	}

	/** Five powered rails on redstone running in from the east, a curve, and eight running on north; a cart rolling in slowly. */
	private static int rideSite(ServerLevel level, BlockPos o) {
		for (BlockPos pos : BlockPos.betweenClosed(o.offset(-2, -1, -10), o.offset(7, 2, 2))) {
			level.setBlock(pos, Blocks.AIR.defaultBlockState(), Block.UPDATE_CLIENTS);
		}
		BlockState lit = Blocks.POWERED_RAIL.defaultBlockState().setValue(PoweredRailBlock.POWERED, true);
		for (int dx = 0; dx <= 5; dx++) set(level, o.offset(dx, -1, 0), Blocks.REDSTONE_BLOCK.defaultBlockState());
		for (int dz = -8; dz <= -1; dz++) set(level, o.offset(0, -1, dz), Blocks.REDSTONE_BLOCK.defaultBlockState());
		for (int dx = 1; dx <= 5; dx++) set(level, o.offset(dx, 0, 0), lit.setValue(PoweredRailBlock.SHAPE, RailShape.EAST_WEST));
		for (int dz = -8; dz <= -1; dz++) set(level, o.offset(0, 0, dz), lit.setValue(PoweredRailBlock.SHAPE, RailShape.NORTH_SOUTH));
		set(level, o, Rails.CURVED_POWERED_RAIL.defaultBlockState().setValue(CurvedPoweredRailBlock.SHAPE, RailShape.NORTH_EAST)
			.setValue(CurvedPoweredRailBlock.POWERED, true));
		AbstractMinecart cart = EntityTypes.MINECART.create(level, EntitySpawnReason.COMMAND);
		if (cart == null) throw new AssertionError("could not make a minecart");
		Vec3 at = Vec3.atBottomCenterOf(o.east(4));
		cart.snapTo(at.x, at.y, at.z, 0F, 0F);
		cart.setDeltaMovement(new Vec3(-0.1, 0, 0));
		level.addFreshEntity(cart);
		return cart.getId();
	}

	/** Stone under a corner at {@code o}, {@code reach} blocks east and north, and air above. */
	private static void floor(ServerLevel level, BlockPos o, int reach) {
		for (BlockPos pos : BlockPos.betweenClosed(o.offset(-1, -1, -reach - 1), o.offset(reach + 1, 2, 1))) {
			level.setBlockAndUpdate(pos, Blocks.AIR.defaultBlockState());
		}
		for (BlockPos pos : BlockPos.betweenClosed(o.offset(-1, -1, -reach - 1), o.offset(reach + 1, -1, 1))) {
			level.setBlockAndUpdate(pos, Blocks.STONE.defaultBlockState());
		}
	}

	private static void update(ServerLevel level, BlockPos pos, BlockState state) {
		level.setBlockAndUpdate(pos, state);
	}

	private static void set(ServerLevel level, BlockPos pos, BlockState state) {
		level.setBlock(pos, state, Block.UPDATE_CLIENTS);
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
