package dev.galeveil;

import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.monster.Creeper;
import net.minecraft.world.level.Explosion;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.event.level.ExplosionEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/** Keep vanilla's fuse, explosion exposure, damage source and player knockback. */
@Mod.EventBusSubscriber(modid = "galeveil")
public final class BlastGuard {
    private BlastGuard() {}

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void onDetonate(ExplosionEvent.Detonate event) {
        Explosion explosion = event.getExplosion();
        if (!(event.getLevel() instanceof ServerLevel level)
                || !(explosion.getDirectSourceEntity() instanceof Creeper creeper)
                || creeper.getType() != EntityType.CREEPER) {
            return;
        }

        // Forge posts Detonate after tracing blocks and before applying entity hits.
        // This list also drives fire placement and the block changes sent to players.
        event.getAffectedBlocks().clear();
        event.getAffectedEntities().removeIf(BlastGuard::isProtected);

        Vec3 origin = explosion.getPosition();
        Galeveil.burst(level, origin.x, origin.y, origin.z, creeper.isPowered());
    }

    private static boolean isProtected(Entity entity) {
        EntityType<?> type = entity.getType();
        return type == EntityType.PAINTING || type == EntityType.ITEM_FRAME
                || type == EntityType.GLOW_ITEM_FRAME || type == EntityType.LEASH_KNOT
                || type == EntityType.ARMOR_STAND
                // Explosion damage would prime a parked TNT cart even on intact rails.
                || type == EntityType.TNT_MINECART;
    }
}
