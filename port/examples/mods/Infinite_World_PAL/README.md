# Mods Infinite World — adaptación PAL Android

## HUD Infinite World (original)
- Script importado desde DragonLR/Fusion en `../HUD_Infinite_World/mod.lua`.
- Usa la API compartida de dibujo, ajustes, retratos, idioma y etiquetas.
- La llamada de audio opcional del efecto de explosión está protegida porque PAL aún no expone `bt3.audio`.

## HUD Infinite World — Tag Rework
- Script y cinco recursos PNG originales importados en `../HUD_Infinite_World_Tag_Rework/`.
- Mantiene el marco, ventana, acople Tag y acople auxiliar separados.
- El render de retratos, vida, ki, equipo y barra Tag usa la API de HUD disponible en PAL.
- La reproducción de audio de explosión se omite de forma segura cuando la función no está disponible.

## Anuncio de técnica Infinite World
- Aún no se habilita como mod funcional.
- El script de origen requiere `fighter.move_seq`, `move_id`, `move_kind`, `move_slot` y `form_name`.
- PAL ya expone la lista de movimientos (`fighter.moves`) pero no el identificador/contador de la técnica que acaba de iniciarse. Sin ese dato no se puede detectar correctamente cada anuncio.
- Próximo paso: añadir al snapshot de luchador la información mínima de técnica activa y probar que el texto azul nativo se oculte solo durante los anuncios correspondientes.

## Estado
Los dos HUD están importados, pero todavía no han sido ejecutados en un dispositivo PAL. Deben permanecer separados y no activarse simultáneamente: ambos sustituyen partes del HUD original.

### Investigación de compatibilidad (31-12-2026)
- En Fusion, `fight_panels.c` construye la identidad de la técnica desde el estado de acción del luchador y los identificadores de `BtlSuper_GetId`; mantiene contadores por lado para diferenciar dos ejecuciones consecutivas del mismo movimiento. También separa el evento de transformación para obtener `form_name`.
- En PAL, `FpSide` solo conserva actualmente `action` y la lista `moves`; el lector `read_side()` no registra identificadores activos ni secuencias. Por tanto, copiar únicamente los campos Lua no bastaría: faltaría adaptar y validar la detección en el lector nativo.
- La adaptación debe ser de solo lectura, con estado de secuencia propio del port y sin modificar acciones, entradas ni datos del combate. Hasta validar los IDs y rangos de acción específicos de PAL, no se añade un detector aproximado que pueda anunciar técnicas equivocadas.
