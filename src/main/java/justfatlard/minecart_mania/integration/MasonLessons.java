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
					"{former} is gone. They had you building railways, and half a railway is only a long way to walk. ",
					"You were {former}'s student, for the rails. I'd not have stepped in while they were about. Since they aren't: ",
					"*brushes stone dust off their apron* You learned rails off {former}. I know about how far they got you. "),
				LessonApi.lines(
					"There's another lesson when you want it. Bring a cart. Bring two.",
					"*looking at a block of stone like it owes them something* Next one's ready. It'll keep. Stone does.",
					"I've the next one for you, when you've a day for laying track."),
				LessonApi.lines(
					"{former} is gone. There's track of theirs out past the fields that still runs, and nobody to say where to.",
					"You'll have heard about {former}. They were teaching you the railway, weren't they."),
				LessonApi.lines(
					"*hears a cart go by fast* Gold under that, or copper. Somebody taught you that track sets the pace.",
					"You've never once asked me why your rail curves the wrong way. That means you know to click it.",
					"{mentor} taught you rails, didn't they. They always start people on copper.")),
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
					teacher.says("For your next line. The fast stretch always runs out first.");
					teacher.laterInTheVillage("Somewhere under the hills there is a low rumble, a long way off, and then a cart "
						+ "comes out of a tunnel that was not there last week.", 0);
				}
			}));
	}

	private static List<LessonApi.Lesson> lessons() {
		return List.of(
			new LessonApi.Lesson(
				"Every cart in the world goes the same plodding speed, and everybody blames the cart. It isn't the cart. It's the "
					+ "rail. Bring me six copper powered rails. Waxed copper blocks round a stick and some redstone.",
				"show {name} six copper powered rails",
				"Wood 8, iron 12, copper 16, gold 24. The rail sets the pace.",
				"*runs a thumb along one* Copper. Sixteen blocks a second, with power. Wooden rail is eight, iron is twelve, and gold "
					+ "is twenty-four. A cart goes as fast as the rail under it lets it.",
				"Copper and gold laid end to end are one line, so the power runs from one into the other. And powered rail with no "
					+ "redstone on it is a brake, so a station is just a stretch you switch off.",
				Items.POWERED_RAIL, COPPER_POWERED_RAILS, 6),

			new LessonApi.Lesson(
				"You've had a rail curve the wrong way, haven't you. Toward the wrong neighbour, every time. Lay a rail here by me, "
					+ "then sneak and click it with an empty hand until it points where you want.",
				"lay a rail near {name} and sneak-click it with an empty hand to set its shape",
				"Sneak and click a rail, empty-handed, to choose its shape.",
				"*nods at it* There. It steps through every shape that meets a rail at both ends, and the one you stop on stays put. "
					+ "The next rail laid beside it can't bend it back.",
				"That works on powered, detector and activator rails too, and here those can go round a corner. A curved powered rail "
					+ "still pushes. A rail with redstone on it belongs to the redstone, though. Leave that one alone.",
				Items.RAIL, PINNED_RAIL, 6),

			new LessonApi.Lesson(
				"Now something nobody believes until they see it. Hold a rail against a wall, near me, and place it. Look up as you do. "
					+ "Then come and tell me what happened.",
				"put a rail on a wall or a ceiling near {name}",
				"Rail on a wall climbs it. Rail under a block hangs from it.",
				"*squints up at it* On the wall. Look up or down as you place it and it climbs. Look level and it runs along. Hold one "
					+ "under a block and it hangs from the ceiling, and a cart rides it upside down without falling off.",
				"Floor, wall, ceiling and back down the far wall is a loop, if you come in fast. And rails stand on nothing here, so a "
					+ "bridge needs no blocks under it, and you can walk on the rails to build the next bit.",
				Items.RAIL, MOUNTED_RAIL, 8),

			new LessonApi.Lesson(
				"One cart is a cart. Two is a train. Hold a chain, click one cart and then another, and bring the pair to me. A cart "
					+ "with a chain on it and nothing on the other end follows you like a dog, if that helps.",
				"chain two carts together and bring them near {name}",
				"Chain in hand, click one cart, then the other. Sneak-click to unhook.",
				"*walks round them* Chained. They keep a cart's length apart and move as one thing, at one speed, round any loop. "
					+ "Click on down the line and it's as long a train as you like.",
				"And the thing nobody finds by themselves: hold B while you ride and the cart brakes, sparks and all. It brakes the "
					+ "whole train. Sneak and click with a chain to take a cart off the train again.",
				Items.IRON_CHAIN, CHAINED_CARTS, 8),

			new LessonApi.Lesson(
				"A furnace cart pushes your train. Bring one here, click it with an empty hand, and put something that burns in its "
					+ "fuel slot. Not just coal. Anything a furnace would take.",
				"put fuel in a furnace cart's slot near {name}",
				"Empty hand on a furnace cart opens its panel. Notch four is full pace.",
				"*peers at the panel* That's it. Four notches. Four is the full speed of the rail it's on, and each notch below takes "
					+ "a quarter off. Turn around flips it on the spot. And it takes from that slot when its fire goes out, by itself.",
				"Feeding it by hand doesn't turn it round any more: it pushes the way its arrow points. And a powered activator rail "
					+ "flips its switch, so a station can stop a train and send it on again.",
				Items.FURNACE_MINECART, FUELLED_FURNACE_CART, 8),

			new LessonApi.Lesson(
				"Here's my favourite. Put a dropper and a minecart together on a crafting table. That's a dropper cart. Fill it with "
					+ "rails and set it on a rail here. A new one already works to the front, every block.",
				"set a dropper cart full of rails, working to the front, near {name}",
				"A dropper cart of rails, set to front, lays its own track.",
				"*grins* As it rolls it lays a rail a block ahead of itself. A track that builds itself. It goes over drops and up "
					+ "hills and keeps the line.",
				"Set another one to the left every eight blocks with torches in it, and the tunnel lights itself too. A dispenser "
					+ "cart throws what it holds instead. Break either one and it comes back as itself.",
				Items.DROPPER, TRACK_LAYER, 10),

			new LessonApi.Lesson(
				"Last one, and it's loud. Four TNT carts at the front of a train. Behind them a dropper cart of rails, one of torches, "
					+ "and a furnace cart pushing. Send it fast at an activator rail on a lever, in front of stone. "
					+ "Bore me a proper tunnel.",
				"bore a tunnel with a train of TNT carts, then see {name}",
				"A TNT train on a powered activator rail goes off as one charge.",
				"*hears it before you say a word* That was you. The carts go off together, and the faster they came, the bigger the "
					+ "hole. Four at full pace is six wide, six high and twenty-eight long, floor kept flat, every block dropped.",
				"Then throw the lever back, set the furnace cart running, and the rest of the train drives into the hole laying rail "
					+ "and torches as it goes. Nobody standing near gets hurt. It's a mining charge, not a bomb.",
				Items.TNT_MINECART, BORED_A_TUNNEL, 14));
	}
}
