package justfatlard.minecart_mania.mixin;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import java.util.List;
import justfatlard.minecart_mania.cart.WorkingCarts;
import net.minecraft.world.entity.projectile.throwableitemprojectile.ThrownSplashPotion;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/** A splash potion from a dispenser cart bursts on everyone near but its own train. */
@Mixin(ThrownSplashPotion.class)
public abstract class TrainSparePotionMixin {
	@ModifyExpressionValue(method = "onHitAsPotion", at = @At(value = "INVOKE", target = "Lnet/minecraft/world/level/Level;getEntitiesOfClass(Ljava/lang/Class;Lnet/minecraft/world/phys/AABB;)Ljava/util/List;"))
	private <T> List<T> minecartMania$spareTrain(List<T> caught) {
		return (List<T>) WorkingCarts.spareTrain((ThrownSplashPotion) (Object) this, (List) caught);
	}
}
