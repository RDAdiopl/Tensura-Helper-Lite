package dev.codex.tensurahelper;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.*;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.level.block.Blocks;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;

import java.util.HashMap;
import java.util.Map;
import org.joml.Matrix4f;

/** Incrementally scans loaded client blocks. It never requests chunks from the server. */
final class DungeonVision {
    private static final int R = 24, V = 16, SIDE = R * 2 + 1, TOTAL = SIDE * SIDE * (V * 2 + 1);
    private static final int[] HORIZONTAL = horizontalOffsets();
    static final String DEATH_TOME = "twilightforest:death_tome";
    private static final int[][] EDGES = {
        {0,1},{1,3},{3,2},{2,0},{4,5},{5,7},{7,6},{6,4},{0,4},{1,5},{2,6},{3,7}
    };
    private static final Map<BlockPos, Integer> visible = new HashMap<>();
    private static BlockPos center;
    private static Object level;
    private static int cursor, pause;
    private DungeonVision() {}
    static void tick(Minecraft mc) {
        if (!DungeonAccess.active(mc) || !(FeatureSettings.doors || FeatureSettings.chests || FeatureSettings.lamps)) {
            visible.clear(); center = null; level = null; cursor = 0; pause = 0;
            return;
        }
        BlockPos player = mc.player.blockPosition();
        if (level != mc.level) {
            visible.clear();
            center = null;
        }
        if (center == null || center.distSqr(player) > 64) {
            level = mc.level; center = player; cursor = 0; pause = 0;
            refreshVisible(mc, player);
        }
        if (pause > 0) { pause--; return; }
        BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
        for (int n = 0; n < 8000 && cursor < TOTAL; n++, cursor++) {
            int i = cursor, horizontal = HORIZONTAL[i % (SIDE * SIDE)];
            int dx = horizontal % SIDE - R, dz = horizontal / SIDE - R;
            int layer = i / (SIDE * SIDE), dy = (layer + 1) / 2 * (layer % 2 == 1 ? -1 : 1);
            pos.set(center.getX() + dx, center.getY() + dy, center.getZ() + dz);
            if (!mc.level.hasChunkAt(pos)) continue;
            int color = colorAt(mc, pos);
            if (color != 0 && (visible.size() < 4096 || visible.containsKey(pos))) visible.put(pos.immutable(), color);
            else if (color == 0) visible.remove(pos);
        }
        if (cursor >= TOTAL) {
            refreshVisible(mc, player);
            cursor = 0; pause = 10;
        }
    }
    private static int[] horizontalOffsets() {
        int[] offsets = new int[SIDE * SIDE];
        int n = 0;
        offsets[n++] = R * SIDE + R;
        for (int r = 1; r <= R; r++) {
            for (int x = -r; x <= r; x++) offsets[n++] = (R - r) * SIDE + R + x;
            for (int z = -r + 1; z <= r; z++) offsets[n++] = (R + z) * SIDE + R + r;
            for (int x = r - 1; x >= -r; x--) offsets[n++] = (R + r) * SIDE + R + x;
            for (int z = r - 1; z > -r; z--) offsets[n++] = (R + z) * SIDE + R - r;
        }
        return offsets;
    }
    private static int colorAt(Minecraft mc, BlockPos pos) {
        var state = mc.level.getBlockState(pos);
        if (FeatureSettings.doors && (state.is(Blocks.MANGROVE_DOOR) || state.is(Blocks.IRON_DOOR))) return 0x55DDFF;
        if (FeatureSettings.lamps && state.is(Blocks.REDSTONE_LAMP)) return 0xFF6040;
        if (FeatureSettings.chests) {
            var id = BuiltInRegistries.BLOCK.getKey(state.getBlock());
            if (id != null && (id.getPath().equals("lootr_chest")
                || id.getNamespace().equals("lootr") && (id.getPath().equals("chest") || id.getPath().equals("trapped_chest"))))
                return 0xFFC653;
        }
        return 0;
    }
    private static void refreshVisible(Minecraft mc, BlockPos player) {
        visible.entrySet().removeIf(entry -> {
            BlockPos p = entry.getKey();
            if (Math.abs(p.getX() - player.getX()) > R || Math.abs(p.getZ() - player.getZ()) > R
                || Math.abs(p.getY() - player.getY()) > V || !mc.level.hasChunkAt(p)) return true;
            int color = colorAt(mc, p);
            if (color == 0) return true;
            entry.setValue(color);
            return false;
        });
    }
    static void render(RenderLevelStageEvent event) {
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_TRANSLUCENT_BLOCKS || visible.isEmpty()) return;
        var mc = Minecraft.getInstance();
        if (!DungeonAccess.active(mc) || mc.options.hideGui) return;
        var pose = event.getPoseStack();
        var camera = event.getCamera().getPosition();
        pose.pushPose();
        RenderSystem.enableBlend();
        RenderSystem.defaultBlendFunc();
        RenderSystem.disableDepthTest();
        RenderSystem.depthMask(false);
        try {
            RenderSystem.setShader(GameRenderer::getPositionColorShader);
            var lines = Tesselator.getInstance().begin(VertexFormat.Mode.DEBUG_LINES, DefaultVertexFormat.POSITION_COLOR);
            Matrix4f matrix = pose.last().pose();
            for (var entry : visible.entrySet()) {
                BlockPos p = entry.getKey();
                int c = entry.getValue();
                float x = (float)(p.getX() - camera.x), y = (float)(p.getY() - camera.y), z = (float)(p.getZ() - camera.z);
                for (int[] edge : EDGES) {
                    vertex(lines, matrix, x, y, z, edge[0], c);
                    vertex(lines, matrix, x, y, z, edge[1], c);
                }
            }
            BufferUploader.drawWithShader(lines.buildOrThrow());
        } finally {
            RenderSystem.depthMask(true);
            RenderSystem.enableDepthTest();
            RenderSystem.disableBlend();
            pose.popPose();
        }
    }
    private static void vertex(BufferBuilder out, Matrix4f matrix, float x, float y, float z, int corner, int color) {
        out.addVertex(matrix, x + (corner & 1), y + ((corner >> 1) & 1), z + ((corner >> 2) & 1))
            .setColor((color >> 16) & 255, (color >> 8) & 255, color & 255, 255);
    }
}
