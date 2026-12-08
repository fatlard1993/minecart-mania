package justfatlard.minecart_mania.rail;

import java.util.LinkedHashMap;
import java.util.Map;
import justfatlard.minecart_mania.Main;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.block.BaseRailBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.PoweredRailBlock;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;

import net.minecraft.world.level.block.sounds.BlockSoundSets;
import net.minecraft.world.level.block.sounds.BlockSoundSet;
/**
 * The rails, and how fast each lets a cart go.
 *
 * <p>Vanilla has one speed for every rail, eight metres a second, and it lives in the cart.
 * Here the speed lives in the track, which is where a railway keeps it: wood is the vanilla
 * eight, iron is a step up, copper power doubles vanilla and gold power quadruples it. The
 * detector, activator, crossing and junction are iron-made and run at iron's pace. A curved
 * powered, detector or activator rail runs at its straight rail's.
 */
public final class Rails {
	private Rails() {}

	/** Metres per second. Vanilla is 8; the game works in blocks per tick, so twenty of these make one of those. */
	public static final double WOOD = 8.0;
	public static final double IRON = 12.0;
	public static final double COPPER_POWERED = 16.0;
	public static final double GOLD_POWERED = 32.0;

	public static final WoodenRailBlock WOODEN_RAIL = new WoodenRailBlock(rail("wooden_rail", BlockSoundSets.WOOD, 0.5F));
	public static final CopperPoweredRailBlock COPPER_POWERED_RAIL = new CopperPoweredRailBlock(rail("copper_powered_rail", BlockSoundSets.COPPER, 0.7F));
	public static final CrossRailBlock CROSS_RAIL = new CrossRailBlock(rail("cross_rail", BlockSoundSets.METAL, 0.7F));
	public static final TeeRailBlock TEE_RAIL = new TeeRailBlock(rail("tee_rail", BlockSoundSets.METAL, 0.7F));
	public static final CurvedPoweredRailBlock CURVED_POWERED_RAIL =
		new CurvedPoweredRailBlock((PoweredRailBlock) Blocks.POWERED_RAIL, rail("curved_powered_rail", BlockSoundSets.METAL, 0.7F));
	public static final CurvedPoweredRailBlock CURVED_COPPER_POWERED_RAIL =
		new CurvedPoweredRailBlock(COPPER_POWERED_RAIL, rail("curved_copper_powered_rail", BlockSoundSets.COPPER, 0.7F));
	public static final CurvedDetectorRailBlock CURVED_DETECTOR_RAIL =
		new CurvedDetectorRailBlock((BaseRailBlock) Blocks.DETECTOR_RAIL, rail("curved_detector_rail", BlockSoundSets.METAL, 0.7F));
	public static final CurvedPoweredRailBlock CURVED_ACTIVATOR_RAIL =
		new CurvedPoweredRailBlock((BaseRailBlock) Blocks.ACTIVATOR_RAIL, rail("curved_activator_rail", BlockSoundSets.METAL, 0.7F));
	/** The curved form of each rail that only lies straight, by the rail. */
	public static final Map<Block, CurvedPoweredRailBlock> CURVED = Map.of(
		Blocks.POWERED_RAIL, CURVED_POWERED_RAIL,
		COPPER_POWERED_RAIL, CURVED_COPPER_POWERED_RAIL,
		Blocks.DETECTOR_RAIL, CURVED_DETECTOR_RAIL,
		Blocks.ACTIVATOR_RAIL, CURVED_ACTIVATOR_RAIL);
	/** The curved rails by registry name, in the order they are registered. */
	public static final Map<String, CurvedPoweredRailBlock> CURVED_BY_NAME = new LinkedHashMap<>();

	static {
		CURVED_BY_NAME.put("curved_powered_rail", CURVED_POWERED_RAIL);
		CURVED_BY_NAME.put("curved_copper_powered_rail", CURVED_COPPER_POWERED_RAIL);
		CURVED_BY_NAME.put("curved_detector_rail", CURVED_DETECTOR_RAIL);
		CURVED_BY_NAME.put("curved_activator_rail", CURVED_ACTIVATOR_RAIL);
	}

	private static BlockBehaviour.Properties rail(String name, ResourceKey<BlockSoundSet> sound, float strength) {
		return BlockBehaviour.Properties.of()
			.setId(ResourceKey.create(Registries.BLOCK, Identifier.fromNamespaceAndPath(Main.MOD_ID, name)))
			.noCollision().strength(strength).sound(sound);
	}

	/**
	 * The speed a cart may reach on this block, or {@link #IRON} for any rail this mod does not
	 * know. A wall or ceiling rail runs at its floor rail's.
	 */
	public static double maxSpeed(BlockState state) {
		Block block = railOf(state);
		if (block == WOODEN_RAIL) return WOOD;
		if (block == COPPER_POWERED_RAIL) return COPPER_POWERED;
		if (block == Blocks.POWERED_RAIL) return GOLD_POWERED;
		return IRON;
	}

	public static boolean isRail(BlockState state) {
		return BaseRailBlock.isRail(state);
	}

	/**
	 * Track that boosts and brakes carts: a powered rail of any kind, straight, curved, or on a
	 * wall or ceiling. The activator rail is a {@link PoweredRailBlock} too, and takes power, but
	 * neither boosts nor brakes.
	 */
	public static boolean isPowered(BlockState state) {
		Block rail = railOf(state);
		return rail != Blocks.ACTIVATOR_RAIL && rail instanceof PoweredRailBlock;
	}

	/** An activator rail in any of its forms: straight, curved, or on a wall or ceiling. */
	public static boolean isActivator(BlockState state) {
		return railOf(state) == Blocks.ACTIVATOR_RAIL;
	}

	/** The rail a curved rail is, or the block itself for any other. */
	public static Block straightOf(Block block) {
		return block instanceof CurvedPoweredRailBlock curved ? curved.straight() : block;
	}

	/**
	 * The floor rail a block of track stands for: a wall or ceiling rail's floor rail, a curved
	 * rail's straight one, or the block itself.
	 */
	public static Block railOf(BlockState state) {
		return state.getBlock() instanceof MountedRailBlock mounted ? mounted.floor() : straightOf(state.getBlock());
	}
}
