package dev.codex.tensurahelper;

/** Select a function by its menu name. */
final class ShortcutActionScreen extends OptionsScreen {
    private final ShortcutsScreen shortcuts;
    ShortcutActionScreen(ShortcutsScreen shortcuts) {
        super("Choose shortcut function", shortcuts);
        this.shortcuts = shortcuts;
    }
    @Override protected void configure() {
        for (HelperAction action : HelperAction.values()) {
            String group = switch (action) {
                case WARPS, TRACKER, GROUPS, SKILLS -> "Addons";
                case CHESTS, CONSUMABLES -> "Chaos Dungeon";
                default -> "Extras";
            };
            option(() -> group + " · " + action.label, () -> shortcuts.choose(action));
        }
    }
}
