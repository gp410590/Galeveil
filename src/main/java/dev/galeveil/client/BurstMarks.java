package dev.galeveil.client;

import java.lang.ref.WeakReference;
import java.util.ArrayDeque;
import java.util.Iterator;

import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.world.level.Explosion;
import net.minecraft.world.phys.Vec3;

/** Pairs a wind cue with the following vanilla explosion on the client game thread. */
public final class BurstMarks {
    private static final int LIMIT = 128;
    private static final long TTL_NS = 1_000_000_000L;
    private static final ArrayDeque<Mark> pending = new ArrayDeque<>();
    private static WeakReference<ClientLevel> world = new WeakReference<>(null);

    private record Mark(Vec3 center, long created) {}

    private BurstMarks() {}

    public static void mark(double x, double y, double z) {
        Minecraft client = Minecraft.getInstance();
        if (!client.isSameThread() || client.level == null) return;
        if (world.get() != client.level) {
            pending.clear();
            world = new WeakReference<>(client.level);
        }
        long now = System.nanoTime();
        expire(now);
        if (pending.size() >= LIMIT) pending.removeFirst();
        pending.addLast(new Mark(new Vec3(x, y, z), now));
    }

    public static boolean consume(Explosion blast) {
        Minecraft client = Minecraft.getInstance();
        // The integrated server shares the client JVM, but never its game thread.
        if (!client.isSameThread() || client.level == null || client.level != world.get()
                || blast.getDirectSourceEntity() != null || !blast.getToBlow().isEmpty()) {
            return false;
        }
        expire(System.nanoTime());
        // Both packets carry the same three doubles. Never match a nearby TNT blast.
        for (Iterator<Mark> it = pending.iterator(); it.hasNext();) {
            if (it.next().center().equals(blast.getPosition())) {
                it.remove();
                return true;
            }
        }
        return false;
    }

    private static void expire(long now) {
        while (!pending.isEmpty() && now - pending.getFirst().created() > TTL_NS) {
            pending.removeFirst();
        }
    }
}
