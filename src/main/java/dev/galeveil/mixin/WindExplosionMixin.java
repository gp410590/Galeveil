package dev.galeveil.mixin;

import dev.galeveil.client.BurstMarks;
import net.minecraft.world.level.Explosion;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(Explosion.class)
abstract class WindExplosionMixin {
    // Vanilla applies the packet's knockback AFTER this call returns. Only skip
    // its local particles and sound when we already received the wind effect.
    @Inject(method = {"finalizeExplosion(Z)V", "m_46075_(Z)V"}, at = @At("HEAD"),
            remap = false, cancellable = true, require = 0)
    private void galeveil$windOnly(boolean particles, CallbackInfo ci) {
        if (particles && BurstMarks.consume((Explosion) (Object) this)) {
            ci.cancel();
        }
    }
}
