package com.mohistmc.academy.skill.ability.meltdowner;

import com.mohistmc.academy.skill.ChargeSound;
import com.mohistmc.academy.utils.LoadedRaycast;

import com.mohistmc.academy.skill.DynamicSkillRules;
import com.mohistmc.academy.api.mob.MobCastContext;
import com.mohistmc.academy.api.mob.MobCastable;

import com.mohistmc.academy.skill.ChargingSkillEffect;
import com.mohistmc.academy.skill.PlayerAbilityData;
import com.mohistmc.academy.skill.cast.EndReason;
import com.mohistmc.academy.skill.cast.SkillCast;
import com.mohistmc.academy.skill.passive.PassiveSkillEventHandler;
import com.mohistmc.academy.world.AcademySounds;
import com.mohistmc.academy.world.effect.AttachedEffect;
import com.mohistmc.academy.world.effect.AttachedEffects;
import com.mohistmc.academy.world.effect.SkillEffect;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.EventHooks;
import net.neoforged.neoforge.event.level.BlockEvent;
import static com.mohistmc.academy.utils.MathUtils.lerpf;

/** Legacy charged, widening and block-destructive Meltdowner ray. */
public final class MeltdownerEffect implements ChargingSkillEffect<AttachedEffects.Handle>, MobCastable {
 private static final ResourceLocation CHARGE_SLOW=ResourceLocation.fromNamespaceAndPath("academy","meltdowner_charge_slow");
 private static final int MIN_CHARGE=20,FULL_CHARGE=40;
 private static final double RANGE=50;
 @Override public String getId(){return "meltdowner";}
 @Override public ChargeSound chargeSound(){return new ChargeSound(AcademySounds.MD_MD_CHARGE,1f,false);}
 @Override public boolean appliesBaseResourceCost(){return false;}
 @Override public boolean grantsActivationProficiency(){return false;}
 @Override public int getMinChargeTicks(){return MIN_CHARGE;} @Override public int getMaxChargeTicks(){return FULL_CHARGE;}
 @Override public int getSessionTimeoutTicks(PlayerAbilityData d){return 101;}
 @Override public TickResult getSessionTimeoutResult(){return TickResult.ABORT_RESOURCE;}
 private float startOl(PlayerAbilityData d){return lerpf(200,170,d.getProficiency(getId()));}
 @Override public boolean canStartCharging(ServerPlayer p,PlayerAbilityData d){return DynamicSkillRules.canPay(d,getId(),0,startOl(d));}
 @Override public boolean start(SkillCast<AttachedEffects.Handle> cast){
  if(!DynamicSkillRules.tryPay(cast.data(),getId(),0,startOl(cast.data())))return false;
  cast.holdOverload();cast.state(AttachedEffects.start(cast.player(),chargeVisual(cast.proficiency())));return true;
 }
 @Override public TickResult tick(SkillCast<AttachedEffects.Handle> cast){
  if(!DynamicSkillRules.tryPay(cast.data(),getId(),lerpf(10,15,cast.proficiency()),0))return TickResult.ABORT_RESOURCE;
  applyChargeSlow(cast.player(),cast.ticks());return TickResult.CONTINUE;
 }
 @Override public boolean canRelease(SkillCast<AttachedEffects.Handle> cast){return cast.ticks()<=100;}
 @Override public boolean release(SkillCast<AttachedEffects.Handle> cast){
  clearChargeSlow(cast.player());cast.state().stop();fire(cast.player(),cast.data(),Math.min(FULL_CHARGE,cast.ticks()));return true;
 }
 @Override public void abort(SkillCast<AttachedEffects.Handle> cast,EndReason reason){
  clearChargeSlow(cast.player());if(cast.state()!=null)cast.state().stop();
 }
 /** 熟练度越高，环绕的电子球越多：3 到 5 颗。 */
 private static AttachedEffect chargeVisual(float exp){return new AttachedEffect.CannonCharge(3+Math.round(2*exp),MIN_CHARGE,FULL_CHARGE);}
 private void fire(ServerPlayer player,PlayerAbilityData data,int charge){
  float exp=data.getProficiency(getId()),rate=lerpf(.8f,1.2f,(charge-20)/20f);
  ServerLevel level=player.serverLevel();
  ray(player,level,exp,charge,player.getEyePosition(),player.getLookAngle(),DynamicSkillRules.destroysBlocks(level,getId()));
  if(!data.isDevMode()){DynamicSkillRules.addExp(player,data,getId(),rate*.002f);data.setCooldown(getId(),(int)(rate*20*lerpf(15,7,exp)));}
 }

 /** Mob cast: a full 40-tick charge (slowed like a player), then the same ray; blocks only if it may grief. */
 @Override public boolean mobCast(MobCastContext c){mobChargeAborted(c);
  ray(c.caster(),c.level(),c.proficiency(),Math.clamp(c.chargeTicks(),20,40),c.eye(),c.look(),c.mayDestroyBlocks());return true;}
 @Override public int mobChargeTicks(float p){return 40;}
 @Override public boolean mobChargeTick(MobCastContext c,int t){
  if(t==1)AttachedEffects.start(c.caster(),chargeVisual(c.proficiency()));
  applyChargeSlow(c.caster(),t);return true;
 }
 @Override public void mobChargeAborted(MobCastContext c){clearChargeSlow(c.caster());AttachedEffects.stop(c.caster(),AttachedEffect.CannonCharge.class);}
 /** The player's cooldown formula at the full 40-tick charge mobs use. */
 @Override public int mobCooldownTicks(float p){return (int)(lerpf(.8f,1.2f,1f)*20*lerpf(15,7,p));}

 /** The released ray, shared by players and mob casters. */
 private void ray(LivingEntity caster,ServerLevel level,float exp,int charge,Vec3 eye,Vec3 look,boolean mayDestroyBlocks){
  float rate=lerpf(.8f,1.2f,(charge-20)/20f);
  float startDamage=DynamicSkillRules.damage(getId(),rate*lerpf(18,50,exp));
  float energy=rate*lerpf(300,700,exp);double radius=lerpf(2,3,exp);
  Vec3 start=eye.add(look.scale(.1));Vec3 dir=look.normalize();

  double stopDistance=RANGE;Set<Integer> hit=new HashSet<>();
  AABB bounds=new AABB(start,start.add(dir.scale(RANGE))).inflate(radius*1.2);
  List<Entity> targets=new ArrayList<>(level.getEntities(caster,bounds,
          target->target!=caster&&target.isAlive()));
  targets.removeIf(target->{Vec3 delta=target.position().subtract(start);double axial=delta.dot(dir);return axial<0||axial>RANGE||delta.subtract(dir.scale(axial)).length()>=radius*1.2;});
  targets.sort(Comparator.comparingDouble(target->target.distanceToSqr(caster)));
  for(Entity target:targets){
   Vec3 delta=target.position().subtract(start);float perpendicular=(float)delta.cross(dir).length();
   float damage=startDamage*lerpf(1,.2f,Math.min(50,perpendicular)/50f);
   if(target instanceof ServerPlayer reflector&&PassiveSkillEventHandler.reflectSpecialRay(reflector,caster,damage)){
    stopDistance=Math.min(stopDistance,Math.sqrt(target.distanceToSqr(caster)));
    float reflectedDamage=DynamicSkillRules.damage(getId(),.5f*lerpf(20,50,exp));
    reflected(level,caster,dir,reflector,reflectedDamage,hit);break;
   }
   if(hit.add(target.getId()))com.mohistmc.academy.skill.AcademyDamageHelper.hurt(caster,target,
           com.mohistmc.academy.skill.SkillDamageSource.attack(caster),damage);
  }

  SkillEffect.play(level,new SkillEffect.Cannon(caster.getId(),start,start.add(dir.scale(stopDistance)),
          (float)radius,(charge-MIN_CHARGE)/(float)(FULL_CHARGE-MIN_CHARGE)));
  level.playSound(null,caster.getX(),caster.getY(),caster.getZ(),AcademySounds.MD_MELTDOWNER,
          caster instanceof Player?SoundSource.PLAYERS:SoundSource.HOSTILE,.5f,1f);
  if(mayDestroyBlocks)destroyCylinder(level,caster,start,dir,radius,energy,stopDistance);
 }

 private void destroyCylinder(ServerLevel level,LivingEntity caster,Vec3 start,Vec3 dir,double radius,
                              float totalEnergy,double stopDistance){
  Vec3 reference=Math.abs(dir.y)<.98?new Vec3(0,1,0):new Vec3(1,0,0);
  Vec3 axis0=dir.cross(reference).normalize(),axis1=dir.cross(axis0).normalize();
  List<Vec3> origins=new ArrayList<>();
  for(double s=-radius;s<=radius;s+=.9)for(double t=-radius;t<=radius;t+=.9){
   double rr=radius*(.9+level.random.nextDouble()*.2);if(s*s+t*t<=rr*rr)origins.add(start.add(axis0.scale(s)).add(axis1.scale(t)));
  }
  if(origins.isEmpty())origins.add(start);
  float perLine=totalEnergy/origins.size();
  for(Vec3 origin:origins){float left=perLine;BlockPos previous=null;
   for(int step=0;step<=50&&left>0&&step<=stopDistance;step++){
    BlockPos pos=BlockPos.containing(origin.add(dir.scale(step)));if(pos.equals(previous))continue;previous=pos;
    left=destroyAlongRay(level,caster,pos,left);
    if(left>0&&level.random.nextFloat()<.05f)left=destroyAlongRay(level,caster,pos.relative(Direction.getRandom(level.random)),left);
   }
  }
 }

 private float destroyAlongRay(ServerLevel level,LivingEntity caster,BlockPos pos,float energy){
  if(!LoadedRaycast.isLoaded(level, pos)||!level.getWorldBorder().isWithinBounds(pos))return 0;
  var state=level.getBlockState(pos);if(state.isAir())return energy;
  if(!(caster instanceof ServerPlayer player)){
   // Mob caster: mayDestroyBlocks already ruled; mods may still veto through LivingDestroyBlockEvent. No drops.
   float hardness=state.getDestroySpeed(level,pos);if(hardness<0||energy<hardness)return 0;
   if(!EventHooks.onEntityDestroyBlock(caster,pos,state)||level.getBlockState(pos)!=state)return 0;
   return level.destroyBlock(pos,false,caster)?energy-hardness:0;
  }
  float hardness=state.getDestroySpeed(level,pos);if(hardness<0||energy<hardness||!level.mayInteract(player,pos))return 0;
  BlockEvent.BreakEvent event=new BlockEvent.BreakEvent(level,pos,state,player);NeoForge.EVENT_BUS.post(event);
  if(event.isCanceled()||level.getBlockState(pos)!=state)return 0;
  if(!level.destroyBlock(pos,level.random.nextFloat()<.05f,player))return 0;
  return energy-hardness;
 }

 private static void reflected(ServerLevel level,LivingEntity attacker,Vec3 attackerLook,ServerPlayer reflector,float damage,Set<Integer> hit){
  Vec3 start=reflector.getEyePosition(),direction=reflector.getLookAngle().normalize(),intended=start.add(direction.scale(10));
  HitResult wall=LoadedRaycast.clip(level, new ClipContext(start,intended,ClipContext.Block.COLLIDER,ClipContext.Fluid.NONE,reflector));
  Vec3 end=wall.getType()==HitResult.Type.MISS?intended:wall.getLocation();LivingEntity nearest=null;double best=Double.MAX_VALUE;
  for(LivingEntity target:level.getEntitiesOfClass(LivingEntity.class,new AABB(start,end).inflate(1),
          target->target!=reflector&&target.isAlive())){var intercept=target.getBoundingBox().inflate(.3).clip(start,end);if(intercept.isPresent()&&start.distanceToSqr(intercept.get())<best){best=start.distanceToSqr(intercept.get());nearest=target;}}
  if(nearest!=null&&hit.add(nearest.getId()))com.mohistmc.academy.skill.AcademyDamageHelper.hurt(attacker,nearest,
          com.mohistmc.academy.skill.SkillDamageSource.attack(attacker),damage);
  // MDContextC.c_reflected in 1.0.7 rendered a separate ten-block ray
  // from the reflection point, even when it did not acquire a living target.
  double distance=attacker.getEyePosition().distanceTo(reflector.getEyePosition());
  Vec3 visualStart=attacker.getEyePosition().add(attackerLook.normalize().scale(distance));
  // 反射出去的只是一条 10 格的细线，画面也跟着细。
  SkillEffect.play(level,new SkillEffect.Cannon(SkillEffect.NOBODY,visualStart,visualStart.add(direction.scale(10)),.6f,0));
 }
 private static void applyChargeSlow(LivingEntity player,int ticks){var movement=player.getAttribute(Attributes.MOVEMENT_SPEED);if(movement==null)return;movement.removeModifier(CHARGE_SLOW);double scale=Math.clamp((100-ticks)/100d,0d,1d);movement.addTransientModifier(new AttributeModifier(CHARGE_SLOW,scale-1d,AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL));}
 private static void clearChargeSlow(LivingEntity player){var movement=player.getAttribute(Attributes.MOVEMENT_SPEED);if(movement!=null)movement.removeModifier(CHARGE_SLOW);}
 @Override public int getCooldownTicks(float e){return 0;}
}

