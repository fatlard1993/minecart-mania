package justfatlard.minecart_mania.mixin;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import java.util.List;
import justfatlard.minecart_mania.cart.WorkingCarts;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.ServerExplosion;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;

/** A blast set off by a dispenser cart's shot - a wind charge - neither hurts nor shoves its own train. */
@Mixin(ServerExplosion.class)
public abstract class TrainSpareBlastMixin {
	@Shadow @Final private Entity source;

	@ModifyExpressionValue(method = "hurtEntities", at = @At(value = "INVOKE", target = "Lnet/minecraft/server/level/ServerLevel;getEntities(Lnet/minecraft/world/entity/Entity;Lnet/minecraft/world/phys/AABB;)Ljava/util/List;"))
	private List<Entity> minecartMania$spareTrain(List<Entity> caught) {
		return WorkingCarts.spareTrain(source, caught);
	}
}
