package justfatlard.minecart_mania.gametest;

import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Function;
import justfatlard.minecart_mania.cart.ChainLinks;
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
import net.minecraft.world.level.block.PoweredRailBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.Vec3;

/**
 * A train of three carts chained the way a player chains them, run up to speed along a gold
 * powered floor and sent at an iron climb up a wall and over its top: every cart gets up and
 * over, not just the first with the rest dragging the train to a stop on the corner. A powered
 * climb gives back on every block whatever the corner takes, so it is the iron one that shows
 * whether the chain loses speed there.
 */
public final class ChainedTrainRides implements FabricClientGameTest {
	private static final String MOD_ID = "minecart-mania-justfatlard";
	private static final int CARTS = 3;

	@Override
	public void runTest(ClientGameTestContext context) {
		Smoke.run(context, MOD_ID, session -> {
			BlockPos o = ask(session, server -> session.player().blockPosition().offset(6, 12, 0));
			int[] train = ask(session, server -> lay(server.overworld(), session.player(), o));
			boolean[] over = new boolean[CARTS];
			for (int tick = 0; tick < 240; tick++) {
				session.waitTicks(1);
				Vec3[] at = ask(session, server -> positions(server.overworld(), train));
				for (int i = 0; i < CARTS; i++) {
					if (at[i].z < o.getZ() - 1.5 && Math.abs(at[i].y - (o.getY() + 4)) < 0.3) over[i] = true;
				}
			}
			StringBuilder stuck = new StringBuilder();
			for (int i = 0; i < CARTS; i++) if (!over[i]) stuck.append(' ').append(i + 1);
			if (!stuck.isEmpty()) throw new AssertionError("a chained train of " + CARTS + " did not all get up the wall and over; carts that never did:" + stuck);
		});
		System.out.println("[minecart-mania test] PASSED ChainedTrainRides");
	}

	/**
	 * A wall four high with a floor on top running on north: gold powered rail on redstone along
	 * the floor, iron rail up the wall and along the top. The train stands on the floor, chained
	 * cart to cart, rolling at the wall.
	 */
	private static int[] lay(ServerLevel level, ServerPlayer player, BlockPos o) {
		for (BlockPos pos : BlockPos.betweenClosed(o.offset(-2, -2, -12), o.offset(2, 6, 14))) {
			level.setBlock(pos, Blocks.AIR.defaultBlockState(), Block.UPDATE_CLIENTS);
		}
		BlockState redstone = Blocks.REDSTONE_BLOCK.defaultBlockState();
		BlockState powered = Blocks.POWERED_RAIL.defaultBlockState().setValue(PoweredRailBlock.POWERED, true);
		WallRailBlock wall = MountedRails.kindOf(Blocks.RAIL).wall();
		for (int dz = -1; dz <= 13; dz++) set(level, o.offset(0, -1, dz), redstone);
		for (int dz = -11; dz <= -1; dz++) for (int dy = 0; dy <= 3; dy++) set(level, o.offset(0, dy, dz), Blocks.STONE.defaultBlockState());
		for (int dz = 1; dz <= 13; dz++) set(level, o.offset(0, 0, dz), powered);
		for (int dz = -11; dz <= -1; dz++) set(level, o.offset(0, 4, dz), Blocks.RAIL.defaultBlockState());
		BlockState climb = wall.defaultBlockState().setValue(WallRailBlock.FACING, Direction.NORTH);
		set(level, o, climb.setValue(WallRailBlock.TRACK, WallTrack.FROM_FLOOR));
		for (int dy = 1; dy <= 3; dy++) set(level, o.above(dy), climb.setValue(WallRailBlock.TRACK, WallTrack.CLIMB));

		int[] ids = new int[CARTS];
		AbstractMinecart[] carts = new AbstractMinecart[CARTS];
		for (int i = 0; i < CARTS; i++) {
			AbstractMinecart cart = EntityTypes.MINECART.create(level, EntitySpawnReason.COMMAND);
			if (cart == null) throw new AssertionError("could not make a minecart");
			Vec3 at = Vec3.atBottomCenterOf(o.offset(0, 0, 4)).add(0, 0, i * 1.45);
			cart.snapTo(at.x, at.y, at.z, 0F, 0F);
			level.addFreshEntity(cart);
			carts[i] = cart;
			ids[i] = cart.getId();
		}
		player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.IRON_CHAIN, 64));
		for (int i = 0; i + 1 < CARTS; i++) {
			click(level, player, carts[i]);
			click(level, player, carts[i + 1]);
			if (!ChainLinks.linked(carts[i], carts[i + 1])) throw new AssertionError("cart " + (i + 1) + " would not chain to cart " + (i + 2));
		}
		for (AbstractMinecart cart : carts) cart.setDeltaMovement(new Vec3(0, 0, -0.6));
		return ids;
	}

	private static void click(ServerLevel level, ServerPlayer player, AbstractMinecart cart) {
		UseEntityCallback.EVENT.invoker().interact(player, level, InteractionHand.MAIN_HAND, cart, new EntityHitResult(cart));
	}

	private static void set(ServerLevel level, BlockPos pos, BlockState state) {
		level.setBlock(pos, state, Block.UPDATE_CLIENTS);
	}

	private static Vec3[] positions(ServerLevel level, int[] carts) {
		Vec3[] out = new Vec3[carts.length];
		for (int i = 0; i < carts.length; i++) {
			var cart = level.getEntity(carts[i]);
			if (cart == null) throw new AssertionError("cart " + (i + 1) + " is gone");
			out[i] = cart.position();
		}
		return out;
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
