package dev.workutadlc.mixin;

import net.minecraft.world.entity.decoration.Mannequin;
import net.minecraft.world.item.component.ResolvableProfile;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Invoker;

@Mixin(Mannequin.class)
public interface MannequinAccessor {
    @Invoker("setProfile")
    void pulse$setProfile(ResolvableProfile profile);

    @Invoker("setImmovable")
    void pulse$setImmovable(boolean immovable);

    @Invoker("setHideDescription")
    void pulse$setHideDescription(boolean hide);
}
