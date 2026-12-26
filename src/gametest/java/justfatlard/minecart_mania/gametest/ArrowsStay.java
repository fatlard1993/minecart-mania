package justfatlard.minecart_mania.gametest;

import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.List;
import justfatlard.minecart_mania.Main;
import justfatlard.minecart_mania.cart.DirectionMarkers;
import justfatlard.pandorical.gametest.Smoke;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Display;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.entity.EntityTickList;
import net.minecraft.world.phys.AABB;

/**
 * A furnace cart wears one arrow and keeps it, an arrow left over from another run goes, and the
 * server is left ticking nothing that is gone.
 */
public final class ArrowsStay implements FabricClientGameTest {
	@Override
	public void runTest(ClientGameTestContext context) {
		Smoke.run(context, Main.MOD_ID, session -> {
			BlockPos[] at = new BlockPos[1];
			Entity[] cart = new Entity[1];
			int[] first = new int[1];
			session.onServer(server -> {
				ServerLevel level = server.overworld();
				at[0] = session.player().blockPosition().offset(4, 0, 4);
				level.setBlockAndUpdate(at[0].below(), Blocks.STONE.defaultBlockState());
				level.setBlockAndUpdate(at[0], Blocks.RAIL.defaultBlockState());
				cart[0] = EntityTypes.FURNACE_MINECART.create(level, EntitySpawnReason.COMMAND);
				cart[0].setPos(at[0].getX() + 0.5, at[0].getY() + 0.1, at[0].getZ() + 0.5);
				level.addFreshEntity(cart[0]);
			});
			session.waitTicks(20);
			session.onServer(server -> {
				List<Display.ItemDisplay> arrows = arrows(server.overworld(), at[0]);
				if (arrows.size() != 1) throw new AssertionError("a furnace cart wears " + arrows.size() + " arrows; the server ticks " + gone(server.overworld()) + " things that are gone");
				first[0] = arrows.getFirst().getId();
				Display.ItemDisplay left = new Display.ItemDisplay(EntityTypes.ITEM_DISPLAY, server.overworld());
				left.setPos(at[0].getX() + 0.5, at[0].getY() + 1, at[0].getZ() + 0.5);
				left.getSlot(0).set(new ItemStack(Items.ARROW));
				left.addTag(DirectionMarkers.TAG);
				server.overworld().addFreshEntity(left);
			});
			session.waitTicks(40);
			session.onServer(server -> {
				List<Display.ItemDisplay> arrows = arrows(server.overworld(), at[0]);
				if (arrows.size() != 1 || arrows.getFirst().getId() != first[0]) throw new AssertionError("the cart's arrow is not the one it had, or the leftover one stayed: " + arrows);
				if (gone(server.overworld()) != 0) throw new AssertionError("the server still ticks " + gone(server.overworld()) + " things that are gone");
				cart[0].discard();
			});
			session.waitTicks(5);
			session.onServer(server -> {
				if (!arrows(server.overworld(), at[0]).isEmpty()) throw new AssertionError("the arrow outlived its cart");
			});
		});
	}

	private static List<Display.ItemDisplay> arrows(ServerLevel level, BlockPos at) {
		return level.getEntitiesOfClass(Display.ItemDisplay.class, new AABB(at).inflate(8), one -> one.entityTags().contains(DirectionMarkers.TAG));
	}

	/** How many entities taken out of the world are still ticked. */
	private static int gone(ServerLevel level) {
		try {
			Field field = ServerLevel.class.getDeclaredField("entityTickList");
			field.setAccessible(true);
			List<Entity> gone = new ArrayList<>();
			((EntityTickList) field.get(level)).forEach(one -> {
				if (one.isRemoved()) gone.add(one);
			});
			return gone.size();
		} catch (ReflectiveOperationException e) {
			throw new AssertionError(e);
		}
	}
}
