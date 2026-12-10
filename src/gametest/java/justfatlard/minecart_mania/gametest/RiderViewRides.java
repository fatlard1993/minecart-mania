package justfatlard.minecart_mania.gametest;

import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Function;
import justfatlard.minecart_mania.rail.CeilingRailBlock;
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
import net.minecraft.util.Mth;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.vehicle.minecart.AbstractMinecart;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.PoweredRailBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.RailShape;
import net.minecraft.world.phys.Vec3;
import org.joml.Quaternionf;
import org.joml.Vector3f;

/**
 * The player's own view riding a cart: carried round a curve on the floor with the mouse never
 * touched, and round a loop up a wall, along a ceiling and down the far wall, lap after lap as the
 * cart speeds up, without the view swinging round to face back down the track, drawn at full speed
 * or at a few frames a second; and upside down under the ceiling.
 */
public final class RiderViewRides implements FabricClientGameTest {
	private static final String MOD_ID = "minecart-mania-justfatlard";

	@Override
	public void runTest(ClientGameTestContext context) {
		Smoke.run(context, MOD_ID, session -> {
			// Round a curve: east along the floor, then north
			BlockPos curve = ask(session, server -> session.player().blockPosition().offset(-3, 12, 10));
			ask(session, server -> {
				ServerLevel level = server.overworld();
				clear(level, curve.offset(-6, 0, -9), curve.offset(2, 3, 2));
				for (int dx = -5; dx <= 0; dx++) set(level, curve.offset(dx, -1, 0), Blocks.STONE.defaultBlockState());
				for (int dz = -8; dz <= -1; dz++) set(level, curve.offset(0, -1, dz), Blocks.STONE.defaultBlockState());
				for (int dx = -5; dx <= -1; dx++) set(level, curve.offset(dx, 0, 0), Blocks.RAIL.defaultBlockState().setValue(net.minecraft.world.level.block.RailBlock.SHAPE, RailShape.EAST_WEST));
				set(level, curve, Blocks.RAIL.defaultBlockState().setValue(net.minecraft.world.level.block.RailBlock.SHAPE, RailShape.NORTH_WEST));
				for (int dz = -8; dz <= -1; dz++) set(level, curve.offset(0, 0, dz), Blocks.RAIL.defaultBlockState().setValue(net.minecraft.world.level.block.RailBlock.SHAPE, RailShape.NORTH_SOUTH));
				// A buffer at the end: the ride outlasts the track, and run off its end the cart fell twelve
				// blocks, which on 26.4 kills its rider, so the loop rides after it had no one aboard
				set(level, curve.offset(0, 0, -9), Blocks.STONE.defaultBlockState());
				ride(level, session, Vec3.atBottomCenterOf(curve.offset(-4, 0, 0)), new Vec3(0.4, 0, 0), -90F);
				return 0;
			});
			session.waitTicks(5);
			float before = session.context().computeOnClient(client -> client.player.getYRot());
			session.waitTicks(60);
			float after = session.context().computeOnClient(client -> client.player.getYRot());
			float turned = Mth.wrapDegrees(after - before);
			java.util.List<String> failures = new java.util.ArrayList<>();
			if (Math.abs(turned + 90) >= 15) failures.add("the view was not carried round a curve from east to north: it turned " + turned + " degrees");
			ask(session, server -> {
				session.player().stopRiding();
				return 0;
			});

			// Round a loop on its end
			BlockPos o = ask(session, server -> session.player().blockPosition().offset(6, 14, 0));
			Lapped smooth = lapLoop(session, o, 0);
			if (!smooth.upsideDown()) failures.add("riding along a ceiling, the view never turned upside down");
			if (smooth.leastAlong() < -0.5) failures.add("the first laps round a loop the view swung round to face back down the track: " + smooth.leastAlong() + " along the way it went");
			ask(session, server -> {
				session.player().stopRiding();
				return 0;
			});

			// The same at a few frames a second, as a slow machine draws it. A turn taken up as it
			// arrives rather than where the cart is drawn faces the view back here, at so few frames.
			// The view taking the shorter way back once it trails by nearly half a turn does not show
			// here at any frame rate, and above only in about one run of three.
			Lapped slow = lapLoop(session, o.offset(0, 0, 12), SLOW_FRAMES);
			if (slow.leastAlong() < -0.5) failures.add("the first laps round a loop at " + SLOW_FRAMES + " frames a second the view swung round to face back down the track: " + slow.leastAlong() + " along the way it went");
			if (!failures.isEmpty()) throw new AssertionError(String.join("\n", failures));
		});
		System.out.println("[minecart-mania test] PASSED RiderViewRides");
	}

	private static final int SLOW_FRAMES = 15;
	private static final int LAPS = 3;

	private record Lapped(double leastAlong, boolean upsideDown) {}

	/**
	 * The player sent round a loop built at {@code o}, drawn at no more than {@code frames} a second
	 * where that is above 0: the least the view faced along the way the cart went over its first
	 * laps, and whether it turned upside down. The view trails the cart furthest on the laps at
	 * speed, and a view swung round to face back down the track faces against the way it goes.
	 */
	private static Lapped lapLoop(Smoke.Session session, BlockPos o, int frames) {
		ask(session, server -> {
			loop(server.overworld(), o);
			ride(server.overworld(), session, Vec3.atBottomCenterOf(o.offset(0, 0, 2)), new Vec3(0, 0, -0.5), 180F);
			return 0;
		});
		int framesWere = session.context().computeOnClient(client -> client.options.framerateLimit().get());
		Vec3 lastAt = null;
		double leastAlong = 1;
		boolean upsideDown = false;
		boolean overTop = false;
		int laps = 0;
		try {
			for (int tick = 0; tick < 120 && laps < LAPS; tick++) {
				if (frames > 0) {
					// Set every tick: the test harness puts its own options back
					session.context().computeOnClient(client -> {
						client.options.framerateLimit().set(frames);
						return 0;
					});
				}
				session.waitTicks(1);
				Object[] seen = session.context().computeOnClient(client -> new Object[] {
					new Quaternionf(client.gameRenderer.mainCamera().rotation()), client.player.getVehicle().position()});
				Quaternionf view = (Quaternionf) seen[0];
				Vec3 at = (Vec3) seen[1];
				if (view.transform(new Vector3f(0, 1, 0)).y < -0.5F) upsideDown = true;
				if (at.y > o.getY() + 2) overTop = true;
				else if (overTop && at.y < o.getY() + 0.5) {
					overTop = false;
					laps++;
				}
				// The first few ticks the view is still settling from getting in
				if (lastAt != null && tick >= 5 && at.distanceTo(lastAt) > 0.05) {
					Vector3f facing = view.transform(new Vector3f(0, 0, -1));
					Vec3 going = at.subtract(lastAt).normalize();
					leastAlong = Math.min(leastAlong, facing.x * going.x + facing.y * going.y + facing.z * going.z);
				}
				lastAt = at;
			}
		} finally {
			session.context().computeOnClient(client -> {
				client.options.framerateLimit().set(framesWere);
				return 0;
			});
		}
		if (laps < LAPS) throw new AssertionError("the cart sent round a loop did not go round it " + LAPS + " times: " + laps + " laps");
		return new Lapped(leastAlong, upsideDown);
	}

	/** The player in a fresh cart at {@code at}, facing {@code yaw}, rolling at {@code motion}. */
	private static void ride(ServerLevel level, Smoke.Session session, Vec3 at, Vec3 motion, float yaw) {
		AbstractMinecart cart = EntityTypes.MINECART.create(level, EntitySpawnReason.COMMAND);
		if (cart == null) throw new AssertionError("could not make a minecart");
		cart.snapTo(at.x, at.y, at.z, 0F, 0F);
		level.addFreshEntity(cart);
		var player = session.player();
		player.teleportTo(level, at.x, at.y + 0.5, at.z, java.util.Set.of(), yaw, 10F, true);
		check(player.startRiding(cart, true, true), "the player would not get in the cart");
		cart.setDeltaMovement(motion);
	}

	/** The box loop from the ride tests: powered rail on redstone along a floor, up a wall, back along a ceiling, down the far wall. */
	private static void loop(ServerLevel level, BlockPos o) {
		clear(level, o.offset(-2, -2, -2), o.offset(2, 6, 7));
		WallRailBlock wall = MountedRails.kindOf(Blocks.POWERED_RAIL).wall();
		CeilingRailBlock ceiling = MountedRails.kindOf(Blocks.POWERED_RAIL).ceiling();
		for (int dz = -1; dz <= 5; dz++) {
			set(level, o.offset(0, -1, dz), Blocks.REDSTONE_BLOCK.defaultBlockState());
			set(level, o.offset(0, 4, dz), Blocks.REDSTONE_BLOCK.defaultBlockState());
		}
		for (int dy = 0; dy <= 3; dy++) {
			set(level, o.offset(0, dy, -1), Blocks.REDSTONE_BLOCK.defaultBlockState());
			set(level, o.offset(0, dy, 5), Blocks.REDSTONE_BLOCK.defaultBlockState());
		}
		for (int dz = 1; dz <= 3; dz++) {
			set(level, o.offset(0, 0, dz), Blocks.POWERED_RAIL.defaultBlockState().setValue(PoweredRailBlock.POWERED, true));
			set(level, o.offset(0, 3, dz), ceiling.defaultBlockState().setValue(CeilingRailBlock.TRACK, RailShape.NORTH_SOUTH));
		}
		set(level, o, wall(wall, Direction.NORTH, WallTrack.FROM_FLOOR));
		set(level, o.above(), wall(wall, Direction.NORTH, WallTrack.CLIMB));
		set(level, o.above(2), wall(wall, Direction.NORTH, WallTrack.CLIMB));
		set(level, o.above(3), wall(wall, Direction.NORTH, WallTrack.TO_CEILING));
		set(level, o.offset(0, 0, 4), wall(wall, Direction.SOUTH, WallTrack.FROM_FLOOR));
		set(level, o.offset(0, 1, 4), wall(wall, Direction.SOUTH, WallTrack.CLIMB));
		set(level, o.offset(0, 2, 4), wall(wall, Direction.SOUTH, WallTrack.CLIMB));
		set(level, o.offset(0, 3, 4), wall(wall, Direction.SOUTH, WallTrack.TO_CEILING));
		for (BlockPos pos : BlockPos.betweenClosed(o.offset(-1, -1, -1), o.offset(1, 6, 6))) {
			BlockState state = level.getBlockState(pos);
			if (MountedRails.isMounted(state)) level.neighborChanged(pos, state.getBlock(), null);
		}
	}

	private static BlockState wall(WallRailBlock block, Direction facing, WallTrack track) {
		return block.defaultBlockState().setValue(WallRailBlock.FACING, facing).setValue(WallRailBlock.TRACK, track);
	}

	private static void clear(ServerLevel level, BlockPos from, BlockPos to) {
		for (BlockPos pos : BlockPos.betweenClosed(from, to)) level.setBlock(pos, Blocks.AIR.defaultBlockState(), Block.UPDATE_CLIENTS);
	}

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

	private static void check(boolean holds, String otherwise) {
		if (!holds) throw new AssertionError(otherwise);
	}
}
