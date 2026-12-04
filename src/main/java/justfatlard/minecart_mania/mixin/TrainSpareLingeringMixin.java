package justfatlard.minecart_mania.mixin;

import justfatlard.minecart_mania.cart.WorkingCarts;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.projectile.throwableitemprojectile.ThrownLingeringPotion;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyArg;

/** The cloud a dispenser cart's lingering potion leaves carries the train it is to spare. */
@Mixin(ThrownLingeringPotion.class)
public abstract class TrainSpareLingeringMixin {
	@ModifyArg(method = "onHitAsPotion", at = @At(value = "INVOKE", target = "Lnet/minecraft/server/level/ServerLevel;addFreshEntity(Lnet/minecraft/world/entity/Entity;)Z"))
	private Entity minecartMania$handTrainOn(Entity cloud) {
		WorkingCarts.handTrainOn((ThrownLingeringPotion) (Object) this, cloud);
		return cloud;
	}
}
