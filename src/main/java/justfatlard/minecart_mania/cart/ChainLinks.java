package justfatlard.minecart_mania.cart;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import justfatlard.minecart_mania.Main;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.event.player.UseEntityCallback;
import net.minecraft.core.UUIDUtil;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.MinecraftServer;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.vehicle.minecart.AbstractMinecart;
import net.minecraft.world.entity.vehicle.minecart.MinecartFurnace;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.Vec3;

/**
 * Carts joined by chains, so one pulls or pushes the next.
 *
 * <p>Chain in hand: click one cart, then another, and they are linked. The chain is spent and
 * the carts snap to a little over a cart's length apart. From then on a tick's worth of
 * physics keeps them there: stretched past rest they pull together, pushed inside it they
 * push apart, and their speeds are blended so a train moves as one thing. A cart takes a chain
 * at either end and no more, so a line of them is a train and a fork is not. Sneak and click a
 * cart with a chain and it comes free of everything it was chained to, the chains dropping at
 * your feet; a plain click with a chain used to do that, and a plain click is what you were
 * doing to add the next cart.
 *
 * <p>The links are stored on both carts and survive a restart. A partner whose chunk is not
 * loaded is simply not pulled on that tick.
 */
public final class ChainLinks {
	private ChainLinks() {}

	/** The one partner a cart used to have, read once and carried over. */
	private static final AttachmentType<UUID> PARTNER = AttachmentRegistry.createPersistent(
		Identifier.fromNamespaceAndPath(Main.MOD_ID, "chain_partner"), UUIDUtil.CODEC);
	private static final AttachmentType<List<UUID>> LINKS = AttachmentRegistry.createPersistent(
		Identifier.fromNamespaceAndPath(Main.MOD_ID, "chain_links"), UUIDUtil.CODEC.listOf());
	/** An end at each end. */
	private static final int LINKS_MOST = 2;

	/** The cart a player clicked first, waiting for the second. */
	private static final Map<UUID, UUID> pending = new ConcurrentHashMap<>();

	/**
	 * Centre to centre, in blocks. A cart is a block long, near enough, so anything under one
	 * has the pair inside each other; the chain lets them ride between SLACK and REST, a
	 * quarter block of air at the closest, and pushes them apart from any nearer. They used to
	 * be allowed to close right up to a cart's length, and a train braking or bunching at a
	 * curve had them a good way through each other before the push took hold.
	 */
	static final double REST = 1.45;
	static final double STRETCHED = REST + 0.35;
	/**
	 * How far off REST the pair may ride before the link takes hold: a chain's few links of
	 * play, not a spring's. Past it the gap is closed hard, half of what is left every tick.
	 */
	private static final double GIVE = 0.02;
	private static final double RESTORE = 0.8;
	/** The most closing speed the link puts on a pair in one tick, so a chain hauls and does not fling. */
	private static final double FIX_MOST = 0.35;
	/**
	 * A cart with a chain held to it and nothing yet on the other end is on a leash: it comes
	 * along after the hand holding the chain, slowly, once the chain is out to its length. The
	 * pull is gentle and the pace a walk, so a cart can be led round a yard and not flung.
	 */
	private static final double LEASH_LENGTH = 2.5;
	private static final double LEASH_PULL = 0.015;
	private static final double LEASH_PACE = 0.1;
	private static final double LEASH_SLIPS = 32.0;
	/** How fast the second cart may close on the first when the chain is first put on. */
	private static final double SNAP_MOST = 0.12;
	private static final double REACH = 16.0;

	public static void register() {
		UseEntityCallback.EVENT.register(ChainLinks::onUse);
		ServerTickEvents.END_SERVER_TICK.register(ChainLinks::tickLeashes);
		ServerTickEvents.START_SERVER_TICK.register(server -> trainsThisTick.clear());
		ServerTickEvents.START_LEVEL_TICK.register(ChainLinks::pullTrains);
		ServerEntityEvents.ENTITY_UNLOAD.register((entity, level) -> {
			if (entity instanceof AbstractMinecart cart) ChainVisual.forget(cart.getUUID());
		});
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> {
			pending.clear();
			chained.clear();
			trainsThisTick.clear();
			ChainVisual.clear();
		});
	}

	private static boolean isChain(ItemStack stack) {
		return stack.is(Items.IRON_CHAIN) || Items.COPPER_CHAIN.asList().contains(stack.getItem());
	}

	/** Every cart on a leash: led after its holder while the chain is in hand and in reach. */
	private static void tickLeashes(MinecraftServer server) {
		for (Map.Entry<UUID, UUID> held : List.copyOf(pending.entrySet())) {
			UUID cartId = held.getValue();
			ServerPlayer player = server.getPlayerList().getPlayer(held.getKey());
			AbstractMinecart cart = player != null && player.level() instanceof ServerLevel level
				&& level.getEntity(cartId) instanceof AbstractMinecart found && found.isAlive() ? found : null;
			if (cart == null || player.distanceTo(cart) > LEASH_SLIPS) {
				pending.remove(held.getKey());
				ChainVisual.removeLeash(cartId);
				if (player != null && cart != null) player.sendOverlayMessage(Component.literal("The chain slipped from the cart"));
				continue;
			}
			if (!isChain(player.getMainHandItem()) && !isChain(player.getOffhandItem())) {
				ChainVisual.hideLeash(cartId);
				continue;
			}
			double d = player.distanceTo(cart);
			if (d > LEASH_LENGTH) {
				Vec3 toward = player.position().subtract(cart.position());
				toward = new Vec3(toward.x, 0.0, toward.z);
				if (toward.lengthSqr() > 1.0E-4) {
					Vec3 next = cart.getDeltaMovement().add(toward.normalize().scale(LEASH_PULL));
					double pace = next.horizontalDistance();
					if (pace > LEASH_PACE) next = new Vec3(next.x * LEASH_PACE / pace, next.y, next.z * LEASH_PACE / pace);
					cart.setDeltaMovement(next);
				}
			}
			ChainVisual.leash(cart, player, d);
		}
	}

	/** Every cart this one is chained to, at most one at each end. */
	public static List<UUID> linksOf(AbstractMinecart cart) {
		List<UUID> links = cart.getAttached(LINKS);
		if (links != null) return links;
		UUID old = cart.getAttached(PARTNER);
		if (old == null) return List.of();
		cart.removeAttached(PARTNER);
		cart.setAttached(LINKS, List.of(old));
		trainsThisTick.clear();
		return List.of(old);
	}

	public static boolean linked(AbstractMinecart cart, AbstractMinecart other) {
		return linksOf(cart).contains(other.getUUID());
	}

	private static void addLink(AbstractMinecart cart, UUID other) {
		List<UUID> links = new ArrayList<>(linksOf(cart));
		if (!links.contains(other)) links.add(other);
		cart.setAttached(LINKS, List.copyOf(links));
		trainsThisTick.clear();
	}

	private static void dropLink(AbstractMinecart cart, UUID other) {
		List<UUID> links = new ArrayList<>(linksOf(cart));
		links.remove(other);
		if (links.isEmpty()) cart.removeAttached(LINKS);
		else cart.setAttached(LINKS, List.copyOf(links));
		trainsThisTick.clear();
	}

	private static InteractionResult onUse(Player player, Level level, InteractionHand hand, Entity target, EntityHitResult hit) {
		if (hand != InteractionHand.MAIN_HAND || !(target instanceof AbstractMinecart cart)) return InteractionResult.PASS;
		ItemStack held = player.getMainHandItem();
		if (!isChain(held)) return InteractionResult.PASS;
		if (!(level instanceof ServerLevel server)) return InteractionResult.SUCCESS;

		if (player.isShiftKeyDown()) {
			if (linksOf(cart).isEmpty()) return InteractionResult.PASS;
			unlink(server, cart, true);
			player.sendOverlayMessage(Component.literal("Cart unchained"));
			return InteractionResult.SUCCESS;
		}
		if (linksOf(cart).size() >= LINKS_MOST) {
			player.sendOverlayMessage(Component.literal("This cart is chained at both ends"));
			return InteractionResult.SUCCESS;
		}

		UUID first = pending.get(player.getUUID());
		Entity other = first == null ? null : server.getEntity(first);
		if (!(other instanceof AbstractMinecart head) || head == cart || !head.isAlive()
				|| linksOf(head).size() >= LINKS_MOST || linked(head, cart) || head.distanceTo(cart) > REACH) {
			if (first != null && !first.equals(cart.getUUID())) ChainVisual.removeLeash(first);
			pending.put(player.getUUID(), cart.getUUID());
			player.sendOverlayMessage(Component.translatableWithFallback("minecart-mania-justfatlard.chain.held",
				"Chain held to this cart - click the next, or lead it"));
			return InteractionResult.SUCCESS;
		}

		pending.remove(player.getUUID());
		ChainVisual.removeLeash(first);
		addLink(head, cart.getUUID());
		addLink(cart, head.getUUID());
		if (!player.isCreative()) held.shrink(1);
		snap(head, cart);
		server.playSound(null, cart.blockPosition(), SoundEvents.CHAIN.placeSound().orElseThrow().value(), SoundSource.NEUTRAL, 1.0F, 0.9F);
		player.sendOverlayMessage(Component.literal("Carts chained"));
		return InteractionResult.SUCCESS;
	}

	/** The second cart takes the first's speed and closes to rest, so the pair starts as a train. */
	private static void snap(AbstractMinecart head, AbstractMinecart tail) {
		tail.setDeltaMovement(head.getDeltaMovement());
		Vec3 gap = tail.position().subtract(head.position());
		double d = gap.length();
		if (d > REST && d < REACH) {
			double closing = Math.min(SNAP_MOST, (d - REST) * 0.5);
			tail.setDeltaMovement(tail.getDeltaMovement().subtract(gap.normalize().scale(closing)));
		}
	}

	/** This cart free of every chain on it, one chain dropped for each if asked. */
	public static void unlink(ServerLevel level, AbstractMinecart cart, boolean dropChain) {
		for (UUID other : List.copyOf(linksOf(cart))) {
			unlinkOne(level, cart, other, dropChain);
		}
	}

	/** One chain off this cart. */
	private static void unlinkOne(ServerLevel level, AbstractMinecart cart, UUID otherId, boolean dropChain) {
		dropLink(cart, otherId);
		ChainVisual.remove(cart.getUUID(), otherId);
		if (level.getEntity(otherId) instanceof AbstractMinecart other) dropLink(other, cart.getUUID());
		if (dropChain) {
			level.addFreshEntity(new ItemEntity(level, cart.getX(), cart.getY() + 0.5, cart.getZ(), new ItemStack(Items.IRON_CHAIN)));
		}
	}

	/** A chained cart is being destroyed: the pair parts and the chain drops where it was. */
	/** Part these two, and this pair only. */
	public static void unlinkPair(ServerLevel level, AbstractMinecart cart, UUID other, boolean dropChain) {
		if (linksOf(cart).contains(other)) unlinkOne(level, cart, other, dropChain);
	}

	public static void broken(ServerLevel level, AbstractMinecart cart) {
		if (!linksOf(cart).isEmpty()) unlink(level, cart, true);
	}

	/**
	 * The way a cart runs on its track, turned to lean toward {@code dir}, which runs from one
	 * end of the chain to the other: what the chain moves it along. Pulled straight along the
	 * chain instead, where the chain cuts a corner, from the floor up a wall, part of every pull
	 * points off the track and the track throws it away; a long train, a link always on the
	 * corner, lost speed every tick of the climb until it stalled. A cart with no way to tell,
	 * standing still on a floor rail or off the track, is moved along the chain, and so is one
	 * whose track runs almost across it.
	 */
	private static Vec3 alongTrack(AbstractMinecart cart, Vec3 dir) {
		Vec3 track = SurfaceRide.tangentOf(cart);
		if (track == null) {
			Vec3 moving = cart.getDeltaMovement();
			// Off its rails the chain drags a cart along, never up: pulled along the line to a cart
			// lower down a slope behind it, the train's speed came out forward and up, and a cart
			// just off the top of a climb onto a ledge rose a block and a half into the air
			if (!cart.isOnRails()) {
				Vec3 level = dir.horizontal();
				return level.lengthSqr() < 1.0E-8 ? Vec3.ZERO : level.normalize();
			}
			if (moving.lengthSqr() < 1.0E-6) return dir;
			track = moving.normalize();
		}
		double lean = track.dot(dir);
		if (Math.abs(lean) < 0.2) return dir;
		return lean > 0 ? track : track.reverse();
	}

	/**
	 * Once a tick per cart, server side, before it moves: a partner gone for good parts from
	 * it, and a cart still chained is put down to be pulled at the start of the next tick.
	 */
	public static void tick(AbstractMinecart cart) {
		if (!(cart.level() instanceof ServerLevel level)) return;
		for (UUID partnerId : List.copyOf(linksOf(cart))) {
			if (!(level.getEntity(partnerId) instanceof AbstractMinecart partner)) {
				// Not here: unloaded, and kept for when it comes back. A partner that was
				// destroyed parted from this cart itself on its way out, so it never shows up here.
				ChainVisual.remove(cart.getUUID(), partnerId);
				continue;
			}
			if (!partner.isAlive() || partner.distanceTo(cart) > REACH * 2) unlinkOne(level, cart, partnerId, true);
		}
		if (!linksOf(cart).isEmpty()) chained.computeIfAbsent(level, l -> ConcurrentHashMap.newKeySet()).add(cart.getUUID());
	}

	/** Carts with a chain on them, by world: the trains to pull at the start of each tick. */
	private static final Map<ServerLevel, Set<UUID>> chained = new ConcurrentHashMap<>();
	/** No train is longer than this; a longer walk is a fault, not a train. */
	private static final int TRAIN_MOST = 256;

	/**
	 * Every train in the world, pulled as one thing, before any cart in it moves this tick. It
	 * used to be worked a link at a time inside each cart's own tick, with some carts of the
	 * train already moved that tick and some not, and each link knowing nothing of the next: a
	 * long train took a link a tick to pass a pull down its length and surged like a spring.
	 */
	private static void pullTrains(ServerLevel level) {
		Set<UUID> carts = chained.get(level);
		if (carts == null) return;
		Set<UUID> done = new HashSet<>();
		for (UUID id : List.copyOf(carts)) {
			if (done.contains(id)) continue;
			if (!(level.getEntity(id) instanceof AbstractMinecart cart) || !cart.isAlive() || linksOf(cart).isEmpty()) {
				carts.remove(id);
				continue;
			}
			List<AbstractMinecart> train = train(level, cart);
			for (AbstractMinecart member : train) done.add(member.getUUID());
			boolean ring = train.size() > 2 && linked(train.getFirst(), train.getLast());
			if (!pullInFlight(level, train, ring)) pull(train, ring);
		}
	}

	/** The carts chained to this one that are here, alive. */
	private static List<AbstractMinecart> partners(ServerLevel level, AbstractMinecart cart) {
		List<AbstractMinecart> out = new ArrayList<>(2);
		for (UUID id : linksOf(cart)) {
			if (level.getEntity(id) instanceof AbstractMinecart partner && partner.isAlive()) out.add(partner);
		}
		return out;
	}

	/** The train this cart is in, in order from one end to the other: every cart chained to it here, and the cart itself. */
	public static List<AbstractMinecart> trainOf(ServerLevel level, AbstractMinecart cart) {
		return train(level, cart);
	}

	/** The train this cart is in, in order from one end to the other; round a ring, from anywhere. */
	private static List<AbstractMinecart> train(ServerLevel level, AbstractMinecart start) {
		AbstractMinecart end = start;
		AbstractMinecart before = null;
		for (int i = 0; i < TRAIN_MOST; i++) {
			AbstractMinecart next = null;
			for (AbstractMinecart partner : partners(level, end)) if (partner != before) next = partner;
			if (next == null || next == start) break;
			before = end;
			end = next;
		}
		List<AbstractMinecart> out = new ArrayList<>();
		Set<UUID> seen = new HashSet<>();
		AbstractMinecart at = end;
		while (at != null && seen.add(at.getUUID()) && out.size() < TRAIN_MOST) {
			out.add(at);
			AbstractMinecart next = null;
			for (AbstractMinecart partner : partners(level, at)) if (!seen.contains(partner.getUUID())) next = partner;
			at = next;
		}
		return out;
	}

	/**
	 * A rod, not a spring. The whole train runs at one speed along its track, the mean of its
	 * carts' own, and whatever a link is off its length is closed on top of that. A spring with a
	 * soft pull and a wide dead band had a pair surging back and forth on every start and stop.
	 */
	private static void pull(List<AbstractMinecart> train, boolean ring) {
		int n = train.size();
		if (n < 2) return;
		Vec3[] ways = new Vec3[n];
		double sum = 0;
		for (int i = 0; i < n; i++) {
			AbstractMinecart cart = train.get(i);
			AbstractMinecart toward = i + 1 < n ? train.get(i + 1) : ring ? train.getFirst() : null;
			Vec3 chord = toward != null ? toward.position().subtract(cart.position()) : cart.position().subtract(train.get(i - 1).position());
			ways[i] = alongTrack(cart, chord.lengthSqr() > 1.0E-8 ? chord.normalize() : Vec3.ZERO);
			sum += cart.getDeltaMovement().dot(ways[i]);
		}
		double speed = sum / n;
		// A lever pulled anywhere in the train brakes the whole train as hard as it brakes a cart,
		// and two pulled brake it no harder than one, as one cart is braked by one brake
		boolean braked = false;
		for (AbstractMinecart cart : train) braked |= Handbrake.pulled(cart);
		if (braked) speed *= Handbrake.DRAG;
		speed = engine(train, ways, speed);
		for (int i = 0; i < n; i++) {
			AbstractMinecart cart = train.get(i);
			cart.setDeltaMovement(cart.getDeltaMovement().add(ways[i].scale(speed - cart.getDeltaMovement().dot(ways[i]))));
		}
		for (int i = 0; i < (ring ? n : n - 1); i++) {
			AbstractMinecart cart = train.get(i);
			AbstractMinecart partner = train.get((i + 1) % n);
			double d = partner.position().distanceTo(cart.position());
			Vec3 dir = linkWay(train, i, (i + 1) % n, ring);
			double error = Math.abs(d - REST) <= GIVE ? 0.0 : d - REST;
			double fix = Math.clamp(error * RESTORE, -FIX_MOST, FIX_MOST);
			cart.setDeltaMovement(cart.getDeltaMovement().add(alongTrack(cart, dir).scale(fix / 2.0)));
			partner.setDeltaMovement(partner.getDeltaMovement().subtract(alongTrack(partner, dir).scale(fix / 2.0)));
			if (cart.getId() < partner.getId()) ChainVisual.update(cart, partner, d);
			else ChainVisual.update(partner, cart, d);
		}
	}

	/**
	 * The train's furnaces driving its one speed as a furnace drives a cart on its own. On floor
	 * rail vanilla takes a fifth off a lit furnace cart's speed every tick and adds its push, and
	 * the throttle adds its own shove and caps the speed; worked on the furnace cart alone in a
	 * train, that dropped and capped it while the carts around it kept their speed, and they ran
	 * into it or it fell behind them every tick. Here the fifth comes off the train's speed once,
	 * however many furnaces are lit, each one's push and shove is added along the train's way, for
	 * or against it as it points, and the speed is capped at the highest throttle among them. The
	 * furnace cart itself slows as a plain cart does, and is not capped on its own.
	 */
	private static double engine(List<AbstractMinecart> train, Vec3[] ways, double speed) {
		double push = 0.0;
		double cap = 0.0;
		boolean lit = false;
		boolean governed = false;
		for (int i = 0; i < train.size(); i++) {
			if (!(train.get(i) instanceof MinecartFurnace furnace)) continue;
			boolean mounted = SurfaceRide.isRiding(furnace);
			Vec3 along = mounted ? SurfaceRide.pushAlong(furnace) : null;
			Vec3 dir = along != null ? along : furnace.push;
			if (dir.lengthSqr() <= 1.0E-7) continue;
			double lean = dir.normalize().dot(ways[i]);
			// Pushing across the track there, as a floor push does up a wall: no way along it
			if (Math.abs(lean) < 0.2) continue;
			double sense = Math.signum(lean);
			if (!mounted) {
				push += sense * furnace.push.length();
				governed = true;
			}
			double shove = FurnaceControls.thrust(furnace);
			if (shove > 0.0 || !mounted) {
				push += sense * shove;
				cap = Math.max(cap, FurnaceControls.maxSpeedFor(furnace));
				lit = true;
			}
		}
		if (!lit) return speed;
		if (governed) speed *= 0.8;
		return Math.clamp(speed + push, -cap, cap);
	}

	/**
	 * Whether this cart is braked with its train, its speed taken down as the train's in
	 * {@link #pull}: chained to a cart that is here, and not going over a jump, where the flight
	 * sets the train's speed and a cart is braked on its own as before.
	 */
	static boolean brakesWithTrain(ServerLevel level, AbstractMinecart cart) {
		return inTrainOnTrack(level, cart);
	}

	/**
	 * Whether this cart is worked with its train in {@link #pull}, the train's one speed taken
	 * down by its brakes and driven by its furnaces as one cart's would be: chained to a cart that
	 * is here, and the train not going over a jump.
	 */
	public static boolean inTrainOnTrack(ServerLevel level, AbstractMinecart cart) {
		if (linksOf(cart).isEmpty()) return false;
		// The train's flight, not the cart's: a train going over a jump is worked by pullInFlight
		// and never reaches pull's brake, so a rider still on the track behind the jump is braked
		// on their own, or not at all
		List<AbstractMinecart> train = membersThisTick(level, cart);
		return train.size() > 1 && Jumps.flightOf(train) == null;
	}

	/**
	 * Every cart in this cart's train, walked once a tick and shared by the whole train. The walk is
	 * a lookup per cart, and a furnace cart's speed cap asks for it at every rail it crosses, so asked
	 * afresh it cost a train its length squared each tick. The order is whichever end the first
	 * asker found, so this answers who is in the train, never which way it runs: {@link #trainOf}
	 * walks it in order. A changed link drops every train walked this tick, and a cart gone from the
	 * world since sends its train to be walked again.
	 */
	static List<AbstractMinecart> membersThisTick(ServerLevel level, AbstractMinecart cart) {
		long now = level.getGameTime();
		Walked had = trainsThisTick.get(cart.getUUID());
		if (had != null && had.level() == level && had.tick() == now && had.train().stream().allMatch(Entity::isAlive)) {
			return had.train();
		}
		List<AbstractMinecart> train = List.copyOf(train(level, cart));
		Walked walked = new Walked(level, now, train);
		for (AbstractMinecart member : train) trainsThisTick.put(member.getUUID(), walked);
		trainsThisTick.put(cart.getUUID(), walked);
		return train;
	}

	private record Walked(ServerLevel level, long tick, List<AbstractMinecart> train) {}

	private static final Map<UUID, Walked> trainsThisTick = new ConcurrentHashMap<>();

	/**
	 * Which way the chain runs from cart {@code i} to cart {@code j}, the next along the train:
	 * the line between them. Two carts on the very same spot have no line between them, and with
	 * none to push along they used to stay together for good, so then it is the way the train
	 * runs there: on from the cart before {@code i}, or toward the cart after {@code j}, or for a
	 * pair alone, along the track under them.
	 */
	private static Vec3 linkWay(List<AbstractMinecart> train, int i, int j, boolean ring) {
		AbstractMinecart cart = train.get(i);
		AbstractMinecart partner = train.get(j);
		Vec3 gap = partner.position().subtract(cart.position());
		if (gap.lengthSqr() > 1.0E-8) return gap.normalize();
		int n = train.size();
		int before = i > 0 ? i - 1 : ring ? n - 1 : -1;
		if (before >= 0 && before != j) {
			Vec3 on = cart.position().subtract(train.get(before).position());
			if (on.lengthSqr() > 1.0E-8) return on.normalize();
		}
		int after = j + 1 < n ? j + 1 : ring ? 0 : -1;
		if (after >= 0 && after != i) {
			Vec3 toward = train.get(after).position().subtract(partner.position());
			if (toward.lengthSqr() > 1.0E-8) return toward.normalize();
		}
		Vec3 track = SurfaceRide.tangentOf(partner);
		if (track != null) return track;
		Vec3 moving = partner.getDeltaMovement();
		return moving.lengthSqr() > 1.0E-8 ? moving.normalize() : new Vec3(0, 0, 1);
	}

	/**
	 * A train going over a jump: the carts in the air are where the flight puts them, and the
	 * rest, on the track before the end or down on the rail beyond it, run at the train's speed
	 * along their track, toward the front of the train, with the chain worked only between carts
	 * that are both on the track. Until the first cart comes down the train's speed is the speed
	 * it is flying at; once it is down, the speed of the carts on the track, as on any track.
	 * False where the train is not going over a jump, or has just finished.
	 */
	private static boolean pullInFlight(ServerLevel level, List<AbstractMinecart> train, boolean ring) {
		Jumps.Flight flight = Jumps.flightOf(train);
		if (flight == null || !Jumps.advance(level, flight, train)) return false;
		int n = train.size();
		int lead = 0;
		for (int i = 0; i < n; i++) if (train.get(i).getUUID().equals(flight.lead)) lead = i;
		boolean[] onTrack = new boolean[n];
		Vec3[] ways = new Vec3[n];
		double sum = 0;
		int counted = 0;
		for (int i = 0; i < n; i++) {
			AbstractMinecart cart = train.get(i);
			onTrack[i] = !Jumps.isAloft(cart) && (cart.isOnRails() || SurfaceRide.isRiding(cart));
			if (!onTrack[i]) continue;
			int front = i == lead ? -1 : i < lead ? i + 1 : i - 1;
			ways[i] = forward(cart, front < 0 ? null : train.get(front));
			sum += cart.getDeltaMovement().dot(ways[i]);
			counted++;
		}
		if (flight.hasLanded()) flight.speed = counted > 0 ? Math.max(0.0, sum / counted) : 0.0;
		for (int i = 0; i < n; i++) {
			if (onTrack[i]) train.get(i).setDeltaMovement(ways[i].scale(flight.speed));
		}
		for (int i = 0; i < (ring ? n : n - 1); i++) {
			int j = (i + 1) % n;
			AbstractMinecart cart = train.get(i);
			AbstractMinecart partner = train.get(j);
			double d = partner.position().distanceTo(cart.position());
			if (onTrack[i] && onTrack[j]) {
				Vec3 dir = linkWay(train, i, j, ring);
				double error = Math.abs(d - REST) <= GIVE ? 0.0 : d - REST;
				double fix = Math.clamp(error * RESTORE, -FIX_MOST, FIX_MOST);
				cart.setDeltaMovement(cart.getDeltaMovement().add(alongTrack(cart, dir).scale(fix / 2.0)));
				partner.setDeltaMovement(partner.getDeltaMovement().subtract(alongTrack(partner, dir).scale(fix / 2.0)));
			}
			if (cart.getId() < partner.getId()) ChainVisual.update(cart, partner, d);
			else ChainVisual.update(partner, cart, d);
		}
		return true;
	}

	/**
	 * The way a cart on the track runs toward the front of its train: along its track, turned
	 * toward the cart ahead of it where the track leans that way at all, else the way it is going.
	 */
	private static Vec3 forward(AbstractMinecart cart, AbstractMinecart front) {
		Vec3 moving = cart.getDeltaMovement();
		Vec3 track = SurfaceRide.tangentOf(cart);
		if (track == null && moving.lengthSqr() > 1.0E-8) track = moving.normalize();
		Vec3 chord = front == null ? Vec3.ZERO : front.position().subtract(cart.position());
		if (track == null) return chord.horizontal().normalize();
		double lean = chord.lengthSqr() < 1.0E-8 ? 0.0 : track.dot(chord.normalize());
		if (lean > 0.2) return track;
		if (lean < -0.2) return track.reverse();
		return moving.dot(track) >= 0 ? track : track.reverse();
	}
}
