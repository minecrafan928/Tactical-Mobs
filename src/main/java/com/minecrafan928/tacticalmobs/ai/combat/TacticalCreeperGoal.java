package com.minecrafan928.tacticalmobs.ai.combat;

import net.minecraft.entity.LivingEntity;
import net.minecraft.entity.ai.goal.Goal;
import net.minecraft.entity.mob.CreeperEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.Hand;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.World;

import java.util.ArrayDeque;
import java.util.Deque;
import java.util.EnumSet;

public class TacticalCreeperGoal extends Goal {
    private final CreeperEntity creeper;
    private final double speed;
    private LivingEntity target;
    private int attackCd, dodgeCd, diveCd, parkourCd, strafeTimer, meleeHits, soundTimer, trailCd;
    private int strafeDir = 1;
    private boolean suicideMode;
    private BlockPos heardPos;
    private final Deque<BlockPos> trail = new ArrayDeque<>();

    public TacticalCreeperGoal(CreeperEntity creeper, double speed) {
        this.creeper = creeper;
        this.speed = speed;
        this.setControls(EnumSet.of(Control.MOVE, Control.LOOK));
    }

    @Override
    public boolean canStart() {
        target = creeper.getTarget();
        return target != null && target.isAlive();
    }

    @Override
    public boolean shouldContinue() {
        return target != null && target.isAlive() && creeper.squaredDistanceTo(target) < 1024.0;
    }

    @Override
    public void stop() {
        target = null;
        heardPos = null;
        trail.clear();
        suicideMode = false;
        meleeHits = soundTimer = 0;
        creeper.setFuseSpeed(-1);
        creeper.getNavigation().stop();
    }

    @Override
    public void tick() {
        if (target == null) return;
        creeper.getLookControl().lookAt(target, 30.0F, 30.0F);
        double distSq = creeper.squaredDistanceTo(target);
        boolean seen = creeper.canSee(target);

        if (attackCd > 0) attackCd--;
        if (dodgeCd > 0) dodgeCd--;
        if (diveCd > 0) diveCd--;
        if (parkourCd > 0) parkourCd--;
        if (soundTimer > 0) soundTimer--;
        if (--strafeTimer <= 0) {
            strafeDir = creeper.getRandom().nextBoolean() ? 1 : -1;
            strafeTimer = 20 + creeper.getRandom().nextInt(20);
        }

        if (target.getY() <= creeper.getY() + 1.2) {
            trail.clear();
        } else if (--trailCd <= 0 && target.isOnGround() && distSq < 400.0) {
            trailCd = 8;
            BlockPos p = target.getBlockPos();
            if (trail.isEmpty() || !trail.peekLast().isWithinDistance(p, 1.5)) {
                if (trail.size() >= 10) trail.removeFirst();
                trail.addLast(p);
            }
        }
        while (!trail.isEmpty() && (creeper.getBlockPos().isWithinDistance(trail.peekFirst(), 2.0) || trail.peekFirst().getY() > target.getY() + 1.5)) {
            trail.removeFirst();
        }

        if (followHighGround(distSq, seen)) return;

        if (!seen && distSq <= 400.0 && (target.isUsingItem() || target.isSprinting() || target.handSwinging || (!target.isSneaking() && target.getVelocity().horizontalLengthSquared() > 0.008))) {
            heardPos = target.getBlockPos();
            soundTimer = 140;
        }

        boolean shielding = seen && target.isBlocking() && distSq < 49.0;
        if (creeper.getHealth() <= creeper.getMaxHealth() * 0.4F || (creeper.horizontalCollision && distSq < 16.0) || shielding || meleeHits >= 3) {
            suicideMode = true;
        }

        if (suicideMode) {
            boolean outOfRange = distSq > 16.0 || Math.abs(target.getY() - creeper.getY()) > 2.8;
            if (outOfRange) {
                creeper.setFuseSpeed(-1);
                if (!shielding && creeper.getHealth() > creeper.getMaxHealth() * 0.4F) suicideMode = false;
            }
            Vec3d dest = target.getEntityPos();
            if (shielding && distSq > 4.5) {
                Vec3d flat = new Vec3d(target.getRotationVec(1.0F).x, 0, target.getRotationVec(1.0F).z).normalize();
                dest = dest.subtract(flat.multiply(1.8)).add(-flat.z * strafeDir * 1.4, 0, flat.x * strafeDir * 1.4);
            }
            creeper.getNavigation().startMovingTo(dest.x, dest.y, dest.z, speed * 1.32);

            if (distSq <= 22.0 && distSq >= 2.5 && creeper.isOnGround() && diveCd == 0) {
                Vec3d diveDest = target.getEntityPos().add(0, target.getHeight() + 0.4, 0);
                if (shielding) diveDest = diveDest.subtract(new Vec3d(target.getRotationVec(1.0F).x, 0, target.getRotationVec(1.0F).z).normalize().multiply(1.4));
                leapToward(diveDest, 0.44);
                diveCd = 28;
            }
            if (!outOfRange && distSq <= 11.0) {
                creeper.setFuseSpeed(1);
                creeper.ignite();
            }
            return;
        }

        creeper.setFuseSpeed(-1);

        if (!seen && soundTimer > 0 && heardPos != null) {
            if (distSq <= 24.0 || creeper.getBlockPos().isWithinDistance(heardPos, 2.5)) {
                suicideMode = true;
                heardPos = null;
                if (creeper.isOnGround() && diveCd == 0) {
                    leapToward(target.getEntityPos().add(0, target.getHeight() + 0.4, 0), 0.44);
                    diveCd = 28;
                }
            } else {
                creeper.getNavigation().startMovingTo(heardPos.getX() + 0.5, heardPos.getY(), heardPos.getZ() + 0.5, speed * 0.95);
            }
            return;
        }

        if (seen && creeper.isOnGround() && creeper.getVelocity().y <= 0.05 && dodgeCd == 0 && distSq < 36.0
                && target.getRotationVec(1.0F).normalize().dotProduct(creeper.getEntityPos().subtract(target.getEntityPos()).normalize()) > 0.92
                && (target.handSwinging || target.isUsingItem() || distSq < 16.0)) {
            Vec3d toTarget = target.getEntityPos().subtract(creeper.getEntityPos()).normalize();
            creeper.addVelocity(-toTarget.z * strafeDir * 0.58 - toTarget.x * 0.18, 0.30, toTarget.x * strafeDir * 0.58 - toTarget.z * 0.18);
            creeper.knockedBack = true;
            dodgeCd = 22;
        }

        if (seen && distSq <= 14.0 && distSq >= 3.5 && attackCd > 0) {
            creeper.getNavigation().stop();
            creeper.getMoveControl().strafeTo(0.45F, 0.85F * strafeDir);
        } else {
            creeper.getNavigation().startMovingTo(target, speed * 1.15);
        }

        double reach = (creeper.getWidth() * 2.1F) * (creeper.getWidth() * 2.1F) + target.getWidth();
        if (distSq <= reach && attackCd == 0 && creeper.getEntityWorld() instanceof ServerWorld serverWorld) {
            creeper.swingHand(Hand.MAIN_HAND);
            if (target.damage(serverWorld, creeper.getDamageSources().mobAttack(creeper), 3.0F)) {
                target.takeKnockback(0.35, creeper.getX() - target.getX(), creeper.getZ() - target.getZ());
            }
            meleeHits++;
            attackCd = 14;
            strafeDir *= -1;
        }
    }

    private boolean followHighGround(double distSq, boolean seen) {
        double yDiff = target.getY() - creeper.getY();
        if (yDiff <= 1.5 || (seen && distSq <= 14.0)) {
            trail.clear();
            return false;
        }
        BlockPos step = trail.peekFirst();
        if (step == null) step = findHighSpot();
        if (step == null || step.getY() <= creeper.getY() + 0.5 || step.getY() > target.getY() + 1.5) return false;

        double dSq = creeper.getBlockPos().getSquaredDistance(step);
        if (creeper.isOnGround() && parkourCd == 0 && dSq > 3.5 && dSq <= 25.0 && step.getY() >= creeper.getBlockPos().getY()) {
            leapToward(Vec3d.ofCenter(step).add(0, 0.4, 0), 0.47);
            parkourCd = 16;
            return true;
        }
        creeper.getNavigation().startMovingTo(step.getX() + 0.5, step.getY(), step.getZ() + 0.5, speed * 1.25);
        return true;
    }

    private BlockPos findHighSpot() {
        World world = creeper.getEntityWorld();
        BlockPos origin = creeper.getBlockPos(), tPos = target.getBlockPos(), best = null;
        double bestScore = -1e9;
        for (int dx = -10; dx <= 10; dx += 2) {
            for (int dz = -10; dz <= 10; dz += 2) {
                for (int dy = 1; dy <= 5; dy++) {
                    BlockPos p = origin.add(dx, dy, dz);
                    if (!world.getBlockState(p.down()).isAir() && world.getBlockState(p).isAir() && world.getBlockState(p.up()).isAir()) {
                        double score = (p.getY() - origin.getY()) * 3.0 - Math.sqrt(p.getSquaredDistance(tPos));
                        if (score > bestScore) { bestScore = score; best = p; }
                    }
                }
            }
        }
        return best;
    }

    private void leapToward(Vec3d dest, double baseV) {
        Vec3d diff = dest.subtract(creeper.getEntityPos());
        Vec3d horiz = new Vec3d(diff.x, 0, diff.z);
        Vec3d dir = horiz.length() > 0.001 ? horiz.normalize() : Vec3d.ZERO;
        creeper.setVelocity(dir.x * Math.min(0.68, 0.32 + horiz.length() * 0.09), Math.max(baseV, Math.min(0.64, baseV - 0.04 + diff.y * 0.12)), dir.z * Math.min(0.68, 0.32 + horiz.length() * 0.09));
        creeper.knockedBack = true;
    }
}