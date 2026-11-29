package com.minecrafan928.tacticalmobs.memory;

import com.mojang.serialization.Codec;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.nbt.NbtList;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.PersistentState;
import net.minecraft.world.PersistentStateType;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;

public class HivemindState extends PersistentState {
    private static final String KEY = "tacticalmobs_hivemind";
    private final List<ThreatNode> dangerZones = new ArrayList<>();
    private final List<ThreatNode> breachPoints = new ArrayList<>();

    private static final Codec<HivemindState> CODEC = NbtCompound.CODEC.xmap(
            HivemindState::fromNbt,
            HivemindState::toNbt
    );

    public static final PersistentStateType<HivemindState> TYPE = new PersistentStateType<>(
            KEY,
            HivemindState::new,
            CODEC,
            null
    );

    public static HivemindState get(ServerWorld world) {
        return world.getPersistentStateManager().getOrCreate(TYPE);
    }

    public void recordDeath(BlockPos pos, long time) {
        addOrReinforce(dangerZones, pos, time);
        markDirty();
    }

    public void recordBreach(BlockPos pos, long time) {
        addOrReinforce(breachPoints, pos, time);
        markDirty();
    }

    private void addOrReinforce(List<ThreatNode> list, BlockPos pos, long time) {
        for (ThreatNode node : list) {
            if (node.pos.isWithinDistance(pos, 6.0)) {
                node.weight = Math.min(node.weight + 1, 10);
                node.timestamp = time;
                return;
            }
        }
        if (list.size() >= 64) {
            list.removeFirst();
        }
        list.add(new ThreatNode(pos.toImmutable(), 1, time));
    }

    public BlockPos getNearestDanger(BlockPos origin, double radius, long currentTime) {
        pruneOld(dangerZones, currentTime, 24000L);
        BlockPos closest = null;
        double bestDistSq = radius * radius;
        for (ThreatNode node : dangerZones) {
            if (node.weight < 2) continue;
            double d = node.pos.getSquaredDistance(origin);
            if (d < bestDistSq) {
                bestDistSq = d;
                closest = node.pos;
            }
        }
        return closest;
    }

    public BlockPos getNearestBreach(BlockPos origin, double radius, long currentTime) {
        pruneOld(breachPoints, currentTime, 24000L);
        BlockPos best = null;
        double bestScore = 0;
        for (ThreatNode node : breachPoints) {
            double d = node.pos.getSquaredDistance(origin);
            if (d <= radius * radius && node.weight > bestScore) {
                bestScore = node.weight;
                best = node.pos;
            }
        }
        return best;
    }

    private void pruneOld(List<ThreatNode> list, long currentTime, long maxAge) {
        Iterator<ThreatNode> it = list.iterator();
        boolean changed = false;
        while (it.hasNext()) {
            if (currentTime - it.next().timestamp > maxAge) {
                it.remove();
                changed = true;
            }
        }
        if (changed) markDirty();
    }

    private NbtCompound toNbt() {
        NbtCompound nbt = new NbtCompound();
        nbt.put("DangerZones", writeList(dangerZones));
        nbt.put("BreachPoints", writeList(breachPoints));
        return nbt;
    }

    private NbtList writeList(List<ThreatNode> nodes) {
        NbtList list = new NbtList();
        for (ThreatNode node : nodes) {
            NbtCompound tag = new NbtCompound();
            tag.putInt("x", node.pos.getX());
            tag.putInt("y", node.pos.getY());
            tag.putInt("z", node.pos.getZ());
            tag.putInt("w", node.weight);
            tag.putLong("t", node.timestamp);
            list.add(tag);
        }
        return list;
    }

    private static HivemindState fromNbt(NbtCompound nbt) {
        HivemindState state = new HivemindState();
        readList(nbt.getListOrEmpty("DangerZones"), state.dangerZones);
        readList(nbt.getListOrEmpty("BreachPoints"), state.breachPoints);
        return state;
    }

    private static void readList(NbtList list, List<ThreatNode> target) {
        for (int i = 0; i < list.size(); i++) {
            list.getCompound(i).ifPresent(tag -> {
                BlockPos pos = new BlockPos(
                        tag.getInt("x", 0),
                        tag.getInt("y", 0),
                        tag.getInt("z", 0)
                );
                target.add(new ThreatNode(pos, tag.getInt("w", 1), tag.getLong("t", 0L)));
            });
        }
    }

    private static class ThreatNode {
        final BlockPos pos;
        int weight;
        long timestamp;

        ThreatNode(BlockPos pos, int weight, long timestamp) {
            this.pos = pos;
            this.weight = weight;
            this.timestamp = timestamp;
        }
    }
}
