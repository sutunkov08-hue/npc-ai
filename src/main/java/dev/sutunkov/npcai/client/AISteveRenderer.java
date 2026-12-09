package dev.sutunkov.npcai.client;

import dev.sutunkov.npcai.AISteveEntity;
import net.minecraft.client.render.entity.BipedEntityRenderer;
import net.minecraft.client.render.entity.EntityRendererFactory;
import net.minecraft.client.render.entity.model.PlayerEntityModel;
import net.minecraft.util.Identifier;

public class AISteveRenderer extends BipedEntityRenderer<AISteveEntity, PlayerEntityModel<AISteveEntity>> {

	private static final Identifier NADYA_TEXTURE = new Identifier("npcai", "textures/entity/nadya.png");

	public AISteveRenderer(EntityRendererFactory.Context ctx) {
		super(ctx, new PlayerEntityModel<>(ctx.getPart(NpcAiClient.AI_STEVE_LAYER), false), 0.5F);
	}

	@Override
	public Identifier getTexture(AISteveEntity entity) {
		return NADYA_TEXTURE;
	}
}
