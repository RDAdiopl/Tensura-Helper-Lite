package dev.codex.tensurahelper;

import java.util.LinkedHashSet;
import java.util.Properties;
import java.util.Set;

final class FeatureSettings {
    static boolean doors, chests, lamps, deathTome;
    static boolean arcane, full, totems, allowUndying = true, allowChance, alwaysOffhand;
    static int arcanePercent = 35, fullPercent = 25, totemPercent = 25;
    static boolean buffEnabled, buffSound = true, buffScreen = true, waitAll;
    static final Set<String> buffs = new LinkedHashSet<>();
    private FeatureSettings() {}
    private static boolean bool(Properties p, String k, boolean d) {
        return Boolean.parseBoolean(p.getProperty("extra." + k, Boolean.toString(d)));
    }
    private static int percent(Properties p, String k, int d) {
        try { return Math.max(1, Math.min(100, Integer.parseInt(p.getProperty("extra." + k, "" + d)))); }
        catch (NumberFormatException ignored) { return d; }
    }
    static void load(Properties p) {
        doors = bool(p,"doors",false); chests = bool(p,"chests",false); lamps = bool(p,"lamps",false);
        deathTome = bool(p,"deathTome",false);
        arcane = bool(p,"arcane",false); full = bool(p,"full",false); totems = bool(p,"totems",false);
        allowUndying = bool(p,"undying",true); allowChance = bool(p,"chance",false);
        alwaysOffhand = bool(p,"alwaysOffhand",false);
        arcanePercent = percent(p,"arcanePercent",35); fullPercent = percent(p,"fullPercent",25);
        totemPercent = percent(p,"totemPercent",25);
        buffEnabled = bool(p,"buffEnabled",false); buffSound = bool(p,"buffSound",true);
        buffScreen = bool(p,"buffScreen",true); waitAll = bool(p,"waitAll",false);
        buffs.clear();
        for (String id : p.getProperty("extra.buffs","").split(",")) if (!id.isBlank()) buffs.add(id);
    }
    static void save(Properties p) {
        p.setProperty("extra.doors",""+doors); p.setProperty("extra.chests",""+chests); p.setProperty("extra.lamps",""+lamps);
        p.setProperty("extra.deathTome",""+deathTome);
        p.setProperty("extra.arcane",""+arcane); p.setProperty("extra.full",""+full); p.setProperty("extra.totems",""+totems);
        p.setProperty("extra.undying",""+allowUndying); p.setProperty("extra.chance",""+allowChance);
        p.setProperty("extra.alwaysOffhand",""+alwaysOffhand);
        p.setProperty("extra.arcanePercent",""+arcanePercent); p.setProperty("extra.fullPercent",""+fullPercent);
        p.setProperty("extra.totemPercent",""+totemPercent);
        p.setProperty("extra.buffEnabled",""+buffEnabled); p.setProperty("extra.buffSound",""+buffSound);
        p.setProperty("extra.buffScreen",""+buffScreen); p.setProperty("extra.waitAll",""+waitAll);
        p.setProperty("extra.buffs",String.join(",",buffs));
    }
}
