package com.minecrafan928.tacticalmobs.ai.parkour;

import net.minecraft.entity.LivingEntity;
import net.minecraft.entity.ai.goal.Goal;
import net.minecraft.entity.mob.MobEntity;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.World;

import java.util.EnumSet;

public class GapLeapGoal extends Goal {
    private final MobEntity mob;
    private final double maxLeapRange;
    private int cooldown;

    public GapLeapGoal(MobEntity mob, double maxLeapRange) {
        this.mob = mob;
        this.maxLeapRange = maxLeapRange;
        this.setControls(EnumSet.of(Control.JUMP));
    }

    @Override
    public boolean canStart() {
        if (cooldown > 0) {
            cooldown--;
            return false;
        }
        LivingEntity target = mob.getTarget();
        if (target == null || !mob.isOnGround() || mob.isTouchingWater()) return false;

        Vec3d vel = mob.getVelocity();
        if (vel.horizontalLengthSquared() < 0.002) return false;

        Vec3d dir = new Vec3d(vel.x, 0, vel.z).normalize();
        World world = mob.getEntityWorld();
        BlockPos pos = mob.getBlockPos();

        BlockPos front = pos.add((int) Math.round(dir.x), 0, (int) Math.round(dir.z));
        if (!world.getBlockState(front.down()).isAir()) return false;

        for (int dist = 2; dist <= (int) maxLeapRange; dist++) {
            BlockPos landing = pos.add((int) Math.round(dir.x * dist), 0, (int) Math.round(dir.z * dist));
            if (!world.getBlockState(landing.down()).isAir() && world.getBlockState(landing).isAir() && world.getBlockState(landing.up()).isAir()) {
                return target.getY() >= mob.getY() - 1.5;
            }
        }
        return false;
    }

    @Override
    public void start() {
        Vec3d vel = mob.getVelocity();
        Vec3d dir = new Vec3d(vel.x, 0, vel.z).normalize();
        double power = 0.42 + (maxLeapRange * 0.06);
        mob.setVelocity(dir.x * power, 0.44, dir.z * power);
        mob.knockedBack = true;
        cooldown = 25;
    }
}
