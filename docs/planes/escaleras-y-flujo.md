# Plan: Fase 4, bloque B (escaleras en la batalla grande y campo de flujo por zonas)

*Plan de Claude (Fable 5.2) del 2026-12-07. Sin parada para aprobarlo (AGENTS.md); las decisiones de Limbers, abajo.
Qué se hizo con él, al final.*

## Contexto

Con el muro de la puerta puesto (bloque A), el campo de flujo ya no llega del valle al patio: solo sabe andar, subir
un escalón y caer (`FlowField.kt:22-25`). Cada soldado planea entonces su ruta entera con `RoutePlanner` (1.300-2.400
nodos cada una, `AssaultGoal.kt:145-175`), todos a la vez al salir: un tick de 66 ms medido en Stonehill, y todos pican
los mismos 6 bloques. Y ningún invasor de la partida lleva escaleras (`Invader.kt:29`): solo el de la escena de prueba.

Este bloque hace los dos puntos del roadmap que van juntos:

- el campo de flujo cuenta **picar y escalar como costes**, y los soldados lo siguen también con la puerta cerrada;
- el campo se **recalcula por zonas** cuando se rompe o se pone un bloque, en vez de entero.

## Decisiones de Limbers (2026-12-07)

- **Escaleras: 1 de cada 5 soldados invasores sale con 16 tramos** (la cifra de la escena de prueba). Va en el mapa,
  por grupo de la oleada. Quien lleva puede subir la muralla por donde le salga más corto; los demás usan la escalera
  que quede puesta. Cada tramo colocado se gasta.

## Diseño

### Lógica pura (`core`)

- **`route/Moves.kt`, sacado de `RoutePlanner`** (`RoutePlanner.kt:242-306`): los movimientos desde una casilla
  (andar, caer, escalón, picar, poner escalera hacia arriba o hacia abajo, trepar una ya puesta), con su coste, los
  bloques que rompe y la escalera que pone. `RoutePlanner` pasa a usarlo; sus 25 pruebas no cambian. Así el campo y
  las rutas individuales usan **las mismas reglas y los mismos costes**.
- **`flow/FlowGraph.kt`, el campo de asalto**, en dos partes que se reparten entre ticks:
  1. **Explorar hacia delante** desde las fuentes (los puntos de salida de los invasores): de cada casilla salen sus
     movimientos (`Moves`), y se guardan como aristas. Solo se exploran las casillas a las que un invasor puede llegar.
  2. **Resolver hacia atrás** desde la meta (Dijkstra sobre esas aristas, sin leer el mundo): distancia y flecha de
     cada casilla, como el campo de hoy, más una marca: **«el siguiente paso es especial»** (hay que picar, poner una
     escalera o trepar).
  - **Por zonas:** al cambiar un bloque se olvida esa casilla y se vuelven a explorar solo las casillas cuyos
    movimientos podían leerla (a 2 de distancia en horizontal; en vertical, lo que alcanza una escalera). Luego se
    resuelve otra vez, que es barato porque no lee el mundo. Los cambios que llegan mientras se calcula se acumulan.
  - Costes en medios pasos (enteros): andar 2, escalón 3, picar según `Digging`, escalera 12 + 3 por bloque, como en
    `RoutePlanner.kt:95-102`.
- El campo de andar de hoy (`FlowFieldBuilder`) **no se toca**: lo siguen arqueros y magos, que no pican ni trepan, y
  se recalcula entero en la brecha, como ahora.
- **`map/MapDef.kt`:** `UnitCount.ladders` (tramos que lleva cada unidad del grupo, 0 por defecto) y
  `wave/WavePlan.kt`: `SpawnOrder.ladders`.

### Pegamento con el juego

- **`game/SiegeGame.kt`:** dos campos de asalto por partida, con la zona de picar de la partida: uno sin escaleras
  (soldados) y otro con ellas (los que llevan). Se calculan en la cuenta atrás, dentro del mismo presupuesto de 4 ms
  por tick que el campo de andar. Al nacer, cada invasor recibe las escaleras de su grupo.
- **`director/Battle.kt`:** `flowFor(unidad)` dice qué campo sigue cada una; `blockChanged(pos)` avisa a los campos.
  Avisan: quien pica (`AssaultGoal`), quien pone un tramo de escalera, y el mordisco del proyectil (`GateWalls`).
- **`unit/ai/FlowFieldGoal.kt`:** sigue el campo de su unidad y se para donde el paso es especial. Si lleva 3 s sin
  avanzar, pide revisar su zona (por si cambió un bloque sin avisar, por ejemplo un jugador).
- **`unit/ai/AssaultGoal.kt`:** donde el campo llega, solo actúa en los pasos especiales: planea una ruta corta hasta
  la primera casilla del campo que queda al otro lado del obstáculo, y la ejecuta como hoy (pica, pone la escalera,
  trepa). Donde el campo no llega, sigue planeando su ruta entera, como hoy.
- **`unit/Invader.kt`:** el soldado en batalla solo pelea cuerpo a cuerpo con quien ve; si su enemigo queda detrás
  de un muro, sigue el campo (y lo pica), en vez de quedarse empujando la pared.
- Si a quien lleva escaleras no le alcanzan para lo que pide su campo, pasa al campo sin escaleras.

Sin Mixins ni teletransportes. Las escaleras las ponen ellos, tramo a tramo, como en la escena A.

## Pruebas

- JUnit: `MovesTest` no hace falta (lo cubren las 25 de `RoutePlannerTest`). `FlowGraphTest`: campo abierto; muro con
  puerta que se pica; rodeo corto frente a picar; muro que solo se pasa con escalera; el paso especial marcado;
  cambio de un bloque (romper y poner) y resultado igual al de calcularlo de cero, también con cambios al azar;
  fuentes. `WavePlanTest` y `MapFormatTest`: las escaleras del grupo.
- GameTest:
  | Prueba | Criterio de éxito |
  |---|---|
  | `soldadosSiguenElCampoHastaLaPuerta` | Con la puerta cerrada, 3 soldados siguen el campo, pican y llegan al patio en 30 s, sin planear rutas largas y sin saltos |
  | `escaleristaAbreOtroFrente` | Ante una muralla que no se pica, el que lleva escaleras la sube tramo a tramo y los otros dos trepan por la suya; los tres llegan en 60 s |
  | `soldadoNoSeQuedaAnteElMuro` | Con un enemigo al otro lado de un muro, el soldado no se queda empujando: pica y llega a él |
- Banco en Stonehill antes y después (el «antes» es el «después» del bloque A), con el PC en reposo.
- Revisión de Astra antes del commit con código.

## Riesgos

- **Coste del campo con escaleras:** explora más casillas (tejados, adarves). Se mide en Stonehill; si pesa, se baja
  la altura máxima de escalera del campo.
- **Los soldados pican cada uno por su columna** (todas cuestan lo mismo hasta que una se abre): es más real que hoy,
  pero puede dejar la puerta hecha un colador. Se ve jugando.
- **Los que llevan escaleras se saltan la puerta** y la guarnición no está pensada para eso: equilibrio para después
  de la Fase 4.
- **Bloques que cambian sin avisar** (un jugador que construye): el campo no se entera hasta que alguien se atasca
  3 s en esa zona.

## Qué se hizo con este plan (2026-12-07)

Hecho entero, en la rama `feature/fase-4-escaleras-flujo`. Cambios respecto al plan:

- **El campo de escaleras cuenta con media carga por escalera** (8 tramos de los 16): así subir una muralla y bajar
  por el otro lado caben en lo que lleva uno. Salió de la revisión: con la carga entera podía subir 13 y quedarse
  arriba sin tramos para bajar.
- **Campo de acercamiento a la puerta** (`Battle.approachFlow`), que no estaba en el plan: arqueros y magos suben
  hasta delante de la puerta siguiendo un campo de andar, en vez de pedir rutas de 40 bloques al buscador del juego.
  Lo pidieron las medidas: había un tick de 65-87 ms a los 12 s de salir la oleada, y con el campo desapareció.
- **Ceder el paso** (`FlowFieldGoal.mustYield`): en una puerta de un bloque de ancho, dos que empujan hacia el mismo
  punto no entraban nunca. El que está más lejos deja de empujar un momento.
- **Bajar por una escalera ya puesta:** el soldado se mete en su columna, un poco más allá del centro (el canto de
  arriba de la escalera también le sostenía). Y la ruta corta del campo pide llegar a la casilla exacta
  (`RouteOptions.reachY`): con un bloque de margen en altura, la casilla de justo debajo contaba como «ya llegué».
- **El director prefiere al enemigo que el soldado ve**, y el soldado no da por alcanzado a quien tiene a dos bloques
  pero tras una pared.
- **Las tablas del cálculo van por casilla explorada, no por tamaño de la zona**, y los dos campos publicados se
  alternan: una puesta al día no reserva memoria del tamaño de la caja (343.000 casillas en Stonehill).

### Revisión de Astra ([escaleras-y-flujo-revision.md](escaleras-y-flujo-revision.md))

| Hallazgo | Gravedad | Qué se hizo |
|---|---|---|
| Una escalera fallida podía quedarse con el control del soldado para siempre | Alta | Arreglado: sin meta, `plan()` deja la fase limpia |
| El aviso de atasco releía la casilla equivocada (la de dos más allá) | Alta | Arreglado: se relee lo que rodea a la unidad, del suelo a por encima de la cabeza |
| El campo conservaba escaleras caídas al romperse su apoyo | Alta | Arreglado: un bloque que cambia hace releer también a sus 6 vecinos; con JUnit |
| Una ruta corta válida podía entrar en bucle si un jugador cambia el mundo | Alta | Cubierto de otra forma: si la ruta corta no empieza por donde manda el campo, se relee la zona |
| Las escaleras se comprobaban por maniobra (subir 8 y bajar 8 con 8 tramos) | Media | Arreglado con la media carga del campo de escaleras |
| Fuera del campo, un defensor tras una pared contaba como alcanzado | Media | Arreglado: para dar por alcanzado a un enemigo hay que verlo |
| El director elegía al defensor tapado más cercano antes que a uno visible | Media | Arreglado: prefiere al que el soldado ve |
| Dos fallos desactivaban el campo de escaleras para siempre | Media | Arreglado: 30 s, y luego lo vuelve a intentar; y planea ya, sin esperar 3 s |
| Dos grupos atascados podían quitarse el turno de revisión | Media | Arreglado: quien no tuvo turno lo pide otra vez a los 5 ticks |
| Trabajo fuera del presupuesto de 4 ms y 5 MB por puesta al día | Media | Arreglado: tablas por casilla explorada, campos alternos, y la cola descuenta todo |
| La distancia acumulada podía desbordar | Baja | Arreglado: tope de distancia; con JUnit |
| Dos pruebas podían pasar con el comportamiento roto | Baja | Arregladas: la GameTest exige trepar y bajar por la escalera; la JUnit compara siempre la fuente |

Astra comprobó además que la zona que se vuelve a explorar cubre todo lo que un movimiento puede leer, que sacar
`Moves` de `RoutePlanner` no cambia nada y que ceder el paso no deja a nadie parado para siempre.

### Lo visto en la partida y lo medido

En [ROADMAP.md](../ROADMAP.md), «Fase 4, bloque B».

