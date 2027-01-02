-- Infinite World technique announcement.
-- Reads the current move directly from PAL's battle action state; no character-specific move IDs are hardcoded.

local active = {}
local seen = { [1] = -1, [2] = -1 }

local function clamp(v, lo, hi)
    return v < lo and lo or v > hi and hi or v
end

return {
    settings = {
        { id = "skills", label = "Mostrar habilidades Blast 1", type = "toggle", default = false,
          tip = "También anuncia las habilidades de los dos primeros espacios." },
        { id = "duration", label = "Duración", type = "slider", min = 1, max = 5, step = 0.25, default = 2.5,
          tip = "Tiempo que permanece visible el anuncio." },
        { id = "scale", label = "Escala", type = "slider", min = 60, max = 160, step = 5, default = 100,
          tip = "Tamaño del nombre de la técnica." },
    },

    on_frame = function(game)
        local now = game.time or 0
        if not game.battle then
            active[1], active[2] = nil, nil
            seen[1], seen[2] = -1, -1
            return
        end
        for side = 1, 2 do
            local f = game.fighters and game.fighters[side]
            local m = f and f.current_move
            if m and m.seq ~= seen[side] then
                seen[side] = m.seq
                if m.kind ~= "skill" or bt3.setting("skills") then
                    local name = m.name
                    if name and name ~= "" then
                        active[side] = {
                            name = name,
                            kind = m.kind,
                            ki_bars = m.ki_bars,
                            skill_points = m.skill_points,
                            at = now,
                        }
                    end
                end
            end
            local a = active[side]
            if a and now - a.at >= bt3.setting("duration") then
                active[side] = nil
            end
        end
    end,

    on_hud = function(hud, game)
        if not game.battle then return end
        local now = game.time or 0
        local size = hud.h * 0.055 * bt3.setting("scale") / 100
        local y = hud.h * 0.73
        for side = 1, 2 do
            local a = active[side]
            if a then
                local age = now - a.at
                local duration = bt3.setting("duration")
                local fade = clamp(math.min(age / 0.12, (duration - age) / 0.35), 0, 1)
                if fade > 0 then
                    local gold = a.kind == "ultimate"
                    local top = gold and bt3.rgba(255, 224, 116, 255 * fade)
                                      or bt3.rgba(255, 255, 255, 255 * fade)
                    local outline = bt3.rgba(12, 12, 18, 235 * fade)
                    local sideLabel = side == 1 and "P1" or "P2"
                    local label = sideLabel .. "  " .. a.name
                    if a.ki_bars then
                        label = label .. string.format("  [%.1f KI]", a.ki_bars)
                    elseif a.skill_points then
                        label = label .. string.format("  [%.1f PTS]", a.skill_points)
                    end
                    local yy = y + (side - 1) * size * 1.45
                    hud.text(hud.w / 2, yy, label, top, size, "center", {
                        font = "game", outline = outline, outline_size = size * 0.12,
                        baseline = true, fit = hud.w * 0.86,
                    })
                end
            end
        end
    end,
}
