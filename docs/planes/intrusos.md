# Fase 5, bloque C: monstruos del juego en el castillo (intrusos)

*2026-12-10. Plan de Claude (Opus 5.5), sin parada para aprobarlo (AGENTS.md). Reparto de la fase en
[fase-5.md](fase-5.md).*

## La prueba primero

La regla del bloque era probar antes de portar. Lo hice en Stonehill, en el servidor de desarrollo: dificultad normal,
medianoche, el jugador (cliente de desarrollo, en creativo) en el patio y la partida en marcha.

- A los 90 s había unos 60 monstruos a 128 bloques del castillo, y 5 a 60 bloques (3 zombis, 1 araña, 1 creeper).
- A los 150 s había 3 creepers a menos de 40 bloques del centro del castillo, dentro de él.
- Los aliados no les hacen nada: el director solo les asigna invasores, y los monstruos del juego no atacan a
  nuestras unidades (zombis y esqueletos van a por jugadores, aldeanos y gólems).

Con un jugador en supervivencia es peor: los monstruos van a por él dentro del castillo y los aliados lo miran. **Hace
falta.**

## Qué se porta (Bedrock: `intruderLogic.ts`, `intruders.ts`, leídos enteros, y `tests/intruderLogic.test.ts`)

- **La zona del castillo** (`baseZone`): un cilindro alrededor de los aliados del mapa, los puestos, el patio, el punto
  de salida y las puertas (por dentro), más la torre. Bedrock usaba la meta de cada puerta, que en Java es `inside`. El
  margen es de 8 bloques; la altura, de 8 por debajo del punto más bajo a 12 por encima del más alto.
- **Intrusos**: los monstruos del juego dentro de la zona, y los que han herido a un jugador en los últimos 30 s
  (`THREAT_SECONDS`), estén donde estén. Se revisa una vez por segundo.
- **Siempre después de los invasores** (Bedrock): un aliado solo va a por un intruso si no tiene ningún invasor al que
  atacar.

## Decisiones

1. **Monstruo es lo que el juego marca como enemigo** (`net.minecraft.world.entity.monster.Enemy`), salvo nuestras
   unidades. En Bedrock, la familia `monster`.
2. **Hasta dónde sale de su puesto**: el aliado de un puesto pelea con un intruso a 16 bloques de su puesto como
   mucho, la «Defensa» de Bedrock (la misma cifra del patio del bloque A). Con los invasores sigue en 6. Si no, un
   creeper en mitad del patio no tendría quién le hiciera frente.
3. **Los tiradores también disparan a los intrusos**, si tienen tiro limpio. La bola del pirómano aliado solo hace daño
   en área a los invasores, así que no hiere al jugador que esté al lado.
4. En todas las fases de la partida (oleada, descanso y cuenta atrás): los monstruos no esperan a la oleada.

## Clases

- `core.map.BaseZone` (pura, con JUnit): `of(map)` e `inside(x, y, z)`. Pruebas: el castillo de Stonehill entero dentro,
  los puntos de salida de los invasores fuera, y el margen.
- `game.Intruders`: cada segundo busca monstruos en la caja de la zona y aplica la lista de intrusos a la batalla
  (`Battle.intruders`). Apunta los que hieren a un jugador (`SiegeGames`, `AFTER_DAMAGE`).
- `BattleDirector`: sin invasor que atacar, el cuerpo a cuerpo va a por el intruso más cercano a 16 bloques y el
  tirador, al más cercano con tiro limpio.
- `Defender.anchorRadius`: 16 si su objetivo es un intruso.

## Pruebas (GameTest)

1. `intrusoEnElCastillo`: un zombi dentro de la zona, a 10 bloques de los puestos. Los soldados lo derriban.
2. `intrusoDespuesDeInvasores`: un zombi y un invasor a la misma distancia. Los soldados van primero a por el invasor.
3. `monstruoFueraNoEsIntruso`: un zombi fuera de la zona, sin herir a nadie. Nadie sale a por él.
4. `monstruoQueHiereEsIntruso`: el mismo zombi hiere al jugador simulado. Pasa a intruso.

## Riesgos

- **Coste**: una búsqueda de entidades por segundo en la caja de la zona (en Stonehill, unos 100 x 40 x 100 bloques).
  Es poco: el juego ya hace búsquedas así cada tick para los objetivos.
- **Monstruos que no se pueden alcanzar** (una araña en el muro, un esqueleto en una torre): el aliado de cuerpo a
  cuerpo lo tendría de objetivo sin llegar. Se usa el mismo filtro de altura que con los invasores (4 bloques).

## Resultados

*2026-12-10.*

**Hecho como en el plan, con un cambio de la revisión: el aliado solo va a por un intruso al que llega andando.**

- La zona es un cilindro alrededor de un castillo alargado y abarca también parte de fuera de la muralla. En
  Stonehill llega a unos 20 bloques al este de la puerta.
- Un zombi pegado al muro por fuera era intruso, y el soldado del puesto de la puerta iba hacia él y se quedaba
  aplastado contra el muro.
- Ahora `Battle.intruderTarget` pide una ruta completa al buscador del juego, como la salida de la guardia
  (`path.canReach()`), con los 2 intrusos más cercanos. El resultado se guarda hasta que cambia la lista de intrusos,
  una vez por segundo, así que cada aliado busca como mucho 2 rutas por segundo y solo si hay intrusos cerca.

**Pruebas.**

- JUnit: `BaseZoneTest` (3).
- GameTest nuevas:
  - `intrusoEnElCastillo`
  - `intrusoDespuesDeInvasores`
  - `monstruoQueHiereEsIntruso`, que cubre también la prueba 3 del plan: el monstruo de fuera, sin herir a nadie,
    no es intruso.
  - `intrusoTrasElMuroNoSaca`, de la revisión. Sin el arreglo falla: los soldados dejan el puesto en el tick 41.
- 5 de 5 pasadas en verde.

**Revisión** (un workflow: 3 revisores y 5 verificadores, unos 590.000 tokens). 3 hallazgos confirmados y 2
descartados.

Confirmados:

- Dos revisores encontraron por separado lo del intruso tras el muro. Arreglado (arriba).
- En el arreglo del muro (`WallRepair.behind`, ver la cura del descanso y las pruebas frágiles en el ROADMAP), el
  soldado no esperaba por un bloque de fuera que aún no tenía apoyo pero iba a tenerlo. Arreglado: también espera si
  un vecino del de fuera lo tiene cogido otro soldado. Además, justo antes de poner el bloque se vuelve a mirar
  (`RepairWallGoal.outerPending`).

Descartados:

- El pirómano aliado reinicia la carga al cambiar de intruso: es cierto, pero sí llega a disparar.
- Un soldado que va a por un intruso deja de contar como «en su puesto» para la salida de la guardia: es lo decidido
  en el plan (decisión 2).

**Sin probar en Stonehill tras el arreglo.** La prueba de antes (de noche entran creepers y los aliados no hacen nada)
es la que justificó el bloque. Lo que hacen ahora se ve jugando.
