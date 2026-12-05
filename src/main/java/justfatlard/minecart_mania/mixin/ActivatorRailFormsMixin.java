package justfatlard.minecart_mania.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import justfatlard.minecart_mania.rail.Rails;
import net.minecraft.world.entity.vehicle.minecart.NewMinecartBehavior;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/**
 * A curved activator rail activates the cart on it, as the straight one does. Vanilla asks "is
 * this the activator rail" by identity as the cart steps along the track, and that question is
 * widened to its curved form; it reads the rail's power through the same property, which the
 * curved form shares. Wall and ceiling activator rails are activated by {@code SurfaceRide}.
 */
@Mixin(NewMinecartBehavior.class)
public abstract class ActivatorRailFormsMixin {
	@WrapOperation(method = "moveAlongTrack",
		at = @At(value = "INVOKE", target = "Lnet/minecraft/world/level/block/state/BlockState;is(Ljava/lang/Object;)Z"))
	private boolean minecartMania$curvedActivates(BlockState state, Object block, Operation<Boolean> original) {
		return original.call(state, block) || Rails.isActivator(state);
	}
}
