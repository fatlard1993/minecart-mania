package justfatlard.minecart_mania.mixin;

import net.minecraft.core.dispenser.DispenseItemBehavior;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.DispenserBlock;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Invoker;

/** What a dispenser would do with an item, asked of the dispenser itself so other mods' answers count. */
@Mixin(DispenserBlock.class)
public interface DispenseMethodAccess {
	@Invoker("getDispenseMethod")
	DispenseItemBehavior minecartMania$dispenseMethod(Level level, ItemStack stack);
}
