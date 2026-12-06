package justfatlard.minecart_mania.gametest;

import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Function;
import justfatlard.minecart_mania.cart.SurfaceRide;
import justfatlard.minecart_mania.rail.MountedRails;
import justfatlard.minecart_mania.rail.WallRailBlock;
import justfatlard.minecart_mania.rail.WallTrack;
import justfatlard.pandorical.gametest.Smoke;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.vehicle.minecart.AbstractMinecart;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;

/**
 * A cart on its own goes round a bend at the pace it is going. Run along a north wall round the
 * inside corner onto the east wall, level all the way so nothing but the rail's own drag changes
 * its speed, the cart covers as much ground each tick in the corner as its speed says. It used to
 * spend its speed on the length of the rail's arc while it rides the shorter arc inside it, and
 * crept round every bend at little more than half its pace.
 */
public final class BendPace implements FabricClientGameTest {
	private static final String MOD_ID = "minecart-mania-justfatlard";
	/** The least ground a tick in the bend may cover, as a share of the cart's speed. */
	private static final double PACE_LEAST = 0.85;

	@Override
	public void runTest(ClientGameTestContext context) {
		Smoke.run(context, MOD_ID, session -> {
			BlockPos o = ask(session, server -> session.player().blockPosition().offset(-40, 14, 20));
			int id = ask(session, server -> corner(server.overworld(), o));

			Vec3 was = null;
			BlockPos wasOn = null;
			double slowest = Double.POSITIVE_INFINITY;
			int whole = 0;
			for (int tick = 0; tick < 80; tick++) {
				session.waitTicks(1);
				Object[] seen = ask(session, server -> {
					AbstractMinecart cart = (AbstractMinecart) server.overworld().getEntity(id);
					if (cart == null) return null;
					return new Object[] {cart.position(), cart.getDeltaMovement().length(), SurfaceRide.blockOf(cart)};
				});
				if (seen == null) throw new AssertionError("the cart sent round a bend is gone");
				Vec3 at = (Vec3) seen[0];
				double speed = (double) seen[1];
				BlockPos on = (BlockPos) seen[2];
				// Only a tick spent wholly in the corner, begun and ended on it
				if (o.equals(on) && o.equals(wasOn) && speed > 0.02) {
					slowest = Math.min(slowest, at.distanceTo(was) / speed);
					whole++;
				}
				was = at;
				wasOn = on;
			}
			if (whole == 0) throw new AssertionError("a cart run round an inside corner never spent a whole tick in it");
			if (slowest < PACE_LEAST) {
				throw new AssertionError("a cart round an inside corner crept: a tick in the bend covered " + slowest + " of its speed");
			}
		});
		System.out.println("[minecart-mania test] PASSED BendPace");
	}

	/**
	 * Iron track along a north wall east to the corner it makes with an east wall, round it, and
	 * south along the east wall to a stop against a block, with a cart on the north wall going east.
	 */
	private static int corner(ServerLevel level, BlockPos o) {
		for (BlockPos pos : BlockPos.betweenClosed(o.offset(-10, -2, -2), o.offset(2, 2, 13))) {
			level.setBlock(pos, Blocks.AIR.defaultBlockState(), Block.UPDATE_CLIENTS);
		}
		WallRailBlock wall = MountedRails.kindOf(Blocks.RAIL).wall();
		for (int dy = -1; dy <= 1; dy++) {
			for (int dx = -9; dx <= 1; dx++) set(level, o.offset(dx, dy, -1), Blocks.STONE.defaultBlockState());
			for (int dz = -1; dz <= 12; dz++) set(level, o.offset(1, dy, dz), Blocks.STONE.defaultBlockState());
		}
		for (int dx = -8; dx <= -1; dx++) set(level, o.offset(dx, 0, 0), wall(wall, Direction.NORTH, WallTrack.ALONG));
		set(level, o, wall(wall, Direction.NORTH, WallTrack.RIGHT_CORNER));
		for (int dz = 1; dz <= 10; dz++) set(level, o.offset(0, 0, dz), wall(wall, Direction.EAST, WallTrack.ALONG));
		set(level, o.offset(0, 0, 11), Blocks.STONE.defaultBlockState());
		AbstractMinecart cart = EntityTypes.MINECART.create(level, EntitySpawnReason.COMMAND);
		if (cart == null) throw new AssertionError("could not make a minecart");
		cart.snapTo(o.getX() - 2.5, o.getY() + 0.15, o.getZ() + 0.45, 0F, 0F);
		cart.setDeltaMovement(new Vec3(0.3, 0, 0));
		level.addFreshEntity(cart);
		return cart.getId();
	}

	private static BlockState wall(WallRailBlock block, Direction facing, WallTrack track) {
		return block.defaultBlockState().setValue(WallRailBlock.FACING, facing).setValue(WallRailBlock.TRACK, track);
	}

	/**
	 * Track is set without its neighbours being told. That alone does not keep a rail as laid:
	 * setting a block runs its onPlace whatever the flags, short of UPDATE_SKIP_ON_PLACE, and a
	 * floor rail's onPlace (vanilla's, and RailMeetsWallMixin's) turns it and the track beside it.
	 * What is laid here keeps its shape because wall and ceiling track's own onPlace shapes nothing.
	 */
	private static void set(ServerLevel level, BlockPos pos, BlockState state) {
		level.setBlock(pos, state, Block.UPDATE_CLIENTS);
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
