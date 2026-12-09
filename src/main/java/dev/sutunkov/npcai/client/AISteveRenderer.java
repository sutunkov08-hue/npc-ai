package dev.sutunkov.npcai.client;

import dev.sutunkov.npcai.AISteveEntity;
import net.minecraft.client.render.entity.EntityRendererFactory;
import net.minecraft.client.render.entity.MobEntityRenderer;
import net.minecraft.client.render.entity.model.EntityModelLayers;
import net.minecraft.client.render.entity.model.PlayerEntityModel;
import net.minecraft.util.Identifier;

public class AISteveRenderer extends MobEntityRenderer<AISteveEntity, PlayerEntityModel<AISteveEntity>> {

	private static final Identifier STEVE_TEXTURE = new Identifier("minecraft", "textures/entity/steve.png");

	public AISteveRenderer(EntityRendererFactory.Context ctx) {
		super(ctx, new PlayerEntityModel<>(ctx.getPart(EntityModelLayers.PLAYER), false), 0.5F);
	}

	@Override
	public Identifier getTexture(AISteveEntity entity) {
		return STEVE_TEXTURE;
	}
}
