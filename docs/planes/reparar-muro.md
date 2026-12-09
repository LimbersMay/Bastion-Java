# Plan: los aliados reparan el muro en el descanso (Fase 4, bloque C)

*2026-12-08. Escrito y aplicado por Claude en la misma sesión (proceso de cambio grande: plan, GameTest, 5 pasadas,
Astra al final del bloque).*

## Lo que decidió Limbers

- **El muro lo reparan las unidades (2026-12-06):** en el descanso, los aliados van al muro y colocan los bloques ellos
  mismos; el juego no lo repone solo (en Bedrock era un `fill`).
- **Quién y con qué (2026-12-07):** hasta 4 soldados aliados, los más cercanos al muro, con un montón de 64 bloques
  cada uno en cada descanso. Al empezar la oleada vuelven a su puesto aunque quede hueco.
- **Con la puerta reforzada (2026-12-08):** reparan con el bloque del muro (`bastion:reinforced_gate`).
- **Por diseñar (ROADMAP):** que la partida vuelva a «puerta cerrada» cuando el muro se cierra (hoy la brecha es para
  toda la partida) y que no se cierre con un aliado fuera.

## Lo que leí y por qué decide cada cosa

- `game/SiegeGame.kt` (797 líneas): la brecha se mira cada segundo y cuando un proyectil muerde (`takeChange`), y solo
  mientras no hay brecha. El descanso es la fase `INTERMISSION` de `core.game.Siege`; `apply` aplica los efectos. Al
  abrirse la brecha: `battle.breached = true` y se recalcula el campo de andar (`startFlow`). La tropa de brecha sale
  una vez por partida (`breachTroopsCalled`). → La vuelta a «cerrada» es el camino inverso: un evento nuevo de
  `Siege`, `battle.breached = false` y otro `startFlow`. La tropa de brecha no vuelve a salir (sigue siendo una por
  partida).
- `core/game/Siege.kt`: `GateDestroyed` solo cuenta si no hay brecha. → `GateRepaired` solo si la hay, y devuelve el
  efecto `GateClosed`. Con la puerta cerrada otra vez, un hueco nuevo vuelve a ser brecha.
- `world/GateWalls.kt`: `opening()` (el hueco por el que cabe un soldado, `WallLogic.findOpening`), `bite` (lo que
  rompe un proyectil, con `onBreak` para que los campos de asalto se pongan al día) y `place` (el montaje al empezar).
  → Reparar es la operación contraria a `bite`: `mend` pone un bloque del muro donde falta, avisa igual a la batalla
  (`onChange`, antes `onBreak`) y marca el cambio para que la partida mire si se ha cerrado.
- `director/Battle.kt`: `approachFlow` es el campo andando hasta delante de la puerta, calculado una vez con el muro
  levantado. → «Aliado fuera» = el campo de acercamiento llega a donde está: puede ir andando hasta delante de la
  puerta sin cruzar el muro. Con la puerta cerrada, el patio no llega (lo comprueba `muroSeLevanta` con el de andar).
- `unit/Defender.kt` y `ai/GuardPostGoals.kt`: el soldado aliado tiene `SortieGoal` (1), `GuardPostMeleeGoal` (2) y
  `ReturnToPostGoal` (3), con la navegación del juego. → `RepairWallGoal` va en la prioridad 1 junto a la salida (en
  el descanso no hay invasores, así que no compiten); al acabar, `ReturnToPostGoal` lo lleva a su puesto.
- **Cifras del juego** (`Minecraft.rightClickDelay = 4` en el cliente; atributo `block_interaction_range` = 4,5 en
  `Attributes`): un jugador pone un bloque cada 4 ticks y alcanza 4,5 bloques. Para poner un bloque hay que apuntar a
  la cara de un vecino (`BlockItem.place` necesita una cara a la que pegarlo) y que el sitio esté libre de criaturas.

## Cómo repara un soldado (realismo)

1. **Al empezar el descanso** (`WAVE` → `INTERMISSION`), si al muro le faltan bloques, la partida elige hasta 4
   soldados aliados (`ally_soldier`, no guerreros ni tiradores), vivos y sin salida en curso, los más cercanos al muro,
   y les da la orden con 64 bloques a cada uno.
2. **Qué bloque toca:** de los que faltan (en la caja del tramo, aire o fuego), los de abajo antes que los de arriba
   y, en la misma fila, **de fuera hacia dentro**: desde dentro del castillo no se ve la cara de fuera de un bloque de
   la capa del medio, así que la de fuera se pone antes. Cada uno coge el suyo (`repairClaim`, como `digClaim` al
   picar) para no amontonarse.
3. **Dónde se pone:** siempre **desde dentro** y **fuera de la caja del muro**: nunca se mete en el hueco (no se
   empareda) ni sale. Busca una casilla de pie delante de la cara de dentro del muro desde la que el bloque quede a
   4,5 o menos de sus ojos y a la vista (un rayo de los ojos al centro de la casilla sin chocar con nada), y va
   andando con la navegación del juego.
4. **Poner:** cada 4 ticks, si el sitio sigue vacío, tiene un vecino sólido al que pegarlo y ninguna criatura dentro:
   da el golpe (el martillo), suena la madera y se gasta un bloque del montón. La batalla se entera (`blockChanged`)
   para poner al día los campos de asalto.
5. **Lo que no alcanza** (agujeros altos sin sitio desde el que llegar, sin camino): se salta en este descanso y se
   registra. No hay andamios ni bloques mágicos.
6. **No se cierra con un aliado fuera:** antes de poner un bloque que dejaría la puerta sin hueco
   (`GateWalls.wouldClose`), mira si algún aliado está fuera (el campo de acercamiento llega a su casilla). Si lo hay,
   pone otro y deja ese para el final; si es el último, espera junto a él.
7. **Al empezar la oleada** se acaba la orden: vuelve a su puesto aunque quede hueco, con lo que le sobre del montón
   (el montón es de cada descanso).
8. **Puerta cerrada otra vez:** la partida mira cada vez que alguien pone un bloque; si con brecha ya no hay hueco,
   `GateRepaired`: `battle.breached = false`, se recalcula el campo de andar, y aviso «¡Puerta cerrada!».

## El modelo

El soldado aliado, mientras repara, lleva el martillo en vez de la espada y un haz de tablones bajo el brazo izquierdo
(sin el escudo). Un dato sincronizado (`Defender.carriesPlanks`) y el controlador `gear`.

## Clases

- `core/wall/WallRepair.kt` (nuevo, sin Minecraft): el orden de los bloques que faltan (`order`), la profundidad de
  una casilla en el muro (`depth`) y las casillas de pie candidatas delante de la cara de dentro (`standSpots`). Con
  pruebas JUnit (`WallRepairTest`).
- `core/game/Siege.kt`: evento `GateRepaired` y efecto `GateClosed`; pruebas en `SiegeTest`.
- `world/GateWalls.kt`: `missing()`, `mend(pos, by)`, `wouldClose(pos)`, `inside(gate)` y `onChange`.
- `unit/Defender.kt`: `repair` (la orden), `repairClaim`, `carriesPlanks` sincronizado y la meta.
- `unit/ai/RepairWallGoal.kt` (nuevo): la meta de arriba.
- `game/SiegeGame.kt`: elegir a los reparadores al empezar el descanso, quitar la orden al empezar la oleada, mirar si
  se ha cerrado y aplicar `GateClosed`.
- `tools/modelos/soldado.py`: martillo, haz de tablones y `misc.repair`.

## Pruebas (GameTest)

- `muroSeRepara`: puerta reforzada de 2 de grosor en una muralla; en la oleada se le arrancan 8 bloques (brecha) y se
  vence. En el descanso, dos soldados aliados la reparan entera desde dentro: ni uno entra en la caja ni sale, entre
  dos bloques del mismo soldado pasan al menos 4 ticks, la puerta vuelve a estar cerrada (`breached = false`) y el
  campo de andar ya no llega fuera.
- `noCierraConAliadoFuera`: igual, pero un aliado con su puesto dentro nace fuera. La puerta no se cierra mientras está
  fuera; entra andando por el hueco y entonces se cierra.
- `reparadoresVuelvenAlPuesto`: descanso corto y mucho hueco: al empezar la oleada siguiente ya nadie tiene orden de
  reparar y quedan bloques sin poner.

## Riesgos

- **Rendimiento:** como mucho 4 soldados, solo en el descanso. La búsqueda de sitio es una caja pequeña delante del
  muro (unas 150 casillas) y se hace al cambiar de bloque, no cada tick. Se mide con el banco si el PC está despejado.
- **La navegación del juego** puede no encontrar camino hasta la casilla elegida (el patio de Stonehill es irregular):
  tras 5 s sin acercarse, ese bloque se salta en este descanso.
- **Agujeros altos** (los magos muerden arriba): desde el suelo no se llega por encima de unos 4 bloques. Quedan sin
  reparar si no hay otro sitio; se registra cuántos. No es una trampa: es lo que podría hacer un soldado sin andamio.

## Qué se hizo (2026-12-08)

Implementado como dice el plan, con las 3 GameTest (49 en total, 5 pasadas seguidas en verde). Al probarlo en
Stonehill salieron cosas que las pruebas no veían (su arena es plana y sin estorbos):

- **Los reparadores no llegaban a su casilla o, al llegar, no veían el bloque.**
  - La casilla se elegía con los ojos del jugador (1,62), y la unidad los tiene a 1,53 (mide 1,8). Ahora
    `WallRepair.standSpots` recibe la altura de ojos real.
  - Un rayo al centro del bloque rozaba las esquinas del muro. Ahora se mira la cara del vecino sólido al que se pega,
    como apunta el jugador.
  - El camino del juego da por llegado a casi un bloque. Los últimos pasos van derechos al centro de la casilla
    (`moveControl`); si desde ahí tampoco se ve, pasa al siguiente sin esperar.
- **Casillas sin camino** (encima de la hoja abierta de la puerta, salientes): se descartan para todos en ese descanso
  (`badSpots`), en cuanto el camino del juego se acaba sin llegar, en vez de esperar 5 s cada soldado.
- **Un soldado con el puesto en el huerto vallado** del pasaje no tiene salida. No repara: `RepairWallGoal.walksTo` lo
  mira al elegir a los reparadores y, si estaba en el aire (el juego no busca camino en el aire), al pisar suelo.
- **Al poner un bloque se vuelven a mirar sus 6 vecinos**: el bloque nuevo es una cara más a la que pegarlos.
- **Una brecha falsa, anterior a este bloque:** un mordisco del mago en el borde del arco abría un túnel que daba
  contra la hoja de la puerta del castillo. Contaba como brecha con el 95 % del muro y la oleada se quedaba parada.
  `WallLogic.findOpening` exige ahora salida libre por las dos caras (2 pruebas nuevas).

### Revisión de Astra (2026-12-08)

Una sola revisión al final del bloque. Lo que se comprobó y se arregló:

- Un soldado que vuelve de fuera por el hueco podía poner bloques por el camino y emparedarse fuera: ahora solo pone
  desde pasada la cara de dentro (`WallRepair.onInsideSide`, con prueba).
- `findOpening` solo veía túneles rectos: un paso que tuerce dentro del muro se daba por cerrado y `wouldClose` dejaba
  de proteger al aliado que cruzaba. Ahora busca el paso por las casillas del muro (de lado y un bloque arriba o abajo
  por paso), con 2 pruebas nuevas.
- El alcance se medía a la casilla vacía: ahora al punto más cercano de la cara a la que se pega.
- Las casillas de pie más altas que el bloque no se miraban: ahora hasta 1 por encima (se pone mirando hacia abajo).
- La meta guardaba la reparación vieja (y con ella la partida) tras el descanso: se suelta.
- Al elegir a los reparadores se buscaba camino a todos los soldados: ahora, del más cercano al más lejano, hasta 4.
- `reparadoresVuelvenAlPuesto` no miraba que volviera: ahora comprueba que está en su puesto.

Descartado: un aliado en un hoyo de fuera por debajo del suelo (fuera nada rompe bloques salvo el muro); la losa como
apoyo (en el juego un bloque se pone encima de una losa igual); el campo de flujo terminado de una vez si la oleada
empieza justo tras cerrar (es lo que ya había, unos 16 ms y muy raro).

Resultado en Stonehill, tras la brecha de la oleada 1 y los 20 s de descanso: 4 soldados ponen unos 40 bloques y la
puerta queda cerrada a los 2 s. Lo que falta son los bloques altos (y 128-135, los de los magos) y los de la capa de
fuera tapados por la de dentro: desde el suelo del pasaje no se alcanzan ni se ven, como se previó en «Riesgos».

Encontrado, sin arreglar (anterior a este bloque): en las 6 partidas, 1 o 2 invasores se quedan en una cueva bajo la
subida (-275.5, 121, 202) y la oleada 1 no acaba. Apuntado en el ROADMAP.

Sin medir: el banco con el PC despejado.
