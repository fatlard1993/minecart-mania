package justfatlard.minecart_mania.mixin;

import justfatlard.minecart_mania.rail.RailPower;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.PoweredRailBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.RailShape;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * A powered or activator rail carries power on through the rest of its line's track: its curved
 * form, its wall and ceiling rails, and for gold and copper powered rails each other, so power
 * runs from the floor up a wall and from gold onto copper. Vanilla looks along a
 * line of powered rail only for its own block; where the line goes on as another, that block's
 * own reckoning answers for it.
 */
@Mixin(PoweredRailBlock.class)
public abstract class PoweredRailSignalMixin {
	@Inject(method = "isSameRailWithPower", at = @At("HEAD"), cancellable = true)
	private void minecartMania$throughCurve(Level level, BlockPos pos, boolean forward, int searchDepth, RailShape dir, CallbackInfoReturnable<Boolean> cir) {
		BlockState state = level.getBlockState(pos);
		if (state.is((PoweredRailBlock) (Object) this) || RailPower.kind(state) != RailPower.kind(((PoweredRailBlock) (Object) this).defaultBlockState())) return;
		cir.setReturnValue(RailPower.reaches(level, pos, RailPower.REACH - searchDepth - 1));
	}
}
