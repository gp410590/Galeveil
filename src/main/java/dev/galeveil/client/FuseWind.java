package dev.galeveil.client;

import dev.galeveil.Galeveil;
import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.sounds.AbstractTickableSoundInstance;
import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.monster.Creeper;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.living.LivingEvent;
import net.minecraftforge.event.level.LevelEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.IdentityHashMap;
import java.util.Map;

/** Positional, interruptible fuses. Only the client drives audio. Never updates the entity. */
@Mod.EventBusSubscriber(modid=Galeveil.ID, value=Dist.CLIENT)
public final class FuseWind extends AbstractTickableSoundInstance {
    private static final int LIMIT = 8;
    private static final double RANGE = 16;
    // Keep an entry even after the sample ends so a long fuse cannot keep restarting it.
    private static final Map<Creeper,FuseWind> TRACKS = new IdentityHashMap<>();
    private static final ArrayList<FuseWind> MIX = new ArrayList<>(LIMIT);
    private static final Comparator<FuseWind> NEAREST = Comparator.comparingDouble(w -> w.range);
    private final Creeper owner;
    private final long onset;
    private boolean started;
    private double range;
    private FuseWind(Creeper owner) {
        super(Galeveil.INHALE.get(),SoundSource.HOSTILE,SoundInstance.createUnseededRandom());
        this.owner=owner;
        onset=owner.level().getGameTime();
        follow();
    }
    private void follow() {
        x=owner.getX(); y=owner.getY(); z=owner.getZ();
    }
    private static boolean charging(Creeper owner) {
        return owner.isAlive() && !owner.isRemoved() && !owner.isSilent() && owner.getSwellDir()>0;
    }
    @Override public void tick() {
        if (!charging(owner) || owner.level()!=Minecraft.getInstance().level) stop();
        else follow();
    }
    private void finish(Minecraft mc) {
        stop();
        if (started) mc.getSoundManager().stop(this);
    }
    @SubscribeEvent public static void observe(LivingEvent.LivingTickEvent e) {
        if (!(e.getEntity() instanceof Creeper c) || !c.level().isClientSide
                || c.getType()!=EntityType.CREEPER || !charging(c)) return;
        // This hook runs after the creeper's fuse update. It also sees a reversal
        // back to charging before the swell value has completely returned to zero.
        if (!TRACKS.containsKey(c)) TRACKS.put(c,new FuseWind(c));
    }
    @SubscribeEvent public static void mix(TickEvent.ClientTickEvent e) {
        if (e.phase!=TickEvent.Phase.END || TRACKS.isEmpty()) return;
        Minecraft mc=Minecraft.getInstance();
        if (mc.isPaused()) return;
        MIX.clear();
        var it=TRACKS.values().iterator();
        while (it.hasNext()) {
            FuseWind w=it.next();
            if (mc.player==null || w.owner.level()!=mc.level || !charging(w.owner)) {
                w.finish(mc);
                it.remove();
                continue;
            }
            if (w.isStopped()) continue;
            if (mc.level.getGameTime()-w.onset>=30) {
                w.finish(mc);
                continue;
            }
            w.range=w.owner.distanceTo(mc.player);
            if (w.range>=RANGE) { w.finish(mc); continue; }
            MIX.add(w);
        }
        // Keep the closest threats if a command or mob farm primes a large group.
        if (MIX.size()>LIMIT) {
            MIX.sort(NEAREST);
            while (MIX.size()>LIMIT) MIX.remove(MIX.size()-1).finish(mc);
        }
        // Identical, simultaneous samples add coherently. Scale those by their
        // summed amplitudes, and different start times by their summed powers.
        // Use one gain for the mix so the normal distance and direction cues survive.
        double nearest=0, power=0;
        for (FuseWind v:MIX) {
            double amplitude=RANGE-v.range;
            nearest=Math.max(nearest,amplitude);
            for (FuseWind u:MIX) if (v.onset==u.onset)
                power+=amplitude*(RANGE-u.range);
        }
        float gain=power>0 ? (float)(nearest/Math.sqrt(power)) : 0;
        for (FuseWind w:MIX) {
            w.volume=gain;
            if (!w.started) {
                w.started=true;
                w.follow();
                mc.getSoundManager().play(w);
            }
        }
        MIX.clear();
    }
    @SubscribeEvent public static void unload(LevelEvent.Unload event) {
        if (!event.getLevel().isClientSide()) return;
        Minecraft mc=Minecraft.getInstance();
        TRACKS.values().removeIf(w->{
            if (w.owner.level()!=event.getLevel()) return false;
            w.finish(mc);
            return true;
        });
        MIX.clear();
    }
}
