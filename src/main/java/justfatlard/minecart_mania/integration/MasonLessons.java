package justfatlard.minecart_mania.integration;

import java.util.List;
import java.util.function.Predicate;

import justfatlard.minecart_mania.Main;
import justfatlard.minecart_mania.cart.ChainLinks;
import justfatlard.minecart_mania.cart.FurnaceControls;
import justfatlard.minecart_mania.cart.WorkingCarts;
import justfatlard.minecart_mania.rail.MountedRails;
import justfatlard.minecart_mania.rail.RailPins;
import justfatlard.village_quests.api.LessonApi;
import net.minecraft.advancements.AdvancementHolder;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.vehicle.minecart.AbstractMinecart;
import net.minecraft.world.entity.vehicle.minecart.MinecartFurnace;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.AABB;

/**
 * A mason teaching the railway: what this mod changed that the game never mentions.
 *
 * <p>Registered with Village Quests when that mod is present. A mason, because what this mod adds
 * to the railway is civil engineering: track that stands on nothing, climbs walls and hangs from
 * ceilings, and a train that bores its own tunnel through stone and lays its line down it. A mason
 * cuts stone and builds what stands; nobody in a village knows more about a tunnel.
 *
 * <p>Most of what is worth teaching here is not an item. A rail shaped by hand, a rail on a wall, two
 * carts chained, a furnace cart with fuel in its slot: those are things the player builds, and the
 * mason looks at them, near where the player stands when they come back. A lesson like that wants a
 * {@link Shown}, which no stack passes and {@link LessonApi.Hooks#holdsElsewhere} answers by looking.
 * The rest want an item, and every lesson is an examination: the mason keeps nothing.
 *
 * <p>This class must only be touched behind a mod-loaded check. It refers to Village Quests types
 * directly, so loading it without that mod present throws.
 */
public final class MasonLessons {
	private MasonLessons() {}

	public static final String KEY = "minecart-mania:railway";
	public static final String PROFESSION = "mason";

	/** How far from where the player stands the mason looks for what they built. */
	private static final int LOOKS = 8;

	/** Copper powered rails to bring: a short run, enough to be a stretch of fast track. */
	public static final int COPPER_RAILS = 6;

	/** Something built rather than carried, seen by looking round the player. No stack is it. */
	public record Shown(Predicate<ServerPlayer> there) implements Predicate<ItemStack> {
		@Override
		public boolean test(ItemStack stack) {
			return false;
		}
	}

	/** Ours, resolved when asked: null when something was renamed, which fails the lesson shut. */
	private static Item ours(String name) {
		return Main.ITEMS.get(name);
	}

	/** Whether any block within reach of the player answers yes. Never loads a chunk to ask. */
	private static boolean anyBlockNear(ServerPlayer player, java.util.function.BiPredicate<ServerLevel, BlockPos> is) {
		if (!(player.level() instanceof ServerLevel level)) return false;
		BlockPos at = player.blockPosition();
		for (BlockPos pos : BlockPos.betweenClosed(at.offset(-LOOKS, -LOOKS / 2, -LOOKS), at.offset(LOOKS, LOOKS / 2, LOOKS))) {
			if (level.hasChunkAt(pos) && is.test(level, pos)) return true;
		}
		return false;
	}

	private static List<AbstractMinecart> cartsNear(ServerPlayer player) {
		return player.level().getEntitiesOfClass(AbstractMinecart.class, new AABB(player.blockPosition()).inflate(LOOKS));
	}

	public static final Predicate<ItemStack> COPPER_POWERED_RAILS = stack -> {
		Item rail = ours("copper_powered_rail");
		return rail != null && stack.is(rail) && stack.getCount() >= COPPER_RAILS;
	};

	public static final Shown PINNED_RAIL = new Shown(player -> anyBlockNear(player, RailPins::isPinned));

	public static final Shown MOUNTED_RAIL = new Shown(player ->
		anyBlockNear(player, (level, pos) -> MountedRails.isMounted(level.getBlockState(pos))));

	public static final Shown CHAINED_CARTS = new Shown(player -> {
		List<AbstractMinecart> carts = cartsNear(player);
		for (AbstractMinecart cart : carts) {
			for (AbstractMinecart other : carts) {
				if (other != cart && ChainLinks.linked(cart, other)) return true;
			}
		}
		return false;
	});

	public static final Shown FUELLED_FURNACE_CART = new Shown(player -> {
		for (AbstractMinecart cart : cartsNear(player)) {
			if (cart instanceof MinecartFurnace furnace && !FurnaceControls.inSlot(furnace).isEmpty()) return true;
		}
		return false;
	});

	public static final Shown TRACK_LAYER = new Shown(player -> {
		for (AbstractMinecart cart : cartsNear(player)) {
			if (WorkingCarts.laysRailAhead(cart)) return true;
		}
		return false;
	});

	public static final Shown BORED_A_TUNNEL = new Shown(player -> {
		if (player.level().getServer() == null) return false;
		AdvancementHolder tunnel = player.level().getServer().getAdvancements().get(Main.id("tunnel"));
		return tunnel != null && player.getAdvancements().getOrStartProgress(tunnel).isDone();
	});

	public static void register() {
		LessonApi.register(new LessonApi.Craft(
			KEY,
			PROFESSION,
			LessonApi.Policy.standard(),
			lessons(),
			new LessonApi.Openings(
				LessonApi.lines(
					"{former} has died, and I'm sorry. They were teaching you to build railways, and I can teach you the rest. ",
					"I know {former} was teaching you about railways. I can carry on now that they've died. ",
					"You were {former}'s student. I'll start from where they stopped. "),
				LessonApi.lines(
					"I've got your next railway lesson ready. Ask me for work when you want it.",
					"I can teach you something else about minecarts. Ask me for work when you're ready.",
					"There's another railway lesson for you. Ask me for work whenever you like."),
				LessonApi.lines(
					"{former} has died. They were teaching you about railways, weren't they? I can teach you the rest if you "
						+ "ask me for work.",
					"I heard about {former}. I know railways too, so ask me for work if you want to finish your lessons."),
				LessonApi.lines(
					"You know how to build a fast railway! Somebody taught you well.",
					"I hear you can run a rail up a wall and across the ceiling. I love those!",
					"{mentor} taught you about railways, didn't they? They're a good teacher.")),
			new LessonApi.Hooks() {
				/** Track is laid where it is needed and carts are ridden. A mason only looks. */
				@Override
				public boolean takesTheWork() {
					return false;
				}

				@Override
				public boolean holdsElsewhere(ServerPlayer player, Predicate<ItemStack> wanted) {
					return wanted instanceof Shown shown && shown.there().test(player);
				}

				@Override
				public void onGraduate(ServerPlayer player, ServerLevel world, LessonApi.Teacher teacher) {
					ItemStack rails = ours("copper_powered_rail") == null ? new ItemStack(Items.POWERED_RAIL, 12)
						: new ItemStack(ours("copper_powered_rail"), 12);
					teacher.give(rails);
					teacher.says("Here are 12 rails for your next railway. You've earned them!");
					teacher.laterInTheVillage("I heard you finished all the railway lessons. Well done!", 0);
				}
			}));
	}

	private static List<LessonApi.Lesson> lessons() {
		return List.of(
			new LessonApi.Lesson(
				"If your minecart is slow, use a better rail. Would you show me 6 copper powered rails? You make them from "
					+ "waxed copper blocks, a stick and some redstone.",
				"show {name} 6 copper powered rails",
				"Well done! You can keep those.",
				"The rail decides how fast the cart goes. Wooden rails go up to 8 blocks a second, iron 12, copper 16 and gold "
					+ "24. Copper and gold ones need redstone power.",
				"You can join copper and gold powered rails together, and the power runs from one to the other. A powered rail "
					+ "with no power stops the cart, so you can use one to make a station.",
				Items.POWERED_RAIL, COPPER_POWERED_RAILS, 6),

			new LessonApi.Lesson(
				"Sometimes a rail curves the wrong way when you put it down. You can fix that. Put down a rail near me, then "
					+ "sneak and right-click it with an empty hand until it points the way you want.",
				"put down a rail near {name}, then sneak and right-click it with an empty hand to turn it",
				"Well done, that's how you turn a rail.",
				"Each click turns the rail another way. It stays how you leave it, even if you put more rails next to it.",
				"You can turn powered, detector and activator rails too, and they can even go around corners. It doesn't work "
					+ "on a rail that's being powered by redstone, so switch it off first.",
				Items.RAIL, PINNED_RAIL, 6),

			new LessonApi.Lesson(
				"Did you know rails can go on walls? Hold a rail, look up or down at a wall near me, and put it on. You can "
					+ "put one on a ceiling as well. Tell me when you've done it.",
				"put a rail on a wall or a ceiling near {name}",
				"Well done! A cart can ride on that.",
				"If you look up or down when you put a rail on a wall, it goes up the wall. If you look straight ahead, it "
					+ "goes along the wall. If you put it under a block, it hangs from the ceiling, and carts ride it "
					+ "upside down without falling.",
				"You can build a loop if the cart goes in fast: along the floor, up a wall, over the ceiling and back down. "
					+ "Rails don't need anything under them either, so you can build a bridge from rails alone, and "
					+ "walk on it.",
				Items.RAIL, MOUNTED_RAIL, 8),

			new LessonApi.Lesson(
				"You can join carts together to make a train. Hold a chain, right-click one cart, and then right-click "
					+ "another. Show me two joined carts here.",
				"chain two minecarts together near {name}",
				"Well done, that's a train!",
				"Chained carts stay together and go at the same speed. You can add as many as you like: just click the next "
					+ "cart with a chain.",
				"To take a cart off the train, sneak and right-click it with a chain. And if you hold B while you're riding, "
					+ "the whole train brakes.",
				Items.IRON_CHAIN, CHAINED_CARTS, 8),

			new LessonApi.Lesson(
				"A minecart with a furnace can push your train. Bring one here, right-click it with an empty hand, and put "
					+ "fuel in its slot. Anything that burns in a furnace will do.",
				"put fuel in a minecart with a furnace near {name}",
				"Well done, now it's ready to go.",
				"You can choose from 4 speeds. At 4, it goes as fast as the rails let it, and each number below that is a "
					+ "quarter slower. There's a button to turn it around too. It takes more fuel from its slot when "
					+ "it needs it.",
				"It always pushes the way its arrow points. If it goes over a powered activator rail, it switches on or off, "
					+ "so you can make it stop at a station and start again.",
				Items.FURNACE_MINECART, FUELLED_FURNACE_CART, 8),

			new LessonApi.Lesson(
				"This one's my favorite! Put a dropper and a minecart together on a crafting table to make a minecart with a "
					+ "dropper. Fill it with rails and put it on a rail near me. Leave it set to work at the front.",
				"put a minecart with a dropper, full of rails and set to the front, on a rail near {name}",
				"Well done! Now it can build a railway for you.",
				"When it moves, it puts down a rail in front of itself, so it makes its own track. It can go up and down hills "
					+ "too.",
				"You can add another one with torches in it. Set it to work on the left, every 8 blocks, and it lights your "
					+ "tunnel. A minecart with a dispenser shoots out what's in it instead.",
				Items.DROPPER, TRACK_LAYER, 10),

			new LessonApi.Lesson(
				"This is the last lesson, and it's loud! Make a train with 4 TNT carts at the front, then a dropper cart full "
					+ "of rails, one full of torches, and a furnace cart to push. Put an activator rail with a lever "
					+ "in front of a stone wall, switch it on, and send the train in fast.",
				"dig a tunnel with a train of TNT carts and a powered activator rail, then tell {name}",
				"Well done! I heard that from here.",
				"TNT carts in one train all blow up together, and the faster they're going, the bigger the hole. 4 at full "
					+ "speed dig a tunnel 6 blocks wide, 6 high and 28 long. The floor stays flat, and you get every "
					+ "block.",
				"Now switch the lever off and start the furnace cart. The rest of the train drives into the tunnel and puts "
					+ "down rails and torches. The blast doesn't hurt anybody standing near it.",
				Items.TNT_MINECART, BORED_A_TUNNEL, 14));
	}
}
