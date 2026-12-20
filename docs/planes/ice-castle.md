# Fase 7, bloque D: Ice Castle y varios frentes

*2026-12-20. Plan de la fase en [fase-7.md](fase-7.md); los lugares, en [lugares.md](lugares.md). Limbers: «continúa hasta
finalizar toda la fase 7».*

## El terreno

`Ice Castle 1.1.mcworld`, convertido con Chunker 1.21.0 en 9 s (69 MB, 1.424 × 1.392 bloques). Mirado con un lector de
regiones propio (en el bloc de notas de la sesión) y una búsqueda a pie sobre los bloques:

- **El castillo**, en una meseta (suelo a y 115-116): de x -2755 a -2583 y de z 7 a 245. Dos puertas iguales, al **oeste**
  (x -2745, abierta, por donde sube el camino) y al **este** (x -2594, con un rastrillo de muretes de piedra bajado).
  Detrás de cada una, **un patio**; los dos dan al **gran salón** (x -2672, z 126). Con las dos tapadas no hay otra entrada.
- **La aldea**, abajo al oeste (y 69-77): casas a los lados de un cruce de caminos en x -2950, a unos 210 pasos de la
  puerta. Cuesta arriba, se sube andando sin cortes.
- **Al este** de la puerta, la misma meseta, sin casas. De una puerta a la otra por fuera hay unos 430 pasos.

## Cómo se juega

| Lugar | Quién lo ataca |
|---|---|
| **La aldea**, fuera del muro | El frente del oeste, lo primero |
| **El patio del oeste**, tras su puerta | El frente del oeste, cuando cae la aldea y abre la puerta |
| **El patio del este**, tras la suya | El frente del este, desde el principio |
| **El gran salón** (la base), con su piso alto de reducto | Los dos, cuando caen los patios |

- **Cifras:** las oleadas de Stonehill y Old Fallen Castle (25, 46 y 68) **por frente**: 50, 92 y 136. La guarnición, la
  de Stonehill (12) en cada patio, 8 en la aldea y 6 en el salón; los refuerzos, el doble que en Stonehill. Las puertas,
  de bloque reforzado y tres capas, como la de Stonehill. Sin escaleras de mano: la muralla mide 20.

## Lo que hay que cambiar en el código

La partida admite varias puertas en el mapa, pero da por hecho que solo hay una:

- **Cada puerta por su cuenta.** Al abrirse la segunda no pasaba nada (ni aviso, ni campos nuevos, ni su tropa de brecha).
  Ahora se vigila cada una: aviso con su nombre, campos al día y su tropa.
- **La puerta de cada invasor es la más cercana**, no la primera del mapa.
- **Con una puerta abierta, la otra sigue cerrada:** los invasores de delante de la cerrada no cuentan como «dentro» para la
  moral, y sus magos y arqueros siguen con su puerta en vez de rodear el castillo. Los soldados, que pican, eligen solos
  con su campo de asalto lo que cueste menos.
- **Reparar:** un equipo por puerta rota.
- **Memoria de los campos.** La caja de este mapa son unos 5 millones de casillas, y cada campo reservaba la caja entera,
  aunque solo se pise una pequeña parte. Pasan a guardarse por páginas, solo las que se usan. Así no hace falta partir el
  mapa en un campo por lugar.

## Pruebas

- JUnit: los campos por páginas (las pruebas de `FlowField` y `FlowGraph` de siempre), y el mapa en `RealMapsTest`.
- GameTest `dosPuertasCadaUnaPorSuCuenta`.
- En el servidor: `/bastion mapa ice-castle comprobar`, una partida entera y la medida.

## Lo hecho y lo medido (2026-12-20)

Commits `231158b` (Ice Castle, varias puertas y el suelo real) y `78ba353` (el hueco en alto).

- **El mapa** (`data/bastion/maps/ice-castle.json`): `comprobar` da 124 de 124 puntos bien. Con las dos puertas tapadas
  el interior queda cerrado, y de puerta a puerta por fuera hay 426 pasos.
- **Varias puertas:** cada una se vigila, avisa con su nombre («¡Han abierto la puerta del este!»), trae su tropa de
  brecha por los puntos de salida de su lado y tiene su equipo de reparación. Lo reparan los soldados que tienen el
  puesto a 32 bloques o menos de detrás de esa puerta (`SiegeGame.REPAIR_REACH`). Antes salía de los soldados del gran
  salón, que estaban lejos, y la puerta del este no se reparaba nunca.
- **Los campos, por páginas** (`core/flow/Pages.kt`): las tablas guardan solo las páginas de 256 casillas que se
  pisan. El tope de la caja sube a 8 millones de casillas.
- **El atasco en el camino nevado** tenía tres causas, y cada una tiene su GameTest (`campoEnLaderaNevada`), que falla
  sin el arreglo:
  1. La nieve fina (1 a 4 capas) y las alfombras contaban como bloque entero. Ahora tienen su altura real
     (`RouteCell.top`), y se puede pasar por encima.
  2. Un paso de alfombra a 4 capas de nieve sube 1,31 bloques, más que el salto del juego (1,25). El campo ya no lo
     ofrece (`core/route/Surface.kt`).
  3. Al ir de una losa a la nieve no saltaban: el destino estaba a la altura entera de la casilla, y además miraban
     una casilla más allá. Ahora el destino es la altura real del suelo (`world/Floor.kt`), y solo miran más allá si el
     paso no sube más de lo que el juego deja subir sin saltar.
- **El hueco en alto** (GameTest `brechaEnAltoNoSeCruza`): en la primera medida, 8 magos y arqueros se quedaron quietos
  delante de la puerta del oeste. Había brecha, pero el hueco estaba en alto y a pie no se cruzaba. Se daban por
  dentro y dejaban de tirar al muro, y la oleada no terminaba. Ahora siguen con el muro mientras el campo del castillo
  no llegue hasta ellos (`Battle.shutOut`). Además, el campo se rehace cuando el muro cambia tras la brecha.

**Medidas** (`/bastion medir`, servidor de desarrollo con Lithium, Windows, Notion abierto con un 11 % de CPU, igual
que en la medida del bloque C):

| Mapa | Tiempo | ms por tick (media / p95 / peor) | Ticks/s | Notas |
|---|---|---|---|---|
| Stonehill | 240 s | 1,52 / 3,22 / 57 y 1,25 / 2,36 / 39 | 20 | Dos tandas; igual que el C (1,32 / 2,93 / 58) |
| Ice Castle, antes del hueco en alto | 600 s | 1,38 / 2,93 / 45 | 20 | La oleada 1 no terminó; 57 invasores como mucho |
| Ice Castle, con `78ba353` | 600 s | 2,44 / 6,23 / 47 | 20 | Las oleadas 1 y 2 vencidas, la 3 en curso con 85 invasores |
| Ice Castle, tras la revisión de cierre, **PC despejado** | 600 s | 2,28 / 6,01 / 42 | 20 | Las oleadas 1 y 2 vencidas ([revision-fase-7.md](revision-fase-7.md)) |

En la última medida las dos puertas caen y la del oeste se cierra y se vuelve a abrir. La red de seguridad, que
retira a los atascados, no se usó ni una vez.

**Pendiente** (para Limbers):

- **La puerta del este no se repara cuando cae su patio:** con el patio caído no queda ningún soldado a 32 bloques o
  menos. Los del gran salón podrían ir a repararla, pero sería salir del castillo a una puerta perdida. Hoy se queda
  abierta, y me parece lo realista.
- **Reparar desde dentro no llega a la capa de fuera del muro** («46 fuera de alcance desde dentro»). Ya pasaba antes
  de este bloque.
