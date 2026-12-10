package dev.sutunkov.npcai.client;

import dev.sutunkov.npcai.AISteveEntity;
import net.minecraft.client.render.entity.BipedEntityRenderer;
import net.minecraft.client.render.entity.EntityRendererFactory;
import net.minecraft.client.render.entity.model.PlayerEntityModel;
import net.minecraft.client.util.math.MatrixStack;
import net.minecraft.util.Identifier;
import net.minecraft.util.math.MathHelper;
import net.minecraft.util.math.RotationAxis;

public class AISteveRenderer extends BipedEntityRenderer<AISteveEntity, PlayerEntityModel<AISteveEntity>> {

	private static final Identifier NADYA_TEXTURE = new Identifier("npcai", "textures/entity/nadya.png");

	public AISteveRenderer(EntityRendererFactory.Context ctx) {
		super(ctx, new PlayerEntityModel<>(ctx.getPart(NpcAiClient.AI_STEVE_LAYER), false), 0.5F);
	}

	@Override
	public Identifier getTexture(AISteveEntity entity) {
		return NADYA_TEXTURE;
	}

	@Override
	protected void setupTransforms(AISteveEntity entity, MatrixStack matrices, float animationProgress, float bodyYaw, float tickDelta) {
		super.setupTransforms(entity, matrices, animationProgress, bodyYaw, tickDelta);
		float lean = entity.getLeaningPitch(tickDelta);
		if (lean > 0.0F && entity.isInSwimmingPose() && entity.isTouchingWater()) {
			float target = -90.0F - entity.getPitch();
			matrices.multiply(RotationAxis.POSITIVE_X.rotationDegrees(MathHelper.lerp(lean, 0.0F, target)));
			matrices.translate(0.0F, -1.0F, 0.3F);
		}
	}
}
