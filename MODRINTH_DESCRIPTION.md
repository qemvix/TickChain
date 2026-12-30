# TickChain

Chain a second Minecraft input into your PvP combo—with timing you control. TickChain is a lightweight, client-side utility that lets a physical left- or right-click schedule one additional vanilla attack or use-item action after a short, configurable delay. Hold an axe to arm it, set independent timing for each mouse button, and keep playing: the follow-up reads your **currently selected hotbar slot and held item at execution time**, never a cached item from the first click.

## Features

- Independent left- and right-click scheduling and enable switches.
- Fresh random delay per accepted click, configurable with inclusive min/max bounds.
- Fixed-delay mode when you want repeatable timing.
- Axe-history and activation-window controls.
- Optional status HUD with activation state, remaining time, and delay display.
- Rebindable settings key; press **Right Shift** by default.
- Settings automatically saved to `config/tickchain.properties`.
- Vanilla input routines, client-thread dispatch, no sleeping threads, and no OS-level mouse automation.
- Separate supported builds for Fabric Minecraft 26.1–26.4 and 1.21.11, plus an independent Forge 1.8.9 build.

## Defaults

Random delay is **18–35 ms** per side, fixed delay is **25 ms**, and the hard delay cap is **50 ms**. Axe history defaults to **1000 ms** and activation to **1500 ms**. Pending inputs are cancelled if the player/world/input becomes unavailable or a screen opens; inputs that miss the dispatch deadline expire instead of firing late.

## Installation and use

Install the loader matching your Minecraft version (Fabric Loader and matching Fabric API on modern versions; Forge 11.15.1.2318 on 1.8.9), then put the matching TickChain JAR in that instance's `mods` folder. Hold an axe to arm, then make a physical click. Open settings with **Right Shift** and configure the General, Left Click, Right Click, Input Timing, HUD or About page. Install only the JAR matching your Minecraft version and loader.

TickChain changes local input timing only. Game ticks, cooldowns, network conditions and server rules still apply; follow the rules of the server you play on.

Source, versioned downloads and installation details: https://github.com/qemvix/TickChain
