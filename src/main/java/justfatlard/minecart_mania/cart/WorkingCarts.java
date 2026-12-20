package justfatlard.minecart_mania.cart;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import java.util.Map;
import justfatlard.pandorical.protocol.ComponentUpdate;
import java.util.List;
import java.util.ArrayList;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import justfatlard.minecart_mania.Main;
import justfatlard.minecart_mania.mixin.DispenseMethodAccess;
import justfatlard.pandorical.api.ComponentType;
import justfatlard.pandorical.api.PandoricalApi;
import justfatlard.pandorical.api.ScreenBuilder;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.dispenser.BlockSource;
import net.minecraft.core.dispenser.DispenseBehavior;
import net.minecraft.core.dispenser.DropItemDispenseBehavior;
import net.minecraft.core.dispenser.EquipSulfurCubeDispenseBehavior;
import net.minecraft.core.dispenser.ShootProjectileDispenseBehavior;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.StringRepresentable;
import net.minecraft.world.Container;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.item.PrimedTnt;
import net.minecraft.world.entity.vehicle.minecart.AbstractMinecart;
import net.minecraft.world.entity.vehicle.minecart.MinecartChest;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.ProjectileItem;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.level.block.LevelEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.item.context.DirectionalPlaceContext;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.properties.RailShape;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.BaseRailBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.DispenserBlock;
import net.minecraft.world.level.block.entity.DispenserBlockEntity;
import net.minecraft.world.level.block.entity.HopperBlockEntity;
import net.minecraft.world.phys.Vec3;

import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.vehicle.minecart.NewMinecartBehavior;
/**
 * Carts that work as they roll: one that lays what it carries, one that throws it.
 *
 * <p>Both are a chest cart wearing a different block, with a note on the entity saying what
 * it is for. A vanilla client renders a chest cart with a dropper in it without knowing
 * anything, and the twenty-seven slots are the hopper of things to lay or throw.
 *
 * <p>The dropper cart places the first block it carries every so many blocks of travel, to
 * its front, back, left or right. Forward is the interesting one: a rail laid one block ahead
 * of a moving cart is a track that builds itself. The dispenser cart throws every so many
 * blocks the same way, and what it throws best is TNT, lobbed ahead and up so it bursts
 * against the face, sparing the floor it runs on and everything standing near it. See
 * {@code LobbedTnt}. It used to throw by the clock, so a cart stalled against a face would keep
 * throwing; but a cart that throws whether or not it moves empties itself into one wall, and
 * the boring machine is a dropper cart behind it laying rail, which needs it to move.
 */
public final class WorkingCarts {
	private WorkingCarts() {}

	public enum Kind implements StringRepresentable {
		DROPPER, DISPENSER;

		public static final Codec<Kind> CODEC = StringRepresentable.fromEnum(Kind::values);

		@Override
		public String getSerializedName() {
			return name().toLowerCase();
		}
	}

	public enum Side implements StringRepresentable {
		FRONT, BACK, LEFT, RIGHT;

		public static final Codec<Side> CODEC = StringRepresentable.fromEnum(Side::values);

		@Override
		public String getSerializedName() {
			return name().toLowerCase();
		}

		public Direction of(Direction heading) {
			return switch (this) {
				case FRONT -> heading;
				case BACK -> heading.getOpposite();
				case LEFT -> heading.getCounterClockWise();
				case RIGHT -> heading.getClockWise();
			};
		}
	}

	/** What sets a cart to work: so many blocks of travel, or a powered activator rail under it. */
	public enum Trigger implements StringRepresentable {
		DISTANCE, REDSTONE;

		public static final Codec<Trigger> CODEC = StringRepresentable.fromEnum(Trigger::values);

		@Override
		public String getSerializedName() {
			return name().toLowerCase();
		}
	}

	/**
	 * What the cart is for, which way it faces its work, how often in blocks of travel, and
	 * whether it goes by that count or by redstone. Carts saved before there was a choice go by
	 * the count, as they always did.
	 */
	public record Work(Kind kind, Side side, int interval, Trigger trigger) {
		public static final Codec<Work> CODEC = RecordCodecBuilder.create(i -> i.group(
			Kind.CODEC.fieldOf("kind").forGetter(Work::kind),
			Side.CODEC.fieldOf("side").forGetter(Work::side),
			Codec.INT.fieldOf("interval").forGetter(Work::interval),
			Trigger.CODEC.optionalFieldOf("trigger", Trigger.DISTANCE).forGetter(Work::trigger)
		).apply(i, Work::new));

		public Work withSide(Side side) {
			return new Work(kind, side, interval, trigger);
		}

		public Work withInterval(int interval) {
			return new Work(kind, side, Math.clamp(interval, 1, 64), trigger);
		}

		public Work withTrigger(Trigger trigger) {
			return new Work(kind, side, interval, trigger);
		}
	}

	private static final AttachmentType<Work> WORK = AttachmentRegistry.createPersistent(
		Identifier.fromNamespaceAndPath(Main.MOD_ID, "work"), Work.CODEC);

	public static final String SCREEN = Main.MOD_ID + ":working_cart";
	private static final Map<UUID, UUID> open = new ConcurrentHashMap<>();
	/**
	 * The id each player's open controls were given, which a redraw is addressed to: the client
	 * matches a redraw by id, not type. Minted fresh per open, so a close the client sends for
	 * controls it has already replaced matches nothing and leaves the new ones be.
	 */
	private static final Map<UUID, String> screenIds = new ConcurrentHashMap<>();
	/**
	 * Where each cart last acted, or first rolled into; not worth saving.
	 *
	 * <p>"Every so many blocks" is counted as how far the cart now stands from that block, not
	 * as speed added up. A parked cart on a chain is never quite still - the chain nudges it to
	 * and fro - and the speed of every nudge was counted as travel, so a torch cart set to every
	 * twelve blocks counted its twelve standing in one place, and went on placing while parked.
	 * A wobble never takes a cart further than a block from where it stopped.
	 */
	private static final Map<UUID, BlockPos> lastActed = new ConcurrentHashMap<>();
	/** The game tick each cart last stood on a powered activator rail; gone once it stands on an unpowered one. */
	private static final Map<UUID, Long> poweredAt = new ConcurrentHashMap<>();
	/** Carts that have worked for the power they are under, and wait for it to drop before working again. */
	private static final java.util.Set<UUID> workedOnPower = ConcurrentHashMap.newKeySet();

	/** Blocks along the rails a rail layer will look past its own train for the end of the line. */
	private static final int TRAIN_REACH = 8;

	public static final String TAG_LOBBED = Main.MOD_ID + ":lobbed";
	/** Read from charges thrown before {@link #TAG_SPARE}: the level of the rail, kept with all below it. */
	public static final String TAG_FLOOR = Main.MOD_ID + ":floor=";
	/** The face a charge spares and the rail's place along it: {@code down,64} keeps y 64 and below. */
	public static final String TAG_SPARE = Main.MOD_ID + ":spare=";
	private static final String TAG_TRAIN = Main.MOD_ID + ":train=";
	private static final int LOB_FUSE = 20;

	/** In the order they are listed beside vanilla's carts: Map.of iterates in a different order every run. */
	public static final Map<String, Item> ITEMS;
	static {
		Map<String, Item> items = new java.util.LinkedHashMap<>();
		items.put("dropper_minecart", new WorkingCartItem(Kind.DROPPER, "dropper_minecart"));
		items.put("dispenser_minecart", new WorkingCartItem(Kind.DISPENSER, "dispenser_minecart"));
		ITEMS = java.util.Collections.unmodifiableMap(items);
	}

	public static boolean isCartItem(Item item) {
		return ITEMS.containsValue(item);
	}

	public static Work workOf(AbstractMinecart cart) {
		return cart.getAttached(WORK);
	}

	/** Whether this cart lays rail ahead of its train: a dropper cart working forward with rail to lay. */
	public static boolean laysRailAhead(AbstractMinecart cart) {
		Work work = workOf(cart);
		if (work == null || work.kind() != Kind.DROPPER || work.side() != Side.FRONT || !(cart instanceof MinecartChest chest)) return false;
		int slot = firstFilled(chest);
		return slot >= 0 && chest.getItem(slot).getItem() instanceof BlockItem item && item.getBlock() instanceof BaseRailBlock;
	}

	/** The item this cart came from, or null for a chest cart that is only a chest cart. */
	public static Item itemOf(AbstractMinecart cart) {
		Work work = workOf(cart);
		if (work == null) return null;
		return ITEMS.get(work.kind() == Kind.DROPPER ? "dropper_minecart" : "dispenser_minecart");
	}

	/**
	 * A cart that was given its name as a custom name has it taken back. That was one build's
	 * way of getting the block tip to call it what it is, and the game floats a custom name
	 * over anything under the crosshair; the tip is told the name directly now.
	 */
	private static void unchristen(MinecartChest cart) {
		Item item = itemOf(cart);
		if (item == null || !cart.hasCustomName()) return;
		if (cart.getCustomName().getString().equals(new ItemStack(item).getHoverName().getString())) cart.setCustomName(null);
	}

	/** The block shown in the cart, standing the way a furnace stands in a furnace cart. */
	private static BlockState dressing(Kind kind) {
		return (kind == Kind.DROPPER ? Blocks.DROPPER : Blocks.DISPENSER).defaultBlockState();
	}

	public static void register() {
		var screens = PandoricalApi.screens();
		for (Side side : Side.values()) {
			screens.onAction(SCREEN, "side_" + side.getSerializedName(), (player, data) -> with(player, w -> w.withSide(side)));
		}
		for (Trigger trigger : Trigger.values()) {
			screens.onAction(SCREEN, "trigger_" + trigger.getSerializedName(), (player, data) -> with(player, w -> w.withTrigger(trigger)));
		}
		screens.onAction(SCREEN, "less", (player, data) -> with(player, w -> w.withInterval(w.interval() - 1)));
		screens.onAction(SCREEN, "more", (player, data) -> with(player, w -> w.withInterval(w.interval() + 1)));
		screens.onClose(SCREEN, player -> {
			open.remove(player.getUUID());
			screenIds.remove(player.getUUID());
		});
	}

	private static void with(ServerPlayer player, java.util.function.UnaryOperator<Work> change) {
		UUID cartId = open.get(player.getUUID());
		if (cartId == null || !(player.level() instanceof ServerLevel level)) return;
		if (!(level.getEntity(cartId) instanceof MinecartChest cart)) return;
		if (change(cart, change)) refresh(player, cart);
	}

	/** A working cart's settings changed, as its controls change them; false for a cart that does no work. */
	public static boolean change(MinecartChest cart, java.util.function.UnaryOperator<Work> change) {
		Work work = workOf(cart);
		if (work == null) return false;
		cart.setAttached(WORK, change.apply(work));
		return true;
	}

	/**
	 * The controls redrawn in place after a press. Opening the screen again was the easy way,
	 * and it closed the old one first, which put the cursor back in the middle of the screen
	 * on every click.
	 */
	private static void refresh(ServerPlayer player, MinecartChest cart) {
		Work work = workOf(cart);
		if (work == null) return;
		List<ComponentUpdate> updates = new ArrayList<>();
		for (Side side : Side.values()) {
			updates.add(new ComponentUpdate("side_" + side.getSerializedName(),
				Map.of(ComponentType.PROP_STYLE, side == work.side() ? "accepted" : "default")));
		}
		for (Trigger trigger : Trigger.values()) {
			updates.add(new ComponentUpdate("trigger_" + trigger.getSerializedName(),
				Map.of(ComponentType.PROP_STYLE, trigger == work.trigger() ? "accepted" : "default")));
		}
		boolean counting = work.trigger() == Trigger.DISTANCE;
		updates.add(new ComponentUpdate("interval", Map.of("text", whenText(work))));
		updates.add(new ComponentUpdate("less", Map.of(ComponentType.PROP_VISIBLE, String.valueOf(counting))));
		updates.add(new ComponentUpdate("more", Map.of(ComponentType.PROP_VISIBLE, String.valueOf(counting))));
		String id = screenIds.get(player.getUUID());
		if (id != null) PandoricalApi.screens().update(player, id, updates);
	}

	/** The cart's twenty-seven slots, with the controls above them. */
	public static void openScreen(ServerPlayer player, MinecartChest cart) {
		Work work = workOf(cart);
		if (work == null) return;

		int width = 176;
		int chestY = 82;
		int packY = chestY + 3 * 18 + 16;
		int height = packY + 3 * 18 + 4 + 18 + 8;
		ScreenBuilder screen = new ScreenBuilder(SCREEN).container(27, true).size(width, height).pauseGame(false);
		screen.panel("bg", 0, 0, width, height, Map.of("border", "beveled"));
		screen.text("title", 8, 6, Map.of("text", work.kind() == Kind.DROPPER ? "Dropper Cart" : "Dispenser Cart", "color", "#404040"));

		int x = 8;
		for (Side side : Side.values()) {
			String name = side.getSerializedName();
			screen.button("side_" + name, x, 18, 38, 16, Map.of(
				ComponentType.PROP_LABEL, Character.toUpperCase(name.charAt(0)) + name.substring(1),
				ComponentType.PROP_STYLE, side == work.side() ? "accepted" : "default"));
			x += 40;
		}
		x = 8;
		for (Trigger trigger : Trigger.values()) {
			screen.button("trigger_" + trigger.getSerializedName(), x, 38, 78, 16, Map.of(
				ComponentType.PROP_LABEL, trigger == Trigger.DISTANCE ? "Distance" : "Redstone",
				ComponentType.PROP_STYLE, trigger == work.trigger() ? "accepted" : "default"));
			x += 82;
		}
		boolean counting = work.trigger() == Trigger.DISTANCE;
		screen.text("interval", 8, 62, Map.of("text", whenText(work), "color", "#404040"));
		screen.button("less", 112, 58, 24, 16, Map.of(ComponentType.PROP_LABEL, "-", ComponentType.PROP_VISIBLE, String.valueOf(counting)));
		screen.button("more", 144, 58, 24, 16, Map.of(ComponentType.PROP_LABEL, "+", ComponentType.PROP_VISIBLE, String.valueOf(counting)));

		screen.inventoryGrid("chest", 8, chestY, 3, 9, 0);
		screen.text("pack_label", 8, packY - 12, Map.of("text", "Inventory", "color", "#404040"));
		screen.inventoryGrid("pack", 8, packY, 3, 9, 27);
		screen.inventoryGrid("hotbar", 8, packY + 3 * 18 + 4, 1, 9, 54);
		PandoricalApi.screens().openContainer(player, screen.build(), cart, java.util.Set.of());
		open.put(player.getUUID(), cart.getUUID());
		screenIds.put(player.getUUID(), screen.screenId());
	}

	private static String whenText(Work work) {
		return work.trigger() == Trigger.DISTANCE ? "Every " + work.interval() + " blocks" : "On a powered activator rail";
	}

	public static void forget(AbstractMinecart cart) {
		lastActed.remove(cart.getUUID());
		lastForward.remove(cart.getUUID());
		poweredAt.remove(cart.getUUID());
		workedOnPower.remove(cart.getUUID());
	}

	/** An activator rail under a cart, powered or not; called every tick the cart is on one. */
	public static void activate(AbstractMinecart cart, boolean powered) {
		if (!(cart.level() instanceof ServerLevel level) || workOf(cart) == null) return;
		if (powered) poweredAt.put(cart.getUUID(), level.getGameTime());
		else poweredAt.remove(cart.getUUID());
	}

	/** A player who leaves with the controls open never sends their close. */
	public static void forgetPlayer(UUID player) {
		open.remove(player);
		screenIds.remove(player);
	}

	public static void clear() {
		open.clear();
		screenIds.clear();
		lastActed.clear();
		lastForward.clear();
		poweredAt.clear();
		workedOnPower.clear();
	}

	/** Once a tick, server side. */
	public static void tick(AbstractMinecart cart) {
		if (!(cart instanceof MinecartChest chest) || !(cart.level() instanceof ServerLevel level)) return;
		Work work = workOf(chest);
		if (work == null) return;

		unchristen(chest);
		// Earlier carts were dressed with the block stood on end, its face to the sky, which
		// looked like nothing in the game; they are turned round as they are met.
		if (chest.getDisplayBlockState().hasProperty(DispenserBlock.FACING)
				&& chest.getDisplayBlockState().getValue(DispenserBlock.FACING) == Direction.UP) {
			chest.setCustomDisplayBlockState(Optional.of(dressing(work.kind())));
		}

		if (work.trigger() == Trigger.REDSTONE ? !poweredUp(level, cart) : !travelledFar(cart, work)) return;
		// On a wall or a ceiling, front, back, left and right are the cart's own: along the track
		// the way it is going, and across it as the cart sits on its face
		Frame frame = SurfaceRide.isRiding(cart) ? mountedFrame(chest) : null;
		if (SurfaceRide.isRiding(cart) && frame == null) return;
		if (work.kind() == Kind.DROPPER) {
			if (frame != null) layMounted(level, chest, work, frame);
			else lay(level, chest, work);
		} else {
			if (frame != null) throwMounted(level, chest, work, frame);
			else throwOne(level, chest, work);
		}
	}

	/** Where a cart on wall or ceiling track is, the way it is going along it, and which way its top faces. */
	private record Frame(BlockPos at, Vec3 forward, Vec3 up) {
		Vec3 toward(Side side) {
			return switch (side) {
				case FRONT -> forward;
				case BACK -> forward.reverse();
				case LEFT -> up.cross(forward);
				case RIGHT -> forward.cross(up);
			};
		}

		/** The face of the block the track lies against. */
		Direction surface() {
			return Direction.getApproximateNearest(up.reverse());
		}
	}

	/** The way each cart on wall or ceiling track was last seen going, for when it stands still. */
	private static final Map<UUID, Vec3> lastForward = new ConcurrentHashMap<>();

	private static Frame mountedFrame(AbstractMinecart cart) {
		BlockPos at = SurfaceRide.blockOf(cart);
		Vec3 tangent = SurfaceRide.tangentOf(cart);
		Vec3 up = SurfaceRide.upOf(cart);
		if (at == null || tangent == null || up == null) return null;
		double along = cart.getDeltaMovement().dot(tangent);
		Vec3 was = lastForward.get(cart.getUUID());
		int sense = Math.abs(along) > 1.0E-4 ? (along > 0 ? 1 : -1) : was != null && was.dot(tangent) < 0 ? -1 : 1;
		Vec3 forward = tangent.scale(sense);
		lastForward.put(cart.getUUID(), forward);
		return new Frame(at, forward, up);
	}

	/** The block a cart is working from: the mounted track it rides, or the floor rail under it. */
	private static BlockPos workingFrom(AbstractMinecart cart) {
		BlockPos riding = SurfaceRide.blockOf(cart);
		return riding != null ? riding : cart.getCurrentBlockPosOrRailBelow();
	}

	/** Whether the cart has come as far as its interval since it last worked, starting the count again if so. */
	private static boolean travelledFar(AbstractMinecart cart, Work work) {
		BlockPos here = workingFrom(cart);
		BlockPos from = lastActed.putIfAbsent(cart.getUUID(), here);
		if (from == null) return false;
		// Along the rails a curve is an L, and an L's length is its two legs. Up and down a wall
		// counts too; up a floor slope it does not, as it never has.
		int rise = SurfaceRide.isRiding(cart) ? Math.abs(here.getY() - from.getY()) : 0;
		int travelled = Math.abs(here.getX() - from.getX()) + Math.abs(here.getZ() - from.getZ()) + rise;
		if (travelled < work.interval()) return false;
		lastActed.put(cart.getUUID(), here);
		return true;
	}

	/**
	 * Whether the cart has just come under power, the way a dispenser fires on a pulse: once on
	 * rolling onto a powered activator rail, however long the powered run, and not again until
	 * it has stood on an unpowered rail or off the activator rails altogether. The rail reports
	 * during the cart's move, before or after this tick's look, so power seen last tick still
	 * counts.
	 */
	private static boolean poweredUp(ServerLevel level, AbstractMinecart cart) {
		Long at = poweredAt.get(cart.getUUID());
		if (at == null || level.getGameTime() - at > 1) {
			poweredAt.remove(cart.getUUID());
			workedOnPower.remove(cart.getUUID());
			return false;
		}
		return workedOnPower.add(cart.getUUID());
	}

	private static int firstFilled(MinecartChest chest) {
		for (int slot = 0; slot < chest.getContainerSize(); slot++) {
			if (!chest.getItem(slot).isEmpty()) return slot;
		}
		return -1;
	}

	/**
	 * Put down one of the first thing carried, beside the cart on the chosen side; or, with a
	 * chest, a hopper or a chest cart there, put it in, as a dropper does. A cart of its own
	 * train is not a container to fill: a rail layer behind a chest cart lays its rail.
	 */
	private static void lay(ServerLevel level, MinecartChest chest, Work work) {
		int slot = firstFilled(chest);
		if (slot < 0) {
			level.levelEvent(LevelEvent.SOUND_DISPENSER_FAIL, chest.blockPosition(), 0);
			return;
		}
		ItemStack stack = chest.getItem(slot);
		Direction heading = Headings.of(chest);
		BlockPos here = chest.getCurrentBlockPosOrRailBelow();
		Direction out = work.side().of(heading);
		Container into = containerBeside(level, chest, here.relative(out));
		if (into != null) {
			if (HopperBlockEntity.addItem(chest, into, stack.copyWithCount(1), out.getOpposite()).isEmpty()) {
				stack.shrink(1);
				chest.setChanged();
				puff(level, chest, out, LevelEvent.SOUND_DISPENSER_DISPENSE);
			} else {
				level.levelEvent(LevelEvent.SOUND_DISPENSER_FAIL, chest.blockPosition(), 0);
			}
			return;
		}
		boolean rail = stack.getItem() instanceof BlockItem item && item.getBlock() instanceof BaseRailBlock;
		BlockPos target = rail && work.side() == Side.FRONT ? pastTheTrain(level, chest, here, heading) : here.relative(out);
		if (target == null) return;

		if (stack.getItem() instanceof BlockItem block) {
			InteractionResult placed = block.place(new DirectionalPlaceContext(level, target, heading, stack, Direction.UP));
			if (placed.consumesAction()) {
				chest.setChanged();
				if (rail) straighten(level, target, heading);
			}
			return;
		}
		if (level.getBlockState(target).isAir()) {
			ItemStack one = stack.split(1);
			level.addFreshEntity(new ItemEntity(level, target.getX() + 0.5, target.getY() + 0.5, target.getZ() + 0.5, one));
			puff(level, chest, out, LevelEvent.SOUND_DISPENSER_DISPENSE);
			chest.setChanged();
		}
	}

	/**
	 * Lay from a cart on wall or ceiling track. Rail laid forward carries the wall or ceiling
	 * line on past the end of it, past the carts of this train on it, as a rail held against
	 * the end would; a block goes beside the cart on the chosen side, set against the face the
	 * track lies on, so a torch beside a wall rail hangs on the wall. What cannot go there is not
	 * laid at all, and the cart clicks empty: a rail to any side but the front, a torch beside a
	 * ceiling rail, which has no ceiling form, and rail forward where the line comes down onto
	 * the floor, which is laid by the floor's own rules once the cart is there.
	 */
	private static void layMounted(ServerLevel level, MinecartChest chest, Work work, Frame frame) {
		int slot = firstFilled(chest);
		if (slot < 0) {
			level.levelEvent(LevelEvent.SOUND_DISPENSER_FAIL, chest.blockPosition(), 0);
			return;
		}
		ItemStack stack = chest.getItem(slot);
		Direction out = Direction.getApproximateNearest(frame.toward(work.side()));
		BlockPos target = frame.at().relative(out);
		Container into = containerBeside(level, chest, target);
		if (into != null) {
			if (HopperBlockEntity.addItem(chest, into, stack.copyWithCount(1), out.getOpposite()).isEmpty()) {
				stack.shrink(1);
				chest.setChanged();
				puff(level, chest, out, LevelEvent.SOUND_DISPENSER_DISPENSE);
			} else {
				level.levelEvent(LevelEvent.SOUND_DISPENSER_FAIL, chest.blockPosition(), 0);
			}
			return;
		}
		if (stack.getItem() instanceof BlockItem item && item.getBlock() instanceof BaseRailBlock) {
			Boolean laid = work.side() == Side.FRONT ? extendMounted(level, chest, frame, item.getBlock()) : Boolean.FALSE;
			if (laid == null) return;
			if (!laid) {
				level.levelEvent(LevelEvent.SOUND_DISPENSER_FAIL, chest.blockPosition(), 0);
				return;
			}
			stack.shrink(1);
			chest.setChanged();
			return;
		}
		if (!level.hasChunkAt(target)) return;
		if (stack.getItem() instanceof BlockItem block) {
			InteractionResult placed = block.place(new AgainstFace(level, target, frame.surface(), stack));
			if (placed.consumesAction()) chest.setChanged();
			else level.levelEvent(LevelEvent.SOUND_DISPENSER_FAIL, chest.blockPosition(), 0);
			return;
		}
		if (level.getBlockState(target).isAir()) {
			ItemStack one = stack.split(1);
			level.addFreshEntity(new ItemEntity(level, target.getX() + 0.5, target.getY() + 0.5, target.getZ() + 0.5, one));
			puff(level, chest, out, LevelEvent.SOUND_DISPENSER_DISPENSE);
			chest.setChanged();
		}
	}

	/**
	 * The end of the wall or ceiling line ahead of the cart, past the carts of its own train,
	 * built on by one block of {@code rail}'s track: whether it was, or null where there was
	 * nothing to lay. Track that goes on ahead with nobody of this train on it is somebody's
	 * line, driven rather than built on.
	 */
	private static Boolean extendMounted(ServerLevel level, MinecartChest chest, Frame frame, Block rail) {
		java.util.Set<BlockPos> train = new java.util.HashSet<>();
		for (AbstractMinecart cart : trainOf(level, chest)) {
			if (cart != chest) train.add(workingFrom(cart));
		}
		BlockPos at = frame.at();
		justfatlard.minecart_mania.rail.TrackPath.End end = null;
		double best = -2;
		for (var candidate : justfatlard.minecart_mania.rail.MountedRails.ends(level.getBlockState(at), at)) {
			double ahead = candidate.out().dot(frame.forward());
			if (ahead > best) {
				best = ahead;
				end = candidate;
			}
		}
		if (end == null) return false;
		for (int step = 0; step < TRAIN_REACH; step++) {
			BlockPos next = justfatlard.minecart_mania.rail.MountedRails.joinedAt(level, at, end);
			if (next == null) break;
			if (!train.contains(next)) return null;
			justfatlard.minecart_mania.rail.TrackPath.End came = end;
			justfatlard.minecart_mania.rail.TrackPath.End onward = null;
			for (var theirs : justfatlard.minecart_mania.rail.MountedRails.ends(level.getBlockState(next), next)) {
				if (!theirs.meets(came)) onward = theirs;
			}
			if (onward == null) return false;
			at = next;
			end = onward;
		}
		if (justfatlard.minecart_mania.rail.MountedRails.joinedAt(level, at, end) != null) return null;
		if (!justfatlard.minecart_mania.rail.MountedRails.isMounted(level.getBlockState(at))) return false;
		return justfatlard.minecart_mania.rail.MountedRails.extend(level, at, end, rail) != null;
	}

	/**
	 * Placing as if against one face only: a torch put beside a wall rail goes on the wall, and
	 * one beside a ceiling rail, which no torch can hang from, is not put anywhere else instead.
	 */
	private static final class AgainstFace extends DirectionalPlaceContext {
		private final Direction face;

		AgainstFace(Level level, BlockPos pos, Direction face, ItemStack stack) {
			super(level, pos, face, stack, face.getOpposite());
			this.face = face;
		}

		@Override
		public Direction getNearestLookingDirection() {
			return face;
		}

		@Override
		public Direction[] getNearestLookingDirections() {
			return new Direction[] {face};
		}
	}

	/** The container a dropper there would drop into, unless it is a cart of this one's own train. */
	private static Container containerBeside(ServerLevel level, MinecartChest chest, BlockPos pos) {
		Container found = HopperBlockEntity.getContainerAt(level, pos);
		if (found instanceof AbstractMinecart cart && trainOf(level, chest).contains(cart)) return null;
		return found;
	}

	/**
	 * The next rail spot for a layer anywhere in its train, not only at the front of it.
	 *
	 * <p>A rail layer builds where the rail ahead runs out, and in a train the rail ahead of it
	 * is under the carts in front: a torch cart leading a rail cart reached the end of the line,
	 * the rail cart behind saw rail ahead of it all the way, and the train ran off the end of its
	 * track and stopped. So the rail under the layer's own train is looked past, as far as
	 * {@link #TRAIN_REACH}, to where it ends. Rail with nobody of this train on it is somebody's
	 * line, and is still driven rather than built on.
	 */
	private static BlockPos pastTheTrain(ServerLevel level, MinecartChest chest, BlockPos here, Direction heading) {
		java.util.Set<BlockPos> train = new java.util.HashSet<>();
		for (AbstractMinecart cart : trainOf(level, chest)) {
			if (cart != chest) train.add(cart.getCurrentBlockPosOrRailBelow());
		}

		BlockPos at = here;
		for (int step = 0; step < TRAIN_REACH; step++) {
			BlockPos ahead = at.relative(heading);
			BlockPos rail = isRail(level, ahead) ? ahead
				: isRail(level, ahead.above()) ? ahead.above()
				: isRail(level, ahead.below()) ? ahead.below()
				: null;
			if (rail == null || !train.contains(rail)) break;
			at = rail;
		}
		return nextRailSpot(level, at, heading);
	}

	/** This cart and every cart chained to it, link by link, whichever end. */
	private static List<AbstractMinecart> trainOf(ServerLevel level, AbstractMinecart cart) {
		List<AbstractMinecart> train = new ArrayList<>();
		java.util.Set<UUID> seen = new java.util.HashSet<>();
		java.util.ArrayDeque<AbstractMinecart> pending = new java.util.ArrayDeque<>();
		seen.add(cart.getUUID());
		pending.add(cart);
		while (!pending.isEmpty()) {
			AbstractMinecart at = pending.poll();
			train.add(at);
			for (UUID other : ChainLinks.linksOf(at)) {
				if (seen.add(other) && level.getEntity(other) instanceof AbstractMinecart next) pending.add(next);
			}
		}
		return train;
	}

	/**
	 * Whether a shot from a dispenser cart, or the cloud or blast it leaves, passes this entity
	 * by: a cart of the train it was fired from, or anyone riding one.
	 */
	public static boolean sparedBy(Entity shot, Entity target) {
		return shot != null && shot.entityTags().contains(TAG_TRAIN + target.getRootVehicle().getUUID());
	}

	/** Those caught in a splash, a cloud or a blast, less the train its shot was fired from. */
	public static <T extends Entity> List<T> spareTrain(Entity shot, List<T> caught) {
		if (shot == null || shot.entityTags().stream().noneMatch(tag -> tag.startsWith(TAG_TRAIN))) return caught;
		List<T> kept = new ArrayList<>(caught);
		kept.removeIf(target -> sparedBy(shot, target));
		return kept;
	}

	/** A cloud a shot leaves behind spares the same train the shot did. */
	public static void handTrainOn(Entity shot, Entity left) {
		for (String tag : shot.entityTags()) {
			if (tag.startsWith(TAG_TRAIN)) left.addTag(tag);
		}
	}

	/**
	 * Where the next rail goes when the track builds itself ahead.
	 *
	 * <p>A line once begun is kept, ground or none: a rail here stands on nothing, and a level
	 * run carries on over a drop as a span, a falling run carries on falling. Rising is the one
	 * that listens to the ground, because a climb has a top: it goes on up while there is a
	 * block ahead to climb, and the tick there is not, the track levels off onto the plateau it
	 * has reached rather than climbing on into the air. On the flat, a wall ahead with room over
	 * it starts a climb.
	 *
	 * <p>Null where there is nothing to lay: track that already goes on ahead, level, up or
	 * down, is driven, not built over, and a curve underfoot is followed round rather than
	 * run straight off. A rail laid over an existing line landed floating on top of it, or
	 * beside a curve that re-shaped itself to meet it, and the train left its own track.
	 */
	private static BlockPos nextRailSpot(ServerLevel level, BlockPos here, Direction heading) {
		BlockPos ahead = here.relative(heading);
		RailShape underfoot = Headings.railShape(level.getBlockState(here));
		if (underfoot != null && Headings.axisOf(underfoot) == null) return null;
		if (isRail(level, ahead) || isRail(level, ahead.above()) || isRail(level, ahead.below())) return null;
		Direction rise = Headings.riseOf(underfoot);
		if (rise == heading) {
			BlockPos up = ahead.above();
			if (!free(level, ahead) && free(level, up) && free(level, up.above())) return up;
			return free(level, ahead) ? ahead : up;
		}
		if (rise != null) {
			BlockPos down = ahead.below();
			return free(level, down) ? down : ahead;
		}
		if (free(level, ahead)) return ahead;
		if (free(level, ahead.above()) && free(level, ahead.above(2))) return ahead.above();
		return ahead;
	}

	private static boolean isRail(ServerLevel level, BlockPos pos) {
		return level.getBlockState(pos).getBlock() instanceof BaseRailBlock;
	}

	private static boolean free(ServerLevel level, BlockPos pos) {
		BlockState state = level.getBlockState(pos);
		return state.isAir() || state.canBeReplaced();
	}

	/**
	 * A laid rail runs on, in front of the cart.
	 *
	 * <p>A rail joins whatever rail it lands beside, and beside a track already laid that is a
	 * curve: the next rail hooked into the neighbouring line and the train turned off its own
	 * track sideways. The one behind is the only rail the new one should answer to, so a curve
	 * is put back straight along the way the cart is going.
	 */
	private static void straighten(ServerLevel level, BlockPos pos, Direction heading) {
		BlockState state = level.getBlockState(pos);
		if (!(state.getBlock() instanceof BaseRailBlock rail)) return;
		RailShape shape = state.getValue(rail.getShapeProperty());
		if (shape.isSlope() || Headings.axisOf(shape) == heading.getAxis()) return;
		RailShape straight = heading.getAxis() == Direction.Axis.X ? RailShape.EAST_WEST : RailShape.NORTH_SOUTH;
		level.setBlock(pos, state.setValue(rail.getShapeProperty(), straight), Block.UPDATE_ALL);
	}

	/**
	 * Throw one of the first thing carried. TNT is lobbed, lit, and marked so its burst spares
	 * the floor and the crew; arrows, snowballs, potions, fire charges and the rest fly as a
	 * dispenser fires them, with the cart's motion added. Whatever else a dispenser knows what
	 * to do with - bone meal, buckets, shears, flint and steel, armour, spawn eggs - it does,
	 * standing where the cart stands and facing the chosen side; anything else is tossed.
	 */
	private static void throwOne(ServerLevel level, MinecartChest chest, Work work) {
		int slot = firstFilled(chest);
		if (slot < 0) {
			level.levelEvent(LevelEvent.SOUND_DISPENSER_FAIL, chest.blockPosition(), 0);
			return;
		}
		Direction out = work.side().of(Headings.of(chest));
		Vec3 dir = Vec3.atLowerCornerOf(out.getUnitVec3i());
		throwFrom(level, chest, slot, dir, new Vec3(0, 1, 0), chest.position().add(dir.scale(0.8)).add(0, 1.0, 0),
			chest.getCurrentBlockPosOrRailBelow(), Direction.DOWN);
	}

	/**
	 * Throw one from a cart on wall or ceiling track: out along the track or across it as the
	 * cart sits, and up off the face it rides, which on a ceiling is down. Lobbed TNT spares the
	 * face the track lies on, the way it spares the floor.
	 */
	private static void throwMounted(ServerLevel level, MinecartChest chest, Work work, Frame frame) {
		int slot = firstFilled(chest);
		if (slot < 0) {
			level.levelEvent(LevelEvent.SOUND_DISPENSER_FAIL, chest.blockPosition(), 0);
			return;
		}
		Vec3 dir = frame.toward(work.side()).normalize();
		Vec3 middle = chest.position().add(0, 0.35, 0);
		throwFrom(level, chest, slot, dir, frame.up(), middle.add(frame.up().scale(0.65)).add(dir.scale(0.8)), frame.at(), frame.surface());
	}

	/**
	 * The throw itself, out along {@code dir} from {@code from}, lifted along {@code up}. The
	 * charge spares everything from the rail at {@code rail} toward {@code spare}: on the floor
	 * that is the rail's level and below.
	 */
	private static void throwFrom(ServerLevel level, MinecartChest chest, int slot, Vec3 dir, Vec3 up, Vec3 from, BlockPos rail, Direction spare) {
		ItemStack stack = chest.getItem(slot);
		Direction out = Direction.getApproximateNearest(dir);
		if (!stack.is(Items.TNT) && !(stack.getItem() instanceof ProjectileItem)) {
			List<DispenseBehavior> behaviors = ((DispenseMethodAccess) Blocks.DISPENSER).minecartMania$dispenseMethods(level, stack);
			if (doesWork(behaviors)) {
				dispenseAsBlock(level, chest, slot, out, behaviors, rail);
				return;
			}
		}
		// The cart's own motion rides along: a throw from a moving cart lands where a moving
		// cart is going, not where it was
		Vec3 velocity = chest.getDeltaMovement().add(dir.scale(0.55)).add(up.scale(0.45));

		if (stack.is(Items.TNT)) {
			PrimedTnt tnt = new PrimedTnt(level, from.x, from.y, from.z, null);
			tnt.setFuse(LOB_FUSE);
			tnt.setDeltaMovement(velocity);
			tnt.addTag(TAG_LOBBED);
			tnt.addTag(TAG_SPARE + spare.getSerializedName() + "," + rail.get(spare.getAxis()));
			level.addFreshEntity(tnt);
			level.playSound(null, tnt.getX(), tnt.getY(), tnt.getZ(), SoundEvents.TNT_PRIMED, SoundSource.BLOCKS, 1.0F, 1.0F);
			puff(level, chest, out, LevelEvent.SOUND_DISPENSER_DISPENSE);
		} else if (stack.getItem() instanceof ProjectileItem projectile) {
			ShootProjectileDispenseBehavior config = shootingOf(((DispenseMethodAccess) Blocks.DISPENSER).minecartMania$dispenseMethods(level, stack));
			Vec3 motion = chest.getDeltaMovement();
			Projectile.spawnProjectile(projectile.asProjectile(level, from, stack, out), level, stack, shot -> {
				projectile.shoot(shot, out.getStepX(), out.getStepY(), out.getStepZ(), config.power(), config.uncertainty());
				shot.setDeltaMovement(shot.getDeltaMovement().add(motion));
				// The train as it stood when the shot left: a cart chained on mid-flight is not
				// the crew this shot was fired past
				for (AbstractMinecart cart : trainOf(level, chest)) shot.addTag(TAG_TRAIN + cart.getUUID());
			});
			ShootProjectileDispenseBehavior.DispenseSound sound = config.sound().orElse(LAUNCH_SOUND);
			Vec3 mouth = Vec3.atCenterOf(chest.blockPosition()).relative(out, 0.5);
			level.playSound(null, mouth.x, mouth.y, mouth.z, sound.sound(), SoundSource.BLOCKS,
				sound.volume().sample(level.getRandom()), sound.pitch().sample(level.getRandom()));
			level.levelEvent(LevelEvent.PARTICLES_SHOOT_SMOKE, chest.blockPosition(), out.get3DDataValue());
		} else {
			ItemEntity thrown = new ItemEntity(level, from.x, from.y, from.z, stack.copyWithCount(1));
			thrown.setDeltaMovement(velocity);
			level.addFreshEntity(thrown);
			puff(level, chest, out, LevelEvent.SOUND_DISPENSER_DISPENSE);
		}
		stack.shrink(1);
		chest.setChanged();
	}

	/** A dispenser's own launch sound, for a projectile whose dispense behaviour names none. */
	private static final ShootProjectileDispenseBehavior.DispenseSound LAUNCH_SOUND =
		new ShootProjectileDispenseBehavior.DispenseSound(SoundEvents.DISPENSER_LAUNCH, 1.0F, 1.2F);

	/**
	 * Whether a dispenser does real work with an item (a bucket, bone meal, shears) rather than
	 * only spitting it out: anything in its behaviours beyond the plain drop counts.
	 */
	private static boolean doesWork(List<DispenseBehavior> behaviors) {
		for (DispenseBehavior behavior : behaviors) {
			if (!(behavior instanceof DropItemDispenseBehavior) && !(behavior instanceof EquipSulfurCubeDispenseBehavior)) return true;
		}
		return false;
	}

	/** How a dispenser shoots a projectile item: its first shooting behaviour, or the plain one. */
	private static ShootProjectileDispenseBehavior shootingOf(List<DispenseBehavior> behaviors) {
		for (DispenseBehavior behavior : behaviors) {
			if (behavior instanceof ShootProjectileDispenseBehavior shoot) return shoot;
		}
		return ShootProjectileDispenseBehavior.DEFAULT;
	}

	/** The click and puff of smoke a dispenser gives as it works, out of the side it works to. */
	private static void puff(ServerLevel level, MinecartChest chest, Direction out, int sound) {
		BlockPos at = chest.blockPosition();
		level.levelEvent(sound, at, 0);
		level.levelEvent(LevelEvent.PARTICLES_SHOOT_SMOKE, at, out.get3DDataValue());
	}

	/**
	 * A dispenser's own work done from the cart: a dispenser block that is not there, standing on
	 * the cart's rail and facing out. What the work hands back - the empty bucket, the bottle -
	 * lands in a dispenser's slots, and from there goes back into the cart.
	 */
	private static void dispenseAsBlock(ServerLevel level, MinecartChest chest, int slot, Direction out, List<DispenseBehavior> behaviors, BlockPos at) {
		BlockState facing = Blocks.DISPENSER.defaultBlockState().setValue(DispenserBlock.FACING, out);
		DispenserBlockEntity slots = new DispenserBlockEntity(at, facing);
		chest.setItem(slot, DispenseBehavior.dispense(behaviors, new BlockSource(level, at, facing, slots), chest.getItem(slot)));
		for (int i = 0; i < slots.getContainerSize(); i++) {
			ItemStack back = HopperBlockEntity.addItem(null, chest, slots.removeItemNoUpdate(i), null);
			if (!back.isEmpty()) level.addFreshEntity(new ItemEntity(level, chest.getX(), chest.getY() + 0.5, chest.getZ(), back));
		}
		chest.setChanged();
	}

	/** The item that puts a working cart on a rail: a chest cart dressed and noted. */
	public static final class WorkingCartItem extends Item {
		private final Kind kind;

		WorkingCartItem(Kind kind, String name) {
			super(new Item.Properties().stacksTo(1)
				.setId(net.minecraft.resources.ResourceKey.create(net.minecraft.core.registries.Registries.ITEM, Main.id(name))));
			this.kind = kind;
		}

		@Override
		public InteractionResult useOn(UseOnContext context) {
			Level level = context.getLevel();
			BlockPos pos = context.getClickedPos();
			BlockState track = level.getBlockState(pos);
			if (!justfatlard.minecart_mania.rail.MountedRails.isTrack(track)) return InteractionResult.FAIL;
			ItemStack stack = context.getItemInHand();
			if (!(level instanceof ServerLevel server)) return InteractionResult.SUCCESS;

			Vec3 at = justfatlard.minecart_mania.rail.MountedRails.isMounted(track)
				? SurfaceRide.restingSpot(track, pos)
				: new Vec3(pos.getX() + 0.5, pos.getY() + 0.0625, pos.getZ() + 0.5);
			// AbstractMinecart.createMinecart reads the cart's type off the stack, which this item
			// does not carry: its steps, for a chest cart
			MinecartChest cart = EntityTypes.CHEST_MINECART.create(server, EntitySpawnReason.SPAWN_ITEM_USE);
			if (cart == null) return InteractionResult.FAIL;
			cart.setInitialPos(at.x, at.y, at.z);
			EntityType.<MinecartChest>createDefaultStackConfig(server, stack, context.getPlayer()).apply(cart);
			if (cart.getBehavior() instanceof NewMinecartBehavior rails) {
				BlockPos railPos = cart.getCurrentBlockPosOrRailBelow();
				rails.adjustToRails(railPos, server.getBlockState(railPos), true);
			}
			cart.setAttached(WORK, new Work(kind, Side.FRONT, kind == Kind.DROPPER ? 1 : 4, Trigger.DISTANCE));
			cart.setCustomDisplayBlockState(Optional.of(dressing(kind)));
			cart.setDisplayOffset(8);
			server.addFreshEntity(cart);
			stack.shrink(1);
			return InteractionResult.SUCCESS;
		}
	}
}
