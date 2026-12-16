# Fase 6, bloque C: Old Fallen Castle y el ataque por el lago

*2026-12-15. Plan y resultado del bloque C de la [Fase 6](fase-6.md). Limbers: «acepto todas tus recomendaciones», y
de las tres maneras de atacar por el lago, la recomendada: desembarcar al pie de la roca y subir con escaleras.*

## Decisiones

- **El mapa, con los datos de Bedrock** (`../Bastion/scripts/maps/old-fallen-castle.ts`, v0.1.55): el área, la puerta
  con su muro, los 10 aliados, los puestos, el patio, los refuerzos y el tamaño de las oleadas (25, 46 y 68). Las
  coordenadas son las mismas: el mundo convertido con Chunker no las mueve (`/bastion mapa old-fallen-castle
  comprobar`: 41 puntos bien, tras quitar uno de los dos `playerSpawns`, que quedaba dentro de unas escaleras).
- **Lo nuevo de Java, el ataque por el lago.** De cada oleada, unos soldados llevan barco y 32 escaleras (6, 12 y 18),
  y salen de la orilla este del lago (`boatSpawns`, 4 puntos en y = 80). Los demás siguen por el puente, como en
  Bedrock. Cruzan, desembarcan al pie este de la roca (x 22-30, z -451 a -456) y suben la pared con escaleras de mano.
- **Lo que sale de la roca:** el campo de barcos, con las escaleras, lleva de la playa a lo alto por la pared sur y
  luego a la explanada de delante de la puerta. No hay otra entrada al castillo desde el lago: arriba se unen a los del
  puente y pican el mismo muro. No es un segundo frente, pero llegan antes y por donde nadie mira.

## Lo que salió al probarlo, y cómo se arregló

1. **El lago, a medio convertir.** Chunker dejó encima del agua quieta (y = 79) unas 730 manchas de agua corriente en
   y = 80, sin manantial que las alimente, y unos pocos manantiales sueltos un bloque por encima del lago. Un barco
   que pasa por debajo de esa agua se hunde: para el juego va «bajo agua corriente» (o «bajo el agua»), y a los 3 s
   echa a los que lleva (`AbstractBoat.tick`, `floatBoat`). Pasaba en la primera prueba: los barcos se iban al fondo
   (y = 77) a los pocos segundos.
   - **El agua corriente suelta se asienta con las reglas del juego** (`world/WaterSettling.kt`): al empezar la
     partida se pide al juego que revise cada bloque de agua corriente de la zona, como cuando se pone un bloque al
     lado. La que no tiene de dónde venir se seca en unos segundos; la que sí, se queda. No se pone ni se quita nada a
     mano. De 919 bloques de agua corriente en la zona, quedan los que alimentan manantiales de verdad. Los campos de
     barcos esperan 3 s a que termine (`SiegeGame.WATER_SETTLE_TICKS`), muy por debajo de la cuenta atrás.
   - **Los barcos no se acercan a menos de 2 casillas del agua que sobresale del lago** (`Moves.afloat`,
     `RAISED_WATER_MARGIN`). Con 1 casilla de margen la rozaban: el barco mide casi bloque y medio y no va por el centro
     de cada casilla.
2. **Los barcos se pasaban de largo en las esquinas** del camino del campo (que va de casilla en casilla, en ángulo
   recto) y acababan junto a un manantial suelto. Ahora apuntan a la casilla más lejana del camino que ven en línea
   recta por agua del campo (hasta 12), y van recto.
3. **Un barco desviado del camino bajaba al agua.** El campo de barcos solo explora lo que hace falta desde donde se
   embarca. Ahora pide que se explore desde donde está y, mientras (hasta 2 s), rema de vuelta al agua del campo más
   cercana.
4. **Todos al mismo bloque de la playa.** El campo lleva a todos al mejor sitio, y se atascaban los cuatro. Ahora, a 8
   pasos de la orilla, cada barco elige su sitio: el más cercano de los que no ha cogido otro, a 4 casillas o menos del
   del campo y sin alargar el camino más de 12 pasos. Si no queda ninguno, espera al pairo.
5. **El barco vacío tapaba la orilla.** Ahora el que rema recoge su barco al desembarcar, como un jugador (un golpe lo
   rompe y lo coge), y lo lleva por si tiene que volver a cruzar. Es lo único que hace el juego por él: el barco pasa
   a la mano sin que se vea caer al suelo y recogerlo.
6. **Los que ya han bajado cierran el paso** en una playa estrecha (el barco choca con las criaturas). Si un barco se
   queda parado a menos de 1,3 bloques de cualquier sitio de la orilla del campo, desembarca ahí.

## Lo que se ha leído

- `AbstractBoat` (26.3, `javap -c`): `tick` (cuenta los ticks «bajo el agua» y a los 60 echa a los pasajeros),
  `floatBoat` (bajo agua corriente, -0,0007 de empuje; bajo agua quieta, +0,01), `getStatus`.
- `LevelChunkSection.maybeHas`, `ScheduledTickAccess.scheduleTick(pos, Fluid, delay)`, `Fluid.getTickDelay`: para
  revisar solo las secciones con agua corriente y que el juego la asiente.
- El mundo convertido, con un lector propio de regiones (en el bloc de notas de la sesión, no en el repositorio): la
  altura del agua en todo el lago, la orilla de la playa al pie de la roca y dónde quedaba agua más alta.

## Pruebas

- Unitarias: `FlowGraphTest.noRozaElAguaQueSobresaleDelLago` (el camino no pasa a 2 casillas de un manantial suelto) y
  `RealMapsTest` (el mapa: puerta, muro, aliados, oleadas, barcos con escaleras y los 4 `boatSpawns`).
- GameTests de barcos de los bloques A y B, otra vez, con el reparto de la playa y la recogida del barco.
- **En Old Fallen Castle (servidor de desarrollo, 2026-12-15):**
  - Oleada 1: 4 barcos salen a la vez, cruzan el lago en unos 8 s y desembarcan en 4 s en tres sitios de la playa.
    El primero sube la roca con escaleras (16 tramos en seis tirones) y a los 40 s de desembarcar está picando el muro
    de la puerta.
  - Oleada 2: los 6 barcos cruzan y desembarcan en 10 s. Uno se desvió al borde de la zona del campo y bajó al agua:
    por eso el arreglo 3.

## Pendiente

- La medida de rendimiento con el PC despejado (toda la Fase 6 está sin medir).
- Que Limbers lo juegue.
