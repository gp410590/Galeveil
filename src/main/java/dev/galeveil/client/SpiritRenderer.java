package dev.galeveil.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.EntityModel;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.MobRenderer;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.monster.Creeper;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.EntityRenderersEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import static java.lang.Math.*;

@Mod.EventBusSubscriber(modid="galeveil", value=Dist.CLIENT, bus=Mod.EventBusSubscriber.Bus.MOD)
public final class SpiritRenderer extends MobRenderer<Creeper, SpiritRenderer.Rig> {
    static final ResourceLocation WHITE=ResourceLocation.fromNamespaceAndPath("forge","textures/white.png");

    @SubscribeEvent(priority=net.minecraftforge.eventbus.api.EventPriority.LOWEST)
    public static void register(EntityRenderersEvent.RegisterRenderers event) {
        event.registerEntityRenderer(EntityType.CREEPER, SpiritRenderer::new);
    }
    public SpiritRenderer(EntityRendererProvider.Context context) {super(context,new Rig(),.34f);}
    @Override public ResourceLocation getTextureLocation(Creeper mob){ return WHITE; }
    @Override protected float getFlipDegrees(Creeper mob) { return 0; }
    @Override protected float getWhiteOverlayProgress(Creeper mob,float partial) {
        float s=fuse(mob,partial);
        return (float)(s*s*(.10+.30*pow(.5+.5*cos(17*s+14*s*s),3)));
    }

    @Override public void render(Creeper c,float yaw,float partial,PoseStack ps,MultiBufferSource src,int light) {
        // A renderer can outlive its ClientLevel. Do not retain the last rendered mob.
        try {
            super.render(c,yaw,partial,ps,src,light);
        } finally {
            model.mob=null;
        }
        if (!c.isInvisible() && c.isAlive() && (c.getSwelling(partial)>.01f || c.isPowered()))
            Gusts.gather(c,partial,ps,src,light);
    }
    static float fuse(Creeper c,float p) {
        if (!c.isAlive()) return 0;
        float s=c.getSwelling(p);
        return Float.isFinite(s)?Mth.clamp(s,0,1):0;
    }
    // Preserve the original sky and block lighting at rest, including total darkness.
    // Wind becomes luminous only during the actual fuse, easing back if it is cancelled.
    static int fuseLight(int original, double progress) {
        int glow=(int)round(15*Mesh.smooth(.22,.94,progress));
        return LightTexture.pack(max(LightTexture.block(original),glow),LightTexture.sky(original));
    }
    static double bob(Creeper c,float partial) {
        return .061*sin((c.tickCount+partial)*.104+c.getId()*1.731);
    }
    static final class Rig extends EntityModel<Creeper> {
        private static final SpiritParts[][] library=new SpiritParts[2][3];
        private Creeper mob;
        private float tilt, yaw, motion, partial;

        Rig() { super(RenderType::entityCutoutNoCull); }
        @Override public void setupAnim(Creeper c, float walk, float speed, float age, float yaw, float pitch) {
            mob=c;
            partial=Mth.clamp(age-c.tickCount,0,1);
            tilt=Mth.clamp(pitch,-40,45);
            this.yaw=Mth.clamp(yaw,-68,68);
            motion=Mth.clamp(speed*1.25f,0,1);
        }
        @Override public void renderToBuffer(PoseStack ps, VertexConsumer vb, int light, int overlay,
                                               float r,float g,float b,float alpha) {
            Creeper c=mob;
            if(c==null)return;
            double distance=Minecraft.getInstance().gameRenderer.getMainCamera().getPosition().distanceToSqr(c.position());
            int mode=c.isPowered()?1:0;
            int lod=distance<42.25?0:distance<225?1:2;
            SpiritParts kit=library[mode][lod];
            if(kit==null)kit=library[mode][lod]=new SpiritParts(mode!=0,lod==0?1:lod==1?.49:.32);
            float s=fuse(c,partial);
            double age=c.tickCount+partial, phase=age+c.getId()*17.0;
            double death=c.deathTime>0?min(1,(c.deathTime+partial)/20):0;
            double recoil=c.hurtTime>0?sin(PI*Mth.clamp((c.hurtTime-partial)/10f,0,1)):0;
            double swing=sin(phase*.19),pulse=sin(s*17+s*s*12)*s;
            double breath=sin(phase*.104+.52)*.016;
            double grow=(1+.314*s*s+.024*pulse)*(1-Mesh.smooth(.15,1,death)*.995);
            float xz=(float)((1+.12*recoil-breath)*grow),y=(float)((1-.18*recoil+breath)*grow);
            int soft=fuseLight(light,s);

            ps.pushPose();
            // Undo the humanoid feet-space convention while preserving the renderer's body yaw.
            ps.translate(0,1.501,0);
            ps.mulPose(Axis.XP.rotationDegrees(180));
            ps.translate(.012*s*sin(2*phase),1.014+bob(c,partial)+.088*s+.32*death,0);
            ps.mulPose(Axis.YP.rotationDegrees(-yaw*.83f+(float)(death*255)));
            ps.mulPose(Axis.ZP.rotationDegrees((float)(2.1*sin(phase*.088)-motion*4*swing+8*recoil+s*pulse*2.8)));
            ps.mulPose(Axis.XP.rotationDegrees((float)(tilt*.52+motion*9-12*recoil+1.75*swing)));
            ps.scale(xz,y,xz);
            kit.body.draw(ps,vb,soft,overlay,alpha);
            (s>.14 && death==0?kit.warning:kit.smile).draw(ps,vb,soft,overlay,alpha);

            double blink=(phase%96);
            float opening=(float)(1-.98*Mesh.smooth(3,0,abs(blink-4)));
            boolean shut=recoil>.51 || death>0 || opening<.25 || s>.86;
            for(int side:new int[]{-1,1}){
                ps.pushPose();
                ps.translate(.177*side,.037,.402);
                ps.mulPose(Axis.YP.rotationDegrees(21*side));
                ps.mulPose(Axis.XP.rotationDegrees(-4));
                ps.mulPose(Axis.ZP.rotationDegrees((float)(side*s*15)));
                if(!shut)ps.scale(1,opening*(1-.25f*s),1);
                (shut?kit.closed:kit.eye).draw(ps,vb,soft,overlay,alpha);
                ps.popPose();

                ps.pushPose();
                if(side<0)ps.mulPose(Axis.YP.rotationDegrees(180));
                if(side<0)ps.scale(1,1,-1);
                ps.pushPose();
                ps.translate(.386,.141,.066);
                ps.mulPose(Axis.ZP.rotationDegrees((float)(-5+7*sin(phase*.175-.43)+s*16-8*motion+7*pulse)));
                ps.mulPose(Axis.YP.rotationDegrees((float)(12+motion*14+3*swing)));
                kit.wing.draw(ps,vb,soft,overlay,alpha);
                ps.popPose();

                ps.pushPose();
                ps.translate(.349,-.156,.175);
                ps.mulPose(Axis.ZP.rotationDegrees((float)(sin(phase*.15)*7+side*motion*11*swing+51*s)));
                kit.palm.draw(ps,vb,soft,overlay,alpha);
                ps.popPose();

                ps.pushPose();
                ps.translate(.114,-.30,-.222);
                ps.mulPose(Axis.XP.rotationDegrees((float)(sin(phase*.135-1.2)*10+22*motion+6*s)));
                ps.mulPose(Axis.ZP.rotationDegrees((float)(6*sin(phase*.104+side)+10*s)));
                kit.tassel.draw(ps,vb,soft,overlay,alpha);
                ps.popPose();
                ps.popPose();
            }
            ps.pushPose();
            ps.translate(0,-.29,.416);
            ps.mulPose(Axis.ZP.rotationDegrees((float)(9*sin(phase*.15-1.05)+11*motion*swing)));
            ps.mulPose(Axis.XP.rotationDegrees((float)(-8+4*sin(phase*.16)+7*pulse)));
            kit.chime.draw(ps,vb,soft,overlay,alpha);
            ps.popPose();

            ps.pushPose();
            ps.translate(0,.429,0);
            ps.mulPose(Axis.ZP.rotationDegrees((float)(6*sin(phase*.14)+8*motion)));
            ps.mulPose(Axis.YP.rotationDegrees((float)(16*sin(phase*.064)+720*s*s)));
            kit.sprout.draw(ps,vb,soft,overlay,alpha);
            ps.popPose();
            // Tiny ambient stars do not need to be visible across the entire room.
            double shimmer=(1-Mesh.smooth(49,144,distance))*(1-death);
            if(shimmer>.05)for(int i=0;i<5+mode*3;i++){
                ps.pushPose();
                double a=phase*.043+i*2.4;
                ps.translate(.68*sin(a),.49*sin(a*.87+i*2.1),.60*cos(a));
                float h=(float)((.024+.021*cos(phase*.19+i*3.4))*shimmer);
                ps.mulPose(Axis.YP.rotationDegrees(yaw));
                ps.scale(h*.68f,h,h);
                kit.spark.draw(ps,vb,soft,overlay,alpha);
                ps.popPose();
            }
            ps.popPose();
        }
    }
}
