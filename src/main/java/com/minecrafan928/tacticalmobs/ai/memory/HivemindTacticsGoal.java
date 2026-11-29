package com.minecrafan928.tacticalmobs.ai.memory;

import com.minecrafan928.tacticalmobs.memory.HivemindState;
import net.minecraft.entity.LivingEntity;
import net.minecraft.entity.ai.goal.Goal;
import net.minecraft.entity.mob.HostileEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Vec3d;

import java.util.EnumSet;

public class HivemindTacticsGoal extends Goal {
    private final HostileEntity mob;
    private final double speed;
    private BlockPos flankTarget;
    private int checkTimer;

    public HivemindTacticsGoal(HostileEntity mob, double speed) {
        this.mob = mob;
        this.speed = speed;
        this.setControls(EnumSet.of(Control.MOVE));
    }

    @Override
    public boolean canStart() {
        if (--checkTimer > 0) return false;
        checkTimer = 12 + mob.getRandom().nextInt(12);

        LivingEntity target = mob.getTarget();
        if (target == null || !(mob.getEntityWorld() instanceof ServerWorld serverWorld)) return false;

        HivemindState state = HivemindState.get(serverWorld);
        long time = serverWorld.getTime();
        BlockPos danger = state.getNearestDanger(mob.getBlockPos(), 16.0, time);

        if (danger != null) {
            Vec3d away = Vec3d.ofCenter(mob.getBlockPos()).subtract(Vec3d.ofCenter(danger)).normalize();
            Vec3d side = new Vec3d(-away.z, 0, away.x).multiply(mob.getRandom().nextBoolean() ? 8.0 : -8.0);
            Vec3d targetDir = target.getEntityPos().subtract(mob.getEntityPos()).normalize().multiply(6.0);
            Vec3d flankVec = mob.getEntityPos().add(side).add(targetDir);
            this.flankTarget = BlockPos.ofFloored(flankVec);
            return true;
        }

        BlockPos breach = state.getNearestBreach(mob.getBlockPos(), 28.0, time);
        if (breach != null && !mob.getBlockPos().isWithinDistance(breach, 3.0) && mob.squaredDistanceTo(target) > 36.0) {
            this.flankTarget = breach;
            return true;
        }

        return false;
    }

    @Override
    public boolean shouldContinue() {
        return flankTarget != null && mob.getTarget() != null && !mob.getBlockPos().isWithinDistance(flankTarget, 2.0) && !mob.getNavigation().isIdle();
    }

    @Override
    public void start() {
        if (flankTarget != null) {
            mob.getNavigation().startMovingTo(flankTarget.getX(), flankTarget.getY(), flankTarget.getZ(), speed * 1.15);
        }
    }

    @Override
    public void stop() {
        flankTarget = null;
    }
}
