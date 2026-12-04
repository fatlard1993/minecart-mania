package justfatlard.minecart_mania.mixin;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import java.util.List;
import justfatlard.minecart_mania.cart.WorkingCarts;
import net.minecraft.world.entity.AreaEffectCloud;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/** A cloud a dispenser cart left on the line touches no one on its train as the train rolls through it. */
@Mixin(AreaEffectCloud.class)
public abstract class TrainSpareCloudMixin {
	@ModifyExpressionValue(method = "serverTick", at = @At(value = "INVOKE", target = "Lnet/minecraft/world/level/Level;getEntitiesOfClass(Ljava/lang/Class;Lnet/minecraft/world/phys/AABB;)Ljava/util/List;"))
	private <T> List<T> minecartMania$spareTrain(List<T> caught) {
		return (List<T>) WorkingCarts.spareTrain((AreaEffectCloud) (Object) this, (List) caught);
	}
}
