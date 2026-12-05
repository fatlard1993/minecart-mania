package justfatlard.minecart_mania.gametest;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Function;
import justfatlard.minecart_mania.cart.SurfaceRide;
import justfatlard.minecart_mania.rail.CeilingRailBlock;
import justfatlard.minecart_mania.rail.CurvedPoweredRailBlock;
import justfatlard.minecart_mania.rail.MountedRailBlock;
import justfatlard.minecart_mania.rail.MountedRails;
import justfatlard.minecart_mania.rail.Rails;
import justfatlard.minecart_mania.rail.WallRailBlock;
import justfatlard.minecart_mania.rail.WallTrack;
import justfatlard.pandorical.gametest.Smoke;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.vehicle.minecart.AbstractMinecart;
import net.minecraft.world.entity.vehicle.minecart.MinecartHopper;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.RailShape;
import net.minecraft.world.phys.Vec3;

/**
 * Detector and activator rails curved and on walls and ceilings: laid round a corner they
 * curve; a cart on a ceiling, wall or curved detector lights it and strongly powers the block it
 * lies on, and it goes dark once the cart has gone; a powered activator on a wall or curved
 * locks a hopper cart on it; and power runs up a wall along activator track.
 */
public final class DetectorActivatorTrack implements FabricClientGameTest {
	private static final String MOD_ID = "minecart-mania-justfatlard";

	@Override
	public void runTest(ClientGameTestContext context) {
		Smoke.run(context, MOD_ID, session -> {
			List<String> failures = ask(session, server -> {
				ServerLevel level = server.overworld();
				BlockPos base = session.player().blockPosition().offset(-30, 12, 0);
				List<String> out = new ArrayList<>();
				attempt(out, () -> curves(level, base, Blocks.DETECTOR_RAIL, Rails.CURVED_DETECTOR_RAIL));
				attempt(out, () -> curves(level, base.offset(4, 0, 0), Blocks.ACTIVATOR_RAIL, Rails.CURVED_ACTIVATOR_RAIL));
				attempt(out, () -> powerUpTheWall(level, base.offset(8, 0, 0)));
				return out;
			});

			BlockPos o = ask(session, server -> session.player().blockPosition().offset(-30, 12, 12));
			BlockPos ceiling = o, wall = o.offset(4, 0, 0), curved = o.offset(8, 0, 0);
			BlockPos wallActivator = o.offset(12, 0, 0), curvedActivator = o.offset(16, 0, 0);
			int[] carts = ask(session, server -> {
				ServerLevel level = server.overworld();
				return new int[] {
					detectorSite(level, ceiling, Direction.UP),
					detectorSite(level, wall, Direction.NORTH),
					detectorSite(level, curved, Direction.DOWN),
					activatorSite(level, wallActivator, false),
					activatorSite(level, curvedActivator, true)};
			});
			session.waitTicks(10);
			failures.addAll(ask(session, server -> {
				ServerLevel level = server.overworld();
				List<String> out = new ArrayList<>();
				lit(out, level, ceiling, Direction.UP, true, "a cart on a ceiling detector");
				lit(out, level, wall, Direction.NORTH, true, "a cart on a wall detector");
				lit(out, level, curved, Direction.DOWN, true, "a cart on a curved detector");
				for (int i = 3; i < 5; i++) {
					if (level.getEntity(carts[i]) instanceof MinecartHopper hopper && hopper.isEnabled()) {
						out.add("a hopper cart on a powered " + (i == 3 ? "wall" : "curved") + " activator rail was not locked");
					}
				}
				for (int i = 0; i < 3; i++) {
					Entity cart = level.getEntity(carts[i]);
					if (cart != null) cart.discard();
				}
				return out;
			}));
			session.waitTicks(30);
			failures.addAll(ask(session, server -> {
				ServerLevel level = server.overworld();
				List<String> out = new ArrayList<>();
				lit(out, level, ceiling, Direction.UP, false, "a ceiling detector with its cart gone");
				lit(out, level, wall, Direction.NORTH, false, "a wall detector with its cart gone");
				lit(out, level, curved, Direction.DOWN, false, "a curved detector with its cart gone");
				return out;
			}));
			if (!failures.isEmpty()) throw new AssertionError(String.join("\n", failures));
		});
		System.out.println("[minecart-mania test] PASSED DetectorActivatorTrack");
	}

	/** {@code rail} running in from the east to {@code o}, and away north from it: the rail at {@code o} becomes {@code curved}. */
	private static void curves(ServerLevel level, BlockPos o, Block rail, CurvedPoweredRailBlock curved) {
		clear(level, o.offset(-1, 0, -3), o.offset(3, 2, 1));
		for (BlockPos pos : BlockPos.betweenClosed(o.offset(-1, -1, -3), o.offset(3, -1, 1))) level.setBlockAndUpdate(pos, Blocks.STONE.defaultBlockState());
		level.setBlockAndUpdate(o.east(2), rail.defaultBlockState());
		level.setBlockAndUpdate(o.east(), rail.defaultBlockState());
		level.setBlockAndUpdate(o.north(), rail.defaultBlockState());
		level.setBlockAndUpdate(o, rail.defaultBlockState());
		BlockState corner = level.getBlockState(o);
		check(corner.is(curved) && corner.getValue(CurvedPoweredRailBlock.SHAPE) == RailShape.NORTH_EAST,
			rail + " between an east run and a north run does not curve: " + corner);
		List<BlockPos> joined = MountedRails.joinedNeighbours(level, o);
		check(joined.contains(o.east()) && joined.contains(o.north()), "the curved " + rail + " does not join both runs: " + joined);
	}

	/** Activator rail along the floor north to a wall and up it, redstone under the far end of the floor run: the climb is powered. */
	private static void powerUpTheWall(ServerLevel level, BlockPos foot) {
		clear(level, foot.offset(-1, -1, -2), foot.offset(1, 4, 4));
		for (int dz = 0; dz <= 3; dz++) level.setBlockAndUpdate(foot.offset(0, -1, dz), Blocks.STONE.defaultBlockState());
		for (int dy = 0; dy <= 3; dy++) level.setBlockAndUpdate(foot.offset(0, dy, -1), Blocks.STONE.defaultBlockState());
		var kind = MountedRails.kindOf(Blocks.ACTIVATOR_RAIL);
		check(kind != null, "the activator rail has no wall or ceiling form");
		BlockState straight = Blocks.ACTIVATOR_RAIL.defaultBlockState().setValue(BlockStateProperties.RAIL_SHAPE_STRAIGHT, RailShape.NORTH_SOUTH);
		BlockState wall = kind.wall().defaultBlockState().setValue(WallRailBlock.FACING, Direction.NORTH);
		level.setBlockAndUpdate(foot.south(2), straight);
		level.setBlockAndUpdate(foot.south(), straight);
		level.setBlockAndUpdate(foot, wall.setValue(WallRailBlock.TRACK, WallTrack.FROM_FLOOR));
		level.setBlockAndUpdate(foot.above(), wall.setValue(WallRailBlock.TRACK, WallTrack.CLIMB));
		level.setBlockAndUpdate(foot.above(2), wall.setValue(WallRailBlock.TRACK, WallTrack.CLIMB));
		List<BlockPos> line = List.of(foot.south(2), foot.south(), foot, foot.above(), foot.above(2));

		level.setBlockAndUpdate(foot.offset(0, -1, 2), Blocks.REDSTONE_BLOCK.defaultBlockState());
		for (BlockPos pos : line) {
			check(level.getBlockState(pos).getValue(BlockStateProperties.POWERED), "power along activator track does not reach " + pos + " up the wall: " + level.getBlockState(pos));
		}
		level.setBlockAndUpdate(foot.offset(0, -1, 2), Blocks.STONE.defaultBlockState());
		for (BlockPos pos : line) {
			check(!level.getBlockState(pos).getValue(BlockStateProperties.POWERED), "activator track up a wall stayed lit with the redstone gone, at " + pos);
		}
	}

	/** A detector lying on the {@code on} face of {@code o}: on a ceiling, a north wall, or curved on the floor. A minecart set on it. */
	private static int detectorSite(ServerLevel level, BlockPos o, Direction on) {
		clear(level, o.offset(-1, -1, -1), o.offset(1, 1, 1));
		level.setBlockAndUpdate(o.relative(on), Blocks.STONE.defaultBlockState());
		var kind = MountedRails.kindOf(Blocks.DETECTOR_RAIL);
		BlockState state = switch (on) {
			case UP -> kind.ceiling().defaultBlockState().setValue(CeilingRailBlock.TRACK, RailShape.EAST_WEST);
			case DOWN -> Rails.CURVED_DETECTOR_RAIL.defaultBlockState().setValue(CurvedPoweredRailBlock.SHAPE, RailShape.NORTH_EAST);
			default -> kind.wall().defaultBlockState().setValue(WallRailBlock.FACING, on).setValue(WallRailBlock.TRACK, WallTrack.ALONG);
		};
		level.setBlock(o, state, Block.UPDATE_CLIENTS);
		return cart(level, o, EntityTypes.MINECART);
	}

	/** A powered activator rail at {@code o}, climbing a wall of redstone or curved over a redstone block, with a hopper cart on it. */
	private static int activatorSite(ServerLevel level, BlockPos o, boolean curved) {
		clear(level, o.offset(-1, -1, -1), o.offset(1, 1, 1));
		BlockState state;
		if (curved) {
			level.setBlockAndUpdate(o.below(), Blocks.REDSTONE_BLOCK.defaultBlockState());
			state = Rails.CURVED_ACTIVATOR_RAIL.defaultBlockState().setValue(CurvedPoweredRailBlock.SHAPE, RailShape.NORTH_EAST);
		} else {
			level.setBlockAndUpdate(o.north(), Blocks.REDSTONE_BLOCK.defaultBlockState());
			state = MountedRails.kindOf(Blocks.ACTIVATOR_RAIL).wall().defaultBlockState()
				.setValue(WallRailBlock.FACING, Direction.NORTH).setValue(WallRailBlock.TRACK, WallTrack.ALONG);
		}
		level.setBlockAndUpdate(o, state);
		check(level.getBlockState(o).getValue(BlockStateProperties.POWERED), "an activator rail with redstone beside it is not powered: " + level.getBlockState(o));
		return cart(level, o, EntityTypes.HOPPER_MINECART);
	}

	private static int cart(ServerLevel level, BlockPos o, EntityType<? extends AbstractMinecart> type) {
		AbstractMinecart cart = type.create(level, EntitySpawnReason.COMMAND);
		if (cart == null) throw new AssertionError("could not make a " + type);
		BlockState state = level.getBlockState(o);
		Vec3 at = state.getBlock() instanceof MountedRailBlock ? SurfaceRide.restingSpot(state, o) : Vec3.atBottomCenterOf(o);
		cart.snapTo(at.x, at.y, at.z, 0F, 0F);
		level.addFreshEntity(cart);
		return cart.getId();
	}

	/** Whether the detector at {@code o} is lit, and strongly powering the block on its {@code on} face, as {@code want}. */
	private static void lit(List<String> failures, ServerLevel level, BlockPos o, Direction on, boolean want, String what) {
		BlockState state = level.getBlockState(o);
		boolean powered = state.hasProperty(BlockStateProperties.POWERED) && state.getValue(BlockStateProperties.POWERED);
		int strong = level.getDirectSignalTo(o.relative(on));
		if (powered != want || (strong == 15) != want) {
			failures.add(what + (want ? " is not lit" : " is still lit") + ": " + state + ", strong power into the block it lies on " + strong);
		}
	}

	private static void clear(ServerLevel level, BlockPos from, BlockPos to) {
		for (BlockPos pos : BlockPos.betweenClosed(from, to)) level.setBlock(pos, Blocks.AIR.defaultBlockState(), Block.UPDATE_CLIENTS);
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
