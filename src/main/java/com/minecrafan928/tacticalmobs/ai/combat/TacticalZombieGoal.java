package com.minecrafan928.tacticalmobs.ai.combat;

import com.minecrafan928.tacticalmobs.memory.HivemindState;
import net.minecraft.entity.LivingEntity;
import net.minecraft.entity.ai.goal.Goal;
import net.minecraft.entity.mob.ZombieEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.Hand;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Box;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.World;

import java.util.ArrayDeque;
import java.util.Deque;
import java.util.EnumSet;
import java.util.List;
import java.util.WeakHashMap;

public class TacticalZombieGoal extends Goal {
    private static final WeakHashMap<ZombieEntity, TacticalZombieGoal> ACTIVE_GOALS = new WeakHashMap<>();

    private final ZombieEntity zombie;
    private final double speed;
    private LivingEntity target;
    private int attackCd, lungeCd, parkourCd, rallyCd, trailCd, comboHits, lostSightTicks;
    private int flankSlot;
    private final Deque<BlockPos> trail = new ArrayDeque<>();

    public TacticalZombieGoal(ZombieEntity zombie, double speed) {
        this.zombie = zombie;
        this.speed = speed;
        this.flankSlot = (zombie.getId() % 3) - 1;
        this.setControls(EnumSet.of(Control.MOVE, Control.LOOK));
        ACTIVE_GOALS.put(zombie, this);
    }

    @Override
    public boolean canStart() {
        target = zombie.getTarget();
        return target != null && target.isAlive();
    }

    @Override
    public boolean shouldContinue() {
        return target != null && target.isAlive() && zombie.squaredDistanceTo(target) < 1600.0 && lostSightTicks < 320;
    }

    @Override
    public void stop() {
        target = null;
        trail.clear();
        comboHits = lostSightTicks = 0;
        zombie.setAttacking(false);
        zombie.getNavigation().stop();
    }

    @Override
    public void tick() {
        if (target == null) return;
        zombie.getLookControl().lookAt(target, 35.0F, 35.0F);
        zombie.setAttacking(true);
        double distSq = zombie.squaredDistanceTo(target);
        boolean seen = zombie.canSee(target);
        World world = zombie.getEntityWorld();

        if (seen) lostSightTicks = 0;
        else lostSightTicks++;

        if (attackCd > 0) attackCd--;
        if (lungeCd > 0) lungeCd--;
        if (parkourCd > 0) parkourCd--;
        if (rallyCd > 0) rallyCd--;

        if (rallyCd == 0 && world instanceof ServerWorld serverWorld) {
            rallyHorde(serverWorld);
            rallyCd = 25;
        }

        if (zombie.isTouchingWater()) {
            Vec3d toTarget = target.getEntityPos().subtract(zombie.getEntityPos());
            Vec3d flat = new Vec3d(toTarget.x, 0, toTarget.z);
            Vec3d swimDir = flat.length() > 0.01 ? flat.normalize() : Vec3d.ZERO;
            double vY = zombie.horizontalCollision ? 0.28 : (toTarget.y > -0.5 ? 0.08 : -0.02);
            zombie.setVelocity(swimDir.x * 0.16, vY, swimDir.z * 0.16);
            zombie.knockedBack = true;
            tryMelee(distSq, world);
            return;
        }

        if (target.getY() <= zombie.getY() + 1.2) {
            trail.clear();
        } else if (--trailCd <= 0 && target.isOnGround() && distSq < 400.0) {
            trailCd = 8;
            BlockPos p = target.getBlockPos();
            if (trail.isEmpty() || !trail.peekLast().isWithinDistance(p, 1.5)) {
                if (trail.size() >= 10) trail.removeFirst();
                trail.addLast(p);
            }
        }
        while (!trail.isEmpty() && (zombie.getBlockPos().isWithinDistance(trail.peekFirst(), 2.0) || trail.peekFirst().getY() > target.getY() + 1.5)) {
            trail.removeFirst();
        }

        if (followHighGround(distSq, seen)) return;

        if (seen && zombie.isOnGround() && lungeCd == 0 && distSq >= 12.0 && distSq <= 36.0 && Math.abs(target.getY() - zombie.getY()) <= 2.0) {
            Vec3d toTarget = target.getEntityPos().subtract(zombie.getEntityPos());
            Vec3d flat = new Vec3d(toTarget.x, 0, toTarget.z).normalize();
            Vec3d side = new Vec3d(-flat.z * flankSlot * 0.22, 0, flat.x * flankSlot * 0.22);
            Vec3d dir = flat.add(side).normalize();
            zombie.setVelocity(dir.x * 0.46, 0.30, dir.z * 0.46);
            zombie.knockedBack = true;
            lungeCd = 45;
            return;
        }

        Vec3d dest = computeFlankDestination(distSq, seen);
        zombie.getNavigation().startMovingTo(dest.x, dest.y, dest.z, speed * 1.12);

        tryMelee(distSq, world);
    }

    private void tryMelee(double distSq, World world) {
        double reach = (zombie.getWidth() * 2.15F) * (zombie.getWidth() * 2.15F) + target.getWidth();
        if (distSq <= reach && attackCd == 0 && world instanceof ServerWorld serverWorld) {
            zombie.swingHand(Hand.MAIN_HAND);
            comboHits++;
            boolean hit = zombie.tryAttack(serverWorld, target);
            if (hit) {
                if (comboHits >= 3) {
                    target.damage(serverWorld, zombie.getDamageSources().mobAttack(zombie), 2.5F);
                    target.takeKnockback(0.75, zombie.getX() - target.getX(), zombie.getZ() - target.getZ());
                    comboHits = 0;
                    attackCd = 18;
                } else {
                    target.takeKnockback(0.22, zombie.getX() - target.getX(), zombie.getZ() - target.getZ());
                    attackCd = 13;
                }
            } else {
                comboHits = 0;
                attackCd = 14;
            }
        }
    }

    private Vec3d computeFlankDestination(double distSq, boolean seen) {
        Vec3d tPos = target.getEntityPos();
        if (distSq <= 16.0) {
            if (seen && target.isBlocking()) {
                Vec3d look = target.getRotationVec(1.0F);
                Vec3d flat = new Vec3d(look.x, 0, look.z).normalize();
                int sideDir = flankSlot == 0 ? 1 : flankSlot;
                return tPos.subtract(flat.multiply(1.5)).add(-flat.z * sideDir * 1.5, 0, flat.x * sideDir * 1.5);
            }
            return tPos;
        }

        Vec3d toTarget = tPos.subtract(zombie.getEntityPos());
        Vec3d flat = new Vec3d(toTarget.x, 0, toTarget.z);
        if (flat.lengthSquared() < 0.01) return tPos;
        Vec3d dir = flat.normalize();
        Vec3d perp = new Vec3d(-dir.z, 0, dir.x);
        double spread = Math.min(5.0, Math.sqrt(distSq) * 0.32) * flankSlot;
        return tPos.add(perp.multiply(spread));
    }

    private void rallyHorde(ServerWorld world) {
        Box box = zombie.getBoundingBox().expand(36.0, 14.0, 36.0);
        List<ZombieEntity> allies = world.getEntitiesByClass(ZombieEntity.class, box, z -> z != zombie && z.isAlive());
        int slotIndex = 0;
        for (ZombieEntity ally : allies) {
            if (ally.getTarget() == null || !ally.getTarget().isAlive()) {
                ally.setTarget(target);
            }
            TacticalZombieGoal allyGoal = ACTIVE_GOALS.get(ally);
            if (allyGoal != null) {
                allyGoal.flankSlot = (slotIndex % 3) - 1;
                slotIndex++;
            }
        }
        BlockPos danger = HivemindState.get(world).getNearestDanger(zombie.getBlockPos(), 14.0, world.getTime());
        if (danger != null && flankSlot == 0) {
            flankSlot = zombie.getRandom().nextBoolean() ? 1 : -1;
        }
    }

    private boolean followHighGround(double distSq, boolean seen) {
        double yDiff = target.getY() - zombie.getY();
        if (yDiff <= 1.5 || (seen && distSq <= 14.0)) {
            trail.clear();
            return false;
        }
        BlockPos step = trail.peekFirst();
        if (step == null) step = findHighSpot();
        if (step == null || step.getY() <= zombie.getY() + 0.5 || step.getY() > target.getY() + 1.5) return false;

        double dSq = zombie.getBlockPos().getSquaredDistance(step);
        if (zombie.isOnGround() && parkourCd == 0 && dSq > 3.5 && dSq <= 25.0 && step.getY() >= zombie.getBlockPos().getY()) {
            Vec3d dest = Vec3d.ofCenter(step).add(0, 0.4, 0);
            Vec3d diff = dest.subtract(zombie.getEntityPos());
            Vec3d horiz = new Vec3d(diff.x, 0, diff.z);
            Vec3d dir = horiz.length() > 0.001 ? horiz.normalize() : Vec3d.ZERO;
            zombie.setVelocity(dir.x * Math.min(0.60, 0.30 + horiz.length() * 0.08), Math.max(0.45, Math.min(0.60, 0.41 + diff.y * 0.11)), dir.z * Math.min(0.60, 0.30 + horiz.length() * 0.08));
            zombie.knockedBack = true;
            parkourCd = 18;
            return true;
        }
        zombie.getNavigation().startMovingTo(step.getX() + 0.5, step.getY(), step.getZ() + 0.5, speed * 1.12);
        return true;
    }

    private BlockPos findHighSpot() {
        World world = zombie.getEntityWorld();
        BlockPos origin = zombie.getBlockPos(), tPos = target.getBlockPos(), best = null;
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
}
