# Plan: Fase 4, bloque A (muro de la puerta, brecha y magos invasores)

*Plan de Claude (Fable 5.2) del 2026-12-06, aprobado por Limbers el mismo día. Qué se hizo con él, al final.*


## Contexto

Hoy la partida de Stonehill se juega con la puerta abierta: el mapa ya describe el muro (`gates[].walls`, roble
oscuro, 3 de grosor, 6 de alto, 12 de ancho) pero nadie lo levanta, y el mago invasor tiene ficha pero no rol, así que
no nace (las oleadas piden 5, 6 y 8). Este bloque pone el muro al empezar, da al mago su ataque contra el muro y, tras
la brecha, contra los defensores. Al terminar, Limbers lo juega antes de seguir con el bloque B (escaleras y recálculo
por zonas) y el C (reparación por las unidades).

Bloques B y C: cada uno tendrá su propio plan, tras la parada.

## Decisiones ya tomadas por Limbers (2026-12-06)

- **Mago con las cifras de Bedrock:** proyectil recto a 1,6 bloques/tick, 6 al que toca, a 16 bloques, uno cada 2-3 s
  contra el muro y cada 3-5 s contra unidades tras la brecha (`invader_wizard.json:35-40,94-99`,
  `arcane_bolt.json:23-35`). Cada impacto se lleva el bloque tocado y sus 6 vecinos, solo los del muro
  (`wallLogic.ts:67-74`).
- **La explosión hiere a los aliados** (potencia 1, sin fuego, sin romper nada fuera del muro).
- **Los soldados pican el muro con las cifras del juego** (0,5 s por tablón con hacha de hierro): no se toca
  `Digging`. Consecuencia que hay que ver jugando: en Stonehill los soldados llegan antes (0,28 frente a 0,24) y abren
  la puerta en unos 3 s; los magos dispararán sobre todo a unidades. Si no convence, se revisa tras la parada.
- **La tropa de brecha (12 soldados) sube desde el valle**, no aparece dentro.
- **El proyectil se ve como una carga de viento**, para distinguirlo de la bola aliada.

## Diseño

### Lógica pura (`core`, con JUnit)

- **Nuevo `core/wall/WallLogic.kt`**: port de `../Bastion/scripts/systems/wallLogic.ts` (157 líneas) con los tipos de
  `core` (`BlockBox`, `Cell`, `Pos`): `bitePositions`, `aimSpots`, `findOpening`, `thicknessAxis`, `integrityPercent`.
  Pruebas: port de los 20 casos de `../Bastion/tests/wallLogic.test.ts` a `WallLogicTest.kt`.
- **`core/unit/Units.kt`**: `Ranged` gana el intervalo tras la brecha (`breachMinInterval`/`breachMaxInterval`, por
  defecto los normales); `INVADER_WIZARD` recibe `Ranged(2.0, 3.0, 16.0, 6.0, breach 3.0-5.0)`.
  `ArcherTiming.intervalTicks` acepta `breached`. Se ajustan `UnitsTest` y `ArcherTimingTest`.
- **`core/map/MapDef.kt` y `MapValidator.kt`**: se quita `Gate.breachSpawns` (ya no aparece nadie dentro); también de
  `stonehill.json`, `standingPoints` y `MapFormatTest`.

### Pegamento con el juego

- **Nuevo `world/GateWalls.kt`**: los muros de una partida sobre el mundo, usando `WallLogic`.
  - `place()`: levanta cada tramo solo sobre aire y cuenta los bloques (montaje del escenario al empezar, como el
    `fill` de Bedrock; no es una acción de unidad).
  - `aim()`: punto de mira compartido por puerta, que salta cada 3 s a otro sitio delante de lo que queda del muro
    (como el marcador de Bedrock: `AIM_MOVE_EVERY = 3` pulsos de 1 s). Así el fuego se concentra y abre hueco.
  - `bite(hit)`: quita los bloques de la cruz que sean del material del muro, con `destroyBlock` (sonido y partículas
    de rotura, sin soltar objeto). `opening()`: sustituye a `SiegeGame.gateOpening()` (`SiegeGame.kt:550-568`);
    cambia un detalle: como en Bedrock, un hueco con un escalón de un bloque también cuenta.
  - `integrity`: porcentaje de muro en pie, para la barra.
- **Nuevo `unit/ArcaneBolt.kt`** (subclase de `Fireball`, como `AllyBolt.kt`; lo común de las dos bolas —vuelo recto
  sin aceleración ni frenado, no arde— pasa a una base pequeña compartida). Al chocar:
  1. 6 de daño al que toca si no es invasor (ni soportes de armadura ni lo que no sea criatura, igual que `AllyBolt`);
  2. muerde el muro (`GateWalls.bite`), también si el choque fue con una unidad pegada al muro, como en Bedrock;
  3. explota con `Level.explode(..., 1.0f, fire = false, ExplosionInteraction.NONE)` y un
     `ExplosionDamageCalculator` propio: `shouldBlockExplode = false` y `shouldDamageEntity = false` para los
     invasores (inmunes a sus proyectiles, regla de Bedrock) y para lo que no sea criatura.
  Aspecto: `setItem(ItemStack(Items.WIND_CHARGE))` y `ThrownItemRenderer` en `BastionClient.kt`.
- **`unit/Pyromancy.kt`** se generaliza (origen, línea recta, margen de la caja) para servir a las dos bolas, en vez
  de copiarlo. El mago no espera a tener la línea libre de compañeros (en Bedrock tampoco: si no, con los soldados
  delante no dispararía nunca; a ellos no les hace daño).
- **Nuevo `unit/InvaderMage.kt`** (extiende `Invader`, sin `AssaultGoal`: no pica ni pone escaleras). Tareas:
  flotar, `ShoreEscapeGoal` (anda con la navegación del juego, como el arquero, y puede caer al arroyo),
  **`MageBoltGoal`**, `FlowFieldGoal` y `ApproachGateGoal` (los dos últimos solo si no tiene tiro).
- **Nuevo `unit/ai/MageBoltGoal.kt`**, con la misma cuenta de carga y espera que `PyromancerFireballGoal.kt`
  (20 ticks de carga dentro del intervalo; la cuenta común se extrae para no duplicarla):
  - **Sin brecha:** blanco = `battle.walls.aim()`. Si está a 16 bloques o menos y la línea llega al muro sin terreno
    en medio, se para, carga y dispara; si no, sigue acercándose a `gate.outside`.
  - **Con brecha (o sin muro):** blanco = la unidad que le asigne el director; dispara con la línea libre de bloques y
    avanza con el campo de flujo cuando no tiene tiro.
- **`unit/BastionEntities.kt`**: registra `invader_wizard` (→ `InvaderMage`) y `arcane_bolt`. Skins
  `invader_wizard_0..3.png` copiadas de `../Bastion/resource_packs/bastion/textures/entity/`; nombres en los idiomas.
- **`director/Battle.kt`**: `var walls: GateWalls?`. En el reparto de blancos (`Battle.kt:318-333`), el mago sin
  brecha no recibe blanco (ataca el muro); con brecha, `archerTarget` con su propio tiro limpio en `clearShot`
  (`Battle.kt:206-208`). Sueltas de los magos en el registro de cada 10 s.
- **`game/SiegeGame.kt`**:
  - `finishStart` (`:152-188`): `walls.place()` **antes** de `startFlow()` y de mirar si la puerta está abierta.
  - `tick` (`:233`): mira la brecha cada segundo (soldados picando) y al momento tras cada mordisco de un proyectil.
  - `breach()` (`:298-304`): además encola la tropa de brecha (`gate.breachTroops`) con `WavePlan.plan`, por los
    `invaderSpawns`, en tandas como la oleada; cuenta en la barra y en «oleada vencida».
  - `spawnDue` (`:320-331`): el mago recibe destino y puerta como el arquero (la rama pasa a ser «quien no asalta»).
  - Barra de jefe: «muro NN %» durante la oleada mientras no haya brecha.

Sin Mixins. Sin teletransportes. Los aliados siguen sin romper nada.

## Pruebas

GameTest nuevas (estructura `ARENA`, con los ayudantes `flatBattle`, `testMap` y `at` de `BastionGameTest.kt`):

| Prueba | Criterio de éxito |
|---|---|
| `muroSeLevanta` | Al empezar la partida hay muro solo donde había aire (un bloque previo se respeta), 100 %, sin brecha |
| `proyectilMuerdeElMuro` | Un proyectil rompe como mucho 7 bloques en cruz, todos del muro; un tablón igual pegado por fuera sigue; ningún fuego |
| `explosionHiereSoloAlEnemigo` | Con un aliado y un invasor a un bloque del impacto: el aliado pierde vida, el invasor no; ningún bloque roto |
| `magosAbrenElMuro` | 3 magos sin soldados abren brecha en un muro de 3 de grosor (se apunta el tiempo); nada roto fuera de la caja |
| `magoTrasLaBrecha` | Con la puerta abierta, el mago hiere a un defensor y respeta el intervalo de 3-5 s |
| `tropaDeBrechaSubeDesdeElValle` | Al abrirse la puerta nacen los soldados de brecha en los puntos de salida; ninguno dentro |

`partidaPuerta` y las otras 29 deben seguir en verde. JUnit: `WallLogicTest`, `UnitsTest`, `ArcherTimingTest`,
`MapFormatTest`.

## Orden de trabajo

1. Rama `feature/fase-4-muro-magos` (desde `docs/reparto-fable-workflows`, que lleva las reglas nuevas; antes, commit
   de la decisión del mago que quedó sin guardar en `docs/ROADMAP.md`). Este plan, a `docs/planes/muro-y-magos.md`.
2. **Medida de partida** en este PC: `/bastion medir 240` en Stonehill recién repuesto, antes de tocar nada.
3. `core`: `WallLogic` y la ficha, con sus JUnit. Commit.
4. Muro y brecha (`GateWalls`, `SiegeGame`), con `muroSeLevanta`. Commit.
5. Proyectil y mago, con sus GameTest. Commit.
6. Tropa de brecha desde el valle, con su GameTest. Commit.
7. `./gradlew build`, `tools/gametest-5.sh 5` y la medida de después (misma orden, mismo mundo).
8. **Revisión por workflow** antes del último commit: tres revisores (errores, reglas de AGENTS.md, rendimiento) y
   comprobación de lo que encuentren, con Opus 5.5. Se cuenta qué se arregló y qué se descartó.
9. Documentación: `ROADMAP.md` (hecho, medido, siguiente), `PORTAR-DESDE-BEDROCK.md` (`wallLogic` portado),
   `ARQUITECTURA.md`. Cerrar y relanzar servidor y cliente de desarrollo para que Limbers lo juegue. **Parada.**

Sin push ni PR hasta que Limbers lo pida.

## Riesgos y cosas que mirar en la partida

- **Los soldados abren antes que los magos** (cifras del juego): si los magos no pintan nada contra el muro, las
  salidas son la puerta reforzada (15 s por bloque, cifra de Bedrock) o un muro de piedra.
- **Empuje de la explosión:** puede tirar a un defensor o al jugador desde un puesto alto. Es lo que hace el juego;
  si molesta, Bedrock daba resistencia al empuje a los tiradores.
- **Magos amontonados** delante de la puerta o sin línea por la cuesta: se ve en el registro (sueltas por mago).
- **Rendimiento:** los puntos de mira se recalculan como mucho una vez por segundo o por mordisco (216 bloques); cada
  explosión es de potencia 1. Se comprueba con el banco.
- **Por comprobar al escribir** (con `javap` sobre `minecraft-common.jar`, ya visto que existen): que `Fireball.setItem`
  llega al cliente y la firma exacta de `Level.explode` con calculador.

## Verificación

- `./gradlew build` (JUnit y GameTest) y `tools/gametest-5.sh 5` en verde. En Windows, `JAVA_HOME` a un Java 25.
- Banco antes y después, apuntado en el ROADMAP con fecha, versión y cómo se midió.
- En el juego (Stonehill): el muro está al empezar; los magos se paran a tiro y le abren huecos en cruz; se anuncia la
  brecha; la tropa de brecha sube desde el valle; las explosiones hieren a los aliados cercanos; no arde ni se rompe
  nada fuera del muro.

## Qué se hizo con este plan (2026-12-06)

Hecho entero, en la rama `feature/fase-4-muro-magos`. Cambios respecto al plan:

- El tiempo límite de `magosAbrenElMuro` se queda en 60 s para la brecha (salió en 4,5-13,5 s en 5 pasadas); la
  prueba sigue después hasta ver que los magos dejan el muro y hieren al aliado de dentro.
- `magoTrasLaBrecha` prueba al mago sin muro (cadencia de 3-5 s contra unidades); el paso del muro a las unidades
  tras una brecha de verdad lo cubre `magosAbrenElMuro`.
- De paso se arregló que la bola del pirómano no apuntara a su dueño como atacante (`owner` era el campo del juego,
  no la criatura).

### Revisión (workflow de 3 revisores con Opus y un escéptico por hallazgo; 9 agentes)

| Hallazgo | Veredicto | Qué se hizo |
|---|---|---|
| Sin muro o sin batalla, el mago disparaba a las unidades cada 2-3 s y no cada 3-5 s | Confirmado | La espera sale de a qué disparó (`MageBoltGoal.released`) |
| Ninguna prueba cubría el paso del muro a las unidades tras una brecha de la partida | Confirmado | `magosAbrenElMuro` sigue tras la brecha, con un aliado dentro |
| La explosión no empujaba a los invasores: regla que no estaba en el plan ni viene del juego | Confirmado | Quitada: el empuje es el del juego para todos |
| La explosión sin bloques lanza igual los 1.352 rayos del juego | Confirmado (coste bajo) | Resistencia infinita en el calculador: cada rayo acaba en su primer paso |
| Cada mordisco haría recalcular rutas a todos en el mismo tick | Descartado | El juego ya lo limita a un recálculo por criatura y segundo, y pasa igual con los soldados |
| `canHitWall` daría por bueno un tiro que pasa por encima del muro | Descartado | Con la geometría de Stonehill no ocurre: el proyectil da en el dintel y muerde igual |
| El tiro limpio del mago buscaba criaturas para nada | Sin comprobar, evidente | `BoltShot.canHit` no busca si nadie puede tapar el tiro |
| `magosAbrenElMuro` no apuntaba el tiempo de la brecha | Sin comprobar, evidente | El informe de la prueba lo dice |

### Lo visto en la partida y lo medido

En [ROADMAP.md](../ROADMAP.md), «Fase 4, bloque A». Lo principal: en Stonehill los soldados abren la puerta a los
30 s de empezar la oleada, antes de que ningún mago le haya disparado. Queda para que Limbers lo decida al jugarlo.

