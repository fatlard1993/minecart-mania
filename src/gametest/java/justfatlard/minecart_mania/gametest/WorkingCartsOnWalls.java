package justfatlard.minecart_mania.gametest;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Function;
import justfatlard.minecart_mania.cart.WorkingCarts;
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
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.vehicle.minecart.MinecartChest;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.WallTorchBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.RailShape;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;

/**
 * Working carts at work on wall and ceiling track. A dropper cart of rails riding a short
 * ceiling run east carries the ceiling line on ahead of itself. A dropper cart of torches
 * riding along a north wall, set to its left, hangs them on the wall above the track, which is
 * its left as it sits on the wall. A dispenser cart lobbing TNT forward from a ceiling run
 * leaves the ceiling and its track whole.
 */
public final class WorkingCartsOnWalls implements FabricClientGameTest {
	private static final String MOD_ID = "minecart-mania-justfatlard";
	private static final int RUN = 30;

	@Override
	public void runTest(ClientGameTestContext context) {
		Smoke.run(context, MOD_ID, session -> {
			BlockPos o = ask(session, server -> session.player().blockPosition().offset(-40, 14, 30));
			BlockPos ceiling = o, wall = o.offset(0, 0, 8), charges = o.offset(0, 0, 16);
			ask(session, server -> {
				ServerLevel level = server.overworld();
				ServerPlayer player = session.player();
				ceilingLayer(level, player, ceiling);
				wallTorches(level, player, wall);
				ceilingCharges(level, player, charges);
				return null;
			});
			session.waitTicks(100);
			List<String> failures = ask(session, server -> {
				ServerLevel level = server.overworld();
				List<String> out = new ArrayList<>();
				int laid = 0;
				for (int dx = 4; dx <= RUN; dx++) {
					if (level.getBlockState(ceiling.offset(dx, 0, 0)).getBlock() instanceof CeilingRailBlock) laid = dx;
					else break;
				}
				if (laid < 10) out.add("a dropper cart of rails on a ceiling run did not carry the ceiling line on: it ends " + laid + " along");

				int torches = 0;
				for (int dx = 0; dx <= RUN; dx++) {
					BlockState above = level.getBlockState(wall.offset(dx, 1, 0));
					if (above.is(Blocks.WALL_TORCH) && above.getValue(WallTorchBlock.FACING) == Direction.SOUTH) torches++;
					BlockState elsewhere = level.getBlockState(wall.offset(dx, -1, 0));
					if (elsewhere.is(Blocks.TORCH) || elsewhere.is(Blocks.WALL_TORCH)) out.add("a torch went below the wall track, its right, at " + dx);
				}
				if (torches < 2) out.add("a dropper cart of torches set to its left along a wall hung " + torches + " on the wall above the track");

				for (int dx = 0; dx <= 8; dx++) {
					if (!(level.getBlockState(charges.offset(dx, 0, 0)).getBlock() instanceof CeilingRailBlock)) out.add("a charge thrown from a ceiling run took its track at " + dx);
					if (!level.getBlockState(charges.offset(dx, 1, 0)).is(Blocks.STONE)) out.add("a charge thrown from a ceiling run took the ceiling at " + dx);
				}
				return out;
			});
			if (!failures.isEmpty()) throw new AssertionError(String.join("\n", failures));
		});
		System.out.println("[minecart-mania test] PASSED WorkingCartsOnWalls");
	}

	/** A ceiling of stone east of {@code o}, four ceiling rails under its west end, a dropper cart of rails on them rolling east. */
	private static void ceilingLayer(ServerLevel level, ServerPlayer player, BlockPos o) {
		clear(level, o);
		BlockState rail = MountedRails.kindOf(Blocks.RAIL).ceiling().defaultBlockState().setValue(CeilingRailBlock.TRACK, RailShape.EAST_WEST);
		for (int dx = -1; dx <= RUN + 2; dx++) level.setBlock(o.offset(dx, 1, 0), Blocks.STONE.defaultBlockState(), Block.UPDATE_CLIENTS);
		for (int dx = 0; dx <= 3; dx++) level.setBlock(o.offset(dx, 0, 0), rail, Block.UPDATE_CLIENTS);
		MinecartChest cart = place(level, player, o, "dropper_minecart");
		cart.setItem(0, new ItemStack(Items.RAIL, 64));
		cart.setDeltaMovement(new Vec3(0.3, 0, 0));
	}

	/** A north wall of stone, track along it east the whole way, a dropper cart of torches set to its left rolling east. */
	private static void wallTorches(ServerLevel level, ServerPlayer player, BlockPos o) {
		clear(level, o);
		BlockState rail = MountedRails.kindOf(Blocks.RAIL).wall().defaultBlockState()
			.setValue(WallRailBlock.FACING, Direction.NORTH).setValue(WallRailBlock.TRACK, WallTrack.ALONG);
		for (int dx = -1; dx <= RUN + 2; dx++) {
			for (int dy = -1; dy <= 1; dy++) level.setBlock(o.offset(dx, dy, -1), Blocks.STONE.defaultBlockState(), Block.UPDATE_CLIENTS);
			level.setBlock(o.offset(dx, 0, 0), rail, Block.UPDATE_CLIENTS);
		}
		MinecartChest cart = place(level, player, o, "dropper_minecart");
		cart.setItem(0, new ItemStack(Items.TORCH, 64));
		WorkingCarts.change(cart, w -> w.withSide(WorkingCarts.Side.LEFT).withInterval(3));
		cart.setDeltaMovement(new Vec3(0.3, 0, 0));
	}

	/** A ceiling run east under stone, a dispenser cart of TNT on it throwing forward every four, rolling east. */
	private static void ceilingCharges(ServerLevel level, ServerPlayer player, BlockPos o) {
		clear(level, o);
		BlockState rail = MountedRails.kindOf(Blocks.RAIL).ceiling().defaultBlockState().setValue(CeilingRailBlock.TRACK, RailShape.EAST_WEST);
		for (int dx = -1; dx <= RUN + 2; dx++) {
			level.setBlock(o.offset(dx, 1, 0), Blocks.STONE.defaultBlockState(), Block.UPDATE_CLIENTS);
			level.setBlock(o.offset(dx, 0, 0), rail, Block.UPDATE_CLIENTS);
		}
		MinecartChest cart = place(level, player, o, "dispenser_minecart");
		cart.setItem(0, new ItemStack(Items.TNT, 2));
		cart.setDeltaMovement(new Vec3(0.2, 0, 0));
	}

	private static void clear(ServerLevel level, BlockPos o) {
		for (BlockPos pos : BlockPos.betweenClosed(o.offset(-2, -3, -2), o.offset(RUN + 3, 2, 3))) {
			level.setBlock(pos, Blocks.AIR.defaultBlockState(), Block.UPDATE_CLIENTS);
		}
	}

	/** A working cart put on the mounted track at {@code pos} the way a player puts one. */
	private static MinecartChest place(ServerLevel level, ServerPlayer player, BlockPos pos, String item) {
		player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(WorkingCarts.ITEMS.get(item)));
		WorkingCarts.ITEMS.get(item).useOn(new UseOnContext(player, InteractionHand.MAIN_HAND,
			new BlockHitResult(Vec3.atCenterOf(pos), Direction.UP, pos, false)));
		return level.getEntitiesOfClass(MinecartChest.class, new AABB(pos).inflate(0.5)).stream()
			.findFirst().orElseThrow(() -> new AssertionError("the " + item + " put no cart on the mounted track"));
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
