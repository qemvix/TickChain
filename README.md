# TickChain

**Chain a second Minecraft input into your PvP combo—with timing you control.** TickChain is a lightweight, client-side input utility for Minecraft that lets a physical left- or right-click schedule one additional vanilla attack or use-item action after a short delay. Hold an axe to arm it, choose independent random or fixed timing for each mouse button, then keep playing normally: TickChain handles the follow-up from Minecraft's client loop and reads your *live* selected hotbar slot, held item, and hit result when it fires.

Tune your activation window and per-button delays, keep an at-a-glance status HUD, and rebind the settings key to fit your setup. Timing is freshly randomized for every accepted click when random mode is selected; fixed mode is available whenever you want repeatable timing. TickChain is designed to stay out of your way: no sleeping worker threads, no blocked main thread, and no operating-system mouse automation.

> TickChain changes client-side input timing. Game ticks, vanilla cooldowns, network conditions and server rules still apply; always follow the rules of the server you play on.

## Downloads

Choose the JAR matching **both** your Minecraft version and mod loader. Install only one TickChain version in a game instance.

| Minecraft | Loader | JAR |
| --- | --- | --- |
| 26.4 | Fabric | [tickchain-26.4-1.0.0.jar](mods/tickchain-26.4-1.0.0.jar) |
| 26.3 | Fabric | [tickchain-26.3-1.0.0.jar](mods/tickchain-26.3-1.0.0.jar) |
| 26.2 | Fabric | [tickchain-26.2-1.0.0.jar](mods/tickchain-26.2-1.0.0.jar) |
| 26.1 | Fabric | [tickchain-26.1-1.0.0.jar](mods/tickchain-26.1-1.0.0.jar) |
| 1.21.11 | Fabric | [tickchain-1.21.11-1.0.0.jar](mods/tickchain-1.21.11-1.0.0.jar) |
| 1.8.9 | Forge | [tickchain-1.8.9-1.0.0.jar](mods/tickchain-1.8.9-1.0.0.jar) |

All six JARs are also attached to the [TickChain 1.0.0 GitHub Release](https://github.com/qemvix/TickChain/releases/tag/v1.0.0).

## Install

1. Install the mod loader for your Minecraft version: Fabric Loader (and the matching Fabric API) for modern releases, or Forge 11.15.1.2318 for Minecraft 1.8.9.
2. Download the matching TickChain JAR above or from the [release page](https://github.com/qemvix/TickChain/releases/latest).
3. Place the JAR in that Minecraft instance's `mods` folder and launch the game.

## Quick start

1. Join a world or server and hold an axe to arm TickChain. Seeing an axe refreshes the activation window.
2. Make a physical left- or right-click. If that side is enabled and Minecraft can perform the primary input, TickChain schedules one follow-up input.
3. Switch hotbar slots or items during the delay if needed—the follow-up reads the currently selected slot and held item when it executes.
4. Press **Right Shift** to open **TickChain Settings**. Rebind the key in Minecraft's Controls menu under TickChain.

Left and right inputs have independent timing and scheduling. Each side allows at most one pending follow-up, so repeated presses do not stack an unbounded queue.

## Features and defaults

- **Per-button timing:** independently configure left and right clicks.
- **Fresh random timing:** choose an inclusive delay range; defaults are **18–35 ms** per side.
- **Fixed timing:** **25 ms** by default. All delays are clamped to **0–50 ms**.
- **Axe activation:** axe history defaults to **1000 ms** and activation to **1500 ms**. After switching away from the axe, TickChain remains armed for the longer configured window.
- **Live follow-up input:** uses the current hotbar selection, held item and hit result—not an item reference saved from the first click.
- **Status HUD:** optional ARMED/READY/OFF state, remaining activation time, and latest or configured delay; four anchor positions.
- **Persistent settings:** automatically saved in `config/tickchain.properties` in the Minecraft game directory.
- **Safety:** pending inputs are cancelled when a screen opens, the world/player changes, the player dies, activation expires, or game input is unavailable. A follow-up that misses the hard 50 ms dispatch deadline expires instead of firing late.

The settings screen has General, Left Click, Right Click, Input Timing, HUD and About pages. It includes independent enable switches, activation settings, random/fixed mode controls, min/max and fixed-delay sliders, HUD visibility and position.

## Configuration reference

Settings can be changed in the in-game menu or directly in `config/tickchain.properties`. Values outside supported ranges are normalized when loaded.

| Property | Default | Description |
| --- | --- | --- |
| `enabled` | `true` | Master activation and duplication switch. |
| `left.enabled`, `right.enabled` | `true` | Independent side switches. |
| `axe.history.ms` | `1000` | Axe history in milliseconds (100–3000). |
| `activation.ms` | `1500` | Activation window in milliseconds (250–5000). |
| `left.randomized`, `right.randomized` | `true` | Randomize the corresponding side's delay. |
| `left.min_delay.ms`, `right.min_delay.ms` | `18` | Inclusive random minimum (0–50 ms). |
| `left.max_delay.ms`, `right.max_delay.ms` | `35` | Inclusive random maximum (0–50 ms; never below its minimum). |
| `left.fixed_mode`, `right.fixed_mode` | `false` | Force fixed timing for that side. |
| `left.fixed_delay.ms`, `right.fixed_delay.ms` | `25` | Fixed delay (0–50 ms). |
| `hud.enabled` | `true` | Show or hide the HUD. |
| `hud.show_activation` | `true` | Show ARMED, READY or OFF. |
| `hud.show_remaining` | `true` | Show time remaining while armed. |
| `hud.show_delay` | `true` | Show latest generated delay or configured ranges. |
| `hud.position` | `top_left` | `top_left`, `top_right`, `bottom_left` or `bottom_right`. |

## Source and builds

The Minecraft-independent Java 8-compatible timing/configuration core is in `shared-core/`. Fabric adapters have separate builds in `versions/mc26.1/`, `mc26.2/`, `mc26.3/`, `mc26.4/` and `mc1.21.11/`. The Forge 1.8.9 implementation is isolated in `legacy-1.8.9/` and does not use Fabric APIs.

Build modern releases with the root Gradle wrapper and JDK 25 for Minecraft 26.x or JDK 21 for 1.21.11:

```sh
./gradlew -p versions/mc26.3 build
```

Build the independent Forge 1.8.9 module with JDK 8:

```sh
cd legacy-1.8.9
./gradlew build
```

Each module writes its artifacts to its own `build/libs/` directory. See [LICENSE](LICENSE) for the license.
