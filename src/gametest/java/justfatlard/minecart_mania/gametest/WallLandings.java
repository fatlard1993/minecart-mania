package justfatlard.minecart_mania.gametest;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Function;
import justfatlard.minecart_mania.cart.ChainLinks;
import justfatlard.minecart_mania.cart.SurfaceRide;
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
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.Vec3;

/**
 * Jumps that land on wall track. A cart run fast along lit powered track on a wall off the end of
 * its run flies the gap along the wall and comes down on the run carried on beyond it a block
 * lower, riding on along it; a chained train of three does the same and stays chained.
 */
public final class WallLandings implements FabricClientGameTest {
	private static final String MOD_ID = "minecart-mania-justfatlard";
	private static final int END = 8;
	private static final int GAP = 3;
	private static final int LENGTH = 40;

	@Override
	public void runTest(ClientGameTestContext context) {
		Smoke.run(context, MOD_ID, session -> {
			BlockPos o = ask(session, server -> session.player().blockPosition().offset(-40, 14, 40));
			BlockPos solo = o, train = o.offset(0, 0, 8);
			int[][] carts = ask(session, server -> new int[][] {
				run(server.overworld(), session.player(), solo, 1),
				run(server.overworld(), session.player(), train, 3)});
			session.waitTicks(100);
			List<String> failures = ask(session, server -> {
				ServerLevel level = server.overworld();
				List<String> out = new ArrayList<>();
				landed(level, solo, carts[0][0], "a cart jumped off the end of a wall run", out);
				for (int k = 0; k < carts[1].length; k++) landed(level, train, carts[1][k], "cart " + (k + 1) + " of a chained train jumped off the end of a wall run", out);
				for (int k = 0; k + 1 < carts[1].length; k++) {
					if (level.getEntity(carts[1][k]) instanceof AbstractMinecart a && level.getEntity(carts[1][k + 1]) instanceof AbstractMinecart b && !ChainLinks.linked(a, b)) {
						out.add("the chain between carts " + (k + 1) + " and " + (k + 2) + " of a train landing on a wall run came apart");
					}
				}
				return out;
			});
			if (!failures.isEmpty()) throw new AssertionError(String.join("\n", failures));
		});
		System.out.println("[minecart-mania test] PASSED WallLandings");
	}

	private static void landed(ServerLevel level, BlockPos o, int id, String what, List<String> out) {
		if (!(level.getEntity(id) instanceof AbstractMinecart cart)) {
			out.add(what + " is gone");
			return;
		}
		if (cart.getX() < o.getX() + END + GAP + 1) out.add(what + " did not clear the gap: it is at " + cart.position());
		else if (!SurfaceRide.isRiding(cart) || cart.getY() < o.getY() - 1.5) out.add(what + " did not come down on the wall run beyond the gap: it is at " + cart.position());
	}

	/**
	 * A wall facing south, lit powered track along it east to an end at {@code END}, a gap, and
	 * iron track along it a block lower from beyond the gap on. A floor far below. Carts on the
	 * powered run going east, chained one to the next where there is more than one.
	 */
	private static int[] run(ServerLevel level, ServerPlayer player, BlockPos o, int count) {
		for (BlockPos pos : BlockPos.betweenClosed(o.offset(-8, -7, -2), o.offset(LENGTH + 2, 3, 3))) set(level, pos, Blocks.AIR.defaultBlockState());
		for (int dx = -7; dx <= LENGTH; dx++) {
			for (int dy = -6; dy <= 2; dy++) set(level, o.offset(dx, dy, -1), dx <= END && dy == 0 ? Blocks.REDSTONE_BLOCK.defaultBlockState() : Blocks.STONE.defaultBlockState());
			for (int dz = 0; dz <= 2; dz++) set(level, o.offset(dx, -7, dz), Blocks.STONE.defaultBlockState());
		}
		WallRailBlock powered = MountedRails.kindOf(Blocks.POWERED_RAIL).wall();
		BlockState lit = powered.defaultBlockState().setValue(WallRailBlock.FACING, Direction.NORTH).setValue(WallRailBlock.TRACK, WallTrack.ALONG);
		for (int dx = -6; dx <= END; dx++) set(level, o.offset(dx, 0, 0), lit);
		for (int dx = -6; dx <= END; dx++) level.neighborChanged(o.offset(dx, 0, 0), powered, null);
		BlockState iron = MountedRails.kindOf(Blocks.RAIL).wall().defaultBlockState().setValue(WallRailBlock.FACING, Direction.NORTH).setValue(WallRailBlock.TRACK, WallTrack.ALONG);
		for (int dx = END + GAP + 1; dx <= LENGTH; dx++) set(level, o.offset(dx, -1, 0), iron);
		Vec3 spot = SurfaceRide.restingSpot(lit, o);
		AbstractMinecart[] carts = new AbstractMinecart[count];
		int[] ids = new int[count];
		for (int k = 0; k < count; k++) {
			carts[k] = EntityTypes.MINECART.create(level, EntitySpawnReason.COMMAND);
			if (carts[k] == null) throw new AssertionError("could not make a minecart");
			Vec3 at = spot.subtract(k * 1.45, 0, 0);
			carts[k].snapTo(at.x, at.y, at.z, 0F, 0F);
			level.addFreshEntity(carts[k]);
			ids[k] = carts[k].getId();
		}
		if (count > 1) {
			player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.IRON_CHAIN, 64));
			for (int k = 0; k + 1 < count; k++) {
				UseEntityCallback.EVENT.invoker().interact(player, level, InteractionHand.MAIN_HAND, carts[k], new EntityHitResult(carts[k]));
				UseEntityCallback.EVENT.invoker().interact(player, level, InteractionHand.MAIN_HAND, carts[k + 1], new EntityHitResult(carts[k + 1]));
				if (!ChainLinks.linked(carts[k], carts[k + 1])) throw new AssertionError("cart " + (k + 1) + " would not chain to cart " + (k + 2));
			}
		}
		for (AbstractMinecart cart : carts) cart.setDeltaMovement(new Vec3(1.0, 0, 0));
		return ids;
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
}
