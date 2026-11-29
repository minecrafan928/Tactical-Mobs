package com.minecrafan928.tacticalmobs.mixin;

import com.minecrafan928.tacticalmobs.ai.combat.TacticalSkeletonGoal;
import com.minecrafan928.tacticalmobs.ai.combat.TacticalSpiderGoal;
import com.minecrafan928.tacticalmobs.ai.combat.TacticalZombieGoal;
import com.minecrafan928.tacticalmobs.ai.parkour.GapLeapGoal;
import com.minecrafan928.tacticalmobs.ai.parkour.WallVaultGoal;
import com.minecrafan928.tacticalmobs.memory.HivemindState;
import net.minecraft.entity.Entity;
import net.minecraft.entity.EntityData;
import net.minecraft.entity.EntityType;
import net.minecraft.entity.LivingEntity;
import net.minecraft.entity.SpawnReason;
import net.minecraft.entity.ai.goal.BowAttackGoal;
import net.minecraft.entity.ai.goal.GoalSelector;
import net.minecraft.entity.ai.goal.MeleeAttackGoal;
import net.minecraft.entity.ai.goal.PounceAtTargetGoal;
import net.minecraft.entity.ai.goal.ZombieAttackGoal;
import net.minecraft.entity.attribute.EntityAttributes;
import net.minecraft.entity.mob.AbstractSkeletonEntity;
import net.minecraft.entity.mob.CaveSpiderEntity;
import net.minecraft.entity.mob.CreeperEntity;
import net.minecraft.entity.mob.HostileEntity;
import net.minecraft.entity.mob.IllagerEntity;
import net.minecraft.entity.mob.MobEntity;
import net.minecraft.entity.mob.PiglinEntity;
import net.minecraft.entity.mob.SpiderEntity;
import net.minecraft.entity.mob.ZombieEntity;
import net.minecraft.entity.mob.ZombifiedPiglinEntity;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Direction;
import net.minecraft.world.LocalDifficulty;
import net.minecraft.world.ServerWorldAccess;
import net.minecraft.world.World;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(MobEntity.class)
public abstract class MobEntityMixin extends LivingEntity {

    @Shadow @Final protected GoalSelector goalSelector;

    @Unique
    private boolean veteran;

    @Unique
    private static boolean spawningPack;

    protected MobEntityMixin(EntityType<? extends LivingEntity> type, World world) {
        super(type, world);
    }

    @Inject(method = "<init>", at = @At("TAIL"))
    private void addParkourGoals(EntityType<? extends MobEntity> type, World world, CallbackInfo ci) {
        if (world == null || world.isClient()) return;
        MobEntity self = (MobEntity) (Object) this;

        if (self instanceof CreeperEntity) {
            this.goalSelector.add(3, new GapLeapGoal(self, 2.5));
        } else if (self instanceof SpiderEntity spider) {
            this.goalSelector.getGoals().removeIf(entry ->
                    entry.getGoal() instanceof PounceAtTargetGoal || entry.getGoal() instanceof MeleeAttackGoal);
            this.goalSelector.add(2, new TacticalSpiderGoal(spider, 1.25));
            this.goalSelector.add(3, new GapLeapGoal(self, 5.0));
        } else if (self instanceof AbstractSkeletonEntity skeleton) {
            this.goalSelector.getGoals().removeIf(entry -> entry.getGoal() instanceof BowAttackGoal);
            this.goalSelector.add(2, new TacticalSkeletonGoal(skeleton, 1.15));
            this.goalSelector.add(3, new WallVaultGoal(self, 3));
            this.goalSelector.add(3, new GapLeapGoal(self, 4.0));
            var followRange = skeleton.getAttributeInstance(EntityAttributes.FOLLOW_RANGE);
            if (followRange != null) followRange.setBaseValue(48.0);
        } else if (self instanceof ZombieEntity zombie && !(self instanceof ZombifiedPiglinEntity)) {
            this.goalSelector.getGoals().removeIf(entry -> entry.getGoal() instanceof ZombieAttackGoal);
            this.goalSelector.add(2, new TacticalZombieGoal(zombie, 1.15));
            this.goalSelector.add(3, new WallVaultGoal(self, 3));
            this.goalSelector.add(3, new GapLeapGoal(self, 4.0));
            var followRange = zombie.getAttributeInstance(EntityAttributes.FOLLOW_RANGE);
            if (followRange != null) followRange.setBaseValue(44.0);
        } else if (self instanceof IllagerEntity || self instanceof PiglinEntity) {
            this.goalSelector.add(3, new WallVaultGoal(self, 3));
            this.goalSelector.add(3, new GapLeapGoal(self, 4.0));
        }
    }

    @Inject(method = "initialize", at = @At("TAIL"))
    private void onNaturalInitialize(ServerWorldAccess worldAccess, LocalDifficulty difficulty, SpawnReason spawnReason, EntityData entityData, CallbackInfoReturnable<EntityData> cir) {
        if (spawningPack || (spawnReason != SpawnReason.NATURAL && spawnReason != SpawnReason.CHUNK_GENERATION)) return;
        if (!((Object) this instanceof HostileEntity) || !(worldAccess instanceof ServerWorld world)) return;

        BlockPos pos = this.getBlockPos();

        if ((Object) this instanceof AbstractSkeletonEntity skeleton) {
            tuckBehindCover(world, skeleton, pos);
            return;
        }

        if ((Object) this instanceof ZombieEntity && !((Object) this instanceof ZombifiedPiglinEntity)) {
            int extra = world.random.nextFloat() < 0.22F ? (4 + world.random.nextInt(4)) : 1;
            spawnPackMembers(world, pos, extra, EntityType.ZOMBIE, 5);
            return;
        }

        boolean inCave = !world.isSkyVisible(pos) && pos.getY() < 62;
        if ((Object) this instanceof SpiderEntity && !((Object) this instanceof CaveSpiderEntity)) {
            int extra = inCave ? (1 + world.random.nextInt(3)) : (world.random.nextFloat() < 0.70F ? 1 + world.random.nextInt(2) : 0);
            spawnPackMembers(world, pos, extra, EntityType.SPIDER, 3);
        } else if (inCave && world.random.nextFloat() < 0.28F) {
            spawnPackMembers(world, pos, 2 + world.random.nextInt(2), EntityType.SPIDER, 3);
        }
    }

    @Unique
    private void tuckBehindCover(ServerWorld world, AbstractSkeletonEntity skeleton, BlockPos origin) {
        for (int dx = -6; dx <= 6; dx += 2) {
            for (int dz = -6; dz <= 6; dz += 2) {
                BlockPos p = origin.add(dx, 0, dz);
                if (world.getBlockState(p.down()).isAir() || !world.getBlockState(p).isAir() || !world.getBlockState(p.up()).isAir()) continue;
                for (Direction dir : Direction.Type.HORIZONTAL) {
                    BlockPos wall = p.offset(dir);
                    if (!world.getBlockState(wall).isAir() && !world.getBlockState(wall.up()).isAir()) {
                        skeleton.refreshPositionAndAngles(p.getX() + 0.5, p.getY(), p.getZ() + 0.5, skeleton.getYaw(), skeleton.getPitch());
                        return;
                    }
                }
            }
        }
    }

    @Unique
    private <T extends MobEntity> void spawnPackMembers(ServerWorld world, BlockPos origin, int count, EntityType<T> type, int radius) {
        if (count <= 0) return;
        spawningPack = true;
        try {
            for (int i = 0; i < count; i++) {
                int dx = world.random.nextBetween(-radius, radius);
                int dz = world.random.nextBetween(-radius, radius);
                BlockPos spawnPos = origin.add(dx, 0, dz);
                if (!world.getBlockState(spawnPos).isAir() || !world.getBlockState(spawnPos.up()).isAir()) continue;

                T member = type.create(world, SpawnReason.NATURAL);
                if (member != null) {
                    member.refreshPositionAndAngles(spawnPos.getX() + 0.5, spawnPos.getY(), spawnPos.getZ() + 0.5, world.random.nextFloat() * 360.0F, 0.0F);
                    member.initialize(world, world.getLocalDifficulty(spawnPos), SpawnReason.NATURAL, null);
                    world.spawnEntity(member);
                }
            }
        } finally {
            spawningPack = false;
        }
    }

    @Inject(method = "tryAttack", at = @At("RETURN"))
    private void onAttackSuccess(ServerWorld world, Entity target, CallbackInfoReturnable<Boolean> cir) {
        if ((Object) this instanceof HostileEntity && cir.getReturnValue() && target instanceof PlayerEntity) {
            HivemindState.get(world).recordBreach(target.getBlockPos(), world.getTime());
            if (!veteran) {
                veteran = true;
                ((MobEntity) (Object) this).setPersistent();
                var speedAttr = this.getAttributeInstance(EntityAttributes.MOVEMENT_SPEED);
                if (speedAttr != null) {
                    speedAttr.setBaseValue(speedAttr.getBaseValue() * 1.12);
                }
            }
        }
    }
}