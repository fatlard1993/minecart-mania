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
import net.minecraft.world.level.block.RailBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.RailShape;
import net.minecraft.world.phys.Vec3;

/**
 * Carts bounce off slime.
 *
 * <p>A cart run fast along lit gold rail off a level end comes down on a slime floor below, is
 * thrown back up well clear of it and flies on at the speed it had, not the world's minecart
 * speed. One dropped onto a slime block from high up bounces high off it. One run along iron
 * rail into a slime block at the end of the line comes back down the line, and one thrown
 * through the air at a wall of slime is thrown back off it.
 */
public final class SlimeBounces implements FabricClientGameTest {
	private static final String MOD_ID = "minecart-mania-justfatlard";
	private static final int END = 8;
	private static final int LENGTH = 60;
	/** How far below the jump's level end its slime floor is. */
	private static final int DROP = 5;
	/** How high above its slime block the dropped cart starts. */
	private static final int HIGH = 8;

	@Override
	public void runTest(ClientGameTestContext context) {
		Smoke.run(context, MOD_ID, session -> {
			BlockPos o = ask(session, server -> session.player().blockPosition().offset(40, 14, 40));
			BlockPos pad = o, drop = o.offset(0, 0, 6), buffer = o.offset(0, 0, 12), loose = o.offset(0, 0, 18);
			int[] carts = ask(session, server -> {
				ServerLevel level = server.overworld();
				return new int[] {jump(level, pad), dropped(level, drop), buffered(level, buffer), rolling(level, loose)};
			});

			double padTouch = Double.NaN, padPeak = Double.NEGATIVE_INFINITY, padSpeed = 0;
			double dropTouch = Double.NaN, dropPeak = Double.NEGATIVE_INFINITY;
			double bufferFurthest = Double.NEGATIVE_INFINITY, bufferBack = Double.POSITIVE_INFINITY;
			double looseFurthest = Double.NEGATIVE_INFINITY, looseBack = Double.POSITIVE_INFINITY;
			for (int tick = 0; tick < 120; tick++) {
				session.waitTicks(1);
				Vec3[] at = ask(session, server -> {
					Vec3[] out = new Vec3[carts.length * 2];
					for (int k = 0; k < carts.length; k++) {
						if (server.overworld().getEntity(carts[k]) instanceof AbstractMinecart cart) {
							out[2 * k] = cart.position();
							out[2 * k + 1] = cart.getDeltaMovement();
						}
					}
					return out;
				});
				double slime = pad.getY() - DROP + 1;
				if (at[0] != null) {
					if (Double.isNaN(padTouch) && at[0].y < slime + 0.1) padTouch = tick;
					else if (!Double.isNaN(padTouch)) {
						padPeak = Math.max(padPeak, at[0].y - slime);
						padSpeed = Math.max(padSpeed, at[1].horizontalDistance());
					}
				}
				if (at[2] != null) {
					if (Double.isNaN(dropTouch) && at[2].y < drop.getY() + 1.1) dropTouch = tick;
					else if (!Double.isNaN(dropTouch)) dropPeak = Math.max(dropPeak, at[2].y - drop.getY() - 1);
				}
				if (at[4] != null) {
					bufferFurthest = Math.max(bufferFurthest, at[4].x);
					if (at[4].x < bufferFurthest) bufferBack = Math.min(bufferBack, at[4].x);
				}
				if (at[6] != null) {
					looseFurthest = Math.max(looseFurthest, at[6].x);
					if (at[6].x < looseFurthest) looseBack = Math.min(looseBack, at[6].x);
				}
			}

			List<String> failures = new ArrayList<>();
			if (Double.isNaN(padTouch)) failures.add("a cart run fast off a level end never came down on the slime floor");
			else {
				if (padPeak < 1.0) failures.add("a cart off a jump came down on slime and did not bounce: highest " + padPeak + " over it after");
				if (padSpeed < 0.3) failures.add("a cart bouncing off slime lost its speed: fastest " + padSpeed + " a tick after");
			}
			if (Double.isNaN(dropTouch)) failures.add("a cart dropped onto slime never came down on it");
			else if (dropPeak < 1.0) failures.add("a cart dropped onto slime from " + HIGH + " up bounced only " + dropPeak);
			if (bufferFurthest - bufferBack < 3) failures.add("a cart run into slime at the end of its line did not come back down it: back only " + (bufferFurthest - bufferBack));
			if (looseFurthest - looseBack < 0.5) failures.add("a cart thrown at a wall of slime was not thrown back off it: back only " + (looseFurthest - looseBack));
			failures.addAll(ask(session, server -> {
				List<String> out = new ArrayList<>();
				if (server.overworld().getEntity(carts[2]) instanceof AbstractMinecart cart && !cart.isOnRails()) {
					out.add("a cart bounced off slime at the end of its line came off its rails: it is at " + cart.position());
				}
				return out;
			}));
			if (!failures.isEmpty()) throw new AssertionError(String.join("\n", failures));
		});
		System.out.println("[minecart-mania test] PASSED SlimeBounces");
	}

	/** Lit gold rail east to a level end at {@code END}, a slime floor {@code DROP} below running on past it. A cart at the west end going east, fast. */
	private static int jump(ServerLevel level, BlockPos o) {
		clear(level, o.offset(-6, -DROP - 1, -2), o.offset(LENGTH + 2, 12, 2));
		BlockState rail = Blocks.POWERED_RAIL.defaultBlockState().setValue(PoweredRailBlock.POWERED, true).setValue(PoweredRailBlock.SHAPE, RailShape.EAST_WEST);
		for (int dx = -5; dx <= END; dx++) {
			set(level, o.offset(dx, -1, 0), Blocks.REDSTONE_BLOCK.defaultBlockState());
			set(level, o.offset(dx, 0, 0), rail);
		}
		for (int dx = END + 1; dx <= LENGTH; dx++) {
			for (int dz = -1; dz <= 1; dz++) set(level, o.offset(dx, -DROP, dz), Blocks.SLIME_BLOCK.defaultBlockState());
		}
		return cart(level, Vec3.atBottomCenterOf(o), new Vec3(1.2, 0, 0)).getId();
	}

	/** A slime block with nothing over it, and a cart {@code HIGH} above it, still. */
	private static int dropped(ServerLevel level, BlockPos o) {
		clear(level, o.offset(-2, -1, -2), o.offset(2, HIGH + 2, 2));
		set(level, o, Blocks.SLIME_BLOCK.defaultBlockState());
		return cart(level, Vec3.atBottomCenterOf(o.above(HIGH)), Vec3.ZERO).getId();
	}

	/** Iron rail east on stone to a slime block at {@code END}. A cart at the west end going east. */
	private static int buffered(ServerLevel level, BlockPos o) {
		clear(level, o.offset(-6, -1, -2), o.offset(END + 2, 3, 2));
		BlockState rail = Blocks.RAIL.defaultBlockState().setValue(BaseRailBlock.WATERLOGGED, false).setValue(RailBlock.SHAPE, RailShape.EAST_WEST);
		for (int dx = -5; dx < END; dx++) {
			set(level, o.offset(dx, -1, 0), Blocks.STONE.defaultBlockState());
			set(level, o.offset(dx, 0, 0), rail);
		}
		set(level, o.offset(END, 0, 0), Blocks.SLIME_BLOCK.defaultBlockState());
		return cart(level, Vec3.atBottomCenterOf(o), new Vec3(0.5, 0, 0)).getId();
	}

	/**
	 * A wall of slime three east, a stone floor before it, and a cart three up thrown east at the
	 * wall, off any rail. Thrown, not rolled: on the ground off its rails a cart halves its speed
	 * every tick, and never reaches a block more than a step away.
	 */
	private static int rolling(ServerLevel level, BlockPos o) {
		clear(level, o.offset(-3, -1, -2), o.offset(4, 7, 2));
		for (int dx = -3; dx <= 2; dx++) {
			for (int dz = -2; dz <= 2; dz++) set(level, o.offset(dx, -1, dz), Blocks.STONE.defaultBlockState());
		}
		for (int dy = 0; dy <= 6; dy++) {
			for (int dz = -2; dz <= 2; dz++) set(level, o.offset(3, dy, dz), Blocks.SLIME_BLOCK.defaultBlockState());
		}
		return cart(level, Vec3.atBottomCenterOf(o.above(3)), new Vec3(0.4, 0, 0)).getId();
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
