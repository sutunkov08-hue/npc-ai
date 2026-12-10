package dev.sutunkov.npcai.client;

import dev.sutunkov.npcai.NpcAiMod;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.rendering.v1.EntityModelLayerRegistry;
import net.fabricmc.fabric.api.client.rendering.v1.EntityRendererRegistry;
import net.minecraft.client.model.Dilation;
import net.minecraft.client.model.TexturedModelData;
import net.minecraft.client.render.entity.model.EntityModelLayer;
import net.minecraft.client.render.entity.model.PlayerEntityModel;
import net.minecraft.util.Identifier;

public class NpcAiClient implements ClientModInitializer {

	public static final EntityModelLayer AI_STEVE_LAYER =
			new EntityModelLayer(new Identifier(NpcAiMod.MOD_ID, "ai_steve"), "main");

	@Override
	public void onInitializeClient() {
		EntityModelLayerRegistry.registerModelLayer(AI_STEVE_LAYER, () -> TexturedModelData.of(PlayerEntityModel.getTexturedModelData(Dilation.NONE, false), 64, 64));
		EntityRendererRegistry.register(NpcAiMod.AI_STEVE, AISteveRenderer::new);
	}
}
