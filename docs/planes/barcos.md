# Fase 6, bloque A: barcos en las rutas (la escena B)

*2026-12-15. Plan y resultado del bloque A de la [Fase 6](fase-6.md).*

## Qué se quería

La escena B de [PRUEBA-INICIAL.md](../PRUEBA-INICIAL.md): invasores que embarcan en un barco de verdad, uno rema,
desembarcan y siguen, todo ellos mismos, sin empujones ni teletransportes.

## Decisiones

- **El barco del juego, no una balsa propia.** «El más simple que se vea bien» (PRUEBA-INICIAL). El barco de roble del
  juego, con su modelo, sus palas y su física. Lo pone el invasor desde su mano, como un jugador. Una balsa propia de más
  plazas queda para el bloque B, solo si hace falta.
- **Sin Mixin.** El barco solo hace caso a un jugador, pero con una criatura a bordo lo mueve el servidor. La tarea del
  remero le da los mismos empujones que los mandos del barco (`AbstractBoat.controlBoat`): 1° de giro por tick y 0,04
  de empuje (0,005 si solo gira), con las palas en marcha.
- **El agua entra en el campo de flujo, como las escaleras.** `Moves` con `boats` añade tres pasos: embarcar desde la
  orilla a la casilla de agua de al lado (4 pasos de coste), remar de casilla a casilla (0,55: el barco va a 7,2
  bloques/s y andando se va a unos 4) y desembarcar (2). Hay un campo más, «de barcos» (`Battle.boatFlow`), que siguen
  los que llevan barco o ya han cruzado en uno. Así cada uno elige solo entre el agua y el rodeo, por coste.
- **Quién lleva barco:** el grupo de la oleada (`UnitCount.boat`), un barco por invasor, de momento solo los cuerpo a
  cuerpo. El barco se gasta al ponerlo.
- **De dos en dos.** Quien sube espera hasta 3 s a un compañero que viene a embarcar a la misma orilla; ese sube al barco
  que espera y se guarda el suyo.
- **Desembarcar solo en orillas a la altura del agua.** El juego baja al pasajero junto al barco, del lado al que mira,
  solo si allí el suelo está a su altura. En una orilla un bloque más alta lo deja de pie encima del barco. Se probó que
  saltaran desde ahí y a menudo acababan en el agua (el barco se aparta al saltar). Lo mismo le pasa a un jugador. El
  campo busca las orillas bajas.
- **Sentados.** La altura de montar del saqueador del juego (`ridingOffset(-0.6)`) y una postura sentada
  (`misc.sit`, la del jugador que va montado: piernas 81° adelante) en los tres invasores.

## Clases

- `core.route.RouteCell.water` y `RouteCell.WATER`; `LevelCells` marca el agua suelta (con hierbas o algas) como
  navegable; la lava y lo anegado siguen siendo `HAZARD`.
- `core.route.Moves`: `afloat`, `expandAfloat` y embarcar; `FlowGraph(boats = …)`.
- `unit.ai.BoatGoal`: embarcar (con el barco en la mano, lo pone en el agua apartándolo de la orilla hasta que cabe, o
  sube a uno que espera), remar (`aboard`, tarea aparte sin marcas) y desembarcar. Si el barco se queda parado rozando
  la orilla, o puede bajar en la orilla de al lado alargando el camino como mucho un paso y medio, baja ahí: si no,
  todos los barcos irían al mismo punto. Si en 5 s no se acerca, baja a la orilla de al lado; a los 15 s, al agua.
- `FlowFieldGoal`: no anda hacia una casilla de agua (es embarcar), salvo si ya está nadando; `AssaultGoal`: nada en
  barco.
- `SiegeUnit.canRide`: no sube sola a ningún barco.
- `Battle.boats` (se quitan al acabar la partida con `discard`), `markWaiting`, `boatWaiting`.

## Pruebas

- JUnit (`FlowGraphTest`): sin barcos no se cruza; con barcos se embarca, se rema y se desembarca; con un puente lejos
  se cruza en barco y con uno en la línea recta se va a pie; solo se desembarca en la playa baja; no se embarca donde
  no se cabe sentado.
- GameTest `soldadosCruzanElLagoEnBarco` (la escena B): 6 soldados, lago de 14 bloques sin rodeo. Criterio: los 6 en
  tierra al otro lado en 40 s o menos, sin saltos de más de 2,5 bloques por tick. Los 2,5, y no 1,5, son porque al
  bajar el juego pone al de atrás a 1,27 + 0,6 bloques. **Resultado: 3,5 s, en 3 barcos.**
- GameTest `conBarcoCruzanSinBarcoRodean`: puente lejos; los 3 con barco cruzan el lago y los 3 sin barco van por el
  puente.

## Riesgos y pendientes

- **Orillas altas:** no se desembarca en ellas. En Old Fallen Castle la roca del castillo puede no tener orilla baja
  (bloque C): entonces haría falta subir con escaleras desde el barco, o bajar y nadar hasta la roca.
- **Arqueros y magos** no embarcan (bloque B).
- **El barco se queda en la orilla** tras cruzar; se quita al acabar la partida.
- **Sin medir** el rendimiento: el campo de barcos es uno más, del tamaño del de asalto (en la escena, 253 casillas en
  3 ms). Se mide con el PC despejado.
