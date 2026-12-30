package dev.galeveil.qa;

import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.client.resources.sounds.TickableSoundInstance;
import net.minecraft.client.server.IntegratedServer;
import net.minecraft.client.sounds.SoundEventListener;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.monster.Creeper;
import net.minecraft.world.level.block.Blocks;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.UUID;
import java.util.function.Consumer;

/** An opt-in test instrument, excluded from the distributed mod. Coordinates in
 * the reports are relative to the stationary listener, looking toward -Z.
 * The engine listener confirms dispatch within the attenuation radius, not SPL. */
final class AudioAudit {
    private final Minecraft mc;
    private final IntegratedServer server;
    private final UUID player;
    private final List<SoundInstance> starts = new ArrayList<>(), heard = new ArrayList<>();
    private final List<Long> frames = new ArrayList<>();
    private final List<Creeper> actors = new ArrayList<>(); // accessed only on server
    private final SoundEventListener listener = (s,evt) -> {
        if (inhale(s)) heard.add(s);
    };
    private int t, failures, floor, vanilla;
    private int stopTime;
    private long lastFrame;
    private volatile boolean ready;
    private static final double X=8.5,Z=8.5;
    private static final int[][] DIRECTIONS = {{0,-3},{0,3},{-3,0},{3,0}};
    private static final int[][] FRONT = {{0,-3}}, WALL = {{0,-4}}, DISTANT = {{0,-12}};

    AudioAudit(Minecraft mc,IntegratedServer server) {
        this.mc=mc; this.server=server; player=mc.player.getUUID();
        mc.options.fov().set(56);
        mc.getSoundManager().addListener(listener);
        server.execute(()-> {
            ServerLevel level=server.overworld();
            floor=level.getMinBuildHeight()+4;
            level.setWeatherParameters(20000,0,false,false);
            level.setDayTime(18000);
            server.getPlayerList().getPlayer(player).teleportTo(level,X,floor,Z,180,8);
            spawn(0,-3);
            ready=true;
        });
    }
    private void spawn(int dx,int dz) {
        ServerLevel l=server.overworld();
        Creeper c=EntityType.CREEPER.create(l);
        c.setNoAi(true);
        c.setPersistenceRequired();
        c.moveTo(X+dx,floor,Z+dz,0,0);
        c.setYBodyRot(0);
        c.setYHeadRot(0);
        if(!l.addFreshEntity(c)) throw new IllegalStateException("Audit spawn failed");
        actors.add(c);
    }
    private void clear(){
        for(Creeper c:actors) if(!c.isRemoved())c.discard();
        actors.clear();
    }
    private static boolean inhale(SoundInstance s){
        return s!=null && s.getLocation().toString().equals("galeveil:inhale");
    }
    private static void log(String fmt,Object...args){
        System.out.printf(Locale.ROOT,"[GaleveilQA] "+fmt+"%n",args);
    }
    void play(SoundInstance s) {
        if(s==null) return;
        if(s.getLocation().toString().equals("minecraft:entity.creeper.primed")) vanilla++;
        if(!inhale(s))return;
        starts.add(s);
        // getVolume() is safe only after Minecraft resolves the sound.
        log("start tick=%d offset=%.2f,%.2f,%.2f class=%s",t,s.getX()-X,s.getY()-floor,s.getZ()-Z,s.getClass().getSimpleName());
    }
    private void begin() {
        starts.clear();
        heard.clear();
        server.execute(()->actors.forEach(c->c.setSwellDir(1)));
    }
    private void cancel(){
        stopTime=t;
        server.execute(()->actors.forEach(c->c.setSwellDir(-1)));
    }
    private boolean running(SoundInstance s) {
        return s instanceof TickableSoundInstance tick && !tick.isStopped() && mc.getSoundManager().isActive(s);
    }
    private void check(boolean ok,String name){
        if(!ok) { failures++; log("FAILED %s tick=%d",name,t); }
    }
    private void active(String tag,int[][] positions) {
        int live=0;
        for(SoundInstance s:heard) if(running(s)) live++;
        log("active %s starts=%d inRange=%d running=%d",tag,starts.size(),heard.size(),live);
        check(heard.size()==positions.length && live==positions.length,tag+" voices");
        check(starts.size()==positions.length,tag+" duplicate or out-of-range");
        for(int[] xy:positions){
            long count=heard.stream().filter(s->Math.abs(s.getX()-X-xy[0])<.15 && Math.abs(s.getZ()-Z-xy[1])<.15
                    && !s.isRelative() && s.getSource()==SoundSource.HOSTILE &&
                    s.getAttenuation()==SoundInstance.Attenuation.LINEAR).count();
            check(count==1,tag+" positional");
        }
        for(SoundInstance s:heard)log("%s xyz=%.2f,%.2f,%.2f gain=%.3f pitch=%.3f radius=%d",tag,
                s.getX()-X,s.getY()-floor,s.getZ()-Z,s.getVolume(),s.getPitch(),s.getSound().getAttenuationDistance());
    }
    private void stopped(String tag) {
        long remaining=heard.stream().filter(this::running).count();
        long stopped=heard.stream().filter(s->s instanceof TickableSoundInstance tick && tick.isStopped()).count();
        log("stop %s stopped=%d running=%d",tag,stopped,remaining);
        check(remaining==0 && !heard.isEmpty() && stopTime==0,tag+" stop");
        stopTime=0;
    }
    private void wall(boolean place){
        for(int i=-1;i<=1;i++)for(int j=0;j<3;j++)
            server.overworld().setBlockAndUpdate(BlockPos.containing(X+i,floor+j,Z-2),
                    (place?Blocks.STONE:Blocks.AIR).defaultBlockState());
    }
    void render() {
        if(t<268 || t>=348)return;
        long now=System.nanoTime();
        if(lastFrame!=0)frames.add(now-lastFrame);
        lastFrame=now;
    }
    boolean tick(Consumer<String> shot) {
        if(!ready)return false;
        ++t;
        if(stopTime!=0 && !heard.isEmpty() && heard.stream().noneMatch(this::running)) {
            log("voices stopped %d client ticks after server command (including local sync)",t-stopTime);
            stopTime=0;
        }
        switch(t){
            case 67 -> shot.accept("audit-near-night");
            case 78 -> begin();
            case 87 -> active("front",FRONT);
            case 90 -> cancel();
            case 98 -> stopped("cancel");
            case 99 -> begin();
            case 107 -> active("rearm",FRONT);
            case 108 -> server.execute(()->actors.get(0).teleportTo(X+2,floor,Z-3));
            case 117 -> active("moving",new int[][]{{2,-3}});
            case 119 -> {
                stopTime=t;
                server.execute(()->actors.get(0).hurt(server.overworld().damageSources().genericKill(),100));
            }
            case 132 -> stopped("kill");
            case 135 -> server.execute(()->{clear();for(int[] xy:DIRECTIONS)spawn(xy[0],xy[1]);});
            case 146 -> begin();
            case 155 -> {
                active("four",DIRECTIONS);
                check(heard.stream().allMatch(s->Math.abs(s.getVolume()-.25f)<.01f),"group volume");
            }
            case 158 -> cancel();
            case 166 -> stopped("four");
            case 168 -> server.execute(()->{ clear();spawn(0,-12);spawn(0,-24); });
            case 180 -> shot.accept("audit-far-night");
            case 185 -> begin();
            case 194 -> active("distance",DISTANT);
            case 197 -> cancel();
            case 205 -> stopped("distance");
            case 207 -> server.execute(()->{ clear();wall(true);spawn(0,-4); });
            case 216 -> shot.accept("audit-wall");
            case 221 -> begin();
            case 230 -> active("wall",WALL);
            case 233 -> cancel();
            case 241 -> stopped("wall");
            case 244 -> {
                mc.options.fov().set(74);
                server.execute(()->{
                    clear(); wall(false);
                    server.overworld().setDayTime(4800);
                    server.getPlayerList().getPlayer(player).teleportTo(server.overworld(),X,floor+5,Z,180,32);
                    var p=server.getPlayerList().getPlayer(player);
                    p.getAbilities().flying=true;
                    p.onUpdateAbilities();
                    for(int row=0;row<4;row++)for(int col=0;col<6;col++)spawn(col*2-5,-5-3*row);
                });
            }
            case 348 -> {
                List<Creeper> group=mc.level.getEntitiesOfClass(Creeper.class,mc.player.getBoundingBox().inflate(30));
                long visible=group.stream().filter(c->mc.getEntityRenderDispatcher().getRenderer(c).getClass()
                        .getName().equals("dev.galeveil.client.SpiritRenderer")).count();
                check(visible==24 && !frames.isEmpty(),"crowd");
                frames.sort(null);
                int n=frames.size();
                if(n>0)log("crowd spirits=%d frames=%d fps=%.1f median=%.2fms p95=%.2fms max=%.2fms",
                        visible,n,n*1e9/frames.stream().mapToLong(i->i).sum(),frames.get(n/2)/1e6,
                        frames.get(n*95/100)/1e6,frames.get(n-1)/1e6);
                shot.accept("audit-crowd");
            }
            case 355 -> begin();
            case 365 -> {
                long playing=heard.stream().filter(this::running).count();
                log("group of 24 starts=%d inRange=%d running=%d",starts.size(),heard.size(),playing);
                check(starts.size()==8 && playing==8 && heard.stream().allMatch(s->s.getZ()>=Z-8.1),"nearest eight");
                cancel();
            }
            case 373 -> stopped("crowd");
            case 375 -> server.execute(()->{
                clear(); spawn(0,-6); actors.get(0).setSilent(true);
            });
            case 383 -> begin();
            case 395 -> {
                log("silent starts=%d inRange=%d",starts.size(),heard.size());
                check(starts.isEmpty() && heard.isEmpty(),"silent");
                cancel();
            }
            case 400 -> server.execute(()->{clear();for(int[] xy:DIRECTIONS)spawn(xy[0],xy[1]);});
            case 410 -> {
                starts.clear();
                heard.clear();
                server.execute(()->actors.subList(0,2).forEach(c->c.setSwellDir(1)));
            }
            case 417 -> server.execute(()->actors.subList(2,4).forEach(c->c.setSwellDir(1)));
            case 424 -> {
                active("staggered",DIRECTIONS);
                check(heard.stream().allMatch(s->Math.abs(s.getVolume()-1/Math.sqrt(8))<.01),"staggered gain");
                cancel();
            }
            case 433 -> stopped("staggered");
            case 435 -> {
                mc.getSoundManager().removeListener(listener);
                check(vanilla==0,"duplicate vanilla");
                log("AUDIT %s failures=%d vanilla=%d",failures==0?"PASS":"FAIL",failures,vanilla);
                return true;
            }
        }
        return false;
    }
}
