# HUD Infinite World — Tag Rework (PAL Android)

Ported from DragonLR/Fusion with the original PNG layers preserved.

- Requires the PAL Lua mod loader and HUD drawing API.
- Image assets are stored beside mod.lua and loaded through bt3.image.
- Optional frame-explosion audio is guarded because the current PAL API does not expose bt3.audio.
- The HUD layout, Tag layer, team-card rendering and visual effects are otherwise retained from the source script.

Status: imported and API-screened; runtime testing on PAL Android remains outstanding. This mod is separate from HUD_Infinite_World and should be enabled independently.
