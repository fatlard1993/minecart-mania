package justfatlard.minecart_mania.gametest;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Function;
import justfatlard.minecart_mania.cart.ChainLinks;
import justfatlard.minecart_mania.cart.SurfaceRide;
import justfatlard.minecart_mania.rail.CeilingRailBlock;
import justfatlard.minecart_mania.rail.MountedRailBlock;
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
import net.minecraft.world.level.block.state.properties.RailShape;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.Vec3;

/**
 * Turns on wall and ceiling track. A cart run along a north wall round the inside corner onto the
 * east wall rides on down it without ever letting go, and a train of three chained carts does the
 * same, every cart round and still chained. A powered ceiling rail curving from east to south
 * carries the power on round the curve and pushes a cart round it. A detector rail turning from
 * along a wall to up it lights while a cart is on the turn, and powers the wall behind it.
 */
public final class MountedTrackTurns implements FabricClientGameTest {
	private static final String MOD_ID = "minecart-mania-justfatlard";
	private static final double LINK = 1.45;

	@Override
	public void runTest(ClientGameTestContext context) {
		Smoke.run(context, MOD_ID, session -> {
			BlockPos o = ask(session, server -> session.player().blockPosition().offset(-20, 14, -20));
			BlockPos single = o, train = o.offset(0, 0, 16), ceiling = o.offset(0, 0, 32), detector = o.offset(0, 0, 48);
			int[][] carts = ask(session, server -> {
				ServerLevel level = server.overworld();
				ServerPlayer player = session.player();
				return new int[][] {
					corner(level, player, single, 1),
					corner(level, player, train, 3),
					{curve(level, ceiling)},
					{turn(level, detector)}};
			});
			String powered = ask(session, server -> {
				ServerLevel level = server.overworld();
				if (!level.getBlockState(ceiling.offset(4, 0, 0)).getValue(MountedRailBlock.POWERED)) return "a powered ceiling curve did not take the power of the line running into it";
				if (!level.getBlockState(ceiling.offset(4, 0, 3)).getValue(MountedRailBlock.POWERED)) return "power did not run on round a powered ceiling curve";
				return "";
			});

			boolean[][] letGo = {new boolean[1], new boolean[3]};
			double shortest = Double.POSITIVE_INFINITY, longest = 0, curveFastest = 0;
			boolean pastCurve = false, lit = false, wallLit = false;
			for (int tick = 0; tick < 160; tick++) {
				session.waitTicks(1);
				Object[] seen = ask(session, server -> {
					ServerLevel level = server.overworld();
					boolean[][] off = new boolean[2][];
					Vec3[] trainAt = new Vec3[3];
					for (int i = 0; i < 2; i++) {
						off[i] = new boolean[carts[i].length];
						for (int k = 0; k < carts[i].length; k++) {
							AbstractMinecart cart = (AbstractMinecart) level.getEntity(carts[i][k]);
							off[i][k] = cart == null || !SurfaceRide.isRiding(cart);
							if (i == 1 && cart != null) trainAt[k] = cart.position();
						}
					}
					AbstractMinecart pushed = (AbstractMinecart) level.getEntity(carts[2][0]);
					double speed = pushed != null && SurfaceRide.isRiding(pushed) && pushed.getZ() > ceiling.getZ() + 1 ? pushed.getDeltaMovement().length() : 0;
					boolean round = pushed != null && SurfaceRide.isRiding(pushed) && pushed.getZ() > ceiling.getZ() + 3;
					AbstractMinecart onTurn = (AbstractMinecart) level.getEntity(carts[3][0]);
					boolean inTurn = onTurn != null && BlockPos.containing(onTurn.position().add(0, 0.35, 0)).equals(detector);
					boolean turnLit = inTurn && level.getBlockState(detector).getValue(MountedRailBlock.POWERED);
					boolean wall = turnLit && level.getDirectSignalTo(detector.north()) > 0;
					return new Object[] {off, trainAt, speed, round, turnLit, wall};
				});
				boolean[][] off = (boolean[][]) seen[0];
				for (int i = 0; i < 2; i++) for (int k = 0; k < off[i].length; k++) letGo[i][k] |= off[i][k];
				Vec3[] at = (Vec3[]) seen[1];
				// Watched round the corner, not where the train runs into the stop at the end of the wall
				boolean beforeStop = at[0] != null && at[0].z < train.getZ() + 7;
				for (int k = 0; beforeStop && k + 1 < at.length; k++) {
					if (at[k] == null || at[k + 1] == null) continue;
					double d = at[k].distanceTo(at[k + 1]);
					shortest = Math.min(shortest, d);
					longest = Math.max(longest, d);
				}
				curveFastest = Math.max(curveFastest, (double) seen[2]);
				pastCurve |= (boolean) seen[3];
				lit |= (boolean) seen[4];
				wallLit |= (boolean) seen[5];
			}

			List<String> failures = new ArrayList<>();
			if (!powered.isEmpty()) failures.add(powered);
			if (letGo[0][0]) failures.add("a cart running round an inside corner from one wall to the next let go of the track");
			for (int k = 0; k < 3; k++) if (letGo[1][k]) failures.add("cart " + (k + 1) + " of a chained train running round an inside corner let go of the track");
			if (shortest < 0.9) failures.add("a chained train round an inside corner piled up: two carts came within " + shortest);
			if (longest > 2.1) failures.add("a chained train round an inside corner stretched: two carts went " + longest + " apart");
			if (!pastCurve) failures.add("a cart on a powered ceiling curve did not ride round it");
			if (curveFastest < 0.25) failures.add("a powered ceiling curve did not push a cart round it: fastest past the curve " + curveFastest);
			if (!lit) failures.add("a detector rail turning from along a wall to up it did not light with a cart on the turn");
			if (!wallLit) failures.add("a lit detector turn on a wall did not power the wall behind it");
			failures.addAll(ask(session, server -> {
				ServerLevel level = server.overworld();
				List<String> out = new ArrayList<>();
				BlockPos[] sites = {single, train};
				for (int i = 0; i < 2; i++) {
					for (int k = 0; k < carts[i].length; k++) {
						var cart = level.getEntity(carts[i][k]);
						String name = carts[i].length > 1 ? "cart " + (k + 1) + " of the chained train" : "the cart";
						if (cart == null) out.add(name + " sent round an inside corner is gone");
						else if (cart.getZ() < sites[i].getZ() + 1.5 || Math.abs(cart.getX() - (sites[i].getX() + 0.55)) > 0.1) {
							out.add(name + " sent round an inside corner is not on the east wall beyond it: " + cart.position());
						}
					}
				}
				for (int k = 0; k + 1 < 3; k++) {
					if (level.getEntity(carts[1][k]) instanceof AbstractMinecart a && level.getEntity(carts[1][k + 1]) instanceof AbstractMinecart b && !ChainLinks.linked(a, b)) {
						out.add("the chain between carts " + (k + 1) + " and " + (k + 2) + " came apart round an inside corner");
					}
				}
				return out;
			}));
			if (!failures.isEmpty()) throw new AssertionError(String.join("\n", failures));
		});
		System.out.println("[minecart-mania test] PASSED MountedTrackTurns");
	}

	/**
	 * Iron track along a north wall east to the corner it makes with an east wall, round the
	 * corner, and south along the east wall to a stop against a block. Carts on the north wall
	 * going east at iron's pace, chained one to the next where there is more than one.
	 */
	private static int[] corner(ServerLevel level, ServerPlayer player, BlockPos o, int count) {
		clear(level, o.offset(-10, -2, -2), o.offset(2, 2, 13));
		WallRailBlock wall = MountedRails.kindOf(Blocks.RAIL).wall();
		for (int dy = -1; dy <= 1; dy++) {
			for (int dx = -9; dx <= 1; dx++) set(level, o.offset(dx, dy, -1), Blocks.STONE.defaultBlockState());
			for (int dz = -1; dz <= 12; dz++) set(level, o.offset(1, dy, dz), Blocks.STONE.defaultBlockState());
		}
		for (int dx = -8; dx <= -1; dx++) set(level, o.offset(dx, 0, 0), wall(wall, Direction.NORTH, WallTrack.ALONG));
		set(level, o, wall(wall, Direction.NORTH, WallTrack.RIGHT_CORNER));
		for (int dz = 1; dz <= 10; dz++) set(level, o.offset(0, 0, dz), wall(wall, Direction.EAST, WallTrack.ALONG));
		set(level, o.offset(0, 0, 11), Blocks.STONE.defaultBlockState());
		AbstractMinecart[] carts = new AbstractMinecart[count];
		int[] ids = new int[count];
		for (int k = 0; k < count; k++) {
			Vec3 at = new Vec3(o.getX() - 2.5 - k * LINK, o.getY() + 0.15, o.getZ() + 0.45);
			carts[k] = cart(level, at, Vec3.ZERO);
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
		for (AbstractMinecart cart : carts) cart.setDeltaMovement(new Vec3(0.6, 0, 0));
		return ids;
	}

	/**
	 * Powered ceiling rail east from under a redstone block, curving south and on south, then iron
	 * ceiling rail on to a stop against a block. A cart at the west end nudged east.
	 */
	private static int curve(ServerLevel level, BlockPos o) {
		clear(level, o.offset(-2, -2, -2), o.offset(6, 2, 15));
		CeilingRailBlock powered = MountedRails.kindOf(Blocks.POWERED_RAIL).ceiling();
		CeilingRailBlock iron = MountedRails.kindOf(Blocks.RAIL).ceiling();
		for (int dx = -1; dx <= 5; dx++) for (int dz = -1; dz <= 14; dz++) set(level, o.offset(dx, 1, dz), Blocks.STONE.defaultBlockState());
		set(level, o.offset(0, 1, 0), Blocks.REDSTONE_BLOCK.defaultBlockState());
		for (int dx = 0; dx <= 3; dx++) set(level, o.offset(dx, 0, 0), ceiling(powered, RailShape.EAST_WEST));
		set(level, o.offset(4, 0, 0), ceiling(powered, RailShape.SOUTH_WEST));
		for (int dz = 1; dz <= 3; dz++) set(level, o.offset(4, 0, dz), ceiling(powered, RailShape.NORTH_SOUTH));
		for (int dz = 4; dz <= 12; dz++) set(level, o.offset(4, 0, dz), ceiling(iron, RailShape.NORTH_SOUTH));
		set(level, o.offset(4, 0, 13), Blocks.STONE.defaultBlockState());
		for (BlockPos pos : BlockPos.betweenClosed(o, o.offset(4, 0, 3))) {
			BlockState state = level.getBlockState(pos);
			if (MountedRails.isMounted(state)) level.neighborChanged(pos, state.getBlock(), null);
		}
		BlockState start = level.getBlockState(o.offset(1, 0, 0));
		return cart(level, SurfaceRide.restingSpot(start, o.offset(1, 0, 0)), new Vec3(0.1, 0, 0)).getId();
	}

	/**
	 * Detector rail along a north wall east into a turn up it, and up the wall from there. A cart
	 * on the wall west of the turn going east, which runs onto the turn, up, and back down.
	 */
	private static int turn(ServerLevel level, BlockPos o) {
		clear(level, o.offset(-5, -2, -2), o.offset(2, 6, 2));
		WallRailBlock wall = MountedRails.kindOf(Blocks.DETECTOR_RAIL).wall();
		for (int dx = -4; dx <= 1; dx++) for (int dy = -1; dy <= 5; dy++) set(level, o.offset(dx, dy, -1), Blocks.STONE.defaultBlockState());
		for (int dx = -3; dx <= -1; dx++) set(level, o.offset(dx, 0, 0), wall(wall, Direction.NORTH, WallTrack.ALONG));
		set(level, o, wall(wall, Direction.NORTH, WallTrack.UP_LEFT));
		for (int dy = 1; dy <= 3; dy++) set(level, o.above(dy), wall(wall, Direction.NORTH, WallTrack.CLIMB));
		return cart(level, new Vec3(o.getX() - 2.5, o.getY() + 0.15, o.getZ() + 0.45), new Vec3(0.4, 0, 0)).getId();
	}

	private static BlockState wall(WallRailBlock block, Direction facing, WallTrack track) {
		return block.defaultBlockState().setValue(WallRailBlock.FACING, facing).setValue(WallRailBlock.TRACK, track);
	}

	private static BlockState ceiling(CeilingRailBlock block, RailShape shape) {
		return block.defaultBlockState().setValue(CeilingRailBlock.TRACK, shape);
	}

	private static AbstractMinecart cart(ServerLevel level, Vec3 at, Vec3 motion) {
		AbstractMinecart cart = EntityTypes.MINECART.create(level, EntitySpawnReason.COMMAND);
		if (cart == null) throw new AssertionError("could not make a minecart");
		cart.snapTo(at.x, at.y, at.z, 0F, 0F);
		cart.setDeltaMovement(motion);
		level.addFreshEntity(cart);
		return cart;
	}

	private static void clear(ServerLevel level, BlockPos from, BlockPos to) {
		for (BlockPos pos : BlockPos.betweenClosed(from, to)) level.setBlock(pos, Blocks.AIR.defaultBlockState(), Block.UPDATE_CLIENTS);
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
