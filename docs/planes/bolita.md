# La «bolita» en campo abierto (Fase 5, bloque D)

2026-12-10. Plan y resultados. Escrito por Claude (Opus 5.5).

## Qué es y por qué se mide antes de tocar nada

La «bolita» es cuando los dos ejércitos chocan y se apiñan todos en una bola en lugar de pelear en línea: cada unidad
tiene 7 u 8 alrededor, y la pelea se ve como un enjambre. En Bedrock pasó y se midió (`../Bastion/docs/IA.md`, «Grupos
en campo abierto»):

- Repartir objetivos entre grupos **no** la deshizo (vecinos 7,4 a 8,2 contra 7,5 a 7,9 sin grupos).
- Solo la **reserva** (que no avancen más grupos que los del enemigo, o 1,5 veces más) la redujo, a 4,6-6,7 vecinos.
  Además, la reserva estricta cambiaba el ganador. Bedrock se quedó con 1,5.

En Java el director elige el enemigo de otra forma (la rejilla y la línea de vista, `director.Battle`). Además, la
pelea de la partida es en la brecha, no en campo abierto. Por eso [fase-5.md](fase-5.md) dice: medir primero y portar
la reserva solo si sale como en Bedrock.

## La medida

La misma prueba que Bedrock (`../Bastion/tools/lab/field.ts`), para que las cifras se puedan comparar:

- Un llano de 48 x 48 cerrado con barreras, sin jugador cerca.
- 30 soldados aliados con la orden de ataque (`Defender.hunting`) contra 50 soldados invasores en marcha (el campo de
  flujo los lleva al lado de los aliados).
- Filas de 20, repartidas a lo ancho dejando 4 bloques a cada lado, a 1,5 bloques entre filas. Los aliados empiezan
  en f 3 y los invasores en f 44.
- Una muestra por segundo hasta que un bando se queda sin nadie, o como mucho 240 s.
- Las cifras (`core.lab.FieldStats`, con sus pruebas):
  - **Vecinos a 3 bloques de quien pelea.** Pelea quien recibió un golpe cuerpo a cuerpo en los últimos 60 ticks.
  - **5 o más enemigos encima:** de quien tiene algún enemigo a 2,4 bloques.
  - **Golpeadores por objetivo.**
  - **Bajo ataque.**
  - La duración, el ganador y los que quedan en pie.

Se lanza con `/bastion escena campo [aliados invasores]` (`debug.FieldScene` y `FieldLab`). El informe sale en el chat
y en el registro con la línea «FIN campo».

Esto no es una GameTest: es una medida, como el banco de rendimiento. El resultado no es «pasa» o «falla», sino unas
cifras que hay que comparar con las de Bedrock.

## Diferencias con Bedrock que hay que tener en cuenta

- Los soldados tienen el doble de vida que en Bedrock (`Units.HEALTH_SCALE` = 2: 120 los aliados y 80 los invasores)
  y el mismo golpe (10 y 9). La proporción entre bandos es la misma, pero las peleas duran más.
- La salida de Java solo va a por invasores a los que llega el campo de andar. En el llano llega a todos.

## Criterio

- Si los vecinos salen como en Bedrock sin grupos (7 o más), se porta la reserva de 1,5 y se vuelve a medir.
- Si salen como la reserva de Bedrock o por debajo (6 o menos), no se porta nada y se apunta que no hizo falta.

## Resultados

*2026-12-10, servidor de desarrollo (Stonehill cargado, el campo en el cielo en x 1001-1048, z 1003-1050, y 200, con
`forceload`), sin jugador. Con Chrome, Edge y Teams abiertos: no importa para estas cifras, que cuentan posiciones y
golpes, no milisegundos.*

Cuatro peleas de 30 aliados contra 50 invasores, en línea:

| Pelea | Duración | Ganador (en pie) | Vecinos a 3 bloques de quien pelea | 5 o más enemigos encima | Golpeadores por objetivo | Bajo ataque |
|---|---|---|---|---|---|---|
| 1 | 32 s | Invasores (23) | 6,35 | 12 % | 1,68 | 55 % |
| 2 | 26 s | Invasores (27) | 5,60 | 9 % | 1,65 | 58 % |
| 3 | 30 s | Invasores (17) | 6,39 | 14 % | 1,71 | 58 % |
| 4 | 29 s | Invasores (28) | 6,13 | 11 % | 1,69 | 54 % |

Comparado con Bedrock (`../Bastion/docs/IA.md`):

| | Bedrock sin grupos | Bedrock reserva 1,5 | **Java hoy, sin grupos** |
|---|---|---|---|
| Vecinos | 7,5 a 7,9 | 5,7 a 6,7 | **5,6 a 6,4** |
| 5 o más encima | 13 a 18 % | 12 a 14 % | **9 a 14 %** |
| Ganador | Invasores (25 a 31) | Invasores (20 a 24) | Invasores (17 a 28) |

**Decisión: no se porta la reserva.** Java, sin grupos, ya pelea como Bedrock con la reserva de 1,5. Así que portarla
no ganaría nada y añadiría otra pieza al director. Por qué sale menos apiñada, según el código:

- El director de Java elige al enemigo más cercano que se ve (`Battle.meleeTarget`, con la rejilla).
- Los soldados de Java se empujan entre sí con la física del juego, que en Bedrock era más blanda.

La primera razón es la más probable, pero no se ha medido por separado.

**Lo que no se ha medido:**

- La variante «en bloque» (los dos ejércitos apiñados desde el principio). En Bedrock no la arreglaba nada:
  «una bola apiñada sigue siéndolo».
- La pelea en la brecha de Stonehill: el hueco del muro ya marca el frente, y no hay campo abierto donde formar una
  bola.

Si Limbers la ve jugando, se vuelve a medir aquí con `/bastion escena campo`.
