# Revisión de cierre de la Fase 7

*2026-12-20. Revisión de todo el diff de la fase (`4b21a4e^..78ba353`, bloques A a D): primero la mía, leyendo los
cambios; después la de Astra (Codex, `gpt-6.2-astra`, esfuerzo alto, solo lectura), que encontró 15 puntos. Cada uno se
comprobó en el código antes de tocar nada.*

Mi lectura no encontró fallos reales. Astra sí, y 14 de sus 15 puntos eran ciertos. Se arreglan 13; el 5 lo para el
validador y el 13 se descarta.

## Lo que se arregló

| # | Hallazgo | Arreglo | Prueba |
|---|---|---|---|
| 1 | Con el campo lleno, un invasor atascado impedía a la vez que saliera la tanda (no cabía) y que la red de seguridad lo retirase (esperaba a que no quedara nadie por salir). | `WaveRelease.blocked`: la tanda que no cabe cuenta como «no sale nadie más» (`SiegeGame.nothingComing`). | JUnit en `WaveReleaseTest` |
| 2 | La red de seguridad guardaba la mejor distancia de cada invasor a la meta, y al caer un lugar la meta cambia: el que llegó a 0 en la aldea no podía «acercarse» al castillo y se le podía retirar en plena marcha. | Se olvidan las distancias cada vez que se publica un campo de andar nuevo. | La partida medida (sin ninguna retirada) |
| 3 | Lo que pican los soldados no avisaba al muro (solo los proyectiles): un hueco en alto que un soldado bajaba hasta el suelo no rehacía el campo. | Cada segundo se cuentan los bloques de muro; si faltan más que antes tras la brecha, el campo se rehace. | GameTest `puertaEnAltoNoSeRodea` |
| 4 | Con un hueco en alto en la puerta del este y la del oeste abierta a ras de suelo, el mago del este se iba a rodear el castillo en vez de seguir con su muro. | Una puerta abierta solo cuenta si el campo de andar la cruza (`Battle.crossable`): desde fuera, como mucho el doble de pasos que de fuera a dentro, más 8, de los que hay desde dentro. | GameTest `puertaEnAltoNoSeRodea`, que falla sin el arreglo |
| 6 | Un patio amurallado caía con un invasor delante de su puerta cerrada, dentro del radio del patio. | Para que caiga un lugar dentro del muro (la base y los patios), el invasor tiene que haber pasado el muro (`DefenseLines.walled`). | — |
| 7 | El arquero que entraba («fuego ineficaz») hacia una aldea de fuera del muro llegaba al centro sin blanco y no peleaba: solo pasaba a cuerpo a cuerpo al cruzar la puerta del castillo. | A 6 pasos o menos de la meta de su campo, también pelea. | — |
| 8 | Con 3 o 4 capas de nieve bajo un techo de dos bloques, el campo mandaba al soldado (1,8 de alto) por donde no cabe. | `Surface.fits`: sobre una capa de más de 0,2 hace falta la tercera casilla libre; la ruta propia la pica si se puede romper. | JUnit en `SurfaceTest` |
| 9 | Con `minField` 0 y reserva, la reserva no sale nunca y la derrota sin tropas no llegaba. | Esa reserva no cuenta para la derrota. | — |
| 10 | El refuerzo se contaba a sí mismo en la base al elegir a qué lugar ir. | Se le deja fuera de la cuenta. | — |
| 11 | Un jugador fuera del muro hacía que el cuerno contara los invasores de fuera para todos, también para el de dentro. | Los de fuera cuentan solo si están cerca (8 bloques) de un jugador de fuera. | — |
| 12 | Al empezar la oleada se terminaban de golpe los cuatro campos de lugar de Ice Castle, en un solo tick. | Esos campos son de los aliados y siguen por tandas. | La partida medida |
| 14 | El multiplicador de medidas no multiplicaba el presupuesto de las oleadas que lo tienen. | Se multiplica. | JUnit en `MapScaleTest` |
| 15 | Cada tanda copiaba toda la reserva para contar la escolta de los arqueros. | Se cuenta sin copiar (`WaveRelease.pendingCount`). | JUnit en `WaveReleaseTest` |

## Lo que no se arregló así

- **5, la guarnición por encima del tope:** cierto, pero es un mapa mal hecho. Lo para el validador: los aliados del
  principio tienen que caber bajo el tope (JUnit en `MapFormatTest`).
- **13, las bajas de la escaramuza con tropa de brecha en el campo:** se descarta. Solo pasa si sale una tropa de brecha
  durante la escaramuza, y lo único que hace es retrasar el choque hasta su plazo de 20 s.

## Comprobado

- `./gradlew build` en verde y `tools/gametest-5.sh`: 5 de 5 pasadas con 87 GameTests.
- La GameTest nueva falla sin el arreglo del 4 («el mago del este se va a rodear el castillo»).
- **Medida** de Ice Castle con todos los arreglos (2026-12-20, mod 0.0.1, MC 26.3, servidor de desarrollo sin
  jugadores, **PC despejado**: Chrome y Notion cerrados): 600 s a **20,00 ticks/s, 2,28 ms de media, p95 6,01 ms, peor
  42 ms**. Las oleadas 1 y 2 se vencen, las dos puertas caen y la del oeste se cierra dos veces. La red de seguridad no
  retira a nadie.
