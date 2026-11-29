package com.minecrafan928.tacticalmobs.ai.parkour;

import net.minecraft.entity.LivingEntity;
import net.minecraft.entity.ai.goal.Goal;
import net.minecraft.entity.mob.MobEntity;
import net.minecraft.util.Hand;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.World;

import java.util.EnumSet;

public class WallVaultGoal extends Goal {
    private final MobEntity mob;
    private final int maxClimbHeight;
    private int cooldown;

    public WallVaultGoal(MobEntity mob, int maxClimbHeight) {
        this.mob = mob;
        this.maxClimbHeight = maxClimbHeight;
        this.setControls(EnumSet.of(Control.JUMP, Control.MOVE));
    }

    @Override
    public boolean canStart() {
        if (cooldown > 0) {
            cooldown--;
            return false;
        }
        LivingEntity target = mob.getTarget();
        if (target == null || !mob.horizontalCollision || mob.isTouchingWater()) return false;
        if (target.getY() < mob.getY() - 0.5) return false;

        Vec3d look = mob.getRotationVec(1.0F);
        Vec3d dir = new Vec3d(look.x, 0, look.z).normalize();
        World world = mob.getEntityWorld();
        BlockPos frontBase = mob.getBlockPos().add((int) Math.round(dir.x), 0, (int) Math.round(dir.z));

        for (int h = 1; h <= maxClimbHeight; h++) {
            BlockPos check = frontBase.up(h);
            if (world.getBlockState(check).isAir() && world.getBlockState(check.up()).isAir()) {
                return true;
            }
        }
        return false;
    }

    @Override
    public void start() {
        Vec3d look = mob.getRotationVec(1.0F);
        Vec3d dir = new Vec3d(look.x, 0, look.z).normalize();
        mob.swingHand(Hand.MAIN_HAND);
        mob.setVelocity(dir.x * 0.32, 0.52, dir.z * 0.32);
        mob.knockedBack = true;
        cooldown = 18;
    }
}
