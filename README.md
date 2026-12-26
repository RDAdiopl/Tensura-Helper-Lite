# Tensura Helper Lite

A client-side NeoForge helper for Minecraft **1.21.1**. It adds inventory tools, skill management, tracking and HUD features for Tensura gameplay.

## Features

| Area | Tools |
| --- | --- |
| Inventory and automation | Auto Decraft, Mass Breed, Mass Naming, Bone Meal Spray, Chest Collector and Input Repeater |
| Travel | Saved warps, warp cooldowns and clickable coordinates in chat |
| Skills | Skill Groups, presets, Quick Skills, per-mode skill toggles, startup and buff routines |
| Tracking | Mob-only Entity Tracker with highlighting and alerts, plus Explorer's Compass and Nature's Compass integration |
| HUD and alerts | Prestige quest pins, configurable HUD, whisper alerts and surge countdown integration |

This Lite edition excludes Combat Mode and Aura, nearby player alerts and allies, Scroll Cycle, Core + Synth, equipment presets and Soul Steal toggling. Vanilla lodestone compass integration is also excluded.

## Installation

1. Install NeoForge for Minecraft 1.21.1.
2. Download [Tensura Helper Lite v1.39](https://github.com/RDAdiopl/Tensura-Helper-Lite/releases/download/v1.39/tensurahelper-lite-1.39.jar).
3. Place the JAR in the `mods` folder of your Minecraft instance.
4. Launch the NeoForge client.

Use automation only where the server rules permit it.

## Getting started

- Open your inventory and select **Tensura Helper**.
- **Addons** contains Warps, Entity Tracker, Skill Groups, Skills Toggle and Chest Collector. Scroll to see all entries.
- **Extras** contains Mass Breed, Mass Naming, Bone Meal Spray and Input Repeater settings.
- **Settings** contains HUD settings, HUD positioning and Surge API setup.
- Auto Decraft and Quick Skills are also available from the inventory screen.

Optional shortcuts are available under **Options → Controls → Tensura Helper**. Bind keys for Mass Naming, Mass Breed, Warps, Entity Tracker, Input Repeater or Chest Collector. These shortcuts have no default key assigned.

### Input Repeater

Open **Extras → Input Repeater** to capture a keyboard key or mouse button and adjust the repeat rate. Assign the toggle separately in Controls. Repeating pauses while a screen is open.

### Surge API

Open **Settings → Surge API** and enter your personal read-only API key. Select **Save & Connect** to save it. Surge data refreshes about once per minute while connected. **Clear Key** removes the saved key.

The client stores settings, including the API key, in `config/tensurahelper-client.properties` in the Minecraft instance. Keep this file private.

### Chat commands

The following client commands use either `/th` or `/tensurahelper` as the prefix.

| Command | Action |
| --- | --- |
| `/th messages on` or `off` | Toggle helper messages |
| `/th sound on` or `off` | Toggle quest completion sounds |
| `/th sound volume <value>` | Set quest sound volume from 0 to 3 |
| `/th sound type <value>` | Select a quest sound from 1 to 5 |
| `/ability th <slot>` | Load a pinned skill preset in slots 1–5, or start the buff routine in slot 6 |

## Build from source

Requirements are Java 21 and Gradle 9.2.1 or a compatible Gradle version.

```sh
gradle build
```

The mod JAR is written to `build/libs/`.

To run a development client, use `gradle runClient`.
