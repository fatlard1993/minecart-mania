package justfatlard.minecart_mania.mixin;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import java.util.List;
import justfatlard.minecart_mania.cart.WorkingCarts;
import net.minecraft.world.entity.projectile.throwableitemprojectile.AbstractThrownPotion;
import net.minecraft.world.level.Level;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/** A splash of water from a dispenser cart's bottle douses no one on its own train. */
@Mixin(AbstractThrownPotion.class)
public abstract class TrainSpareSplashMixin {
	@ModifyExpressionValue(method = "affectEntitiesAround", at = @At(value = "INVOKE", target = "Lnet/minecraft/world/level/Level;getEntitiesOfClass(Ljava/lang/Class;Lnet/minecraft/world/phys/AABB;Ljava/util/function/Predicate;)Ljava/util/List;"))
	private <T> List<T> minecartMania$spareTrain(List<T> caught) {
		return (List<T>) WorkingCarts.spareTrain((AbstractThrownPotion) (Object) this, (List) caught);
	}
}
