package dev.galeveil.qa;

import com.mojang.blaze3d.platform.NativeImage;
import net.minecraft.client.CameraType;
import net.minecraft.client.Minecraft;
import net.minecraft.client.ParticleStatus;
import net.minecraft.client.Screenshot;
import net.minecraft.client.gui.screens.AccessibilityOnboardingScreen;
import net.minecraft.client.gui.screens.ReceivingLevelScreen;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.client.server.IntegratedServer;
import net.minecraft.client.tutorial.TutorialSteps;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Difficulty;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.monster.Creeper;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.LevelSettings;
import net.minecraft.world.level.WorldDataConfiguration;
import net.minecraft.world.level.levelgen.WorldOptions;
import net.minecraft.world.level.levelgen.presets.WorldPresets;
import net.minecraft.world.level.storage.LevelResource;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.ScreenEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;

/** Development only. No input simulation, world selection, commands or nonlocal servers. */
@Mod.EventBusSubscriber(modid = "galeveil", value = Dist.CLIENT)
public final class FieldCapture {
    private static final String LEVEL = "GaleveilQA-" + UUID.randomUUID();
    private static final List<CompletableFuture<Void>> WRITES = new ArrayList<>();
    private static final List<Long> TIMES = new ArrayList<>();
    private static final long START = System.nanoTime();
    private static final boolean MOVIE = Boolean.getBoolean("galeveil.movie");
    private static final boolean PLAY = Boolean.getBoolean("galeveil.survival");
    private static final boolean AUDIT = Boolean.getBoolean("galeveil.audit");
    private static AudioAudit audit;
    private static int survivalTime;
    private static volatile boolean armed;
    private static double maxDisplacement;
    private static float lowHp=20;
    private static PreviewMovie movie;
    private static Path worldPath, pictures;
    private static long previous;
    private static boolean started, built, charged, closed;
    private static int settle, frame, gone, phase;
    private static boolean reported;
    private static volatile int subjectId = -1;
    private static String pending;
    private static UUID playerId;
    private static int floor;
    private static final double X = 8.5, Z = 8.5;

    private static final class ClearScreen extends Screen {
        ClearScreen() { super(Component.empty()); }
        @Override public boolean isPauseScreen() { return false; }
        @Override public boolean shouldCloseOnEsc() { return false; }
    }

    // Keep the screen chain open while terrain loads so the game never needs
    // to take mouse control during an unattended QA run.
    @SubscribeEvent
    public static void loading(ScreenEvent.Opening event) {
        if (started && !closed && event.getNewScreen() instanceof ReceivingLevelScreen) {
            event.setNewScreen(new ReceivingLevelScreen() {
                @Override public void onClose() { minecraft.setScreen(new ClearScreen()); }
            });
        }
    }

    @SubscribeEvent
    public static void onSound(net.minecraftforge.client.event.sound.PlaySoundEvent e) {
        if (audit != null && !closed) audit.play(e.getSound());
    }

    @SubscribeEvent
    public static void tick(TickEvent.ClientTickEvent event) {
        if (event.phase != TickEvent.Phase.END || closed) return;
        Minecraft mc = Minecraft.getInstance();
        if (System.nanoTime() - START > 240_000_000_000L) {
            System.err.println("[GaleveilQA] timed out at " + mc.screen + " frame " + frame);
            close(mc);
            return;
        }
        if (!started) {
            if (!reported && mc.getOverlay()==null && mc.screen!=null) {
                reported=true;
                com.mojang.logging.LogUtils.getLogger().info("[GaleveilQA] Initial screen {}",mc.screen.getClass().getName());
                for (var warning : net.minecraftforge.fml.ModLoader.get().getWarnings())
                    com.mojang.logging.LogUtils.getLogger().warn("[GaleveilQA] Warning {}",warning.formatToString());
            }
            if (mc.getOverlay() == null &&
                (mc.screen instanceof TitleScreen || mc.screen instanceof AccessibilityOnboardingScreen)
                && ++settle >= 5) open(mc);
            return;
        }
        IntegratedServer server = mc.getSingleplayerServer();
        if (server == null || mc.level == null || mc.player == null || mc.getOverlay() != null) return;
        if (server.isPublished() || !server.getWorldPath(LevelResource.ROOT).toAbsolutePath().normalize().equals(worldPath)) {
            throw new IllegalStateException("Only the newly created QA level can be used for capture");
        }
        if (mc.screen == null) mc.setScreen(new ClearScreen());
        if (!(mc.screen instanceof ClearScreen)) return;
        mc.getToasts().clear();
        mc.options.hideGui = true;
        if (AUDIT) {
            built = true;
            if (audit == null) audit = new AudioAudit(mc,server);
            if (audit.tick(name -> pending=name)) close(mc);
            return;
        }
        if (PLAY) {
            fieldTest(mc,server);
            return;
        }
        if (!built) {
            built = true;
            playerId = mc.player.getUUID();
            server.execute(() -> {
                ServerLevel level = server.overworld();
                floor = level.getMinBuildHeight() + 4;
                level.setWeatherParameters(100000, 0, false, false);
                level.setDayTime(4200);
                new Meadow(level, (int) X, floor, (int) Z).build();
                camera(server, 0.15, 3.42, 1.065);
                spawn(level, false);
            });
            return;
        }
        if (subjectId < 0) return;
        if (mc.level.getEntity(subjectId) instanceof Creeper c) {
            ++frame;
            if (frame == 3) {
                String renderer=mc.getEntityRenderDispatcher().getRenderer(c).getClass().getName();
                com.mojang.logging.LogUtils.getLogger().info("[GaleveilQA] Creeper renderer {}",renderer);
                if (!renderer.equals("dev.galeveil.client.SpiritRenderer")) {
                    close(mc);
                    return;
                }
            }
            if (MOVIE && frame == 45 && !charged) movie = PreviewMovie.start(mc.getMainRenderTarget(), pictures);
            String kind = charged ? "charged" : "normal";
            switch (sceneTick()) {
                case 180 -> {
                    report(mc, kind);
                    pending = kind + "-portrait";
                }
                case 192 -> {
                    mc.options.fov().set(40);
                    server.execute(() -> camera(server, -1.55, 2.73, 1.055));
                }
                case 210 -> pending = kind + "-angle";
                case 218 -> {
                    mc.options.fov().set(46);
                    server.execute(() -> {
                        server.overworld().setDayTime(16100);
                        camera(server, 0.37, 3.20, 1.03);
                    });
                }
                case 258 -> pending = kind + "-night";
                case 263 -> {
                    mc.options.fov().set(charged ? 56 : 52);
                    server.execute(() -> {
                        if (!charged) server.overworld().setDayTime(4200);
                        camera(server, charged ? 1.2 : 0.75, charged ? 6.15 : 4.18, 0.985);
                    });
                }
                case 302 -> pending = kind + "-wide";
                case 308 -> server.execute(() -> ((Creeper)server.overworld().getEntity(subjectId)).ignite());
            }
            if (sceneTick() >= 308) {
                float amount = c.getSwelling(1);
                if (phase == 0 && amount >= .52f) { pending = kind + "-windup"; phase++; }
                if (phase == 1 && amount >= .91f) { pending = kind + "-fuse"; phase++; }
            }
            return;
        }
        if (sceneTick() < 308) return; // Wait for the spawn packet.
        String kind = charged ? "charged" : "normal";
        switch (++gone) {
            case 2, 5, 9 -> pending = kind + "-burst-" + gone;
            case 36 -> pending = kind + "-after";
            case 44 -> {
                if (charged) { close(mc); return; }
                charged = true;
                frame = gone = phase = 0;
                subjectId = -1;
                mc.options.fov().set(38);
                server.execute(() -> {
                    server.overworld().setDayTime(4200);
                    camera(server, .15, 3.42, 1.065);
                    spawn(server.overworld(), true);
                });
            }
        }
    }

    private static void fieldTest(Minecraft mc,IntegratedServer server) {
        if (!built) {
            playerId=mc.player.getUUID();
            built=true;
            server.execute(()->{
                ServerLevel level=server.overworld();
                floor=level.getMinBuildHeight()+4;
                level.getGameRules().getRule(GameRules.RULE_NATURAL_REGENERATION).set(false,server);
                level.setDayTime(4200);
                new Meadow(level,(int)X,floor,(int)Z).build();
                level.setBlockAndUpdate(net.minecraft.core.BlockPos.containing(X,floor-1,Z),
                        net.minecraft.world.level.block.Blocks.GLASS.defaultBlockState());
                var player=server.getPlayerList().getPlayer(playerId);
                player.setGameMode(GameType.SURVIVAL);
                player.setHealth(20);
                camera(server,0,3.0,1.04);
                spawn(level,false);
                armed=true;
            });
            return;
        }
        if(!armed) return;
        survivalTime++;
        if(survivalTime==90){
            System.out.println("[GaleveilQA] before HP="+mc.player.getHealth()+" Z="+mc.player.getZ());
            server.execute(()->((Creeper)server.overworld().getEntity(subjectId)).ignite());
        }
        if(survivalTime==98){ mc.options.hideGui=false; pending="survival-before"; }
        if(survivalTime>=110){
            maxDisplacement=Math.max(maxDisplacement,mc.player.getZ()-(Z+3));
            lowHp=Math.min(lowHp,mc.player.getHealth());
        }
        if(survivalTime==125)pending="survival-impulse";
        if(survivalTime==158)pending="survival-after";
        if(survivalTime==165){
            boolean glass=mc.level.getBlockState(net.minecraft.core.BlockPos.containing(X,floor-1,Z))
                    .is(net.minecraft.world.level.block.Blocks.GLASS);
            boolean passed=lowHp==4 && maxDisplacement>.2 && glass && mc.level.getEntity(subjectId)==null;
            System.out.println("[GaleveilQA] SURVIVAL "+(passed?"PASS":"FAIL")+
                    " minHP="+lowHp+" deltaZ="+maxDisplacement+" glass="+glass);
            close(mc);
        }
    }
    private static void open(Minecraft mc) {
        Path base = mc.gameDirectory.toPath().toAbsolutePath().normalize();
        Path saves = mc.getLevelSource().getBaseDir().toAbsolutePath().normalize();
        worldPath = saves.resolve(LEVEL);
        pictures = base.resolve("screenshots");
        if (!base.endsWith("run-capture") || !saves.equals(base.resolve("saves")) ||
            Files.exists(worldPath) || Files.isSymbolicLink(saves) || Files.isSymbolicLink(pictures)) {
            throw new IllegalStateException("Use an isolated run-capture working directory");
        }
        started = true;
        try { Files.createDirectories(pictures); }
        catch (IOException ex) { throw new UncheckedIOException(ex); }
        mc.options.pauseOnLostFocus = false;
        mc.options.tutorialStep = TutorialSteps.NONE;
        mc.options.hideGui = true;
        mc.options.renderDebug = false;
        mc.options.bobView().set(false);
        mc.options.gamma().set(.72);
        mc.options.particles().set(ParticleStatus.ALL);
        mc.options.renderDistance().set(7);
        mc.options.simulationDistance().set(5);
        mc.options.fov().set(35);
        mc.options.setCameraType(CameraType.FIRST_PERSON);
        mc.gameRenderer.setRenderHand(false);
        mc.gameRenderer.setRenderBlockOutline(false);
        GameRules rules = new GameRules();
        rules.getRule(GameRules.RULE_DAYLIGHT).set(false, null);
        rules.getRule(GameRules.RULE_WEATHER_CYCLE).set(false, null);
        rules.getRule(GameRules.RULE_DOMOBSPAWNING).set(false, null);
        rules.getRule(GameRules.RULE_DO_TRADER_SPAWNING).set(false, null);
        System.out.println("[GaleveilQA] opening " + worldPath);
        mc.createWorldOpenFlows().createFreshLevel(LEVEL,
                new LevelSettings(LEVEL, GameType.CREATIVE, false, Difficulty.NORMAL, false,
                        rules, WorldDataConfiguration.DEFAULT),
                new WorldOptions(7391L, false, false),
                access -> access.registryOrThrow(Registries.WORLD_PRESET)
                        .getOrThrow(WorldPresets.FLAT).createWorldDimensions());
    }

    private static void spawn(ServerLevel level, boolean powered) {
        Creeper creeper = EntityType.CREEPER.create(level);
        if (powered) {
            CompoundTag tag = creeper.saveWithoutId(new CompoundTag());
            tag.putBoolean("powered", true);
            creeper.load(tag);
        }
        creeper.setNoAi(true);
        creeper.setPersistenceRequired();
        creeper.moveTo(X, floor, Z, 0, 0);
        creeper.setYBodyRot(0);
        creeper.setYHeadRot(0);
        if (!level.addFreshEntity(creeper)) throw new IllegalStateException("Failed to spawn QA creeper");
        subjectId = creeper.getId();
        System.out.println("[GaleveilQA] spawned " + subjectId + " powered=" + creeper.isPowered());
    }

    private static void camera(IntegratedServer server, double dx, double dz, double aim) {
        ServerPlayer camera = server.getPlayerList().getPlayer(playerId);
        float yaw = (float)(180 - Math.toDegrees(Math.atan2(dx, dz)));
        float pitch = (float)Math.toDegrees(Math.atan2(camera.getEyeHeight() - aim, Math.hypot(dx, dz)));
        camera.teleportTo(server.overworld(), X + dx, floor, Z + dz, yaw, pitch);
    }

    // Give each portrait 2.8 seconds after the benchmark, without changing
    // the camera cuts or the fuse and explosion timings in the original run.
    private static int sceneTick() {
        return !MOVIE || frame <= 180 ? frame : Math.max(181, frame - 56);
    }

    @SubscribeEvent
    public static void render(TickEvent.RenderTickEvent event) {
        if (event.phase != TickEvent.Phase.END || closed || !built) return;
        if (audit != null) audit.render();
        if (frame >= 100 && frame < 180) {
            long now = System.nanoTime();
            if (previous != 0) TIMES.add(now - previous);
            previous = now;
        }
        if (movie != null) {
            movie.sample(Minecraft.getInstance().getMainRenderTarget(), charged, frame,
                    sceneTick() + gone, event.renderTickTime);
        }
        if (pending == null) return;
        Path path = pictures.resolve("galeveil-" + pending + ".png");
        pending = null;
        NativeImage image = Screenshot.takeScreenshot(Minecraft.getInstance().getMainRenderTarget());
        WRITES.add(CompletableFuture.runAsync(() -> {
            try (image) {
                image.writeToFile(path);
                System.out.println("[GaleveilQA] saved " + path.getFileName());
            } catch (IOException ex) { throw new UncheckedIOException(ex); }
        }));
    }

    private static void report(Minecraft mc, String kind) {
        if (TIMES.isEmpty()) return;
        TIMES.sort(null);
        double seconds = TIMES.stream().mapToLong(Long::longValue).sum() / 1e9;
        int n = TIMES.size();
        System.out.println(String.format(Locale.ROOT,
                "[GaleveilQA] %s portrait %dx%d 7 chunks vsync=%s cap=%d, %d frames / %.2f s = %.1f fps, median %.2f ms p95 %.2f ms max %.2f ms",
                kind, mc.getMainRenderTarget().width, mc.getMainRenderTarget().height, mc.options.enableVsync().get(),
                mc.options.framerateLimit().get(), n, seconds, n / seconds, TIMES.get(n / 2) / 1e6,
                TIMES.get(n * 95 / 100) / 1e6, TIMES.get(n - 1) / 1e6));
        TIMES.clear();
        previous = 0;
    }

    private static void close(Minecraft mc) {
        closed = true;
        if (movie != null) movie.close();
        WRITES.forEach(CompletableFuture::join);
        System.out.println("[GaleveilQA] closing, wrote " + WRITES.size() + " screenshots");
        mc.stop();
    }
}
