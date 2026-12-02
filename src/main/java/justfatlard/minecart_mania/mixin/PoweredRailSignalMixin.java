package justfatlard.minecart_mania.mixin;

import justfatlard.minecart_mania.rail.CurvedPoweredRailBlock;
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
 * A powered rail carries power on through a curved one of its own kind. Vanilla looks along a
 * line of powered rail only for its own block, so the curve's own search, which finds a source
 * through rails already powered, answers for it.
 */
@Mixin(PoweredRailBlock.class)
public abstract class PoweredRailSignalMixin {
	@Inject(method = "isSameRailWithPower", at = @At("HEAD"), cancellable = true)
	private void minecartMania$throughCurve(Level level, BlockPos pos, boolean forward, int searchDepth, RailShape dir, CallbackInfoReturnable<Boolean> cir) {
		BlockState state = level.getBlockState(pos);
		if (!(state.getBlock() instanceof CurvedPoweredRailBlock curved) || curved.straight() != (Object) this) return;
		cir.setReturnValue(state.getValue(CurvedPoweredRailBlock.POWERED)
			&& (level.hasNeighborSignal(pos) || curved.signalAlongLine(level, pos, 8 - searchDepth - 1)));
	}
}
