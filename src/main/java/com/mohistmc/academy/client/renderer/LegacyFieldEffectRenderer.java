package com.mohistmc.academy.client.renderer;

import com.mohistmc.academy.entity.LegacyFieldEffectEntity;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;

/** The textured wave entity, and the shapes drawn as ribbons by FieldEffectRenderer. */
public class LegacyFieldEffectRenderer extends EntityRenderer<LegacyFieldEffectEntity> {
    private static final ResourceLocation NONE=ResourceLocation.withDefaultNamespace("textures/misc/white.png");
    private static final ResourceLocation GLOW_CIRCLE=ResourceLocation.fromNamespaceAndPath(
            "academy","textures/effects/glow_circle.png");
    public LegacyFieldEffectRenderer(EntityRendererProvider.Context c){super(c);}
    @Override public void render(LegacyFieldEffectEntity e,float yaw,float partial,PoseStack pose,MultiBufferSource buffers,int light){
        // Only the textured wave is still an entity; every other kind arrives as a FieldEffectPacket.
        if(e.kind()!=LegacyFieldEffectEntity.TEXTURED_WAVE||e.alpha(partial)<=.01f)return;
        texturedWave(buffers.getBuffer(RenderType.entityTranslucentEmissive(GLOW_CIRCLE)),
                pose.last().pose(),e,partial);super.render(e,yaw,partial,pose,buffers,light);
    }

    /** Receives each segment of a shape, relative to its origin. */
    @FunctionalInterface public interface Segments { void segment(Vec3 from, Vec3 to); }

    /** Ribbon width in blocks. */
    public static double width(int kind){return switch(kind){
        // The glow_line texture's bright core is under a fifth of the ribbon.
        case LegacyFieldEffectEntity.SHOCKWAVE -> .34;
        case LegacyFieldEffectEntity.TETHER -> .18;
        default -> .24;
    };}

    public static void shape(int kind,float size,Vec3 direction,int seed,Segments out){
        switch(kind){
            case LegacyFieldEffectEntity.SHOCKWAVE -> rings(out,size,3,false);
            case LegacyFieldEffectEntity.WAVE -> wave(out,direction,size);
            case LegacyFieldEffectEntity.WIND -> rings(out,size,4,true);
            case LegacyFieldEffectEntity.PSYCHO -> {rings(out,size,3,false);vertical(out,size);}
            case LegacyFieldEffectEntity.TETHER -> tether(out,direction,size,seed);
            case LegacyFieldEffectEntity.JET -> jet(out,direction,size);
            default -> { }
        }
    }
    private static void rings(Segments v,float s,int n,boolean spiral){for(int ring=0;ring<n;ring++){double radius=s*(.45+.18*ring);Vec3 last=null;for(int i=0;i<=32;i++){double x=i*Math.PI*2/32;Vec3 q=new Vec3(Math.cos(x)*radius,spiral?(i/32d-.5)*s*.45:ring*.035,Math.sin(x)*radius);if(last!=null)v.segment(last,q);last=q;}}}
    private static void vertical(Segments v,float s){for(int axis=0;axis<2;axis++){Vec3 last=null;for(int i=0;i<=32;i++){double x=i*Math.PI*2/32;Vec3 q=axis==0?new Vec3(Math.cos(x)*s,Math.sin(x)*s,0):new Vec3(0,Math.sin(x)*s,Math.cos(x)*s);if(last!=null)v.segment(last,q);last=q;}}}
    private static void wave(Segments v,Vec3 f,float s){Vec3 flat=new Vec3(f.x,0,f.z);if(flat.lengthSqr()<1e-6)flat=new Vec3(0,0,1);flat=flat.normalize();Vec3 side=new Vec3(-flat.z,0,flat.x);for(int band=1;band<=3;band++){Vec3 last=null;for(int i=-8;i<=8;i++){double lateral=i/8d*band*.85,depth=band*s/3d*(1-Math.abs(i)/32d);Vec3 q=flat.scale(depth).add(side.scale(lateral));if(last!=null)v.segment(last,q);last=q;}}}
    private static void tether(Segments v,Vec3 direction,float length,int seed){Vec3 f=direction.normalize(),side=f.cross(Math.abs(f.y)<.9?new Vec3(0,1,0):new Vec3(1,0,0)).normalize(),up=side.cross(f).normalize();for(int strand=0;strand<2;strand++){Vec3 last=Vec3.ZERO;for(int i=1;i<=18;i++){double t=i/18d,w=Math.sin((seed+strand*31+i*17)*12.9898)*.035*(1-Math.abs(t-.5));Vec3 q=f.scale(length*t).add(side.scale(w)).add(up.scale(Math.sin(t*Math.PI*8+strand)*.025));v.segment(last,q);last=q;}}}
    private static void jet(Segments v,Vec3 direction,float length){Vec3 f=direction.normalize(),side=f.cross(Math.abs(f.y)<.9?new Vec3(0,1,0):new Vec3(1,0,0)).normalize(),up=side.cross(f).normalize();for(int rail=0;rail<6;rail++){double angle=rail*Math.PI/3;Vec3 rim=side.scale(Math.cos(angle)*.25).add(up.scale(Math.sin(angle)*.25));v.segment(rim,f.scale(-length));if(rail>0){double prev=(rail-1)*Math.PI/3;Vec3 old=side.scale(Math.cos(prev)*.25).add(up.scale(Math.sin(prev)*.25));v.segment(old,rim);}}}
    private static void texturedWave(VertexConsumer v,Matrix4f m,LegacyFieldEffectEntity e,float partial){
        float age=e.tickCount+partial,global=waveAlpha(age/15f);Vec3 forward=e.direction().normalize();
        Vec3 axis=Math.abs(forward.y)<.9?new Vec3(0,1,0):new Vec3(1,0,0);
        Vec3 side=forward.cross(axis).normalize(),up=side.cross(forward).normalize();
        for(int ring=0;ring<e.count();ring++){
            int hash=e.getId()*31+ring*17;float delay=ring*2+Math.floorMod(hash,2)-1;
            float life=8+Math.floorMod(hash>>>2,4);float alpha=Math.min(global,waveAlpha((age-delay)/life));
            if(alpha<=.001f)continue;float randomScale=.8f+Math.floorMod(hash>>>5,401)/1000f;
            float scale=e.size()*randomScale*waveScale(Math.min(1.62f,age/20f));
            Vec3 center=forward.scale(ring*1.5+(Math.floorMod(hash>>>9,601)-300)/1000d+age/40d);
            waveVertex(v,m,center.subtract(side.scale(scale*.5)).subtract(up.scale(scale*.5)),0,1,alpha);
            waveVertex(v,m,center.subtract(side.scale(scale*.5)).add(up.scale(scale*.5)),0,0,alpha);
            waveVertex(v,m,center.add(side.scale(scale*.5)).add(up.scale(scale*.5)),1,0,alpha);
            waveVertex(v,m,center.add(side.scale(scale*.5)).subtract(up.scale(scale*.5)),1,1,alpha);
        }
    }
    private static float waveAlpha(float t){if(t<=0||t>=1)return 0;if(t<.2f)return t/.2f;if(t<=.8f)return 1;return(1-t)/.2f;}
    private static float waveScale(float t){if(t<=.2f)return .4f+t*2;return .8f+(t-.2f)*(1.5f-.8f)/(2.5f-.2f);}
    private static void waveVertex(VertexConsumer v,Matrix4f m,Vec3 p,float u,float vv,float a){v.addVertex(m,(float)p.x,(float)p.y,(float)p.z).setColor(1f,1f,1f,a*.7f).setUv(u,vv).setOverlay(OverlayTexture.NO_OVERLAY).setUv2(0xF0,0xF0).setNormal(0,0,1);}
    @Override public ResourceLocation getTextureLocation(LegacyFieldEffectEntity e){return NONE;}
}
