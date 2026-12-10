package justfatlard.minecart_mania.gametest;

import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.impl.attachment.AttachmentRegistryImpl;
import net.minecraft.resources.Identifier;

/**
 * The rails a player shaped by hand are known to the game as soon as the mod has started, before any
 * world is opened. A world reads its attachments as it opens, and one not yet registered is thrown
 * away as unknown: every hand-shaped rail went back to reshaping itself at each server restart.
 *
 * <p>Runs first, before any test opens a world, and names the attachment by id rather than through
 * the mod's classes, since touching those would register it and hide the fault. Cheap enough to run
 * at every level.
 */
public final class RailPinsRegisteredAtStart implements FabricClientGameTest {

	@Override
	public void runTest(ClientGameTestContext context) {
		Identifier id = Identifier.fromNamespaceAndPath("minecart-mania-justfatlard", "rail_pins");
		if (AttachmentRegistryImpl.get(id) == null) {
			throw new AssertionError(id + " is not registered once the mod has started: a world opened before it is forgets its pinned rails");
		}
		System.out.println("[minecart-mania test] PASSED RailPinsRegisteredAtStart");
	}
}
