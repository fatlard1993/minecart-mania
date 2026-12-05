package justfatlard.minecart_mania.gametest;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Function;
import justfatlard.pandorical.gametest.Smoke;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.minecraft.core.BlockPos;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.vehicle.minecart.AbstractMinecart;
import net.minecraft.world.level.block.BaseRailBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.PoweredRailBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.RailShape;
import net.minecraft.world.phys.Vec3;

/**
 * Jumps. A cart driven along lit gold rail east and up a lit powered slope that ends in the air
 * flies off the top, high and on, and comes down on the rail laid beyond the gap, riding on along
 * it, never back toward the ramp. The same slope with ground beyond its top is a climb onto a
 * ledge, and the cart rolls onto the ledge without leaving it; with rail beyond its top it is a
 * climb that levels off, and the cart stays on its rails.
 */
public final class RampJumps implements FabricClientGameTest {
	private static final String MOD_ID = "minecart-mania-justfatlard";
	private static final int RAMP = 8;
	private static final int GAP = 3;
	private static final int LENGTH = 70;

	@Override
	public void runTest(ClientGameTestContext context) {
		Smoke.run(context, MOD_ID, session -> {
			BlockPos o = ask(session, server -> session.player().blockPosition().offset(-40, 14, -40));
			BlockPos jump = o, ledge = o.offset(0, 0, 6), plateau = o.offset(0, 0, 12);
			int[] carts = ask(session, server -> {
				ServerLevel level = server.overworld();
				return new int[] {site(level, jump, Beyond.GAP), site(level, ledge, Beyond.GROUND), site(level, plateau, Beyond.RAIL)};
			});

			double[] highest = {Double.NEGATIVE_INFINITY, Double.NEGATIVE_INFINITY, Double.NEGATIVE_INFINITY};
			double furthest = Double.NEGATIVE_INFINITY;
			boolean backed = false;
			for (int tick = 0; tick < 140; tick++) {
				session.waitTicks(1);
				Vec3[] at = ask(session, server -> {
					Vec3[] out = new Vec3[carts.length];
					for (int i = 0; i < carts.length; i++) {
						var cart = server.overworld().getEntity(carts[i]);
						out[i] = cart == null ? null : cart.position();
					}
					return out;
				});
				for (int i = 0; i < at.length; i++) if (at[i] != null) highest[i] = Math.max(highest[i], at[i].y);
				if (at[0] != null) {
					if (furthest > o.getX() + RAMP + 1 && at[0].x < furthest - 2) backed = true;
					furthest = Math.max(furthest, at[0].x);
				}
			}

			double top = o.getY() + 1;
			List<String> failures = new ArrayList<>();
			if (highest[0] < top + 1.5) failures.add("a cart driven fast up a lit powered slope ending in the air did not jump: highest " + (highest[0] - top) + " over the top");
			if (backed) failures.add("a jumping cart came back toward the ramp");
			String landed = ask(session, server -> {
				ServerLevel level = server.overworld();
				if (!(level.getEntity(carts[0]) instanceof AbstractMinecart cart)) return "the jumping cart is gone";
				if (cart.getX() < o.getX() + RAMP + GAP + 2) return "the jumping cart did not clear the gap: it is at " + cart.position();
				if (!(level.getBlockState(cart.getCurrentBlockPosOrRailBelow()).getBlock() instanceof BaseRailBlock)) {
					return "the jumping cart did not come down on the rail beyond the gap: it is at " + cart.position();
				}
				return null;
			});
			if (landed != null) failures.add(landed);
			if (highest[1] > top + 1.0) failures.add("a cart climbing onto a ledge jumped off it: highest " + (highest[1] - top) + " over the top");
			if (highest[2] > top + 1.0) failures.add("a cart on a climb that levels off left its rails: highest " + (highest[2] - top) + " over the top");
			if (!failures.isEmpty()) throw new AssertionError(String.join("\n", failures));
		});
		System.out.println("[minecart-mania test] PASSED RampJumps");
	}

	private enum Beyond { GAP, GROUND, RAIL }

	/**
	 * Lit gold rail east from {@code o} on redstone, rising one block at the end; beyond its top a
	 * gap and then rail a level higher, or ground, or rail running straight on. A minecart on it
	 * going east fast.
	 */
	private static int site(ServerLevel level, BlockPos o, Beyond beyond) {
		for (BlockPos pos : BlockPos.betweenClosed(o.offset(-2, -1, -2), o.offset(LENGTH + 2, 8, 2))) {
			level.setBlock(pos, Blocks.AIR.defaultBlockState(), Block.UPDATE_CLIENTS);
		}
		BlockState lit = Blocks.POWERED_RAIL.defaultBlockState().setValue(PoweredRailBlock.POWERED, true);
		for (int dx = -1; dx <= RAMP; dx++) {
			level.setBlock(o.offset(dx, -1, 0), Blocks.REDSTONE_BLOCK.defaultBlockState(), Block.UPDATE_CLIENTS);
			level.setBlock(o.offset(dx, 0, 0), lit.setValue(PoweredRailBlock.SHAPE, dx == RAMP ? RailShape.ASCENDING_EAST : RailShape.EAST_WEST), Block.UPDATE_CLIENTS);
		}
		int from = beyond == Beyond.GAP ? RAMP + 1 + GAP : RAMP + 1;
		for (int dx = from; dx <= LENGTH; dx++) {
			level.setBlock(o.offset(dx, 0, 0), Blocks.STONE.defaultBlockState(), Block.UPDATE_CLIENTS);
			if (beyond != Beyond.GROUND) level.setBlock(o.offset(dx, 1, 0), Blocks.RAIL.defaultBlockState().setValue(BaseRailBlock.WATERLOGGED, false), Block.UPDATE_CLIENTS);
		}
		AbstractMinecart cart = EntityTypes.MINECART.create(level, EntitySpawnReason.COMMAND);
		if (cart == null) throw new AssertionError("could not make a minecart");
		Vec3 at = Vec3.atBottomCenterOf(o);
		cart.snapTo(at.x, at.y, at.z, 0F, 0F);
		cart.setDeltaMovement(new Vec3(1.2, 0, 0));
		level.addFreshEntity(cart);
		return cart.getId();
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
