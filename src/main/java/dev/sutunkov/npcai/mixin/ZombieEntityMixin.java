package dev.sutunkov.npcai.mixin;

import dev.sutunkov.npcai.AISteveEntity;
import net.minecraft.entity.ai.goal.ActiveTargetGoal;
import net.minecraft.entity.mob.MobEntity;
import net.minecraft.entity.mob.ZombieEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(ZombieEntity.class)
public abstract class ZombieEntityMixin {

	@Inject(method = "initGoals", at = @At("TAIL"))
	private void npcai$targetNadya(CallbackInfo ci) {
		((MobEntityAccessor) (MobEntity) (Object) this).npcai$getTargetSelector().add(3,
				new ActiveTargetGoal<>((MobEntity) (Object) this, AISteveEntity.class, true));
	}
}
