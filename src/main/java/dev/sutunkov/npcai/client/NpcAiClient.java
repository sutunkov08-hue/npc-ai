package dev.sutunkov.npcai.client;

import dev.sutunkov.npcai.NpcAiMod;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.rendering.v1.EntityRendererRegistry;

public class NpcAiClient implements ClientModInitializer {

	@Override
	public void onInitializeClient() {
		EntityRendererRegistry.register(NpcAiMod.AI_STEVE, AISteveRenderer::new);
	}
}
