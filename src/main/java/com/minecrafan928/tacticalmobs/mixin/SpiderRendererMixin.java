package com.minecrafan928.tacticalmobs.mixin;

import net.minecraft.client.render.entity.LivingEntityRenderer;
import net.minecraft.client.render.entity.state.LivingEntityRenderState;
import net.minecraft.client.util.math.MatrixStack;
import net.minecraft.entity.LivingEntity;
import net.minecraft.entity.mob.SpiderEntity;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Direction;
import net.minecraft.util.math.RotationAxis;
import net.minecraft.world.World;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.util.WeakHashMap;

@Mixin(LivingEntityRenderer.class)
public abstract class SpiderRendererMixin {

    @Unique
    private static final WeakHashMap<LivingEntityRenderState, Rot> SPIDER_ROT = new WeakHashMap<>();

    @Inject(method = "updateRenderState", at = @At("TAIL"))
    private void captureSpiderSurface(LivingEntity entity, LivingEntityRenderState state, float tickDelta, CallbackInfo ci) {
        if (!(entity instanceof SpiderEntity spider)) return;

        float targetPitch = 0.0F;
        float targetRoll = 0.0F;
        World world = spider.getEntityWorld();
        BlockPos pos = spider.getBlockPos();

        if (!spider.isOnGround() && (!world.getBlockState(pos.up(2)).isAir() || !world.getBlockState(pos.up(3)).isAir())) {
            targetRoll = 180.0F;
        } else if (spider.isClimbingWall() || spider.hasNoGravity()) {
            targetPitch = -90.0F;
            for (Direction dir : Direction.Type.HORIZONTAL) {
                if (!world.getBlockState(pos.offset(dir)).isAir() || !world.getBlockState(pos.offset(dir).up()).isAir()) {
                    float wallYaw = dir.getPositiveHorizontalDegrees();
                    float diff = wallYaw - spider.bodyYaw;
                    while (diff > 180.0F) diff -= 360.0F;
                    while (diff < -180.0F) diff += 360.0F;
                    if (Math.abs(diff) > 90.0F) targetPitch = 90.0F;
                    break;
                }
            }
        }

        Rot rot = SPIDER_ROT.computeIfAbsent(state, k -> new Rot());
        rot.pitch += (targetPitch - rot.pitch) * 0.45F;
        rot.roll += (targetRoll - rot.roll) * 0.45F;
    }

    @Inject(method = "setupTransforms", at = @At("TAIL"))
    private void applySpiderSurfaceRotation(LivingEntityRenderState state, MatrixStack matrices, float bodyYaw, float baseHeight, CallbackInfo ci) {
        Rot rot = SPIDER_ROT.get(state);
        if (rot == null || (Math.abs(rot.pitch) < 0.5F && Math.abs(rot.roll) < 0.5F)) return;

        matrices.translate(0.0, state.height * 0.5, 0.0);
        if (Math.abs(rot.roll) >= 0.5F) {
            matrices.multiply(RotationAxis.POSITIVE_Z.rotationDegrees(rot.roll));
            matrices.translate(0.0, -0.35, 0.0);
        }
        if (Math.abs(rot.pitch) >= 0.5F) {
            matrices.multiply(RotationAxis.POSITIVE_X.rotationDegrees(rot.pitch));
        }
        matrices.translate(0.0, -state.height * 0.5, 0.0);
    }

    @Unique
    private static class Rot {
        float pitch;
        float roll;
    }
}