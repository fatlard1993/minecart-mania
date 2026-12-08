package justfatlard.minecart_mania.mixin;

import justfatlard.minecart_mania.cart.SlimeBounce;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.vehicle.minecart.AbstractMinecart;
import net.minecraft.world.entity.vehicle.minecart.MinecartBehavior;
import net.minecraft.world.entity.vehicle.minecart.NewMinecartBehavior;
import net.minecraft.world.level.block.state.properties.RailShape;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** A cart run along its track into a bouncy block at the end of the line is sent back down it: see {@link SlimeBounce}. */
@Mixin(NewMinecartBehavior.class)
public abstract class TrackBounceMixin extends MinecartBehavior {
	protected TrackBounceMixin(AbstractMinecart minecart) {
		super(minecart);
	}

	@Unique
	private Vec3 minecartMania$before = Vec3.ZERO;

	@Inject(method = "stepAlongTrack", at = @At("HEAD"))
	private void minecartMania$rememberSpeed(BlockPos pos, RailShape shape, double movementLeft, CallbackInfoReturnable<Double> cir) {
		minecartMania$before = minecart.getDeltaMovement();
	}

	@Inject(method = "stepAlongTrack", at = @At("RETURN"), cancellable = true)
	private void minecartMania$bounce(BlockPos pos, RailShape shape, double movementLeft, CallbackInfoReturnable<Double> cir) {
		if (minecart.isOnRails() && SlimeBounce.afterMove(minecart, minecartMania$before)) cir.setReturnValue(0.0);
	}
}
