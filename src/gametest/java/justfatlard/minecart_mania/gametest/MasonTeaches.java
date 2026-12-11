package justfatlard.minecart_mania.gametest;

import java.util.Random;

import justfatlard.minecart_mania.Main;
import justfatlard.minecart_mania.integration.MasonLessons;
import justfatlard.minecart_mania.rail.MountedRails;
import justfatlard.minecart_mania.rail.RailPins;
import justfatlard.pandorical.gametest.Smoke;
import justfatlard.village_quests.api.LessonApi;
import justfatlard.village_quests.quest.LessonProgress;
import justfatlard.village_quests.quest.LessonQuest;
import justfatlard.village_quests.quest.VillagerQuest;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Blocks;

/**
 * The mason's railway lessons are registered with Village Quests; the first is finished by six
 * copper powered rails and not by five, and the mason leaves them with the player; and the lessons
 * that look rather than ask see a rail shaped by hand and a rail hung from a ceiling, and see
 * neither where there is none.
 */
public final class MasonTeaches implements FabricClientGameTest {

	/** Every chance in a lesson's policy taken: the offer is made whenever it may be. */
	private static final Random ALWAYS = new Random() {
		@Override
		public float nextFloat() {
			return 0F;
		}
	};

	@Override
	public void runTest(ClientGameTestContext context) {
		Smoke.run(context, "minecart-mania-justfatlard", session -> {
			session.onServer(server -> {
				LessonApi.Craft craft = LessonApi.registered().stream()
					.filter(registered -> registered.key().equals(MasonLessons.KEY)).findFirst().orElse(null);
				check(craft != null, "the railway lessons are not registered with Village Quests");
				check(craft.profession().equals(MasonLessons.PROFESSION), "the railway lessons are taught by " + craft.profession());
				check(craft.lessons().size() == 7, "the railway lessons are " + craft.lessons().size() + " long");

				ServerLevel level = server.overworld();
				ServerPlayer player = session.player();
				// Up in clear air, where no other test's track is in sight.
				net.minecraft.world.phys.Vec3 from = player.position();
				BlockPos stand = player.blockPosition().offset(0, 40, -70);
				level.setBlockAndUpdate(stand.below(), Blocks.STONE.defaultBlockState());
				player.teleportTo(stand.getX() + 0.5, stand.getY(), stand.getZ() + 0.5);
				player.getInventory().clearContent();

				Villager mason = EntityTypes.VILLAGER.create(level, EntitySpawnReason.COMMAND);
				check(mason != null, "could not create a villager");
				VillagerQuest lesson = LessonQuest.tryCreate(mason, "Mort", MasonLessons.PROFESSION, level, player.getUUID(), 100, ALWAYS);
				check(lesson != null, "a mason offered no railway lesson to a player the village knows well");
				check(!lesson.checkCompletion(player), "the first lesson counted as done with nothing in hand");
				player.getInventory().add(new ItemStack(Main.ITEMS.get("copper_powered_rail"), MasonLessons.COPPER_RAILS - 1));
				check(!lesson.checkCompletion(player), "the first lesson counted as done with too few copper powered rails");
				player.getInventory().add(new ItemStack(Main.ITEMS.get("copper_powered_rail"), 1));
				check(lesson.checkCompletion(player), "the first lesson did not see six copper powered rails");
				lesson.onComplete(player);
				check(LessonProgress.beatsDone(level, player.getUUID(), mason.getUUID(), MasonLessons.KEY) == 1,
					"finishing the first lesson did not count");
				check(player.getInventory().countItem(Main.ITEMS.get("copper_powered_rail")) == MasonLessons.COPPER_RAILS,
					"the mason took the rails they were shown");
				player.getInventory().clearContent();

				// The lessons that look: nothing near, then a rail shaped by hand, then one hung from a ceiling.
				check(!MasonLessons.PINNED_RAIL.there().test(player), "a rail shaped by hand was seen where there is none");
				check(!MasonLessons.MOUNTED_RAIL.there().test(player), "a rail on a wall was seen where there is none");
				BlockPos rail = stand.offset(3, -1, 0);
				level.setBlockAndUpdate(rail.below(), Blocks.STONE.defaultBlockState());
				level.setBlockAndUpdate(rail, Blocks.RAIL.defaultBlockState());
				check(!MasonLessons.PINNED_RAIL.there().test(player), "a rail nobody shaped counted as shaped by hand");
				RailPins.pin(level, rail);
				check(MasonLessons.PINNED_RAIL.there().test(player), "a rail shaped by hand beside the player was not seen");
				BlockPos roof = stand.offset(-3, 3, 0);
				level.setBlockAndUpdate(roof, Blocks.STONE.defaultBlockState());
				level.setBlockAndUpdate(roof.below(), MountedRails.BLOCKS.get("ceiling_rail").defaultBlockState());
				check(MasonLessons.MOUNTED_RAIL.there().test(player), "a rail hung from a ceiling beside the player was not seen");
				check(!MasonLessons.BORED_A_TUNNEL.there().test(player), "the tunnel lesson passed for a player who never bored one");

				RailPins.unpin(level, rail);
				for (BlockPos clear : new BlockPos[] {rail, rail.below(), roof.below(), roof, stand.below()}) {
					level.setBlockAndUpdate(clear, Blocks.AIR.defaultBlockState());
				}
				player.teleportTo(from.x, from.y, from.z);
			});
			System.out.println("[minecart-mania test] the mason's seven railway lessons are registered, and the first is finished by six copper powered rails");
		});
		System.out.println("[minecart-mania test] PASSED MasonTeaches");
	}

	private static void check(boolean holds, String otherwise) {
		if (!holds) throw new AssertionError(otherwise);
	}
}
