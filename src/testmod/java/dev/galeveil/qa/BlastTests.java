package dev.galeveil.qa;

import com.mojang.logging.LogUtils;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.util.Mth;
import net.minecraft.world.Difficulty;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.animal.Cow;
import net.minecraft.world.entity.decoration.GlowItemFrame;
import net.minecraft.world.entity.decoration.ItemFrame;
import net.minecraft.world.entity.decoration.LeashFenceKnotEntity;
import net.minecraft.world.entity.decoration.Painting;
import net.minecraft.world.entity.decoration.PaintingVariants;
import net.minecraft.world.entity.monster.Creeper;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Explosion;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.ChestBlockEntity;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.level.ExplosionEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;

/** Test-only source set. Each chamber is 21 x 5 x 21, with a stone floor at relative y = 1. */
@GameTestHolder("galeveil")
@PrefixGameTestTemplate(false)
public final class BlastTests {
    private static final String ROOM = "blast_chamber";
    private static final BlockPos CENTER = new BlockPos(10, 2, 10);

    @GameTest(template = ROOM)
    public static void normalCreeper(GameTestHelper h) {
        verifyBlast(h, false);
    }

    @GameTest(template = ROOM)
    public static void chargedCreeper(GameTestHelper h) {
        verifyBlast(h, true);
    }

    private static void checkRules(GameTestHelper h) {
        h.assertTrue(h.getLevel().getGameRules().getBoolean(GameRules.RULE_MOBGRIEFING),
                "This control requires mobGriefing=true; the mod must leave the rule untouched");
    }

    private static Cow target(GameTestHelper h, int dx) {
        Cow cow = h.spawnWithNoFreeWill(EntityType.COW, CENTER.offset(dx, 0, 0));
        cow.getAttribute(Attributes.MAX_HEALTH).setBaseValue(128);
        cow.setHealth(128);
        return cow;
    }

    private static void verifyBlast(GameTestHelper h, boolean charged) {
        // The disposable GameTest world can inherit a previous run's saved difficulty.
        if (h.getLevel().getServer() instanceof net.minecraft.gametest.framework.GameTestServer server) {
            Difficulty expected = Boolean.getBoolean("galeveil.hardQA") ? Difficulty.HARD :
                    Boolean.getBoolean("galeveil.normalQA") ? Difficulty.NORMAL : Difficulty.EASY;
            server.setDifficulty(expected,true);
            h.assertTrue(h.getLevel().getDifficulty()==expected, "Expected test world difficulty " + expected);
        }
        checkRules(h);
        h.assertBlockPresent(Blocks.STONE, CENTER.below());
        h.setBlock(CENTER.below(), Blocks.GLASS);
        h.setBlock(CENTER.north(), Blocks.CHEST);
        ((ChestBlockEntity) h.getBlockEntity(CENTER.north())).setItem(4, new ItemStack(Items.DIAMOND));
        h.setBlock(CENTER.south(), Blocks.TNT);
        for (int dz = -1; dz <= 1; dz++) {
            for (int dy = 0; dy <= 2; dy++) h.setBlock(CENTER.offset(-1, dy, dz), Blocks.GLASS);
        }
        h.setBlock(CENTER.north(2).above(), Blocks.OAK_PLANKS);
        var frame = new ItemFrame(h.getLevel(), h.absolutePos(CENTER.north().above()), Direction.SOUTH);
        frame.setItem(new ItemStack(Items.CLOCK), false);
        h.assertTrue(frame.survives() && h.getLevel().addFreshEntity(frame), "Frame fixture did not attach");
        var stand = h.spawn(EntityType.ARMOR_STAND, CENTER.east(2).south(2));
        var rail = CENTER.east(2).north(2);
        h.setBlock(rail, Blocks.RAIL);
        var cart = h.spawn(EntityType.TNT_MINECART, rail);

        Cow exposed = target(h, 3);
        Cow sheltered = target(h, -3);
        Cow distant = target(h, 8);
        var source = h.spawnWithNoFreeWill(EntityType.CREEPER, CENTER);
        if (charged) {
            // Use the real lightning handler without spawning a second, uncontrolled lightning strike.
            source.thunderHit(h.getLevel(), EntityType.LIGHTNING_BOLT.create(h.getLevel()));
            source.clearFire();
        }
        h.assertTrue(source.isPowered() == charged, "Incorrect creeper charge state");
        h.assertTrue(Explosion.getSeenPercent(source.position(), exposed) == 1,
                "Exposed target was not fully visible");
        h.assertTrue(Explosion.getSeenPercent(source.position(), sheltered) == 0,
                "Glass wall did not provide full cover");
        var probe = new PlayerProbe(h, source, charged ? 9 : 3);
        MinecraftForge.EVENT_BUS.register(probe);
        source.ignite();

        h.runAfterDelay(34, () -> {
            MinecraftForge.EVENT_BUS.unregister(probe);
            checkRules(h);
            h.assertTrue(source.isRemoved(), "Creeper did not complete its vanilla fuse");
            probe.verify(h, charged);
            // Unarmored, unobstructed vanilla damage at three blocks. Complete cover leaves 1 HP damage.
            h.assertTrue(128 - exposed.getHealth() == (charged ? 56 : 16),
                    "Wrong direct damage at 3 blocks: " + (128 - exposed.getHealth()));
            h.assertTrue(sheltered.getHealth() == 127, "Unexpected damage through cover");
            h.assertTrue((distant.getHealth() < 128) == charged, "Incorrect blast range at 8 blocks");
            h.assertTrue(exposed.getLastDamageSource() != null
                    && exposed.getLastDamageSource().is(DamageTypeTags.IS_EXPLOSION)
                    && exposed.getLastDamageSource().getDirectEntity() == source, "Damage attribution was lost");
            h.assertBlockPresent(Blocks.GLASS, CENTER.below());
            h.assertBlockPresent(Blocks.GLASS, CENTER.west());
            h.assertBlockPresent(Blocks.TNT, CENTER.south());
            h.assertEntityNotPresent(EntityType.TNT);
            h.assertBlockPresent(Blocks.CHEST, CENTER.north());
            h.assertContainerContains(CENTER.north(), Items.DIAMOND);
            h.assertBlockPresent(Blocks.OAK_PLANKS, CENTER.north(2).above());
            h.assertTrue(frame.isAlive() && frame.getItem().is(Items.CLOCK), "Item frame or contents lost");
            h.assertTrue(stand.isAlive(), "Armor stand destroyed");
            h.assertBlockPresent(Blocks.RAIL, rail);
            h.assertTrue(cart.isAlive() && !cart.isPrimed(), "Parked TNT minecart primed or destroyed");
            h.succeed();
        });
    }

    /**
     * A GameTest mock survival Player has no connection and cannot join ServerLevel as a ServerPlayer.
     * Add only this target to this source's candidate list before protection listeners run. Vanilla
     * calculates real exposure, damage, velocity and the hitPlayers value used for the network packet.
     * The three cows above separately cover the actual world query, including entities outside range.
     */
    public static final class PlayerProbe {
        private final Creeper source;
        private final Player player;
        private Explosion blast;
        private int count;
        private boolean traced;

        PlayerProbe(GameTestHelper h, Creeper source, int distance) {
            this.source = source;
            player = h.makeMockSurvivalPlayer();
            player.setPos(source.position().add(distance, 0, 0));
        }

        @SubscribeEvent(priority = EventPriority.HIGHEST)
        public void addCandidate(ExplosionEvent.Detonate event) {
            if (event.getExplosion().getDirectSourceEntity() != source) return;
            blast = event.getExplosion();
            count++;
            traced = event.getAffectedBlocks().contains(source.blockPosition().below());
            event.getAffectedEntities().add(player);
        }

        void verify(GameTestHelper h, boolean charged) {
            h.assertTrue(count == 1, "Expected one real explosion, got " + count);
            h.assertTrue(traced, "Glass below creeper was never exposed to the blast");
            h.assertTrue(blast.getToBlow().isEmpty(), "Destroyed block list reached client packet");
            Vec3 impulse = blast.getHitPlayers().get(player);
            // GameTestServer's initial LevelSettings can differ from the loaded world's difficulty.
            // At distances 3/9, exposure is 1 and the raw damage is 16/14; Player.hurt alone scales it.
            var difficulty = h.getLevel().getDifficulty();
            float raw = charged ? 14 : 16;
            float damage = switch (difficulty) {
                case EASY -> Math.min(raw / 2 + 1, raw);
                case NORMAL -> raw;
                case HARD -> raw * 1.5f;
                case PEACEFUL -> throw new IllegalStateException("Creeper tests need a non-peaceful world");
            };
            float expectedHp = Math.max(0, 20 - damage);
            h.assertTrue(player.getHealth() == expectedHp, "Wrong survival HP on " + difficulty
                    + ": expected " + expectedHp + ", got " + player.getHealth());
            h.assertTrue(impulse != null && impulse.x > 0 && impulse.y > 0
                    && Math.abs(impulse.length() - (charged ? 0.25 : 0.5)) < 1e-6, "Wrong packet impulse: " + impulse);
            // On lethal damage Player.die adds a separate tumbling motion before
            // Explosion adds its impulse. Check both vectors, including on Hard.
            float angle=(player.getHurtDir()+player.getYRot())*Mth.DEG_TO_RAD;
            Vec3 deathMotion=expectedHp==0 ? new Vec3(-.1f*Mth.cos(angle),.1f,-.1f*Mth.sin(angle)) : Vec3.ZERO;
            h.assertTrue(impulse.add(deathMotion).distanceTo(player.getDeltaMovement()) < 1e-6,
                    "Wrong velocity: " + player.getDeltaMovement()+" expected "+impulse.add(deathMotion));
            LogUtils.getLogger().info("[Galeveil QA] difficulty={}, charged={}, distance={}, mock survival HP={}, impulse={}, blocks={}",
                    difficulty, charged, charged ? 9 : 3, player.getHealth(), impulse, blast.getToBlow().size());
        }
    }

    @GameTest(template = ROOM)
    public static void reversibleSwell(GameTestHelper h) {
        var source = h.spawn(EntityType.CREEPER, CENTER);
        var player = h.makeMockSurvivalPlayer();
        var start = source.position();
        player.setPos(start.add(2, 0, 0));
        source.setTarget(player);
        h.runAfterDelay(14, () -> {
            h.assertTrue(source.getSwelling(1) > 0.25f, "Creeper did not begin swelling");
            player.setPos(start.add(9, 0, 9));
        });
        h.runAfterDelay(40, () -> {
            h.assertTrue(source.isAlive() && source.getSwelling(1) == 0, "Cancelled fuse did not reset");
            h.assertTrue(source.distanceToSqr(player) < start.distanceToSqr(player.position()) - 1,
                    "Creeper did not resume chasing after the target retreated");
            h.succeed();
        });
    }

    @GameTest(template = ROOM)
    public static void deathDuringFuse(GameTestHelper h) {
        var witness = target(h, 3);
        var source = h.spawnWithNoFreeWill(EntityType.CREEPER, CENTER);
        source.ignite();
        h.runAfterDelay(8, () -> source.hurt(h.getLevel().damageSources().genericKill(), 100));
        h.runAfterDelay(40, () -> {
            h.assertTrue(source.isRemoved() && witness.getHealth() == 128, "Unexpected death blast");
            h.succeed();
        });
    }

    @GameTest(template = ROOM)
    public static void fireChargeShortFuse(GameTestHelper h) {
        checkIgniter(h, true, 12);
    }

    @GameTest(template = ROOM)
    public static void flintAndSteelLongFuse(GameTestHelper h) {
        checkIgniter(h, false, 46);
    }

    private static void checkIgniter(GameTestHelper h, boolean fireCharge, int fuseTicks) {
        checkRules(h);
        h.setBlock(CENTER.below(), Blocks.GLASS);
        var victim = target(h, 3);
        var outside = target(h, -5);
        var source = h.spawnWithNoFreeWill(EntityType.CREEPER, CENTER);
        var tag = source.saveWithoutId(new CompoundTag());
        tag.putShort("Fuse", (short) fuseTicks);
        tag.putByte("ExplosionRadius", (byte) 2);
        source.load(tag);
        source.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SPEED, 120));
        var player = h.makeMockSurvivalPlayer();
        player.setPos(source.position().add(0, 0, 1.5));
        var tool = fireCharge ? new ItemStack(Items.FIRE_CHARGE, 2) : new ItemStack(Items.FLINT_AND_STEEL);
        player.setItemInHand(InteractionHand.MAIN_HAND, tool);
        h.assertTrue(source.interact(player, InteractionHand.MAIN_HAND).consumesAction() && source.isIgnited(),
                "Creeper did not accept vanilla igniter");
        h.assertTrue(fireCharge ? tool.getCount() == 1 : tool.getDamageValue() == 1, "Wrong igniter cost");
        player.setPos(source.position().add(0, 0, 8));
        h.runAfterDelay(fuseTicks - 2, () -> {
            h.assertTrue(source.isAlive() && source.isIgnited() && victim.getHealth() == 128,
                    "Forced ignition ended prematurely");
        });
        h.runAfterDelay(fuseTicks + 2, () -> {
            h.assertTrue(source.isRemoved(), "Custom fuse did not complete on schedule");
            // Vanilla radius 2 gives floor((0.25^2 + 0.25) * 14 + 1) = 5 damage at 3 blocks.
            h.assertTrue(victim.getHealth() == 123 && outside.getHealth() == 128, "Custom radius changed");
            h.assertEntityPresent(EntityType.AREA_EFFECT_CLOUD);
            h.assertBlockPresent(Blocks.GLASS, CENTER.below());
            h.succeed();
        });
    }

    @GameTest(template = ROOM)
    public static void chargedBlastDropsOneHead(GameTestHelper h) {
        checkRules(h);
        h.setBlock(CENTER.below(), Blocks.GLASS);
        var east = h.spawnWithNoFreeWill(EntityType.CREEPER, CENTER.east(2));
        var west = h.spawnWithNoFreeWill(EntityType.CREEPER, CENTER.west(2));
        var source = h.spawnWithNoFreeWill(EntityType.CREEPER, CENTER);
        source.thunderHit(h.getLevel(), EntityType.LIGHTNING_BOLT.create(h.getLevel()));
        source.clearFire();
        h.assertTrue(source.canDropMobsSkull(), "Charged source was ineligible for skull loot");
        source.ignite();
        h.runAfterDelay(34, () -> {
            h.assertTrue(source.isRemoved() && !east.isAlive() && !west.isAlive(), "Charged blast not lethal");
            h.assertTrue(!source.canDropMobsSkull(), "Skull budget not consumed");
            h.assertItemEntityCountIs(Items.CREEPER_HEAD, CENTER, 5, 1);
            h.assertBlockPresent(Blocks.GLASS, CENTER.below());
            h.succeed();
        });
    }

    @GameTest(template = ROOM)
    public static void mountedDecorationsSurvive(GameTestHelper h) {
        checkRules(h);
        var level = h.getLevel();
        var wall = CENTER.north(2).above();
        h.setBlock(wall, Blocks.BIRCH_PLANKS);
        h.setBlock(wall.east(), Blocks.BIRCH_PLANKS);
        var art = new Painting(level, h.absolutePos(wall.south()), Direction.SOUTH,
                level.registryAccess().registryOrThrow(Registries.PAINTING_VARIANT)
                        .getHolderOrThrow(PaintingVariants.KEBAB));
        h.assertTrue(art.survives() && level.addFreshEntity(art), "Painting fixture did not attach");
        var glow = new GlowItemFrame(level, h.absolutePos(wall.south().east()), Direction.SOUTH);
        glow.setItem(new ItemStack(Items.EMERALD), false);
        h.assertTrue(glow.survives() && level.addFreshEntity(glow), "Glowing frame did not attach");
        h.setBlock(CENTER.south(), Blocks.OAK_FENCE);
        var knot = LeashFenceKnotEntity.getOrCreateKnot(level, h.absolutePos(CENTER.south()));
        var source = h.spawnWithNoFreeWill(EntityType.CREEPER, CENTER);
        source.ignite();
        h.runAfterDelay(34, () -> {
            h.assertTrue(source.isRemoved(), "No blast reached decorations");
            h.assertTrue(art.isAlive() && knot.isAlive(), "Hanging decoration destroyed");
            h.assertTrue(glow.isAlive() && glow.getItem().is(Items.EMERALD), "Glowing frame or contents lost");
            h.assertBlockPresent(Blocks.OAK_FENCE, CENTER.south());
            h.assertBlockPresent(Blocks.BIRCH_PLANKS, wall);
            h.assertBlockPresent(Blocks.BIRCH_PLANKS, wall.east());
            h.succeed();
        });
    }

    @GameTest(template = ROOM)
    public static void vanillaTntStillBreaksGlass(GameTestHelper h) {
        h.setBlock(CENTER.below(), Blocks.GLASS);
        var tnt = h.spawn(EntityType.TNT, CENTER);
        tnt.setFuse(4);
        h.runAfterDelay(10, () -> {
            h.assertTrue(tnt.isRemoved(), "TNT did not explode");
            h.assertBlockNotPresent(Blocks.GLASS, CENTER.below());
            h.succeed();
        });
    }

    @GameTest(template = ROOM)
    public static void otherMobStillBreaksGlass(GameTestHelper h) {
        checkRules(h);
        h.setBlock(CENTER.below(), Blocks.GLASS);
        var source = h.spawnWithNoFreeWill(EntityType.SILVERFISH, CENTER);
        h.getLevel().explode(source, source.getX(), source.getY(), source.getZ(), 3, Level.ExplosionInteraction.MOB);
        h.assertBlockNotPresent(Blocks.GLASS, CENTER.below());
        checkRules(h);
        h.succeed();
    }
}
