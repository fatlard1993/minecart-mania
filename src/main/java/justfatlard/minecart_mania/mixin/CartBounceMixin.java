package justfatlard.minecart_mania.mixin;

import justfatlard.minecart_mania.cart.SlimeBounce;
import net.minecraft.world.entity.MoverType;
import net.minecraft.world.entity.vehicle.minecart.AbstractMinecart;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** A cart off its rails, rolling free or flying, bounces off what it runs into: see {@link SlimeBounce}. */
@Mixin(AbstractMinecart.class)
public abstract class CartBounceMixin {
	@Unique
	private Vec3 minecartMania$before = Vec3.ZERO;

	@Inject(method = "move", at = @At("HEAD"))
	private void minecartMania$rememberSpeed(MoverType type, Vec3 delta, CallbackInfo ci) {
		minecartMania$before = ((AbstractMinecart) (Object) this).getDeltaMovement();
	}

	@Inject(method = "move", at = @At("TAIL"))
	private void minecartMania$bounce(MoverType type, Vec3 delta, CallbackInfo ci) {
		AbstractMinecart cart = (AbstractMinecart) (Object) this;
		// On its rails the step along the track sets the speed after moving, and bounces there
		if (type == MoverType.SELF && !cart.isOnRails()) SlimeBounce.afterMove(cart, minecartMania$before);
	}
}
