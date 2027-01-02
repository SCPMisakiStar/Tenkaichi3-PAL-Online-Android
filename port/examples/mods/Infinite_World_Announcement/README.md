# Infinite World technique announcement

Optional Lua mod for the PAL Android port.

- Announces the current skill, Blast 2 technique or Ultimate when its battle action begins.
- Uses the live action selected by the native PAL action table and the move name loaded for that fighter.
- Does not hardcode character IDs, technique IDs or animation names.
- Can optionally include Blast 1 skills; duration and text scale are configurable.
- This is an example mod, not bundled or enabled by default. Import its folder through Launcher > Mods.
- The announcement is drawn by Lua and does not replace or modify vanilla combat logic.

The game state exposed to Lua for each fighter includes:
- `action`, `action_frame`, and monotonically increasing `move_seq`;
- `current_move` while a recognized move action is active, with `slot`, `id`, `type`, `kind`, `name`, `action`, `action_frame`, and `seq`.

Move slots exposed to Lua are one-based: 1–2 skills, 3–4 Blast 2 techniques, 5 Ultimate.
