package com.minecrafan928.tacticalmobs.ai.combat;

import net.minecraft.block.Blocks;
import net.minecraft.entity.LivingEntity;
import net.minecraft.entity.ai.goal.Goal;
import net.minecraft.entity.mob.SpiderEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.sound.SoundCategory;
import net.minecraft.sound.SoundEvents;
import net.minecraft.util.Hand;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Direction;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.World;

import java.util.EnumSet;

public class TacticalSpiderGoal extends Goal {
    private final SpiderEntity spider;
    private final double speed;
    private LivingEntity target;
    private int attackCd, dodgeCd, pounceCd, strafeTimer, climbTicks, comboCd;
    private int strafeDir = 1;
    private boolean webCombo, diveBombing;

    public TacticalSpiderGoal(SpiderEntity spider, double speed) {
        this.spider = spider;
        this.speed = speed;
        this.setControls(EnumSet.of(Control.MOVE, Control.LOOK, Control.JUMP));
    }

    @Override
    public boolean canStart() {
        target = spider.getTarget();
        return target != null && target.isAlive();
    }

    @Override
    public boolean shouldContinue() {
        return target != null && target.isAlive() && spider.squaredDistanceTo(target) < 1024.0;
    }

    @Override
    public void stop() {
        target = null;
        climbTicks = 0;
        webCombo = diveBombing = false;
        spider.setNoGravity(false);
        spider.setClimbingWall(false);
        spider.getNavigation().stop();
    }

    @Override
    public void tick() {
        if (target == null) return;
        spider.getLookControl().lookAt(target, 35.0F, 35.0F);
        double distSq = spider.squaredDistanceTo(target);
        double horizDistSq = spider.getEntityPos().subtract(target.getEntityPos()).horizontalLengthSquared();
        boolean seen = spider.canSee(target);

        if (attackCd > 0) attackCd--;
        if (dodgeCd > 0) dodgeCd--;
        if (pounceCd > 0) pounceCd--;
        if (comboCd > 0) comboCd--;
        if (--strafeTimer <= 0) {
            strafeDir = spider.getRandom().nextBoolean() ? 1 : -1;
            strafeTimer = 18 + spider.getRandom().nextInt(20);
        }

        World world = spider.getEntityWorld();
        BlockPos pos = spider.getBlockPos();

        if (diveBombing) {
            spider.fallDistance = 0.0F;
            if (distSq <= 5.5 && world instanceof ServerWorld serverWorld) {
                spider.swingHand(Hand.MAIN_HAND);
                target.damage(serverWorld, spider.getDamageSources().mobAttack(spider), 2.0F);
                spider.tryAttack(serverWorld, target);
                target.takeKnockback(0.65, spider.getX() - target.getX(), spider.getZ() - target.getZ());
                attackCd = 16;
                diveBombing = false;
            } else if (spider.isOnGround()) {
                diveBombing = false;
            }
            return;
        }

        BlockPos wallSpot = findWall(world, pos);
        if (!webCombo && comboCd == 0 && seen && distSq <= 22.0 && wallSpot != null && spider.getRandom().nextFloat() < 0.045F) {
            BlockPos tPos = target.getBlockPos();
            if (world.getBlockState(tPos).isAir()) {
                world.setBlockState(tPos, Blocks.COBWEB.getDefaultState());
                world.playSound(null, tPos, SoundEvents.ENTITY_SPIDER_AMBIENT, SoundCategory.HOSTILE, 0.9F, 1.4F);
            }
            webCombo = true;
            comboCd = 220;
        }

        Direction wallDir = getWallDirection(world, pos);
        boolean hitCeiling = !spider.isOnGround() && (!world.getBlockState(pos.up(2)).isAir() || !world.getBlockState(pos.up(3)).isAir());

        if (webCombo && (wallDir != null || hitCeiling)) {
            climbTicks++;
            spider.setNoGravity(true);
            spider.setClimbingWall(true);
            spider.fallDistance = 0.0F;

            if (hitCeiling || spider.getY() >= target.getY() + 3.2 || climbTicks >= 26) {
                launchDiveBomb();
                return;
            }

            spider.setVelocity(wallDir.getOffsetX() * 0.20, 0.44, wallDir.getOffsetZ() * 0.20);
            spider.knockedBack = true;
            return;
        }

        if (!webCombo && wallDir != null && climbTicks < 60 && target.getY() > spider.getY() + 1.0) {
            climbTicks++;
            spider.setNoGravity(true);
            spider.setClimbingWall(true);
            spider.fallDistance = 0.0F;
            if (horizDistSq <= 16.0 && seen && Math.abs(target.getY() - spider.getY()) <= 3.0) {
                launchDiveBomb();
                return;
            }
            Vec3d flat = new Vec3d(target.getX() - spider.getX(), 0, target.getZ() - spider.getZ());
            Vec3d dir = flat.length() > 0.01 ? flat.normalize() : Vec3d.ZERO;
            spider.setVelocity(dir.x * 0.28 + wallDir.getOffsetX() * 0.18, 0.40, dir.z * 0.28 + wallDir.getOffsetZ() * 0.18);
            spider.knockedBack = true;
            return;
        }

        climbTicks = 0;
        spider.setNoGravity(false);
        spider.setClimbingWall(spider.horizontalCollision);

        if (seen && spider.isOnGround() && dodgeCd == 0 && distSq < 36.0
                && target.getRotationVec(1.0F).normalize().dotProduct(spider.getEntityPos().subtract(target.getEntityPos()).normalize()) > 0.90
                && (target.handSwinging || target.isUsingItem() || distSq < 14.0)) {
            Vec3d toTarget = target.getEntityPos().subtract(spider.getEntityPos()).normalize();
            spider.addVelocity(-toTarget.z * strafeDir * 0.50 - toTarget.x * 0.12, 0.28, toTarget.x * strafeDir * 0.50 - toTarget.z * 0.12);
            spider.knockedBack = true;
            dodgeCd = 24;
            strafeDir *= -1;
        }

        if (seen && spider.isOnGround() && pounceCd == 0 && !webCombo && distSq >= 9.0 && distSq <= 56.0) {
            Vec3d diff = target.getEntityPos().add(0, target.getHeight() * 0.5, 0).subtract(spider.getEntityPos());
            Vec3d horiz = new Vec3d(diff.x, 0, diff.z);
            Vec3d dir = horiz.length() > 0.01 ? horiz.normalize() : Vec3d.ZERO;
            spider.setVelocity(dir.x * Math.min(0.68, 0.36 + horiz.length() * 0.06), Math.max(0.38, Math.min(0.56, 0.34 + diff.y * 0.10)), dir.z * Math.min(0.68, 0.36 + horiz.length() * 0.06));
            spider.knockedBack = true;
            pounceCd = 42;
            return;
        }

        if (webCombo && wallSpot != null) {
            spider.getNavigation().startMovingTo(wallSpot.getX() + 0.5, wallSpot.getY(), wallSpot.getZ() + 0.5, speed * 1.2);
        } else if (seen && distSq <= 12.0 && distSq >= 3.0 && attackCd > 0) {
            webCombo = false;
            spider.getNavigation().stop();
            spider.getMoveControl().strafeTo(0.4F, 0.75F * strafeDir);
        } else {
            webCombo = false;
            spider.getNavigation().startMovingTo(target, speed * 1.1);
        }

        double reach = (spider.getWidth() * 2.1F) * (spider.getWidth() * 2.1F) + target.getWidth();
        if (distSq <= reach && attackCd == 0 && world instanceof ServerWorld serverWorld) {
            spider.swingHand(Hand.MAIN_HAND);
            if (spider.tryAttack(serverWorld, target)) {
                target.takeKnockback(0.55, spider.getX() - target.getX(), spider.getZ() - target.getZ());
            }
            attackCd = 15;
            strafeDir *= -1;
        }
    }

    private void launchDiveBomb() {
        climbTicks = 0;
        webCombo = false;
        diveBombing = true;
        spider.setNoGravity(false);
        spider.setClimbingWall(false);
        spider.fallDistance = 0.0F;
        Vec3d diff = target.getEntityPos().add(0, target.getHeight() * 0.5, 0).subtract(spider.getEntityPos());
        Vec3d horiz = new Vec3d(diff.x, 0, diff.z);
        Vec3d dir = horiz.length() > 0.01 ? horiz.normalize() : Vec3d.ZERO;
        double h = Math.min(0.76, 0.40 + horiz.length() * 0.07);
        double v = Math.max(-0.48, Math.min(0.28, diff.y * 0.08));
        spider.setVelocity(dir.x * h, v, dir.z * h);
        spider.knockedBack = true;
        pounceCd = 34;
    }

    private Direction getWallDirection(World world, BlockPos pos) {
        for (Direction dir : Direction.Type.HORIZONTAL) {
            BlockPos side = pos.offset(dir);
            if (!world.getBlockState(side).isAir() || !world.getBlockState(side.up()).isAir()) return dir;
        }
        return null;
    }

    private BlockPos findWall(World world, BlockPos origin) {
        BlockPos best = null;
        double bestDist = 1e9;
        for (int dx = -6; dx <= 6; dx += 2) {
            for (int dz = -6; dz <= 6; dz += 2) {
                BlockPos p = origin.add(dx, 0, dz);
                if (!world.getBlockState(p).isAir()) continue;
                for (Direction dir : Direction.Type.HORIZONTAL) {
                    BlockPos wall = p.offset(dir);
                    if (!world.getBlockState(wall).isAir() && !world.getBlockState(wall.up(2)).isAir() && p.getSquaredDistance(origin) < bestDist) {
                        bestDist = p.getSquaredDistance(origin);
                        best = p;
                    }
                }
            }
        }
        return best;
    }
}