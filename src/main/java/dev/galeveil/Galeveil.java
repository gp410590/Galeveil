package dev.galeveil;

import dev.galeveil.client.Gusts;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.monster.Creeper;
import net.minecraft.world.phys.AABB;
import net.minecraft.core.Holder;
import net.minecraftforge.event.PlayLevelSoundEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.javafmlmod.FMLJavaModLoadingContext;
import net.minecraftforge.network.NetworkDirection;
import net.minecraftforge.network.NetworkRegistry;
import net.minecraftforge.network.PacketDistributor;
import net.minecraftforge.network.simple.SimpleChannel;
import net.minecraftforge.registries.DeferredRegister;
import net.minecraftforge.registries.ForgeRegistries;
import net.minecraftforge.registries.RegistryObject;

@Mod(Galeveil.ID)
@Mod.EventBusSubscriber(modid=Galeveil.ID)
public final class Galeveil {
    public static final String ID = "galeveil";
    public static ResourceLocation id(String name) { return ResourceLocation.fromNamespaceAndPath(ID, name); }

    // Old clients rely on one-shot audio packets and cannot follow a 1.1 fuse.
    private static final String VERSION = "2";
    private static final SimpleChannel CHANNEL = NetworkRegistry.newSimpleChannel(
            id("wind"), () -> VERSION, VERSION::equals, VERSION::equals);

    private static final DeferredRegister<SoundEvent> SOUNDS = DeferredRegister.create(ForgeRegistries.SOUND_EVENTS, ID);
    private static RegistryObject<SoundEvent> sound(String path) {
        return SOUNDS.register(path, () -> SoundEvent.createVariableRangeEvent(id(path)));
    }
    public static final RegistryObject<SoundEvent> INHALE = sound("inhale"), SQUALL = sound("squall"),
            PEEP = sound("peep"), FADE = sound("fade");

    public Galeveil(FMLJavaModLoadingContext contextMod) {
        SOUNDS.register(contextMod.getModEventBus());
        CHANNEL.messageBuilder(Pulse.class, 0, NetworkDirection.PLAY_TO_CLIENT)
                .encoder(Pulse::write).decoder(Pulse::read)
                .consumerMainThread((p, context) -> Gusts.release(p.x, p.y, p.z, p.charged))
                .add();
    }

    private record Pulse(double x, double y, double z, boolean charged) {
        void write(FriendlyByteBuf out) {
            out.writeDouble(x); out.writeDouble(y); out.writeDouble(z); out.writeBoolean(charged);
        }
        static Pulse read(FriendlyByteBuf in) {
            return new Pulse(in.readDouble(), in.readDouble(), in.readDouble(), in.readBoolean());
        }
    }
    static void burst(ServerLevel level, double x, double y, double z, boolean charged) {
        Pulse cue = new Pulse(x, y, z, charged);
        for (var player : level.players()) {
            if (player.distanceToSqr(x,y,z) < 4096)
                CHANNEL.send(PacketDistributor.PLAYER.with(() -> player), cue);
        }
    }
    @SubscribeEvent
    public static void voice(PlayLevelSoundEvent event) {
        if (event.getSound() == null) return;
        var original = event.getSound().value();
        if (original == SoundEvents.CREEPER_PRIMED) {
            // The client binds wind to the synced fuse direction. Suppress only
            // a vanilla creeper's one-shot sound at that creeper's position.
            if (event instanceof PlayLevelSoundEvent.AtPosition at
                    && event.getSource()==SoundSource.HOSTILE && event.getLevel() instanceof ServerLevel level) {
                var p=at.getPosition();
                if (!level.getEntitiesOfClass(Creeper.class,AABB.ofSize(p,.12,.12,.12),
                        c->c.getType()==EntityType.CREEPER && c.getSwellDir()>0
                                && c.position().distanceToSqr(p)<.0001).isEmpty())
                    event.setCanceled(true);
            }
        } else if (original == SoundEvents.CREEPER_HURT) {
            event.setSound(Holder.direct(PEEP.get()));
        } else if (original == SoundEvents.CREEPER_DEATH) {
            event.setSound(Holder.direct(FADE.get()));
        }
    }
}

