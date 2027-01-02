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

### Auditoría de la API de los dos HUD (02-01-2027)
- Se contrastaron las llamadas de ambos scripts con `port/src/gs/mods.c` de PAL. Las primitivas usadas por los HUD (`band`, `circle`, `disc`, `fill`, `glow`, `gradient`, `line`, `path`, `poly`, `rect`, `text`, `image`, `portrait`, `clip`, `unclip` y `hide_game`) están registradas en la API HUD de PAL.
- Los campos consultados para vida, ki, blast, estado, miembros del equipo, reserva y medidor de cambio aparecen en el snapshot `fighter` de PAL. El Tag Rework también usa `bt3.image`, disponible en PAL.
- `bt3.audio` no forma parte de la API PAL y queda protegido por la comprobación opcional ya incorporada. Esto elimina esa incompatibilidad conocida, pero no sustituye una prueba en dispositivo: el comportamiento visual, el recorte de retratos y los datos reales de Tag aún requieren ejecución en el juego.
- El anuncio Infinite World sigue bloqueado por la detección nativa de técnica activa; no se importó como si fuera funcional.

### Auditoría de datos de equipo y Tag (02-01-2027)
- Se contrastó `draw_team_cards()` del Tag Rework con el snapshot nativo de `FpSide` y su conversión a Lua.
- La indexación coincide: el lector nativo almacena miembros desde índice 0, pero `mods.c` los publica en `fighter.members` desde índice Lua 1. También convierte `active` y `next` a índices Lua 1-based. Por tanto, las comparaciones `i == f.active` y `i == f.next` del HUD son coherentes.
- Cada miembro publicado contiene `present`, `chara`, `costume`, `name`, `hp` y `hp_max`. El script consulta los mismos campos; los cinco espacios visuales se limitan al máximo de cinco miembros admitido por `FP_MEMBERS`.
- El medidor de cambio se publica como `fighter.switch_gauge` en el rango documentado 0..100000. El lector obtiene el miembro de reserva a partir del objetivo de cambio y solo lo marca como `next` si está presente y conserva vida.
- No se encontró una discrepancia de nombres ni de base de índices en esta ruta. Esto valida la correspondencia estática de los datos, no el aspecto final ni los valores en tiempo real: siguen pendientes las pruebas dentro del juego, especialmente en Tag, cambios de miembro y equipos incompletos.


### Adaptación Android del Launcher y activación
- El Launcher Android incluye una pestaña **Mods** que importa un archivo `.lua` individual o una carpeta SAF completa con `mod.lua` en su raíz.
- Un archivo individual se instala como `mods/<nombre>/mod.lua`; las carpetas conservan sus subcarpetas y recursos. La importación usa una carpeta temporal y solo se publica al terminar; no sobrescribe mods existentes.
- El directorio efectivo es `<filesDir>/mods`: el cargador Android cambia el directorio de trabajo a `filesDir` antes de iniciar el juego, que es donde `Mods_Folder()` busca `mods/`.
- La pestaña permite activar/desactivar cada carpeta escribiendo `bt3_mods.txt`, el mismo archivo que consume `settings_load()`. Los mods permanecen apagados por defecto y no se copian en el APK.
- Los cambios de activación se aplican al siguiente inicio del juego. La administración avanzada de ajustes sigue disponible en el panel nativo **F1 > Mods**.

### Correcciones de compatibilidad estática (02-01-2027)
- HUD Infinite World: declarado el ajuste `team_tag` que el dibujo de la bandeja consultaba pero que no estaba registrado; evita que el mod falle al ejecutar esa ruta en equipos.
- Tag Rework: eliminado el identificador de ajuste `team` duplicado. El motor PAL admite hasta 24 ajustes y cada identificador debe ser único.
- Los dos scripts conservan la comprobación opcional de `bt3.audio`; PAL no expone esa función, por lo que la explosión visual funciona sin reproducir el sonido.
- No se ha añadido código nativo de combate ni se ha cambiado el HUD vanilla. Los dos HUD siguen siendo mods independientes y no deben activarse simultáneamente.


### Detección de técnicas en tiempo real
- El motor expone a Lua `action`, `action_frame`, `move_seq` y `current_move` para cada luchador.
- La ranura y el ID se determinan con las mismas funciones PAL `BtlAct_GetSkillAction` y `BtlAct_GetTechniqueAction` que usa el juego; no se usan listas de IDs inventadas por personaje.
- Ejemplo opcional de anuncio estilo Infinite World: `port/examples/mods/Infinite_World_Announcement/`. No se instala ni activa automáticamente.
