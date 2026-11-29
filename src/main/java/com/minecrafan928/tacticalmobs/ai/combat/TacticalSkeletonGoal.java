package com.minecrafan928.tacticalmobs.ai.combat;

import net.minecraft.entity.LivingEntity;
import net.minecraft.entity.ai.goal.Goal;
import net.minecraft.entity.mob.AbstractSkeletonEntity;
import net.minecraft.entity.projectile.PersistentProjectileEntity;
import net.minecraft.entity.projectile.ProjectileEntity;
import net.minecraft.entity.projectile.ProjectileUtil;
import net.minecraft.item.Items;
import net.minecraft.sound.SoundEvents;
import net.minecraft.util.Hand;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Box;
import net.minecraft.util.math.Direction;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.World;

import java.util.EnumSet;
import java.util.List;

public class TacticalSkeletonGoal extends Goal {
    private final AbstractSkeletonEntity skeleton;
    private final double speed;
    private LivingEntity target;
    private int fireCd, dodgeCd, coverScanCd, strafeTimer, lostSightTicks;
    private int strafeDir = 1;
    private BlockPos coverPos, peekPos;

    public TacticalSkeletonGoal(AbstractSkeletonEntity skeleton, double speed) {
        this.skeleton = skeleton;
        this.speed = speed;
        this.setControls(EnumSet.of(Control.MOVE, Control.LOOK));
    }

    @Override
    public boolean canStart() {
        target = skeleton.getTarget();
        return target != null && target.isAlive() && skeleton.isHolding(Items.BOW);
    }

    @Override
    public boolean shouldContinue() {
        return target != null && target.isAlive() && skeleton.isHolding(Items.BOW) && skeleton.squaredDistanceTo(target) < 2304.0 && lostSightTicks < 300;
    }

    @Override
    public void stop() {
        target = null;
        coverPos = peekPos = null;
        lostSightTicks = 0;
        skeleton.setAttacking(false);
        skeleton.clearActiveItem();
        skeleton.getNavigation().stop();
    }

    @Override
    public void tick() {
        if (target == null) return;
        skeleton.getLookControl().lookAt(target, 35.0F, 35.0F);
        double distSq = skeleton.squaredDistanceTo(target);
        boolean seen = skeleton.canSee(target);
        World world = skeleton.getEntityWorld();

        if (seen) lostSightTicks = 0;
        else lostSightTicks++;

        if (fireCd > 0) fireCd--;
        if (dodgeCd > 0) dodgeCd--;
        if (coverScanCd > 0) coverScanCd--;
        if (--strafeTimer <= 0) {
            strafeDir = skeleton.getRandom().nextBoolean() ? 1 : -1;
            strafeTimer = 18 + skeleton.getRandom().nextInt(20);
        }

        if (dodgeCd == 0 && dodgeIncomingProjectile(world)) {
            dodgeCd = 14;
        }

        Hand bowHand = skeleton.getMainHandStack().isOf(Items.BOW) ? Hand.MAIN_HAND : Hand.OFF_HAND;

        if (!skeleton.isUsingItem() && fireCd <= 14) {
            skeleton.setAttacking(true);
            skeleton.setCurrentHand(bowHand);
        }

        if (seen && skeleton.isUsingItem() && skeleton.getItemUseTime() >= 16 && fireCd == 0) {
            shootPredictive(bowHand);
            skeleton.clearActiveItem();
            skeleton.setAttacking(false);
            fireCd = 18;
            strafeDir *= -1;
        }

        boolean inOpenField = world.isSkyVisible(skeleton.getBlockPos());
        if (!inOpenField) {
            coverPos = peekPos = null;
        } else if (coverScanCd == 0 && (coverPos == null || !coverPos.isWithinDistance(skeleton.getBlockPos(), 8.0) || coverPos.isWithinDistance(target.getBlockPos(), 8.0))) {
            findOpenFieldCover(world);
            coverScanCd = 45;
        }

        if (inOpenField && coverPos != null && peekPos != null && distSq >= 100.0) {
            boolean shouldPeek = skeleton.isUsingItem() && skeleton.getItemUseTime() >= 12 && fireCd <= 4;
            BlockPos goalPos = shouldPeek ? peekPos : coverPos;
            if (!skeleton.getBlockPos().isWithinDistance(goalPos, 1.1)) {
                skeleton.getNavigation().startMovingTo(goalPos.getX() + 0.5, goalPos.getY(), goalPos.getZ() + 0.5, speed * 1.15);
            } else {
                skeleton.getNavigation().stop();
            }
            return;
        }

        if (seen && distSq <= 784.0) {
            skeleton.getNavigation().stop();
            float forward = distSq < 64.0 ? -0.55F : (distSq > 400.0 ? 0.35F : 0.0F);
            skeleton.getMoveControl().strafeTo(forward, 0.85F * strafeDir);
        } else {
            skeleton.getNavigation().startMovingTo(target, speed * 1.2);
        }
    }

    private boolean dodgeIncomingProjectile(World world) {
        Box scanBox = skeleton.getBoundingBox().expand(9.0);
        List<ProjectileEntity> projectiles = world.getEntitiesByClass(ProjectileEntity.class, scanBox, p -> p.getOwner() != skeleton && p.getVelocity().lengthSquared() > 0.04);
        Vec3d skelCenter = skeleton.getEntityPos().add(0, skeleton.getHeight() * 0.5, 0);

        for (ProjectileEntity proj : projectiles) {
            Vec3d pVel = proj.getVelocity();
            Vec3d toSkel = skelCenter.subtract(proj.getEntityPos());
            if (pVel.normalize().dotProduct(toSkel.normalize()) > 0.85) {
                Vec3d side = new Vec3d(-pVel.z * strafeDir, 0, pVel.x * strafeDir);
                Vec3d dir = side.length() > 0.01 ? side.normalize() : new Vec3d(1, 0, 0);
                skeleton.setVelocity(dir.x * 0.52, skeleton.getVelocity().y, dir.z * 0.52);
                skeleton.knockedBack = true;
                strafeDir *= -1;
                return true;
            }
        }
        return false;
    }

    private void shootPredictive(Hand hand) {
        PersistentProjectileEntity arrow = ProjectileUtil.createArrowProjectile(skeleton, skeleton.getProjectileType(skeleton.getStackInHand(hand)), 1.0F, skeleton.getStackInHand(hand));

        double dist = Math.sqrt(skeleton.squaredDistanceTo(target));
        double travelTicks = dist / 2.4;
        Vec3d tVel = target.getVelocity();
        Vec3d leadPos = target.getEntityPos().add(tVel.x * travelTicks * 0.9, target.getHeight() * 0.45, tVel.z * travelTicks * 0.9);

        double dx = leadPos.x - skeleton.getX();
        double dy = leadPos.y - arrow.getY();
        double dz = leadPos.z - skeleton.getZ();
        double horiz = Math.sqrt(dx * dx + dz * dz);

        arrow.setVelocity(dx, dy + horiz * 0.145, dz, 2.25F, 0.5F);
        skeleton.playSound(SoundEvents.ENTITY_SKELETON_SHOOT, 1.0F, 1.0F / (skeleton.getRandom().nextFloat() * 0.4F + 0.8F));
        skeleton.getEntityWorld().spawnEntity(arrow);
    }

    private void findOpenFieldCover(World world) {
        BlockPos origin = skeleton.getBlockPos();
        Vec3d tEye = target.getEyePos();
        BlockPos bestCover = null;
        BlockPos bestPeek = null;
        double bestScore = -1e9;

        for (int dx = -5; dx <= 5; dx++) {
            for (int dz = -5; dz <= 5; dz++) {
                BlockPos c = origin.add(dx, 0, dz);
                if (!isStandable(world, c) || !world.isSkyVisible(c)) continue;

                Vec3d cMid = Vec3d.ofCenter(c).add(0, 1.1, 0);
                Vec3d toTarget = tEye.subtract(cMid).normalize();
                BlockPos blocker = BlockPos.ofFloored(cMid.add(toTarget.multiply(1.35)));
                if (world.getBlockState(blocker).isAir() || world.getBlockState(blocker.up()).isAir()) continue;

                for (Direction dir : Direction.Type.HORIZONTAL) {
                    BlockPos p = c.offset(dir);
                    if (!isStandable(world, p)) continue;
                    Vec3d pMid = Vec3d.ofCenter(p).add(0, 1.3, 0);
                    BlockPos pFront = BlockPos.ofFloored(pMid.add(tEye.subtract(pMid).normalize().multiply(1.35)));
                    if (world.getBlockState(pFront).isAir() && world.getBlockState(pFront.up()).isAir()) {
                        double score = 12.0 - Math.sqrt(c.getSquaredDistance(origin));
                        if (score > bestScore) {
                            bestScore = score;
                            bestCover = c;
                            bestPeek = p;
                        }
                    }
                }
            }
        }
        coverPos = bestCover;
        peekPos = bestPeek;
    }

    private boolean isStandable(World world, BlockPos p) {
        return !world.getBlockState(p.down()).isAir() && world.getBlockState(p).isAir() && world.getBlockState(p.up()).isAir();
    }
}