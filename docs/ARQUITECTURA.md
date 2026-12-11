# Arquitectura prevista

La [prueba inicial](PRUEBA-INICIAL.md) confirmó lo esencial (rutas por tramos, campo de flujo y rejilla) y Limbers
aprobó la estructura del código el 2026-11-07. Lo de «Más adelante» sigue siendo plan. Recoge lo aprendido en
Bedrock (`../Bastion/docs/IA.md`) y la investigación de rutas a gran escala (`../Bastion/docs/refs/rutas-y-escalada.md`).

## Principios

1. **Las unidades actúan por sí mismas.** Picar, colocar, escalar, remar y empujar son acciones de la unidad, con
   animación, sonido y tiempo, nunca efectos del director.
2. **Lógica separada del juego.** Rutas, grupos, moral, postura y oleadas son clases Kotlin puras con pruebas JUnit.
   El juego solo les da el mundo (bloques, unidades) y aplica lo que deciden. Es lo que mejor funcionó en Bedrock.
3. **Pensar en grupos, no en individuos.** Las decisiones caras (adónde ir, a quién atacar) se toman por grupo y se
   reparten. Así se escala a cientos de unidades.
4. **Presupuesto por tick.** Cada director tiene unos milisegundos por tick. Lo que no cabe se reparte entre ticks
   (por turnos), nunca congela el servidor.
5. **Todo medible.** Contadores en el log (rutas calculadas, bloques picados, escaleras puestas, atascos) y Spark.

## Capas

```
Partida (oleadas, fases, victoria/derrota)         ← porta wavePlan, siegeManager
  └─ Directores (bandos)                           ← squadLogic, moraleLogic, stanceLogic, rescueLogic, unreachableLogic
       ├─ Grupos: objetivo, formación, reserva
       └─ Navegación compartida: campos de flujo, rutas con acciones, mapa de costes
            └─ Unidades: Goals (moverse, picar, colocar, escalar, remar, pelear, disparar)
                 └─ Animación y sonido (GeckoLib)
```

## Estructura del código

Decidida por Limbers el 2026-11-07 y montada en la Fase 2. Es la de Bedrock (lógica pura separada del pegamento con
el juego) con dos mejoras que Java permite.

### Dos módulos de Gradle

```
core/   Kotlin puro: no ve Minecraft. Rutas, campo de flujo, rejilla, ficha de unidades, formato de los mapas,
        y más adelante grupos, moral, oleadas, muros... Pruebas JUnit (core/src/test) que tardan segundos.
        Es lo que en Bedrock era scripts/systems/*Logic.ts.
(raíz)  El mod de Fabric (src/main, src/client, src/gametest). Usa core: le da el mundo (casillas, unidades) y
        aplica lo que decide.
```

El mod se queda en la raíz y no en una carpeta `mod/`: así `run/`, las tareas de Gradle (`runClient`,
`runServer`, `runGameTest`) y los scripts de `tools/` siguen donde estaban.

- **Por qué un módulo y no un paquete:** el compilador impide que `core` use código de Minecraft. La separación no
  depende de acordarse.
- `core` va dentro del jar del mod; para quien juega sigue siendo un solo mod.
- **Qué va a `core`:** lo que se puede probar con una función `cellAt` o con listas de números. Si una clase
  necesita `Level`, `Entity` o `BlockPos`, va al mod. Para posiciones, `core` usa sus propios tipos (`Cell`, `Pos`).
- **JSON en `core`:** con kotlinx.serialization, que ya viene dentro de fabric-language-kotlin (no es una
  dependencia nueva para quien juega).

### Paquetes del mod (`dev.limbers.bastion`)

| Paquete | Qué va | Ejemplos de hoy |
|---|---|---|
| `unit` | Entidades, su registro desde la ficha, roles y sus `Goal` (`unit.ai`) | `SiegeUnit`, `Invader`, `Defender`, `BastionEntities`, `AssaultGoal` |
| `director` | Directores que reparten trabajo cada tick: batalla, grupos, moral, rescate | `BattleDirector` |
| `game` | La partida: cuenta atrás, oleadas, descanso, refuerzos, victoria y derrota | `SiegeGame`, `SiegeGames` |
| `world` | Leer y tocar el mundo: casillas, picar, zonas, muros | `LevelCells`, `Digging`, `GateWalls` |
| `map` | Cargar los mapas JSON y comprobarlos sobre el mundo | `BastionMaps` |
| `command` | Órdenes `/bastion` | `BastionCommands` |
| `debug` | Escenas de prueba, ver rutas y campos, medir | `AssaultScene`, `BattleScene`, `Bench`, `DebugView` |
| `client` | Solo cliente: dibujo, modelos, texturas | `UnitRenderer`, `InvaderMageRenderer` |

En `core`, un paquete por tema: hoy `route`, `flow`, `unit`, `map`, `game` (máquina de estados de la partida),
`wave` (plan de oleadas y refuerzos), `wall` (muros de puerta: mordisco, punto de mira y brecha), `squad` (agrupar
por cercanía), `morale` (la moral y las capas del repliegue) y `orders` (el cuerno de rescate y las escoltas).

### Datos

- **Unidades: una ficha en Kotlin** (`core.unit.Units`, como `scripts/units/catalog.ts`): bando, rol, vida, golpe,
  velocidad, arma, skins, resistencia al empuje y disparo. El juego exige registrar cada tipo de criatura al
  arrancar, y en Kotlin un error en la ficha salta al compilar.
  - `BastionEntities` registra una entidad por ficha **cuyo rol ya existe** (desde la Fase 4, las 7 de Bedrock).
    Una ficha nueva espera a su rol: una unidad sin comportamiento no debe poder nacer.
  - **El golpe de la ficha incluye el arma.** El juego suma a cualquier criatura lo que da el arma de la mano
    (hacha de hierro, 8; espada de hierro, 5), así que `SiegeUnit` pone de base la ficha menos el arma.
  - **Vida por 2** (`Units.HEALTH_SCALE`, decisión de Limbers): con la de Bedrock los duelos duraban la mitad de
    su regla (6 a 10,5 s).
  - Variación de Limbers (`core.unit.Variation`): ±10 % de vida al nacer y ±10 % en cada golpe; las cifras de 2-3
    no varían.
  - Skins: `assets/bastion/textures/entity/<id>_<n>.png`; nombres: `entity.bastion.<id>` en los idiomas.
- **Mapas: archivos JSON** en `src/main/resources/data/bastion/maps/<id>.json`, con comentarios para explicar cada
  punto. Formato en `core.map.MapDef`: área, puertas (fuera, dentro, muros, brecha), jugadores, aliados,
  aparición de invasores, flancos y zonas de picar, puestos, patio, torre, salida, refuerzos y oleadas.
  - `MapValidator` los comprueba (lo que hacía `maps/validate.ts`, más: cada punto dentro del área y cada unidad
    del bando que toca). Un mapa roto no tumba el servidor: el registro dice qué mapa y qué campo.
  - Una prueba JUnit lee los mapas reales del mod en cada build.
  - `/bastion mapa <id> comprobar` mira en el mundo que en cada punto quepa alguien de pie.
  - Se leen también de los paquetes de datos de un mundo, y se recargan con `/reload`.
- **Mundos:** convertidos de Bedrock con Chunker (`tools/mundo.sh`). **No van al repositorio** (son de
  terceros): viven en `run/<id>`, con una copia limpia en `run/mundos-limpios/<id>` para reponerlos entre pruebas.

## Navegación: rutas con acciones

En Bedrock, `routeLogic.ts` ya planificaba con acciones: caminar, saltar, caer, nadar, picar dentro de la zona de
asedio y poner escaleras de hasta 24 bloques. Pero el juego no seguía esa ruta y había que llevar a la unidad a
mano. En Java la ruta **es** lo que sigue la unidad.

- **Nodo:** una casilla donde cabe una unidad de 2 de alto. Cada transición lleva una **acción** y un **coste**:

| Acción | Coste (orientativo) | Quién la ejecuta |
|---|---|---|
| Caminar, saltar 1, caer ≤ 3 | Distancia | Movimiento normal |
| Nadar | Distancia × 2 | Navegación anfibia |
| Embarcar o cruzar en barco | Fijo + distancia | `Goal` de remar |
| Picar bloque | Según dureza y arma | `Goal` de picar (grieta y tiempo reales) |
| Colocar escalera y subir | Por tramo, y solo si lleva escaleras | `Goal` de escalar |
| Romper puerta | Según material | `Goal` de picar |

- **Dos caminos técnicos** (elegido el 2, que funcionó en la escena A):
  1. **Ampliar el del juego:** un `NodeEvaluator` y una `PathNavigation` propios. El buscador A* del juego devuelve
     un `Path` y la unidad lo sigue; los nodos especiales (picar, escalar) se marcan y un `Goal` actúa al llegar.
  2. **Buscador propio** (el de Bedrock portado) que devuelve tramos. Los tramos de caminar se pasan a la
     navegación del juego con `moveTo`, y los especiales los ejecutan `Goal`.

  El 2 aprovecha más el código de Bedrock y sus pruebas. El 1 se integra mejor. Recomendación: empezar por el 2.
- **Límites:** búsquedas acotadas en nodos y repartidas entre ticks. En Bedrock el 73 % de las búsquedas agotaban
  su límite: hay que medir y ajustarlo con datos.
- **Ver las rutas:** el dibujado de depuración de rutas del juego, activado en desarrollo, enseña la ruta de cada
  unidad en el mundo.

## Muchas unidades: campos de flujo

Con 400 unidades no se calculan 400 rutas.

- **Campo de flujo:** desde cada destino común (la brecha, la puerta, el patio, un grupo enemigo) se calcula
  **una vez** la distancia de cada casilla al destino, y cada unidad solo mira la flecha de su casilla. Una unidad
  más casi no cuesta. Las acciones (picar, escalar) entran como costes en el cálculo.
- **Recalcular por zonas:** cuando se rompe o se pone un bloque, solo se recalcula alrededor, no el mapa entero.
- **Hecho (Fase 4, bloque B).** Una partida tiene hasta cuatro campos (`Battle.flowFor` dice cuál sigue cada unidad):
  - **De andar** (`FlowField`, `FlowFieldBuilder`), hacia el patio: arqueros y magos con la puerta abierta. Se
    recalcula entero en la brecha.
  - **De acercamiento**, andando hasta delante de cada puerta: arqueros y magos con la puerta cerrada.
  - **De asalto** (`FlowGraph`), hacia el patio contando picar y trepar: los soldados. Y **de escaleras**, igual pero
    contando además poner escaleras: los soldados que las llevan.
  - Los de asalto exploran hacia delante desde donde nacen los invasores, con los movimientos de `route.Moves` (los
    mismos de `RoutePlanner`), y resuelven hacia atrás desde la meta. Marcan los pasos **especiales** (picar, poner una
    escalera, trepar): ahí `FlowFieldGoal` se para y `AssaultGoal` planea una ruta corta hasta el otro lado del
    obstáculo. Se ponen al día por zonas (`FlowGraph.invalidate`). Ver
    [planes/escaleras-y-flujo.md](planes/escaleras-y-flujo.md).
- **Dos niveles:** un plan grueso por zonas o lugares (qué lado del castillo, qué puerta; encaja con los «lugares»
  de la Fase 4 de Bedrock) y rutas finas solo dentro de la zona.
- Las rutas individuales con acciones se reservan para lo especial: el grupo que sube por una escalera, el
  zapador, el inalcanzable.

## Elegir enemigo: rejilla y grupos

- **Rejilla espacial** (casillas de 8 o 16 bloques) con las unidades de cada bando, actualizada cada tick. Buscar
  al enemigo más cercano mira 9 casillas, no todas las entidades. Es lo contrario de `reselect_targets`.
- **El grupo elige; la unidad ejecuta.** El director de grupos (`squadLogic`, contra la «bolita») asigna un
  enemigo por grupo, repartido en el frente, y cada miembro hace `setTarget` al enemigo más cercano de ese reparto.
  **Medido el 2026-12-10, no hace falta:** sin grupos, Java ya pelea menos apiñado que Bedrock (5,6 a 6,4 vecinos
  frente a 7,5 a 7,9; [planes/bolita.md](planes/bolita.md)).
- **Frecuencias:** grupos cada 20 ticks, unidades cada 5-10, todo repartido por turnos.
- **Hecho (Fase 3):** `BattleDirector` asigna enemigo a una décima parte de las unidades por tick con dos rejillas
  (`SpatialGrid`). Cuerpo a cuerpo, el más cercano a su altura (±4 bloques). Arqueros, el más cercano con tiro
  limpio: alcance 3D, vista y la curva de la flecha sin bloques (`Archery.canHit`). El arquero invasor sigue
  `ArcherAdvance` (apoya fuera, entra sin escolta, pelea dentro) y el director lleva la salida de la guardia
  (`GuardSortie`) contra el tirador al que los puestos no alcanzan. Ver [planes/empate-arqueros.md](planes/empate-arqueros.md).
  El pirómano aliado elige igual que el arquero, pero su tiro limpio es la línea recta de su bola, sin bloques ni
  aliados en medio (`Pyromancy.canHit`), y su alcance crece de 32 a 40 cuando la partida marca la brecha
  (`Battle.breached`). Su bola (`AllyBolt`) no explota ni quema: los aliados no rompen el castillo. Ver
  [planes/piromano.md](planes/piromano.md).
- **Hecho (Fase 4, bloque A):** el mago invasor (`InvaderMage`) no recibe enemigo mientras la puerta de la batalla
  siga cerrada (`Battle.sieging`): ataca el muro. Con la puerta abierta elige como los tiradores, con la línea recta
  de su proyectil libre de bloques (`ArcaneMagic.canHit`); no mira si hay compañeros en medio, porque a ellos no les
  hace daño. Ver [planes/muro-y-magos.md](planes/muro-y-magos.md).

## El muro de la puerta

Hecho en la Fase 4, bloque A ([planes/muro-y-magos.md](planes/muro-y-magos.md)).

- **La partida lo levanta al empezar** (`GateWalls.place`), solo sobre aire: es montar el escenario, no una acción
  de las unidades. Un bloque es muro si está en la caja de un tramo del mapa y es de su material.
- **Los magos lo abren:** todos apuntan al mismo punto de mira (`GateWalls.aim`), que salta cada 3 s a otro sitio
  delante de lo que queda de muro. Cada proyectil (`ArcaneBolt`) se lleva el bloque tocado y sus 6 vecinos, solo los
  del muro (`WallLogic.bitePositions`), y explota sin romper nada más ni prender fuego.
- **Los soldados lo pican** con `AssaultGoal`, como cualquier bloque de su zona, al ritmo del juego.
- **Brecha:** un hueco de 2 de alto que atraviesa todo el grosor, a ras de suelo o con un escalón
  (`WallLogic.findOpening`). La partida lo mira cada segundo y en cuanto un proyectil rompe muro; entonces recalcula
  el campo de flujo y llama a la tropa de brecha, que sale del valle como el resto.

## Unidades

- **Entidades propias** (subclases de `PathfinderMob` o `Monster`) con:
  - atributos de su ficha (vida, daño, velocidad: lo que hoy es `scripts/units/catalog.ts`);
  - sus `Goal` según el rol (cuerpo a cuerpo, arquero, mago, zapador).
- **Modelos:** al principio, el modelo humanoide del juego con las skins de Bedrock (64x64). Después, GeckoLib
  para animaciones propias (cargar escalera, remar, empujar ariete).
- **Equipo visible:** armas, escaleras en la mano, antorchas.
- **Nivel de detalle:** las unidades lejanas al jugador actúan con menos frecuencia y animaciones simples.

## Directores (lo que se porta de Bedrock)

| Director | Qué hace | Origen en Bedrock |
|---|---|---|
| Partida | Fases, oleadas, vidas, victoria y derrota | `siegeManager.ts`, `wavePlan.ts` |
| Grupos | Grupos de hasta 8, un enemigo por grupo, reserva. **Solo el agrupar (para la moral):** el reparto y la reserva no hacen falta, medido en campo abierto (Fase 5, bloque D, `debug.FieldScene`); ver [planes/bolita.md](planes/bolita.md) | `squadLogic.ts` |
| Moral | Repliegue al patio y a la torre. **Hecho (Fase 5, bloque A):** `game.DefenseLines` con `core.squad` y `core.morale`; ver [planes/moral.md](planes/moral.md). La torre es una lista de pisos, y si el camino del juego no llega, el aliado da pasos por el campo de andar (`unit.ai.WalkTo`); ver [planes/torre-por-pisos.md](planes/torre-por-pisos.md) | `moraleLogic.ts` |
| Postura | Aguantar en desventaja, defender el puesto. **No hace falta (Fase 5, bloque B):** lo cubren los puestos; en Bedrock no se aplicaba con la salida ni a la escolta | `stanceLogic.ts`, `postLogic.ts` |
| Órdenes | Retirada y al ataque con objetos en la mano. **Hecho (Fase 5, bloque B):** `game.AllyOrders`, `game.OrderItems`; ver [planes/ordenes-y-cuerno.md](planes/ordenes-y-cuerno.md) | `orders.ts` |
| Rescate | Cuerno: los aliados cercanos acuden al jugador rodeado; escolta. **Hecho (Fase 5, bloque B):** `game.HornEscorts` con `core.orders` | `rescueLogic.ts` |
| Inalcanzables | Si nadie llega a una unidad: ruta, guía, bajar a pelear | `unreachableLogic.ts` (en Java debería hacer falta mucho menos) |
| Muros | Qué bloques forman el muro y cuándo hay brecha | `wallLogic.ts` |
| Intrusos | Monstruos del juego dentro del castillo. **Hecho (Fase 5, bloque C):** `core.map.BaseZone` y `game.Intruders`; el director da el intruso al aliado sin invasor, solo si llega andando (`Battle.intruderTarget`); ver [planes/intrusos.md](planes/intrusos.md) | `intruderLogic.ts` |

Los parches de Bedrock (marcadores, toque, balsas, rescate de encajados, abandono por atasco) **no se portan**. Si
en Java vuelve a hacer falta algo parecido, primero se busca la causa con el depurador.

Ni siquiera los directores de la tabla se portan por adelantado: cada uno se porta en su fase y **solo si en Java
aparece el problema que resolvía**, y solo la parte que haga falta (decisión de Limbers, 2026-11-07).

## Más adelante: lo que Bedrock no permitía

- **Unidades aéreas:** la navegación de vuelo del juego (`FlyingPathNavigation`) se puede leer y ampliar.
  Campos de flujo en 3D, o rutas directas con evitación.
- **Unidades acuáticas:** la navegación de agua (`WaterBoundPathNavigation`), y barcos y balsas de varias plazas.
- **Arietes y torres de asedio:** entidades propias con física, empujadas por unidades (animación de empujar). El
  ariete daña bloques al chocar.
- **Dragones:** entidad de varias piezas (como `EnderDragon` con sus `EnderDragonPart`), con fases (sobrevolar,
  quemar, posarse). Su código sirve de modelo.
- **Civiles que huyen y lugares (Fase 4):** encajan en el plan grueso por zonas.

## Datos

Ver «Estructura del código», «Datos». El generador de JSON de Bedrock (`tools/units/`) no hace falta: en Java la
ficha se lee al crear la entidad. Las coordenadas se mantienen al convertir con Chunker (comprobado en Stonehill,
2026-11-07).
