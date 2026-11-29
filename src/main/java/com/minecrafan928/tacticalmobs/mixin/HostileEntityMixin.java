package com.minecrafan928.tacticalmobs.mixin;

import com.minecrafan928.tacticalmobs.ai.memory.HivemindTacticsGoal;
import com.minecrafan928.tacticalmobs.memory.HivemindState;
import net.minecraft.entity.EntityType;
import net.minecraft.entity.damage.DamageSource;
import net.minecraft.entity.mob.HostileEntity;
import net.minecraft.entity.mob.PathAwareEntity;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.world.World;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(HostileEntity.class)
public abstract class HostileEntityMixin extends PathAwareEntity {

    protected HostileEntityMixin(EntityType<? extends PathAwareEntity> type, World world) {
        super(type, world);
    }

    @Inject(method = "<init>", at = @At("TAIL"))
    private void initHivemind(EntityType<? extends HostileEntity> type, World world, CallbackInfo ci) {
        if (world == null || world.isClient()) return;
        HostileEntity self = (HostileEntity) (Object) this;
        this.goalSelector.add(1, new HivemindTacticsGoal(self, 1.15));
    }

    @Override
    public void onDeath(DamageSource damageSource) {
        super.onDeath(damageSource);
        if (this.getEntityWorld() instanceof ServerWorld serverWorld && damageSource.getAttacker() instanceof PlayerEntity) {
            HivemindState.get(serverWorld).recordDeath(this.getBlockPos(), serverWorld.getTime());
        }
    }
}