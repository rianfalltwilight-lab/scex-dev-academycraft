package com.mohistmc.academy.skill.ability.meltdowner;

import com.mohistmc.academy.skill.cast.EndReason;
import com.mohistmc.academy.skill.cast.SkillCast;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.core.Holder;
import com.mohistmc.academy.entity.MeltdownBeamEntity;
import com.mohistmc.academy.skill.ChargeSound;
import com.mohistmc.academy.skill.ability.LoadedRaycast;

import com.mohistmc.academy.config.DynamicSkillRules;

import com.mohistmc.academy.world.effect.EffectHelper;
import com.mohistmc.academy.world.AcademySounds;
import com.mohistmc.academy.skill.ChargingSkillEffect;
import com.mohistmc.academy.skill.PlayerAbilityData;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.enchantment.Enchantments;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.level.BlockEvent;

abstract class AbstractMineRayEffect implements ChargingSkillEffect<AbstractMineRayEffect.Drill> {
    /** 正在挖的方块和还剩多少硬度；{@code pos} 为 null 表示没对着能挖的方块。 */
    static final class Drill {
        private final MeltdownBeamEntity beam;
        private BlockPos pos;
        private BlockState state;
        private float left;

        private Drill(MeltdownBeamEntity beam) { this.beam = beam; }

        private void discardBeam() { if (beam != null) beam.discard(); }
    }
    protected abstract float range(); protected abstract int harvestLevel();
    protected abstract float speed(float exp); protected abstract float cpPerTick(float exp);
    protected abstract float startOverload(float exp); protected int fortuneLevel(){return 0;}
    protected abstract Holder<SoundEvent> startupSound();
    /** {@link MeltdownBeamEntity} 的光束样式。 */
    protected int beamStyle(){return MeltdownBeamEntity.SMALL;}
    @Override public ChargeSound chargeSound() { return ChargeSound.loop(AcademySounds.MD_MINE_LOOP, .3F); }
    @Override public boolean appliesBaseResourceCost(){return false;}
    @Override public boolean grantsActivationProficiency(){return false;}
    @Override public int getMinChargeTicks(){return 0;} @Override public int getMaxChargeTicks(){return 1;}
    @Override public int getSessionTimeoutTicks(PlayerAbilityData d){return Integer.MAX_VALUE;}
    @Override public TickResult getSessionTimeoutResult(){return TickResult.ABORT_RESOURCE;}
    @Override public boolean canStartCharging(ServerPlayer p,PlayerAbilityData d){return DynamicSkillRules.canPay(d,getId(),0,startOverload(d.getProficiency(getId())));}
    @Override public boolean start(SkillCast<Drill> cast){
        ServerPlayer p=cast.player();
        if(!DynamicSkillRules.tryPay(cast.data(),getId(),0,startOverload(cast.proficiency())))return false;
        cast.holdOverload();
        // Presentation is one persistent owner-following entity, matching the
        // old client context instead of spawning overlapping network entities.
        cast.state(new Drill(EffectHelper.startFollowingMineRay(p,beamStyle())));
        p.serverLevel().playSound(null,p.getX(),p.getY(),p.getZ(),startupSound(),SoundSource.PLAYERS,.4f,1f);
        return true;
    }
    private ItemStack harvestTool(ServerPlayer p){ItemStack tool=new ItemStack(harvestLevel()<=2?Items.IRON_PICKAXE:Items.NETHERITE_PICKAXE);if(fortuneLevel()>0){var fortune=p.registryAccess().registryOrThrow(net.minecraft.core.registries.Registries.ENCHANTMENT).getHolderOrThrow(Enchantments.FORTUNE);tool.enchant(fortune,fortuneLevel());}return tool;}
    // Legacy compared block.getHarvestLevel(state) <= harvestLevel; blocks whose
    // tool is not a pickaxe (snow, cobweb, dirt, wood) had level 0/-1 and always qualified.
    /** Pack-facing opt-out: Mine Rays never break blocks in this tag. */
    public static final net.minecraft.tags.TagKey<net.minecraft.world.level.block.Block> MINE_RAY_IMMUNE=net.minecraft.tags.TagKey.create(
            net.minecraft.core.registries.Registries.BLOCK,net.minecraft.resources.ResourceLocation.fromNamespaceAndPath("academy","mine_ray_immune"));
    public static boolean canHarvestWith(BlockState state,ItemStack pickaxe){if(state.is(MINE_RAY_IMMUNE))return false;return !state.requiresCorrectToolForDrops()||!state.is(net.minecraft.tags.BlockTags.MINEABLE_WITH_PICKAXE)||pickaxe.isCorrectToolForDrops(state);}
    private boolean canHarvest(ServerPlayer p,BlockState state){return canHarvestWith(state,harvestTool(p));}
    private boolean preflight(ServerLevel l,ServerPlayer p,BlockPos pos,BlockState state){if(!LoadedRaycast.isLoaded(l, pos)||!l.getWorldBorder().isWithinBounds(pos)||!p.mayInteract(l,pos))return false;BlockEvent.BreakEvent event=new BlockEvent.BreakEvent(l,pos,state,p);NeoForge.EVENT_BUS.post(event);return !event.isCanceled()&&l.getBlockState(pos)==state;}
    private boolean breakBlock(ServerLevel l,ServerPlayer p,BlockPos pos,BlockState state){
        // Permissions and the block may have changed during the multi-tick mining operation.
        if(!LoadedRaycast.isLoaded(l, pos)||l.getBlockState(pos)!=state||state.getDestroySpeed(l,pos)<0
                ||!canHarvest(p,state)||!preflight(l,p,pos,state))return false;
        ItemStack tool=harvestTool(p);
        var blockEntity=l.getBlockEntity(pos);var drops=net.minecraft.world.level.block.Block.getDrops(state,l,pos,blockEntity,p,tool);
        if(!l.removeBlock(pos,false))return false;
        for(ItemStack drop:drops)net.minecraft.world.level.block.Block.popResource(l,pos,drop);
        state.getBlock().destroy(l,pos,state);
        var sound=state.getSoundType(l,pos,p);l.playSound(null,pos,sound.getBreakSound(),SoundSource.BLOCKS,.5f,1f);
        return true;
    }
    @Override public TickResult tick(SkillCast<Drill> cast){
        // MRContext terminated on failed upkeep but continued the already
        // executing server tick, including target progress and break logic.
        boolean maintained=DynamicSkillRules.tryPay(cast.data(),getId(),cpPerTick(cast.proficiency()),0);
        mine(cast.player(),cast.data(),cast.state(),cast.proficiency());
        return maintained?TickResult.CONTINUE:TickResult.ABORT_RESOURCE;
    }
    private void mine(ServerPlayer p,PlayerAbilityData d,Drill drill,float exp){
        ServerLevel level=p.serverLevel(); Vec3 from=p.getEyePosition();
        BlockHitResult hit=LoadedRaycast.clip(level, new ClipContext(from,from.add(p.getLookAngle().scale(range())),ClipContext.Block.COLLIDER,ClipContext.Fluid.NONE,p));
        BlockPos pos=hit.getBlockPos();
        if(hit.getType()!=HitResult.Type.BLOCK||!LoadedRaycast.isLoaded(level, pos)){drill.pos=null;return;}
        BlockState state=level.getBlockState(pos);
        if(!pos.equals(drill.pos)||drill.state!=state){
            float hardness=state.getDestroySpeed(level,pos);
            boolean minable=hardness>=0&&canHarvest(p,state)&&preflight(level,p,pos,state);
            drill.pos=minable?pos.immutable():null;drill.state=state;drill.left=hardness;
            return;
        }
        drill.left-=speed(exp);
        EffectHelper.meltdownBurst(level,pos.getX()+.5,pos.getY()+.5,pos.getZ()+.5,
                3+p.getRandom().nextInt(2),.65);
        if(drill.left>0)return;
        drill.pos=null;
        if(DynamicSkillRules.destroysBlocks(level,getId())&&breakBlock(level,p,pos,state)&&!d.isDevMode())
            DynamicSkillRules.addExp(p,d,getId(),getId().endsWith("basic")?.0005f:.0003f);
    }
    @Override public boolean release(SkillCast<Drill> cast){cast.state().discardBeam();return true;}
    @Override public void abort(SkillCast<Drill> cast,EndReason reason){
        cast.state().discardBeam();
        if(!cast.data().isDevMode())cast.data().setCooldown(getId(),getCooldownTicks(cast.proficiency()));
    }
}

