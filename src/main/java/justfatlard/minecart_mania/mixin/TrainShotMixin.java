package justfatlard.minecart_mania.mixin;

import justfatlard.minecart_mania.cart.WorkingCarts;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.projectile.Projectile;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** A dispenser cart's shot flies through its own train and the crew riding it. */
@Mixin(Projectile.class)
public abstract class TrainShotMixin {
	@Inject(method = "canHitEntity", at = @At("HEAD"), cancellable = true)
	private void minecartMania$passThroughTrain(Entity target, CallbackInfoReturnable<Boolean> cir) {
		if (WorkingCarts.sparedBy((Projectile) (Object) this, target)) cir.setReturnValue(false);
	}
}
