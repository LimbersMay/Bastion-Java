# Fase 6: el agua, en bloques

*2026-12-15. Plan de la fase entera; cada bloque tiene su plan detallado aparte cuando empieza.*

La Fase 6 del [ROADMAP](../ROADMAP.md) son tres puntos:

- la escena B: un invasor que embarca, rema y desembarca él mismo;
- la navegación anfibia y los barcos de varias plazas;
- Old Fallen Castle con su lago: unos cruzan el agua y otros van por tierra.

En Bedrock el agua se resolvía con trampas: una balsa aparecía bajo quien caía al agua y lo llevaba en línea recta a la
orilla (`rafts.ts`, `raftLogic.ts`), y `returnLogic.ts` lo empujaba a tierra. Nada de eso se porta
([PORTAR-DESDE-BEDROCK.md](../PORTAR-DESDE-BEDROCK.md)): en Java el agua entra en las rutas, y el barco es el del juego,
que el invasor pone y rema él mismo.

## Lo que se ha leído

| Dónde | Qué | Para qué |
|---|---|---|
| `AbstractBoat` del juego (26.3, `javap -c`) | `tick`, `controlBoat`, `floatBoat`, `getControllingPassenger`, `getMaxPassengers`, `getDismountLocationForPassenger` | El barco solo obedece a un jugador (`getControllingPassenger`), y sus mandos (`controlBoat`) corren en el cliente del jugador. Con una criatura a bordo manda el servidor y el barco solo flota (`floatBoat`) y se mueve con la velocidad que tenga. Así que la tarea del remero puede darle los mismos empujones que los mandos, desde el servidor y **sin Mixin**. Cifras: 0,04 de empuje al avanzar, 0,005 si solo gira, 1° por tick de giro, roce del agua 0,9; 2 plazas |
| `Mob.updateControlFlags` del juego | A una criatura subida en un barco le apaga las tareas que mueven y saltan | Remar va en una tarea sin esas marcas (`BoatGoal.aboard`) |
| `Entity.startRiding` / `canRide` | `startRiding(…, force = true)` se salta `canRide` | El barco del juego sube a cualquier criatura que choca con él: las unidades lo rechazan (`SiegeUnit.canRide`) y solo embarcan por su tarea |
| `EntityTypes.PILLAGER` | `ridingOffset(-0.6f)` | La misma altura de montar para las unidades: van sentadas, no de pie |
| Bedrock: `rafts.ts`, `raftLogic.ts`, `old-fallen-castle.ts` | La balsa mágica y el mapa (lago en y = 79, puente al este, salidas en el puente y en las laderas) | Lo que no se porta, y los datos del mapa para el bloque C |
| Java: `Moves`, `FlowGraph`, `FlowFieldGoal`, `AssaultGoal`, `SiegeGame.startAssaultFlow`, `Battle.flowFor`, `LevelCells` | Cómo se cuentan los pasos, cómo se calcula el campo de asalto y quién sigue cuál | Los barcos van como las escaleras: un campo más («de barcos») para los que llevan barco |

## Bloques

1. **Bloque A: barcos en las rutas y la escena B** (plan en [barcos.md](barcos.md)). El agua cuenta en el campo de
   flujo para quien lleva barco; el invasor pone su barco, rema y desembarca. GameTest de la escena B. **Hecho el
   2026-12-15.**
2. **Bloque B: barcos de varias plazas y los que no reman.** La escena B pasa con el barco del juego, de 2 plazas, porque
   los invasores se juntan de dos en dos. Una balsa propia de más plazas **solo si hace falta** en Old Fallen Castle.
   Lo que sí puede hacer falta allí: que los arqueros y magos suban de pasajeros al barco de un soldado (hoy solo
   embarcan los cuerpo a cuerpo). **Hecho el 2026-12-15** ([pasajeros.md](pasajeros.md)): sin balsa propia; arqueros
   y magos cruzan de pasajeros.
3. **Bloque C: Old Fallen Castle.** Convertir el mundo (`tools/mundo.sh convertir`), su mapa en JSON con lo de
   Bedrock, y ver por el terreno dónde se puede desembarcar junto a la roca del castillo. Que unos crucen el lago y
   otros vayan por el puente. **Hecho el 2026-12-15** ([old-fallen-castle.md](old-fallen-castle.md)): desembarcan al
   pie este de la roca y la suben con escaleras hasta la puerta.

Cada bloque, con su GameTest, las 5 pasadas y la medida con el PC despejado (tocan rutas). Revisión una vez al final
de la fase. Al final, Limbers lo juega.
