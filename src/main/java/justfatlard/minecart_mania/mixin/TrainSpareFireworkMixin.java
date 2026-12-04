package justfatlard.minecart_mania.mixin;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import java.util.List;
import justfatlard.minecart_mania.cart.WorkingCarts;
import net.minecraft.world.entity.projectile.FireworkRocketEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/** A firework from a dispenser cart bursts on everyone near but its own train. */
@Mixin(FireworkRocketEntity.class)
public abstract class TrainSpareFireworkMixin {
	@ModifyExpressionValue(method = "dealExplosionDamage", at = @At(value = "INVOKE", target = "Lnet/minecraft/world/level/Level;getEntitiesOfClass(Ljava/lang/Class;Lnet/minecraft/world/phys/AABB;)Ljava/util/List;"))
	private <T> List<T> minecartMania$spareTrain(List<T> caught) {
		return (List<T>) WorkingCarts.spareTrain((FireworkRocketEntity) (Object) this, (List) caught);
	}
}
