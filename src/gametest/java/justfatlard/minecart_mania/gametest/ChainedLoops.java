package justfatlard.minecart_mania.gametest;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Function;
import justfatlard.minecart_mania.cart.ChainLinks;
import justfatlard.minecart_mania.cart.FurnaceControls;
import justfatlard.minecart_mania.cart.FurnaceFuel;
import justfatlard.minecart_mania.cart.SurfaceRide;
import justfatlard.minecart_mania.rail.CeilingRailBlock;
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
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.vehicle.minecart.AbstractMinecart;
import net.minecraft.world.entity.vehicle.minecart.MinecartFurnace;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.BaseRailBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.PoweredRailBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.RailShape;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.Vec3;

/**
 * Chained trains round a loop with a way in and a way out: floor north to a wall, up it, back
 * south along a ceiling upside down, a jog of a block east on the ceiling, down the far wall and
 * north again along the floor beside the way in, out under the loop and away.
 *
 * <p>Three carts with a pig in the middle one, run in fast on powered track, go all the way round
 * spread across floor, wall and ceiling at once, every link holding its length near enough, and
 * leave on the floor still chained and on rail, the pig unhurt and still aboard; four with a lit
 * furnace cart pushing at the back do the same. Three run slowly at an unpowered loop get partway
 * up the wall, never onto the ceiling, and roll back out along the way in as a train, still
 * chained, never piling into each other.
 */
public final class ChainedLoops implements FabricClientGameTest {
	private static final String MOD_ID = "minecart-mania-justfatlard";
	private static final double LINK = 1.45;
	private static final int IN = 20;
	private static final int OUT = 30;

	@Override
	public void runTest(ClientGameTestContext context) {
		Smoke.run(context, MOD_ID, session -> {
			BlockPos o = ask(session, server -> session.player().blockPosition().offset(20, 14, 30));
			BlockPos fast = o, pushed = o.offset(8, 0, 0), slow = o.offset(16, 0, 0);
			int[][] trains = ask(session, server -> {
				ServerLevel level = server.overworld();
				ServerPlayer player = session.player();
				loop(level, fast, true);
				loop(level, pushed, true);
				loop(level, slow, false);
				return new int[][] {
					train(level, player, fast, 3, false, 1.0),
					train(level, player, pushed, 4, true, 1.0),
					train(level, player, slow, 3, false, 0.3)};
			});
			int pig = ask(session, server -> {
				var rider = server.overworld().getEntity(trains[0][1]).getFirstPassenger();
				return rider == null ? -1 : rider.getId();
			});
			if (pig < 0) throw new AssertionError("the pig would not ride the train");
			BlockPos[] sites = {fast, pushed, slow};

			boolean[][] ceilinged = new boolean[3][];
			String[] out = new String[3];
			double[] shortest = {Double.POSITIVE_INFINITY, Double.POSITIVE_INFINITY, Double.POSITIVE_INFINITY};
			double[] longest = new double[3];
			// Where the slow train's carts last were, from the loop's foot, and how they were going
			String[] slowLast = {""};
			for (int i = 0; i < 3; i++) ceilinged[i] = new boolean[trains[i].length];
			for (int tick = 0; tick < 300; tick++) {
				session.waitTicks(1);
				Vec3[][][] seen = ask(session, server -> {
					Vec3[][][] all = new Vec3[2][3][];
					for (int i = 0; i < 3; i++) {
						all[0][i] = new Vec3[trains[i].length];
						all[1][i] = new Vec3[trains[i].length];
						for (int k = 0; k < trains[i].length; k++) {
							var cart = server.overworld().getEntity(trains[i][k]);
							all[0][i][k] = cart == null ? null : cart.position();
							all[1][i][k] = cart == null ? null : cart.getDeltaMovement();
						}
					}
					return all;
				});
				Vec3[][] at = seen[0];
				if (out[2] == null) {
					StringBuilder where = new StringBuilder();
					for (int k = 0; k < at[2].length; k++) {
						if (at[2][k] == null) where.append(" cart ").append(k + 1).append(" gone;");
						else where.append(String.format(" cart %d at %s going %s;", k + 1, at[2][k].subtract(Vec3.atLowerCornerOf(slow)), seen[1][2][k]));
					}
					slowLast[0] = where.toString();
				}
				for (int i = 0; i < 3; i++) {
					// Spacing is watched until the train is out of the loop, or for the slow one back out of it
					if (out[i] != null) continue;
					for (int k = 0; k < at[i].length; k++) {
						if (at[i][k] != null && at[i][k].y > sites[i].getY() + 2.5 && at[i][k].z > sites[i].getZ() + 0.5) ceilinged[i][k] = true;
					}
					for (int k = 0; k + 1 < at[i].length; k++) {
						if (at[i][k] == null || at[i][k + 1] == null) continue;
						double d = at[i][k].distanceTo(at[i][k + 1]);
						shortest[i] = Math.min(shortest[i], d);
						longest[i] = Math.max(longest[i], d);
					}
				}
				// Out of the loop: every cart on the way out, north of the loop's near wall; or for the
				// slow train, every cart back on the way in and rolling away from the loop
				for (int i = 0; i < 3; i++) {
					if (out[i] != null) continue;
					boolean gone = true;
					for (int k = 0; k < at[i].length; k++) {
						Vec3 p = at[i][k];
						if (p == null) gone = false;
						else if (i < 2 && (p.z > sites[i].getZ() - 2 || p.x < sites[i].getX() + 1)) gone = false;
						else if (i == 2 && (p.z < sites[i].getZ() + 3 || seen[1][i][k].z <= 0.01)) gone = false;
					}
					if (gone) {
						int which = i;
						out[i] = ask(session, server -> chainedOnRail(server.overworld(), trains[which]));
					}
				}
			}

			List<String> failures = new ArrayList<>();
			String[] names = {"a chained train of three run fast at a loop", "a chained train of four pushed by a furnace cart at a loop"};
			for (int i = 0; i < 2; i++) {
				for (int k = 0; k < trains[i].length; k++) {
					if (!ceilinged[i][k]) failures.add(names[i] + ": cart " + (k + 1) + " never got up onto the ceiling");
				}
				if (out[i] == null) failures.add(names[i] + " never came out of the loop on the floor");
				else if (!out[i].isEmpty()) failures.add(names[i] + ": " + out[i]);
				if (shortest[i] < 1.0) failures.add(names[i] + ": two carts came within " + shortest[i] + " of each other");
				if (longest[i] > 2.2) failures.add(names[i] + ": two carts went " + longest[i] + " apart");
			}
			for (int k = 0; k < trains[2].length; k++) {
				if (ceilinged[2][k]) failures.add("a chained train run slowly at a loop got cart " + (k + 1) + " onto the ceiling");
			}
			if (out[2] == null) failures.add("a chained train run slowly at a loop never rolled back out along the way in as a train; at the end" + slowLast[0]);
			else if (!out[2].isEmpty()) failures.add("a chained train rolled back off a loop: " + out[2]);
			if (shortest[2] < 1.0) failures.add("a chained train rolling back off a loop piled up: two carts came within " + shortest[2]);
			failures.addAll(ask(session, server -> {
				ServerLevel level = server.overworld();
				List<String> found = new ArrayList<>();
				if (!(level.getEntity(pig) instanceof LivingEntity rider)) found.add("the pig riding the loop is gone");
				else {
					if (rider.getHealth() < rider.getMaxHealth()) found.add("the pig riding the loop was hurt: " + rider.getHealth() + " of " + rider.getMaxHealth());
					if (rider.getVehicle() == null || rider.getVehicle().getId() != trains[0][1]) found.add("the pig riding the loop came out of its cart");
				}
				return found;
			}));
			if (!failures.isEmpty()) throw new AssertionError(String.join("\n", failures));
		});
		System.out.println("[minecart-mania test] PASSED ChainedLoops");
	}

	/** Every cart of the train here, on a floor rail and off the wall and ceiling track, chained to the next; or what is wrong. */
	private static String chainedOnRail(ServerLevel level, int[] train) {
		List<String> wrong = new ArrayList<>();
		for (int k = 0; k < train.length; k++) {
			if (!(level.getEntity(train[k]) instanceof AbstractMinecart cart)) {
				wrong.add("cart " + (k + 1) + " is gone");
				continue;
			}
			if (SurfaceRide.isRiding(cart) || !(level.getBlockState(cart.getCurrentBlockPosOrRailBelow()).getBlock() instanceof BaseRailBlock)) {
				wrong.add("cart " + (k + 1) + " is not on a floor rail at " + cart.position());
			}
			if (k + 1 < train.length && level.getEntity(train[k + 1]) instanceof AbstractMinecart next && !ChainLinks.linked(cart, next)) {
				wrong.add("the chain between carts " + (k + 1) + " and " + (k + 2) + " came apart");
			}
		}
		return String.join("; ", wrong);
	}

	/**
	 * The loop at {@code o}, its foot on the near wall: the way in along x = 0 from the south, up
	 * the wall north of {@code o}, back south along the ceiling, east a block, down the far wall
	 * at z + 4 and north along x + 1 under the loop and out. Lit gold powered rail on redstone
	 * throughout, or plain iron on stone.
	 */
	private static void loop(ServerLevel level, BlockPos o, boolean powered) {
		for (BlockPos pos : BlockPos.betweenClosed(o.offset(-2, -2, -OUT - 2), o.offset(3, 6, IN + 2))) {
			level.setBlock(pos, Blocks.AIR.defaultBlockState(), Block.UPDATE_CLIENTS);
		}
		BlockState body = powered ? Blocks.REDSTONE_BLOCK.defaultBlockState() : Blocks.STONE.defaultBlockState();
		Block kind = powered ? Blocks.POWERED_RAIL : Blocks.RAIL;
		WallRailBlock wall = MountedRails.kindOf(kind).wall();
		CeilingRailBlock ceiling = MountedRails.kindOf(kind).ceiling();
		for (int dx = 0; dx <= 1; dx++) {
			for (int dz = -OUT; dz <= IN; dz++) set(level, o.offset(dx, -1, dz), body);
			for (int dz = -1; dz <= 5; dz++) set(level, o.offset(dx, 4, dz), body);
		}
		for (int dy = 0; dy <= 3; dy++) {
			set(level, o.offset(0, dy, -1), body);
			set(level, o.offset(1, dy, 5), body);
		}
		// The way in, x = 0, and the way out, x + 1
		// Laid as given, without vanilla's shaping: the two lines run side by side under the loop,
		// and placed one by one the iron way in's last rail curved east onto the way out, so a
		// slow train ran off along the way out and never reached the wall
		for (int dz = 1; dz <= IN; dz++) lay(level, o.offset(0, 0, dz), floor(kind, powered));
		for (int dz = -OUT; dz <= 3; dz++) lay(level, o.offset(1, 0, dz), dz > -15 ? floor(kind, powered) : floor(Blocks.RAIL, false));
		// Ground past both ends, which a cart rolls off onto rather than flying off
		for (int dz = 1; dz <= 2; dz++) {
			set(level, o.offset(1, -1, -OUT - dz), Blocks.STONE.defaultBlockState());
			set(level, o.offset(0, -1, IN + dz), Blocks.STONE.defaultBlockState());
		}
		// Up the near wall, back along the ceiling with a jog east, down the far wall
		set(level, o, wall(wall, Direction.NORTH, WallTrack.FROM_FLOOR));
		set(level, o.above(1), wall(wall, Direction.NORTH, WallTrack.CLIMB));
		set(level, o.above(2), wall(wall, Direction.NORTH, WallTrack.CLIMB));
		set(level, o.above(3), wall(wall, Direction.NORTH, WallTrack.TO_CEILING));
		set(level, o.offset(0, 3, 1), ceiling(ceiling, RailShape.NORTH_SOUTH));
		set(level, o.offset(0, 3, 2), ceiling(ceiling, RailShape.NORTH_EAST));
		set(level, o.offset(1, 3, 2), ceiling(ceiling, RailShape.SOUTH_WEST));
		set(level, o.offset(1, 3, 3), ceiling(ceiling, RailShape.NORTH_SOUTH));
		set(level, o.offset(1, 3, 4), wall(wall, Direction.SOUTH, WallTrack.TO_CEILING));
		set(level, o.offset(1, 2, 4), wall(wall, Direction.SOUTH, WallTrack.CLIMB));
		set(level, o.offset(1, 1, 4), wall(wall, Direction.SOUTH, WallTrack.CLIMB));
		set(level, o.offset(1, 0, 4), wall(wall, Direction.SOUTH, WallTrack.FROM_FLOOR));
		if (powered) {
			for (BlockPos pos : BlockPos.betweenClosed(o.offset(0, 0, 0), o.offset(1, 3, 4))) {
				BlockState state = level.getBlockState(pos);
				if (MountedRails.isMounted(state)) level.neighborChanged(pos, state.getBlock(), null);
			}
		}
	}

	private static BlockState floor(Block kind, boolean lit) {
		if (kind == Blocks.POWERED_RAIL) {
			return Blocks.POWERED_RAIL.defaultBlockState().setValue(PoweredRailBlock.SHAPE, RailShape.NORTH_SOUTH).setValue(PoweredRailBlock.POWERED, lit);
		}
		return Blocks.RAIL.defaultBlockState().setValue(BaseRailBlock.WATERLOGGED, false);
	}

	private static BlockState wall(WallRailBlock block, Direction facing, WallTrack track) {
		return block.defaultBlockState().setValue(WallRailBlock.FACING, facing).setValue(WallRailBlock.TRACK, track);
	}

	private static BlockState ceiling(CeilingRailBlock block, RailShape shape) {
		return block.defaultBlockState().setValue(CeilingRailBlock.TRACK, shape);
	}

	/**
	 * A train on the way in, its front cart four blocks short of the wall, chained cart to cart and
	 * going north: a pig in the second cart, or a lit furnace cart at the back pushing north.
	 */
	private static int[] train(ServerLevel level, ServerPlayer player, BlockPos o, int count, boolean furnace, double speed) {
		AbstractMinecart[] carts = new AbstractMinecart[count];
		int[] ids = new int[count];
		for (int k = 0; k < count; k++) {
			boolean pusher = furnace && k == count - 1;
			AbstractMinecart cart = pusher ? EntityTypes.FURNACE_MINECART.create(level, EntitySpawnReason.COMMAND) : EntityTypes.MINECART.create(level, EntitySpawnReason.COMMAND);
			if (cart == null) throw new AssertionError("could not make a minecart");
			Vec3 at = Vec3.atBottomCenterOf(o.offset(0, 0, 4)).add(0, 0, k * LINK);
			cart.snapTo(at.x, at.y, at.z, 0F, 0F);
			if (cart instanceof MinecartFurnace lit) {
				FurnaceControls.setHeading(lit, Direction.NORTH);
				FurnaceControls.set(lit, new FurnaceControls.Settings(4, true, false));
				((FurnaceFuel) lit).minecartMania$addFuel(FurnaceControls.FUEL_LIMIT);
				lit.push = new Vec3(0, 0, -1);
			}
			level.addFreshEntity(cart);
			carts[k] = cart;
			ids[k] = cart.getId();
		}
		player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.IRON_CHAIN, 64));
		for (int k = 0; k + 1 < count; k++) {
			click(level, player, carts[k]);
			click(level, player, carts[k + 1]);
			if (!ChainLinks.linked(carts[k], carts[k + 1])) throw new AssertionError("cart " + (k + 1) + " would not chain to cart " + (k + 2));
		}
		if (!furnace && speed > 0.5) {
			var pig = EntityTypes.PIG.create(level, EntitySpawnReason.COMMAND);
			if (pig == null) throw new AssertionError("could not make a pig");
			pig.setNoAi(true);
			pig.snapTo(carts[1].getX(), carts[1].getY() + 0.5, carts[1].getZ(), 0F, 0F);
			level.addFreshEntity(pig);
			pig.startRiding(carts[1], true, true);
		}
		for (AbstractMinecart cart : carts) cart.setDeltaMovement(new Vec3(0, 0, -speed));
		return ids;
	}

	/**
	 * A floor rail set as it is given. Setting a block runs its onPlace whatever the update flags,
	 * short of UPDATE_SKIP_ON_PLACE, and a rail's onPlace turns it, and the rails beside it, to
	 * join whatever it can reach.
	 */
	private static void lay(ServerLevel level, BlockPos pos, BlockState state) {
		level.setBlock(pos, state, Block.UPDATE_CLIENTS | Block.UPDATE_SKIP_ON_PLACE);
	}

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
