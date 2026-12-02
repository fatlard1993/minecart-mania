package justfatlard.minecart_mania.gametest;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Function;
import justfatlard.minecart_mania.rail.CeilingRailBlock;
import justfatlard.minecart_mania.rail.MountedRails;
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
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.RailShape;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;

/**
 * Track upside down under a ceiling that steps down a block: rail held against the higher
 * ceiling, against the lower, and against the higher ceiling's last block over the step, which
 * slopes down from one to the other, whichever side of the step is laid first; and a cart ridden
 * down the slope from the higher ceiling to the lower.
 */
public final class CeilingSlopes implements FabricClientGameTest {
	private static final String MOD_ID = "minecart-mania-justfatlard";

	@Override
	public void runTest(ClientGameTestContext context) {
		Smoke.run(context, MOD_ID, session -> {
			List<String> failures = ask(session, server -> {
				ServerLevel level = server.overworld();
				ServerPlayer player = session.player();
				BlockPos base = player.blockPosition().offset(6, 12, 0);
				List<String> out = new ArrayList<>();
				attempt(out, () -> lays(level, player, base, false));
				attempt(out, () -> lays(level, player, base.offset(3, 0, 0), true));
				return out;
			});

			BlockPos ride = ask(session, server -> session.player().blockPosition().offset(12, 12, 0));
			int cart = ask(session, server -> {
				ServerLevel level = server.overworld();
				lays(level, session.player(), ride, false);
				AbstractMinecart made = EntityTypes.MINECART.create(level, EntitySpawnReason.COMMAND);
				if (made == null) throw new AssertionError("could not make a minecart");
				made.snapTo(ride.getX() + 0.5, ride.getY() + 2.2, ride.getZ() - 2.5, 0F, 0F);
				made.setDeltaMovement(new Vec3(0, 0, 0.4));
				level.addFreshEntity(made);
				return made.getId();
			});
			boolean down = false;
			for (int tick = 0; tick < 100 && !down; tick++) {
				session.waitTicks(1);
				Vec3 at = ask(session, server -> server.overworld().getEntity(cart).position());
				if (at.z > ride.getZ() + 2 && Math.abs(at.y - (ride.getY() + 1.2)) < 0.1) down = true;
			}
			if (!down) failures.add("a cart under the higher ceiling did not ride down the upside-down slope and on under the lower");
			if (!failures.isEmpty()) throw new AssertionError(String.join("\n", failures));
		});
		System.out.println("[minecart-mania test] PASSED CeilingSlopes");
	}

	/**
	 * A ceiling three high north of {@code o} and two high south of it, rail under both, and the
	 * rail at {@code o} under the last block of the higher one, laid before or after the lower run.
	 */
	private static void lays(ServerLevel level, ServerPlayer player, BlockPos o, boolean slopeFirst) {
		for (BlockPos pos : BlockPos.betweenClosed(o.offset(-1, 0, -4), o.offset(1, 4, 5))) level.setBlockAndUpdate(pos, Blocks.AIR.defaultBlockState());
		for (int dz = -3; dz <= 0; dz++) level.setBlockAndUpdate(o.offset(0, 3, dz), Blocks.STONE.defaultBlockState());
		for (int dz = 1; dz <= 4; dz++) level.setBlockAndUpdate(o.offset(0, 2, dz), Blocks.STONE.defaultBlockState());
		player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.RAIL, 64));
		player.setXRot(-30);
		player.setYRot(0);
		for (int dz = -3; dz <= -1; dz++) use(level, player, o.offset(0, 3, dz), Direction.DOWN);
		if (slopeFirst) use(level, player, o.offset(0, 3, 0), Direction.DOWN);
		for (int dz = 1; dz <= 3; dz++) use(level, player, o.offset(0, 2, dz), Direction.DOWN);
		if (!slopeFirst) use(level, player, o.offset(0, 3, 0), Direction.DOWN);

		String order = slopeFirst ? " (laid before the lower run)" : " (laid after it)";
		BlockState slope = level.getBlockState(o.offset(0, 2, 0));
		check(slope.getBlock() instanceof CeilingRailBlock && slope.getValue(CeilingRailBlock.TRACK) == RailShape.ASCENDING_NORTH,
			"the rail over a step down in a ceiling does not slope down it" + order + ": " + slope);
		List<BlockPos> joined = MountedRails.joinedNeighbours(level, o.offset(0, 2, 0));
		check(joined.contains(o.offset(0, 2, -1)) && joined.contains(o.offset(0, 1, 1)),
			"the upside-down slope does not join the ceiling rail above and below it" + order + ": " + joined);
	}

	private static void use(ServerLevel level, ServerPlayer player, BlockPos against, Direction face) {
		Vec3 hit = Vec3.atCenterOf(against).add(Vec3.atLowerCornerOf(face.getUnitVec3i()).scale(0.5));
		var result = UseBlockCallback.EVENT.invoker().interact(player, level, InteractionHand.MAIN_HAND, new BlockHitResult(hit, face, against, false));
		check(result.consumesAction(), "a rail held against the underside of " + against + " was not laid");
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
