package com.minecrafan928.tacticalmobs.mixin;

import com.minecrafan928.tacticalmobs.ai.combat.TacticalCreeperGoal;
import net.minecraft.entity.EntityType;
import net.minecraft.entity.ai.goal.CreeperIgniteGoal;
import net.minecraft.entity.ai.goal.MeleeAttackGoal;
import net.minecraft.entity.mob.CreeperEntity;
import net.minecraft.entity.mob.HostileEntity;
import net.minecraft.world.World;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(CreeperEntity.class)
public abstract class CreeperEntityMixin extends HostileEntity {

    protected CreeperEntityMixin(EntityType<? extends HostileEntity> type, World world) {
        super(type, world);
    }

    @Inject(method = "initGoals", at = @At("TAIL"))
    private void initGoals(CallbackInfo ci) {
        CreeperEntity creeper = (CreeperEntity) (Object) this;
        this.goalSelector.getGoals().removeIf(entry ->
                entry.getGoal() instanceof CreeperIgniteGoal || entry.getGoal() instanceof MeleeAttackGoal);
        this.goalSelector.add(2, new TacticalCreeperGoal(creeper, 1.15));
    }
}
