package justfatlard.minecart_mania.mixin;

import java.util.List;
import net.minecraft.core.dispenser.DispenseBehavior;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.DispenserBlock;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Invoker;

/** What a dispenser would do with an item, asked of the dispenser itself so other mods' answers count. */
@Mixin(DispenserBlock.class)
public interface DispenseMethodAccess {
	@Invoker("getDispenseMethods")
	List<DispenseBehavior> minecartMania$dispenseMethods(ServerLevel level, ItemStack stack);
}
