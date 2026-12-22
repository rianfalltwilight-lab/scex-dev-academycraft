package com.mohistmc.academy.world.effect;

import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector3f;
import com.mohistmc.academy.network.BarrageEffectPacket;
import com.mohistmc.academy.network.BeamEffectPacket;
import com.mohistmc.academy.network.BloodEffectPacket;
import com.mohistmc.academy.network.FieldEffectPacket;
import com.mohistmc.academy.network.WaveRingsPacket;
import com.mohistmc.academy.world.AcademyParticles;
import java.util.List;

/**
 * Side-safe visual dispatch. The server emits vanilla particles to tracking clients;
 * no class in this package references net.minecraft.client or a client-only entity.
 */
public final class EffectHelper {
    private EffectHelper() {}

    private static void burst(Level level, ParticleOptions particle, double x, double y, double z,
                              int count, double spread, double speed) {
        if (level instanceof ServerLevel server) {
            server.sendParticles(particle, x, y, z, Math.max(1, count), spread, spread, spread, speed);
        }
    }

    private static DustParticleOptions dust(int rgb, float scale) {
        return new DustParticleOptions(new Vector3f(((rgb >> 16) & 255) / 255f,
                ((rgb >> 8) & 255) / 255f, (rgb & 255) / 255f), scale);
    }

    public static void glowBurst(Level l,double x,double y,double z,int n,double size,int color,int life,double spread){
        burst(l, dust(color, (float)Math.max(.25, size)), x,y,z,n,spread,.02);
    }
    public static void smokeBurst(Level l,double x,double y,double z,int n,double spread){burst(l,ParticleTypes.SMOKE,x,y,z,n,spread,.02);}
    private static void field(Level l,double x,double y,double z,int kind,double size,int color,Vec3 direction){field(l,x,y,z,kind,size,color,direction,12);}
    private static void field(Level l,double x,double y,double z,int kind,double size,int color,Vec3 direction,int lifetime){
        if(!(l instanceof ServerLevel s))return;
        Vec3 at=new Vec3(x,y,z);
        EffectViewers.near(s,new FieldEffectPacket(kind,at,direction.lengthSqr()<1e-6?new Vec3(0,0,1):direction.normalize(),(float)Math.clamp(size,.05,32),color,Math.clamp(lifetime,1,100)),at,at);
    }
    public static void intensifyActivation(net.minecraft.world.entity.Entity target){if(target.level() instanceof ServerLevel s)ArcEffects.intensify(s,target.position(),target);}
    public static void meltdownBurst(Level l,double x,double y,double z,int n,double spread){burst(l,AcademyParticles.MELTDOWN.get(),x,y,z,n,spread,.04);}
    /** 固定在世界里的一道光束。 */
    public static void beam(Level level, BeamStyle style, Vec3 from, Vec3 to, int life){
        if(level instanceof ServerLevel server&&from.distanceToSqr(to)>=1.0e-8)
            EffectViewers.inView(server,new BeamEffectPacket(style,from,to,life),from,to);
    }
    public static void mdRaySmall(Level level, Vec3 from, Vec3 to){beam(level,BeamStyle.SMALL,from,to,14);}
    public static void teleportBurst(Level l,double x,double y,double z,int n){burst(l,AcademyParticles.TELEPORT.get(),x,y,z,n,.35,.12);}
    public static void shockwaveRing(Level l,double x,double y,double z,int rings,double size){
        field(l,x,y,z,FieldEffectPacket.SHOCKWAVE,size,0xe8f8ff,new Vec3(0,1,0));
    }
    /** 一次命中溅出的血花和血迹。 */
    public static void blood(ServerLevel level, Vec3 origin, List<BloodEffectPacket.Splash> splashes,
                             List<BloodEffectPacket.Stain> stains) {
        if (splashes.isEmpty() && stains.isEmpty()) return;
        EffectViewers.near(level, new BloodEffectPacket(origin, splashes, stains), origin, origin);
    }
    public static void windBurst(Level l,double x,double y,double z,int n,double spread){field(l,x,y,z,FieldEffectPacket.WIND,Math.max(.35,spread),0xddeeff,new Vec3(0,1,0));}
    public static void psychoBurst(Level l,double x,double y,double z,int n,double spread){field(l,x,y,z,FieldEffectPacket.PSYCHO,Math.max(.45,spread),0xee66ff,new Vec3(0,1,0));}
    public static void electricTether(Level l,Vec3 from,Vec3 to){Vec3 delta=to.subtract(from);if(delta.lengthSqr()>1.0e-6)field(l,from.x,from.y,from.z,FieldEffectPacket.TETHER,delta.length(),0x99ddff,delta);}
    public static void electricTether(Level l,Vec3 from,Vec3 to,int lifetime){Vec3 delta=to.subtract(from);if(delta.lengthSqr()>1.0e-6)field(l,from.x,from.y,from.z,FieldEffectPacket.TETHER,delta.length(),0x99ddff,delta,lifetime);}

    /** Synchronized tapered geometry matching the old Jet Engine silhouette. */
    public static void jetMesh(Level level, Vec3 previous, Vec3 current) {
        Vec3 travel = current.subtract(previous);
        if (travel.lengthSqr() < 1.0e-6) return;
        field(level,current.x,current.y,current.z,FieldEffectPacket.JET,1.1,0x55ff88,travel);
    }

    /** 弹幕散开的 25–29 道短光束。 */
    public static void barrageFan(ServerLevel level, Vec3 origin, float yaw, float pitch) {
        var random = level.getRandom();
        EffectViewers.inView(level, new BarrageEffectPacket(origin, yaw, pitch, random.nextInt(),
                BarrageEffectPacket.MIN_RAYS + random.nextInt(5)), origin, origin);
    }

    /** Layered expanding arcs replacing the removed 1.7 immediate-mode wave mesh. */
    public static void waveMesh(Level level, Vec3 origin, Vec3 forward, double range) {
        field(level,origin.x,origin.y,origin.z,FieldEffectPacket.WAVE,range,0xf4fbff,forward);
    }

    /** Official glow-circle WaveEffect used by VecManip hits and blast releases. */
    public static void waveRings(Level level, Vec3 origin, Vec3 forward, int rings, double size) {
        if (!(level instanceof ServerLevel server)) return;
        Vec3 direction = forward.lengthSqr() < 1.0e-6 ? new Vec3(0, 0, 1) : forward.normalize();
        EffectViewers.inView(server, new WaveRingsPacket(origin, direction, (float) size, rings), origin, origin);
    }
}
