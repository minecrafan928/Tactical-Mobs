package com.minecrafan928.tacticalmobs.mixin;

import net.minecraft.entity.Entity;
import net.minecraft.entity.EntityType;
import net.minecraft.entity.SpawnReason;
import net.minecraft.entity.mob.CaveSpiderEntity;
import net.minecraft.entity.mob.HostileEntity;
import net.minecraft.entity.mob.SpiderEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.math.BlockPos;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(ServerWorld.class)
public abstract class SpiderSpawnMixin {

    @Unique
    private static boolean spawningPack;

    @Inject(method = "spawnEntity", at = @At("TAIL"))
    private void spawnSpiderPacks(Entity entity, CallbackInfoReturnable<Boolean> cir) {
        if (spawningPack || !cir.getReturnValue() || !(entity instanceof HostileEntity)) return;

        ServerWorld world = (ServerWorld) (Object) this;
        BlockPos pos = entity.getBlockPos();
        boolean inCave = !world.isSkyVisible(pos) && pos.getY() < 62;

        if (entity instanceof SpiderEntity && !(entity instanceof CaveSpiderEntity)) {
            int extra = inCave ? (1 + world.random.nextInt(3)) : (world.random.nextFloat() < 0.65F ? 1 + world.random.nextInt(2) : 0);
            spawnPackMembers(world, pos, extra);
        } else if (inCave && world.random.nextFloat() < 0.25F) {
            spawnPackMembers(world, pos, 2 + world.random.nextInt(2));
        }
    }

    @Unique
    private void spawnPackMembers(ServerWorld world, BlockPos origin, int count) {
        if (count <= 0) return;
        spawningPack = true;
        try {
            for (int i = 0; i < count; i++) {
                int dx = world.random.nextBetween(-3, 3);
                int dz = world.random.nextBetween(-3, 3);
                BlockPos spawnPos = origin.add(dx, 0, dz);
                if (!world.getBlockState(spawnPos).isAir() || !world.getBlockState(spawnPos.up()).isAir()) continue;

                SpiderEntity packSpider = EntityType.SPIDER.create(world, SpawnReason.NATURAL);
                if (packSpider != null) {
                    packSpider.refreshPositionAndAngles(spawnPos.getX() + 0.5, spawnPos.getY(), spawnPos.getZ() + 0.5, world.random.nextFloat() * 360.0F, 0.0F);
                    world.spawnEntity(packSpider);
                }
            }
        } finally {
            spawningPack = false;
        }
    }
}