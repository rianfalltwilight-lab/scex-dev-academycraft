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

/** 带贴图的波纹，唯一仍以实体形式存在的场效果。 */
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
