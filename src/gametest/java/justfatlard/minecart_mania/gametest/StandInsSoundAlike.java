package justfatlard.minecart_mania.gametest;

import java.util.ArrayList;
import java.util.List;

import justfatlard.pandorical.api.PandoricalApi;
import justfatlard.pandorical.gametest.Smoke;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.world.level.block.Block;

/**
 * Each block sounds the same to the player on it as to everyone else, in every state.
 *
 * <p>The server plays other players' steps and the placer's sound from the real block, while a
 * Pandorical client plays its own player's steps, hits and breaks from its stand-in, built from the
 * base block named at registration. The base is picked for shape and behaviour, so Pandorical sends
 * the real block's sounds where the base's differ; this checks what the stand-in ends up playing.
 * A wooden rail standing in as a plain rail, and a copper powered rail as a powered rail, sounded of metal to the player laying or breaking them, and of wood or copper to everyone else.
 */
public final class StandInsSoundAlike implements FabricClientGameTest {

	@Override
	public void runTest(ClientGameTestContext context) {
		if (!Smoke.full()) return;

		var content = PandoricalApi.contentRegistry();
		List<String> wrong = new ArrayList<>();
		int checked = 0;
		for (String id : content.getBlocks().keySet()) {
			if (!id.startsWith("minecart-mania-justfatlard:")) continue;
			Block real = BuiltInRegistries.BLOCK.getValue(Identifier.parse(id));
			var states = real.getStateDefinition().getPossibleStates();
			var played = content.standInSounds(id);
			checked++;
			if (played.size() != states.size()) {
				wrong.add(id + " has " + states.size() + " states, its stand-in's sounds " + played.size());
				continue;
			}
			for (int i = 0; i < states.size(); i++) {
				var heard = states.get(i).getSounds();
				if (!heard.equals(played.get(i))) {
					wrong.add(states.get(i) + " sounds " + heard.map(k -> k.identifier().toString()).orElse("of nothing")
						+ " but its stand-in " + played.get(i).map(k -> k.identifier().toString()).orElse("of nothing"));
					break;
				}
			}
		}
		if (checked == 0) throw new AssertionError("no minecart-mania-justfatlard block is registered with Pandorical, so nothing was checked");
		if (!wrong.isEmpty()) throw new AssertionError(wrong.size() + " block(s) sound otherwise to the player on them: " + wrong);
	}
}
