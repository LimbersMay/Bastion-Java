# Plan: identidad propia del mago invasor

*Plan de Claude (Opus 5.5) del 2026-12-08. Qué se hizo con él, al final.*

## Contexto

Limbers (2026-12-08): el desarrollo se siente monótono porque todas las unidades son «jugadores con otra skin» que
llevan objetos del juego (la vara de breeze, la carga de viento) y la destrucción es pobre. En Java hay control casi
total, y GeckoLib ya está en el proyecto sin usar. Decidió probar el concepto con **una sola unidad completamente
propia** antes de seguir con la Fase 5, y que el arte lo haga Claude con Blockbench por MCP (`blockbench-mcp-plugin`
1.10.1, revisado antes de instalarlo: solo escucha en 127.0.0.1, no lanza procesos, `risky_eval` sin usar).

Es una **rebanada de prueba**: si convence, el resto de unidades siguen el mismo camino; si no, se ve qué falla.

## Qué cambia para el jugador

1. **El mago tiene modelo propio**: túnica larga hasta los pies, capucha, cinturón y un bastón con un cristal que
   brilla. Ya no es el modelo de jugador.
2. **Se mueve con animaciones propias**: reposo (respira, el cristal flota), andar (la túnica se balancea), cargar
   (levanta el bastón durante los 20 ticks de carga) y soltar (golpe del bastón hacia delante).
3. **Su proyectil es propio**: un orbe arcano con esquirlas que giran, que brilla en la oscuridad y deja estela.
4. **Al morder el muro, los bloques salen volando como escombros** en vez de desaparecer: se ven caer y se deshacen al
   tocar el suelo.

Lo que **no** cambia: cifras, IA, daño, cadencia, alcance, qué bloques rompe (solo los del muro, cruz de 7). La regla
de que solo los enemigos destruyen sigue igual.

## Lo leído y por qué

- `src/client/.../SiegeUnitRenderer.kt` (45 líneas): todas las unidades se dibujan con `PlayerModel` y una skin de
  64x64. El mago necesita su propio dibujador; los demás no se tocan.
- `unit/InvaderMage.kt`, `unit/ai/MageBoltGoal.kt:89-131`, `unit/ai/BoltCharge.kt`: la carga empieza poniendo
  `isAggressive = true` y termina con `cancel()` (lo pone a `false`). `isAggressive` es una marca sincronizada con el
  cliente (`Mob.DATA_MOB_FLAGS_ID`), así que **la animación de carga se puede leer en el cliente sin paquetes
  propios**. La suelta (`ArcaneMagic.shoot`/`shootAt`) es el sitio para disparar la animación de soltar
  (`GeoEntity.triggerAnim`, que GeckoLib manda al cliente).
- `unit/ArcaneBolt.kt`: hoy se dibuja con `ThrownItemRenderer` y el objeto carga de viento. Pasa a GeckoLib.
- `world/GateWalls.kt:130-142` (`bite`): rompe con `level.destroyBlock(at, false, by)`. Es el único sitio que cambia
  para los escombros.
- GeckoLib 5.5.7 para 26.3 (leído del jar con `javap`, no hay fuentes): paquete `com.geckolib`; modelos en
  `assets/<ns>/geckolib/models/entity/<id>.geo.json`, animaciones en `geckolib/animations/entity/<id>.animation.json`,
  textura en `textures/entity/<id>.png` (`DefaultedEntityGeoModel`, `GeckoLibResources`); `GeoEntityRenderer`,
  `AnimationController`, `RawAnimation`, `AutoGlowingGeoLayer` (brillo con `<textura>_glowmask.png`).
- `FallingBlockEntity` del juego (26.3, `javap -c`): `fall(level, pos, state)` quita el bloque y lanza la entidad;
  con `disableDrop()` y `dropItem = false`, al aterrizar no pone el bloque ni suelta objeto: desaparece.

## Diseño

### Modelo y animaciones (Blockbench, formato Bedrock Entity, que GeckoLib lee)

- Huesos: `root` → `body` (torso, túnica en dos piezas, cinturón) → `head` (cabeza, capucha) y `right_arm`,
  `left_arm` → `staff` (asta, cabezal, `crystal`). Pies tapados por la túnica (piernas cortas `right_leg`,
  `left_leg` dentro, para el paso).
- Textura de 64x64 con 1 variante (hoy tiene 4 skins: se deja el índice de skin sin usar para el mago; más variantes,
  si convence).
- `invader_wizard_glowmask.png`: solo el cristal y los ribetes, para `AutoGlowingGeoLayer`.
- Animaciones: `misc.idle` (bucle), `move.walk` (bucle), `attack.charge` (sube y mantiene), `attack.cast` (soltar,
  una vez).
- Mismo tamaño de caja que hoy (0,6 x 1,8): no cambia ni la navegación ni las pruebas.

### Código

- **`InvaderMage` implementa `GeoEntity`**: dos controladores. `base`: andar si se mueve, si no reposo. `cast`:
  `attack.charge` mientras `isAggressive`; recibe el disparo `attack.cast` al soltar.
- **`ArcaneMagic.launch`**: tras soltar, `caster.triggerAnim("cast", "release")` si es un `GeoEntity`. El sonido de
  suelta pasa de `BREEZE_SHOOT` a `EVOKER_CAST_SPELL` (mago, no breeze).
- **`ArcaneBolt` implementa `GeoEntity`** (giro de las esquirlas) y suelta estela en el cliente (`DustParticleOptions`
  morada y alguna chispa `WITCH`) desde su `tick`.
- **Cliente**: `InvaderMageRenderer` y `ArcaneBoltRenderer` (`GeoEntityRenderer` con `AutoGlowingGeoLayer`). El
  resto de unidades siguen con `SiegeUnitRenderer`.
- **Escombros** (`world/Debris.kt`, nuevo): `GateWalls.bite` deja de usar `destroyBlock`. Por cada bloque mordido:
  sonido y partículas de rotura del juego (`levelEvent 2001`, lo mismo que hacía `destroyBlock`), y
  `FallingBlockEntity.fall` con `disableDrop()`, `dropItem = false` y una velocidad de salida hacia fuera del
  cráter (contra el sentido del proyectil: detrás está el resto del muro), hacia arriba y con algo de dispersión. **La velocidad es solo visual** (no hiere ni empuja a nadie):
  no hay cifra del juego para esto; se elige para que se vea bien (0,3-0,6 bloques/tick).
  Sin proyectil (`by == null`), hacia arriba.

### Riesgos

- **Que los escombros caigan donde se pueden quedar**: con `disableDrop` no se colocan. Lo comprueba una GameTest.
- **Rendimiento**: como mucho 7 entidades por impacto y menos de 2 s de vida; el muro de Stonehill tiene 195
  bloques en total. Se mide con el banco antes y después.
- **GeckoLib sin fuentes**: la API se ha leído con `javap`; si algo no cuadra, el compilador lo dirá.
- **Calidad del arte**: es de Claude, no de un artista. Lo juzga Limbers.

## Pruebas

- GameTest nueva `escombrosSaltanDelMuro`: un muro pequeño, un mordisco con un proyectil simulado. Los 7 bloques
  desaparecen; nacen escombros; a los 3 s no queda ninguno, no se ha colocado ningún bloque fuera del muro y no hay
  objetos sueltos.
- Las GameTest del mago y del muro (`proyectilMuerdeElMuro`, `magosAbrenElMuro`, `magoTrasLaBrecha`, ...) siguen en
  verde.
- El modelo y las animaciones no se pueden probar en GameTest: capturas desde Blockbench y Limbers en el juego.

## Qué se hizo (2026-12-08)

Hecho entero, en la rama `feature/identidad-mago` (sale de `feature/fase-4-escaleras-flujo`). Cambios respecto al plan:

- **Arte por generador, no a mano en Blockbench.** `tools/modelos/mago.py` y `proyectil_arcano.py` (Python sin
  dependencias, `png.py` escribe los PNG) describen las piezas, pintan la textura con reglas por material (color base
  con ruido leve, pliegues, ribetes, runas, ojos) y escriben la geometría, las texturas y las animaciones. Blockbench
  (con el MCP) sirvió para ver el modelo desde varios ángulos y corregirlo: el bastón quedaba tapado por la manga (va
  ahora por delante, en el puño) y la barba parecía una rejilla. Para cambiar el arte: editar el generador y volver a
  ejecutarlo. Las animaciones se escriben con la convención Bedrock (X negativa = el brazo sube hacia delante) y se
  comprobaron en Blockbench con `python tools/modelos/mago.py preview <animación>`.
- **Los escombros salen hacia fuera del cráter** (contra el sentido del proyectil), no en su sentido: detrás está el
  resto del muro y se quedaban parados contra él. Los que tienen muro encima y debajo se apoyan enseguida y se
  deshacen tras separarse un poco; los demás saltan hasta 0,8-1,9 bloques y caen a 5-7 bloques (5 pasadas).
- **Los escombros llevan la etiqueta `bastion_debris`**: los proyectiles de los lanzadores los atraviesan (si no, la
  siguiente suelta chocaba con los de la anterior) y la explosión del mago no los vuelve a empujar. Las flechas del
  juego sí pueden chocar con ellos en el aire (sin Mixin no se puede evitar; es breve).
- **GeckoLib pasa a ser dependencia obligatoria** en `fabric.mod.json` (`>=5.5.7`).
- **Vibración de rotura**: se emite `GameEvent.BLOCK_DESTROY` como hacía `destroyBlock`.
- Sonido de la suelta: el del conjuro del evocador (`EVOKER_CAST_SPELL`) en vez del breeze.

**Pruebas:** GameTest `escombrosSaltanDelMuro` (los 6 bloques de la cruz que son muro salen con su etiqueta, todos se
separan hacia el lado del disparo, al menos la mitad más de un bloque, alguno salta, todos desaparecen, ningún tablón
colocado ni objeto suelto). 41 GameTest, 5 pasadas seguidas en verde.

**El tiempo de brecha de `magosAbrenElMuro`** salió en 10,4-28,5 s (5 pasadas). Parecía más lento que los 4,5-13,5 s
del bloque A, pero con el código de antes de este cambio sale igual (16,5, 25,5 y 34,4 s en 3 pasadas): es la
variación que trajo el bloque B, no este cambio.

**Medido** (2026-12-08, mod 0.0.1, MC 26.3, PC de Windows, servidor de desarrollo en pacífico y sin jugadores,
Stonehill recién repuesto, `/bastion medir 240` desde antes de empezar la partida). Con este cambio: **20,00 ticks/s,
2,13 ms de media, p95 3,91** y **1,90 ms, p95 4,60**; en combate, un tick de 51,6 ms al salir la primera tanda en la
segunda. Con el código de antes, el mismo día y en las mismas condiciones: **19,84 ticks/s, 2,92 ms, p95 4,41**, y un
tick de 75 ms en combate. El PC iba más cargado que el 2026-12-07 (1,31-1,63 ms con el mismo código): este cambio no
pesa en el servidor. El coste de dibujar los magos con GeckoLib (29 cubos, 3 controladores y una pasada de brillo cada
uno) es del cliente y no lo mide el banco: a mirar con los FPS en el PC de Limbers.

**Revisión de Astra** (Codex, solo lectura): 9 hallazgos.

1. GeckoLib no estaba declarada como dependencia: **arreglado**.
2. El filtro de los proyectiles atravesaba cualquier bloque que cae (arena, yunques): **arreglado** con la etiqueta.
   Que las flechas choquen con los escombros: aceptado (ver arriba).
3. La explosión volvía a empujar los escombros: **arreglado** (empuje 0 para los escombros).
4. Si el mago cambia de blanco a media carga, la animación sigue en alto mientras el servidor vuelve a contar:
   **descartado**, se ve como que mantiene el bastón alzado un momento más.
5. Faltaba la vibración de rotura: **arreglado**.
6. La GameTest podía pasar sin que los escombros saltaran: **arreglado** (sigue a cada escombro).
7. Faltaba la medida: **hecha** (arriba).
8. La cabeza del modelo no sigue la mirada: **pendiente**, detalle visual (el cuerpo entero ya gira hacia el blanco).
9. El generador dependía de variables globales: **arreglado**.
