package dev.codex.tensurahelper;

import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.IntegerProperty;
import net.minecraft.world.level.block.state.properties.Property;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.BonemealableBlock;
import net.minecraft.world.level.block.TallGrassBlock;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;

import java.util.Comparator;
import java.util.List;

/** Rapidly applies ordinary bonemeal block interactions to nearby valid targets while crouching. */
public final class BonemealSpray {
    private static final int RANGE = 6;
    private static BlockPos lastTarget;

    private BonemealSpray() {}

    public static void tick(Minecraft minecraft) {
        if (!ModuleSettings.bonemealSpray || minecraft.player == null || minecraft.level == null || minecraft.gameMode == null
            || minecraft.screen != null || !minecraft.options.keyShift.isDown()
            || !minecraft.player.getMainHandItem().is(Items.BONE_MEAL)) {
            lastTarget = null;
            return;
        }

        BlockPos origin = minecraft.player.blockPosition();
        List<BlockPos> targets = BlockPos.betweenClosedStream(
                origin.offset(-RANGE, -3, -RANGE), origin.offset(RANGE, 3, RANGE))
            .filter(pos -> pos.distToCenterSqr(minecraft.player.position()) <= RANGE * RANGE)
            .filter(pos -> {
                BlockState state = minecraft.level.getBlockState(pos);
                return state.getBlock() instanceof BonemealableBlock bonemealable
                    && !isGrass(bonemealable)
                    && (bonemealable.isValidBonemealTarget(minecraft.level, pos, state) || isMature(state));
            })
            .map(BlockPos::immutable)
            .sorted(Comparator.comparingDouble(pos -> pos.distToCenterSqr(minecraft.player.position())))
            .toList();
        if (targets.isEmpty()) {
            lastTarget = null;
            return;
        }

        BlockPos target = nextTarget(targets);
        lastTarget = target;
        Vec3 hitLocation = Vec3.atCenterOf(target).add(0.0, 0.5, 0.0);
        BlockHitResult hit = new BlockHitResult(hitLocation, Direction.UP, target, false);
        minecraft.gameMode.useItemOn(minecraft.player, InteractionHand.MAIN_HAND, hit);
        minecraft.player.swing(InteractionHand.MAIN_HAND);
    }

    private static BlockPos nextTarget(List<BlockPos> targets) {
        if (lastTarget == null) return targets.get(0);
        for (int index = 0; index < targets.size(); index++) {
            if (targets.get(index).equals(lastTarget)) return targets.get((index + 1) % targets.size());
        }
        return targets.get(0);
    }

    // Grass, moss and nylium spread plants around them rather than growing crops.
    private static boolean isGrass(BonemealableBlock block) {
        return block.getType() == BonemealableBlock.Type.NEIGHBOR_SPREADER || block instanceof TallGrassBlock;
    }

    private static boolean isMature(BlockState state) {
        for (Property<?> property : state.getProperties()) {
            if (!(property instanceof IntegerProperty ageProperty)) continue;
            String name = property.getName().toLowerCase(java.util.Locale.ROOT);
            if (!(name.contains("age") || name.contains("stage") || name.contains("growth"))) continue;
            int current = state.getValue(ageProperty);
            int maximum = ageProperty.getPossibleValues().stream().mapToInt(Integer::intValue).max().orElse(current);
            if (current >= maximum) return true;
        }
        return false;
    }
}
