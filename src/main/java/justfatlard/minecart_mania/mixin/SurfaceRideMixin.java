package justfatlard.minecart_mania.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import justfatlard.minecart_mania.cart.SurfaceRide;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.vehicle.minecart.AbstractMinecart;
import net.minecraft.world.entity.vehicle.minecart.MinecartBehavior;
import net.minecraft.world.entity.vehicle.minecart.NewMinecartBehavior;
import net.minecraft.world.level.block.state.properties.RailShape;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * A cart on wall or ceiling track is driven by {@link SurfaceRide} for the whole tick, before
 * vanilla's movement can look for a floor rail under it and, finding none, let it fall.
 */
@Mixin(NewMinecartBehavior.class)
public abstract class SurfaceRideMixin extends MinecartBehavior {
	protected SurfaceRideMixin(AbstractMinecart minecart) {
		super(minecart);
	}

	@Inject(method = "moveAlongTrack", at = @At("HEAD"), cancellable = true)
	private void minecartMania$rideMountedTrack(ServerLevel level, CallbackInfo ci) {
		SurfaceRide.doneStepping();
		if (SurfaceRide.continueRide(minecart, level)) ci.cancel();
	}

	/**
	 * What each step along floor rail leaves of the tick's travel, which is what the cart has left
	 * when it rolls off the rail onto mounted track in the same move: vanilla hands it on through
	 * comeOffTrack before zeroing what is left, so the track spends that, and not the whole speed.
	 */
	@WrapOperation(method = "moveAlongTrack", at = @At(value = "INVOKE",
		target = "Lnet/minecraft/world/entity/vehicle/minecart/AbstractMinecart;makeStepAlongTrack(Lnet/minecraft/core/BlockPos;Lnet/minecraft/world/level/block/state/properties/RailShape;D)D"))
	private double minecartMania$noteTravelLeft(AbstractMinecart cart, BlockPos pos, RailShape shape, double left, Operation<Double> original) {
		double after = original.call(cart, pos, shape, left);
		SurfaceRide.stepped(cart, after);
		return after;
	}

	@Inject(method = "moveAlongTrack", at = @At("RETURN"))
	private void minecartMania$moveOver(ServerLevel level, CallbackInfo ci) {
		SurfaceRide.doneStepping();
	}
}
