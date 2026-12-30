package dev.galeveil.client;

import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import dev.galeveil.Galeveil;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.monster.Creeper;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.RenderLevelStageEvent;
import net.minecraftforge.event.level.LevelEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.joml.Matrix4f;

import java.util.ArrayDeque;
import static java.lang.Math.*;

@Mod.EventBusSubscriber(modid=Galeveil.ID, value=Dist.CLIENT)
public final class Gusts {
    private record Front(Vec3 pos, long tick, boolean charged) {}
    private static final ArrayDeque<Front> WAVES=new ArrayDeque<>();
    private static final RenderType FLOW=RenderType.entityTranslucent(SpiritRenderer.WHITE,false);
    private static final MultiBufferSource.BufferSource WINDS=MultiBufferSource.immediate(new BufferBuilder(262144));

    public static void release(double x,double y,double z,boolean charged) {
        ClientLevel l=Minecraft.getInstance().level;
        if(l==null)return;
        BurstMarks.mark(x,y,z);
        if(WAVES.size()>=32)WAVES.removeFirst();
        WAVES.addLast(new Front(new Vec3(x,y+.95,z),l.getGameTime(),charged));
        l.playLocalSound(x,y+.7,z,Galeveil.SQUALL.get(), SoundSource.HOSTILE,
                charged?3f:2f,charged?.78f:1f,false);
        for(int i=0;i<(charged?48:34);i++){
            double a=2.4*i, speed=.18+.32*abs(sin(i*11.5));
            l.addParticle(i%3==0?ParticleTypes.END_ROD:ParticleTypes.GLOW,
                    x+.2*cos(a),y+.84+.23*sin(i),z+.2*sin(a),
                    speed*cos(a),.07+.18*cos(i*1.4),speed*sin(a));
        }
    }
    @SubscribeEvent public static void unload(LevelEvent.Unload e){
        if(e.getLevel().isClientSide()) WAVES.clear();
    }

    // 'offset' points from the camera to the effect's local origin. Fade only the
    // nearest section of a ribbon when it crosses the eye, not the whole blast.
    private record Brush(Matrix4f pose, VertexConsumer vb, Vec3 offset, int light, int steps) {
        void vertex(double x,double y,double z,int col,double alpha){
            double dx=x+offset.x,dy=y+offset.y,dz=z+offset.z;
            double d2=dx*dx+dy*dy+dz*dz;
            if(d2<2.25)alpha*=Mesh.smooth(.04,2.25,d2);
            vb.vertex(pose,(float)x,(float)y,(float)z).color(col>>16&255,col>>8&255,col&255,
                (int)(max(0,min(1,alpha))*255)).uv(.5f,.5f).overlayCoords(OverlayTexture.NO_OVERLAY)
                .uv2(light).normal(0,1,0).endVertex();
        }
        // Half transparent feathering toward the inner rim of each rotating strip.
        void trail(double start,double span,double radius,double height,double incline,double width,
                   double bend,int color,double alpha){
            double px=0,py=0,pz=0,hx=0,hy=0,hz=0,previous=0;
            for(int i=0;i<=steps;i++){
                double t=(double)i/steps, a=start+t*span;
                double c=cos(a),s=sin(a),f=sin(PI*t);
                double r=radius*(1+.12*t+.033*sin(2*a+incline));
                double y=height+incline*(t-.5)+bend*sin(a);
                double x=r*c,z=r*s,w=width*f;
                double innerX=x-c*w*.75,innerZ=z-s*w*.75,innerY=y+w;
                double opacity=alpha*min(1,4*f)*(.38+t*.62);
                if(i>0){
                    vertex(px,py,pz,color,previous*.15);vertex(x,y,z,color,opacity*.15);
                    vertex(innerX,innerY,innerZ,color,opacity);vertex(hx,hy,hz,color,previous);
                }
                px=x;py=y;pz=z;hx=innerX;hy=innerY;hz=innerZ;previous=opacity;
            }
        }
        void shard(double a,double r,double y,double w,int color,double opacity){
            double x=r*cos(a),z=r*sin(a),dx=sin(a)*w,dz=cos(a)*w;
            for(int i=0;i<4;i++){
                int sign=(i%2==0)?1:-1,up=i<2?1:-1;
                vertex(x,y,z,0xffffef,opacity);
                vertex(x+sign*dx,y,z-sign*dz,color,opacity*.12);
                vertex(x+sign*dx*.24,y+up*w*.36,z-sign*dz*.24,color,opacity*.88);
                vertex(x,y+up*w*1.73,z,color,opacity*.24);
            }
        }
    }

    static void gather(Creeper c,float partial,PoseStack ps,MultiBufferSource src,int light){
        boolean high=c.isPowered();
        double fuse=SpiritRenderer.fuse(c,partial), age=c.tickCount+partial;
        Vec3 eye=Minecraft.getInstance().gameRenderer.getMainCamera().getPosition();
        Vec3 offset=c.getPosition(partial).subtract(eye);
        double d2=offset.lengthSqr();
        boolean idle=fuse<=.01;
        if(idle && d2>=24*24)return;
        double charge=Mesh.smooth(.05,.89,fuse);
        double ambient=high?.32*(1-Mesh.smooth(12*12,24*24,d2)):0;
        double density=ambient+(high?1.04-ambient:.91)*charge;
        if(density<.01)return;
        double flow=age*.107+fuse*fuse*8;
        double y=1+SpiritRenderer.bob(c,partial);
        int col=high?0xc697ff:0x35ffc5, accent=high?0xffed78:0xd2ffff;
        Brush b=new Brush(ps.last().pose(),src.getBuffer(FLOW),offset,
                SpiritRenderer.fuseLight(light,fuse),d2<81?34:d2<324?20:12);
        for(int i=0;i<(high?4:3);i++){
            double a=flow+i*2.094;
            double r=.77+.14*i+.13*sin(age*.17+i)-.10*fuse;
            double level=y-.76+.32*i+.06*sin(a*1.4);
            double strength=i==3?density*charge:density;
            if(strength<.01)continue;
            b.trail(a,4.15,r,level,.29,.07+.10*fuse,.097,col,strength);
            if(d2<324)b.trail(a+.85,3.44,r+.014,level+.07,.24,.025+.014*fuse,.088,accent,strength*1.4);
        }
        int shards=d2<81?18:d2<324?8:0;
        for(int i=0;i<shards;i++){
            double t=(age*.035+i*.618)%1;
            double a=flow*.68+i*2.4;
            double r=(1.28-.71*t)*(.88+.18*sin(i));
            b.shard(a,r,y-.9+1.65*t,.034+.022*sin(i),i%2==0?col:accent,
                    sin(PI*t)*max(charge*1.4,ambient*1.35));
        }
    }

    @SubscribeEvent public static void draw(RenderLevelStageEvent e){
        if(e.getStage()!=RenderLevelStageEvent.Stage.AFTER_PARTICLES || WAVES.isEmpty())return;
        ClientLevel level=Minecraft.getInstance().level;
        if(level==null)return;
        long now=level.getGameTime();
        WAVES.removeIf(w->now-w.tick>21 || now<w.tick);
        if(WAVES.isEmpty())return;
        PoseStack stack=e.getPoseStack();
        Vec3 eye=e.getCamera().getPosition();
        VertexConsumer vb=WINDS.getBuffer(FLOW);
        for(Front w:WAVES){
            Vec3 p=w.pos.subtract(eye);
            stack.pushPose();
            stack.translate(p.x,p.y,p.z);
            double t=min(1,(now-w.tick+e.getPartialTick())/21);
            wave(new Brush(stack.last().pose(),vb,p,LightTexture.FULL_BRIGHT,p.lengthSqr()<324?34:18),t,w.charged);
            stack.popPose();
        }
        WINDS.endBatch();
    }
    private static void wave(Brush b,double t,boolean high) {
        int col=high?0xc885ff:0x26ffba,accent=high?0xffde68:0xc5fffe;
        double q=1-pow(1-t,3), range=high?5.95:4.05;
        double alpha=(1-Mesh.smooth(.17,.95,t))*(.48+.52*Mesh.smooth(1.5,18,b.offset.lengthSqr()));
        for(int i=0;i<7;i++){
            double a=i*2.4+q*4;
            double r=(.37+range*q)*(.66+.34*sin(i*9.34));
            double rise=(.18+.16*i)*q;
            double y=-.57+rise+.15*sin(i*4);
            b.trail(a,4.57,r,y,.43+.31*cos(i),.32*(1-t)+.07,r*.19,col,alpha*.82);
            b.trail(a+.46,4.2,r+.08,y+.19,.41+.31*cos(i),.077*(1-t)+.026,r*.18,accent,alpha);
        }
        for(int i=0;i<(b.steps==34?52:20);i++){
            double a=i*2.4+q;
            b.shard(a,(.4+range*q)*(.82+.32*sin(i*4.8)),
                    -.16+(.8+sin(i*5.31)*1.35)*q-t*t,(.067+.035*sin(i*3.7))*(1-t),i%3==0?0xffed92:accent,alpha);
        }
    }
}
