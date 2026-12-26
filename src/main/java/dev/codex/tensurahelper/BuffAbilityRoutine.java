package dev.codex.tensurahelper;

import net.minecraft.client.Minecraft;
import net.minecraft.resources.ResourceLocation;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;

/** Runs Buffs in selection order using slot Z, then restores its original binding. */
public final class BuffAbilityRoutine {
    private record Session(UUID player, String server) {}
    private record Restore(int preset, AbilityAccess.Slot slot) {}
    private static final Map<Session, Restore> pending = new HashMap<>();
    private static List<ResourceLocation> skills = List.of();
    private static Restore original;
    private static Session session;
    private static int phase, delay, index, syncWait;
    private static boolean pressed;

    private BuffAbilityRoutine() {}
    public static boolean isRunning() { return phase != 0; }
    private static Session session(Minecraft mc) {
        return new Session(mc.player.getUUID(), mc.getCurrentServer() == null ? "local" : mc.getCurrentServer().ip);
    }
    public static void start(Minecraft mc) {
        if (mc.player == null || mc.getConnection() == null) return;
        if (isRunning() || StartupAbilityRoutine.isRunning()) {
            ClientMessages.send(mc, "Stop the other ability routine first."); return;
        }
        Session current = session(mc);
        if (pending.containsKey(current)) { ClientMessages.send(mc, "Waiting to restore the previous preset."); return; }
        var learned = SkillToggleApi.catalog(mc.player).stream().filter(s -> s.learned() && s.slottable())
            .map(SkillToggleApi.SkillInfo::id).collect(Collectors.toSet());
        List<ResourceLocation> selected = new ArrayList<>();
        for (String id : SkillToggleProfiles.buffSkills()) {
            ResourceLocation key = ResourceLocation.tryParse(id);
            if (key != null && learned.contains(id)) selected.add(key);
        }
        if (selected.isEmpty()) { ClientMessages.send(mc, "Buffs has no learned, slottable skills."); return; }
        int preset = AbilityAccess.activePreset(mc);
        var slot = preset < 0 ? null : AbilityAccess.snapshotSlot(mc, preset, 0);
        if (slot == null) { ClientMessages.send(mc, "Could not save your current ability slot."); return; }
        session = current; original = new Restore(preset, slot); skills = List.copyOf(selected);
        index = 0; pressed = false; phase = 1; delay = 0;
        if (mc.screen != null) mc.setScreen(null);
        ClientMessages.send(mc, "Running Buffs.");
    }
    public static void tick(Minecraft mc) {
        if (mc.player == null || mc.level == null || mc.getConnection() == null) {
            if (isRunning() && session != null && original != null) pending.put(session, original);
            clear(); return;
        }
        Session current = session(mc);
        Restore recovery = pending.get(current);
        if (!isRunning() && recovery != null && AbilityAccess.activePreset(mc) >= 0) {
            if (restore(recovery)) pending.remove(current);
            return;
        }
        if (!isRunning()) return;
        if (!current.equals(session)) { if (original != null) pending.put(session, original); clear(); return; }
        if (AbilityAccess.activePreset(mc) != original.preset()) { finish(mc); return; }
        if (delay-- > 0) return;
        if (phase == 1) {
            if (index >= skills.size()) { finish(mc); return; }
            if (!AbilityAccess.bind(original.preset(), 0, skills.get(index), 0)) { finish(mc); return; }
            phase = 2; delay = 8; syncWait = 60;
        } else if (phase == 2) {
            var actual = AbilityAccess.slot(mc, original.preset(), 0);
            if (actual == null || !actual.skill().equals(skills.get(index)) || actual.mode() != 0) {
                if (syncWait > 0) { syncWait -= 2; delay = 2; return; }
                finish(mc); ClientMessages.send(mc, "Buffs stopped because the skill binding was not accepted."); return;
            }
            int castTicks = AbilityAccess.castingTicks(mc, skills.get(index));
            if (castTicks < 0) {
                finish(mc); ClientMessages.send(mc, "Buffs stopped because the skill's cast time could not be checked."); return;
            }
            pressed = AbilityAccess.skill("skillActivationPacket", actual, 0);
            if (!pressed) { finish(mc); return; }
            // The server charges held spells before applying them on release.
            // Allow a few extra ticks for the activation to reach the server.
            phase = 3; delay = castTicks > 0 ? castTicks + 5 : 1;
        } else if (phase == 3) {
            AbilityAccess.skill("skillReleasePacket", new AbilityAccess.Slot(skills.get(index), 0), 0);
            pressed = false; index++; phase = 1; delay = 4;
        }
    }
    private static boolean restore(Restore r) {
        return AbilityAccess.bind(r.preset(), 0, r.slot().skill(), r.slot().mode());
    }
    private static void finish(Minecraft mc) {
        if (pressed && index < skills.size())
            AbilityAccess.skill("skillReleasePacket", new AbilityAccess.Slot(skills.get(index), 0), 0);
        if (original != null && !restore(original) && session != null) pending.put(session, original);
        clear();
        ClientMessages.send(mc, "Buffs finished; restoring your previous lineup.");
    }
    private static void clear() {
        phase = delay = index = syncWait = 0; pressed = false; original = null; session = null; skills = List.of();
    }
}
