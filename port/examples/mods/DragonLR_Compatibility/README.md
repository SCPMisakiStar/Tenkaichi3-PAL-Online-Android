# DragonLR Lua mod adaptation — PAL Android

This folder is the first compatibility port from DragonLR's Fusion branch.

## HUD Infinite World
- Original script: DragonLR / Fusion / port/examples/mods/HUD_Infinite_World/mod.lua
- Port status: initial Lua/API compatibility pass; not yet runtime-tested on PAL Android.
- The HUD uses the shared Lua 5.4 mod API (settings, locale, labels, HUD drawing).
- Optional explosion audio is guarded because the PAL branch does not currently expose the DragonLR audio helper.

## Remaining compatibility work
- Camera 2D: PAL's current Lua bridge does not expose bt3.split_screen.
- The World / Taunt: PAL's current Lua bridge does not expose the native time-stop and taunt bindings.
- Vanilla Rain Control: PAL's current Lua bridge does not expose bt3.environment.
- Infinite World Announcement: the PAL game snapshot does not yet expose the move-sequence and move metadata consumed by this mod.
- HUD Infinite World Tag Rework: requires its PNG atlas assets and review of its optional audio use.

No native gameplay code has been changed in this initial pass. Keep this port isolated and disabled by default until the missing APIs are implemented and tested.
