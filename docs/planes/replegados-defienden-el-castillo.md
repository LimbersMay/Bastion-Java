# Los replegados defienden todo el castillo (ajuste del bloque A de la Fase 5)

2026-12-11. Escrito por Claude (Opus 5.5) tras jugarlo Limbers.

## El fallo

Limbers, jugando en Stonehill, con una captura del patio en plena oleada: «¿Por qué hay soldados que no pelean aún
cuando los enemigos ya invadieron el castillo?».

## Lo que se encontró

En el registro de esa partida:

- **20:05:47.** Brecha en la puerta.
- **20:05:52.** La moral rompe: 7 aliados se repliegan al patio (481 de 1029 de vida, amenaza 966), y uno más un
  segundo después.
- **Desde ahí**, cada replegado solo pelea con invasores a 16 bloques de su casilla del patio: la «Defensa» de Bedrock
  (`orders.ts`). No vuelve a la puerta hasta el descanso, como en Bedrock (`morale.ts` solo repliega hacia dentro).
- **En la captura quedaban 7 invasores**, ninguno a 16 bloques de ellos:
  - 3 magos, que seguían disparando a unidades (ya no al muro);
  - 1 atascado fuera, en la ladera junto a la escalera (invasor 694, en -274, 119, 201) desde las 20:06 hasta el final;
  - de los otros 3 el registro no decía dónde estaban.

## La decisión

Limbers eligió la opción A: **los replegados van a por cualquier invasor que esté dentro del castillo y al que puedan
llegar andando**, no solo a los que tengan a 16 bloques. Los de fuera del muro siguen siendo cosa de los tiradores. No
está en Bedrock.

Las descartadas:

- B: que vuelvan a la puerta en plena oleada cuando ya hay más aliados que enemigos. Podían ir y volver varias veces.
- C: dejarlo como en Bedrock.

## Lo que se ha hecho

1. **El interior del castillo (`Battle.castle`).** Es el campo de andar calculado con la puerta cerrada: lo que se
   recorre a pie desde el patio, sin llegar a ningún punto de salida de los invasores. La partida lo guarda cada vez que
   calcula un campo así (`SiegeGame.advanceWalkFlow`): al empezar y al cerrar la puerta en el descanso. No cambia con la
   brecha: el campo de después llega al valle y no se guarda.
   - Se eligió esto y no la zona del castillo de los intrusos (`BaseZone`), porque la zona es un círculo con 8 bloques
     de holgura fuera del muro. Con ella, tras la brecha, los replegados saldrían a por los de fuera junto a la muralla.
   - Además tiene que llegar hasta él el campo de andar de ahora. Sin esto, en Stonehill dos soldados persiguieron hasta
     una cornisa (-310, 133, 200) y otro hasta el borde oeste del patio, que queda fuera de la caja del campo
     (x -337). Desde ahí no sabían volver, porque `WalkTo` necesita el campo, y la puerta no se reparó en el descanso.
   - Mirar si un invasor está dentro cuesta 6 lecturas de campo, sin buscar rutas.
2. **A por quién van (`BattleDirector.castleTarget`).** El replegado (capa patio o torre) que no tiene un invasor a su
   radio va a por el invasor más cercano que esté dentro del castillo, a 128 bloques o menos. Antes iba el invasor que
   tenga en su zona, y después los monstruos del juego (`intruderTarget`).
3. **Hasta dónde lo siguen (`Defender.anchorRadius`).** Mientras su objetivo es un invasor de dentro, el radio de su
   puesto no lo frena. Si el invasor sale del castillo, vuelve el radio y el soldado vuelve a su casilla.
4. **El registro dice dónde están los últimos.** Cuando quedan 8 invasores o menos, la línea de la batalla de cada 10 s
   lista su posición y si están dentro del castillo.

Lo de la puerta no cambia: los que siguen en su puesto de la puerta pelean a su radio, como antes.

## Pruebas

- **GameTest `repliegadosVanAPorLosDeDentro`.**
  - El montaje: un muro en x 8 con un invasor quieto fuera (x 6) y otro dentro, en la otra punta (x 21, z 9). Los 3
    soldados se repliegan al patio, junto al muro (x 12), con un radio de 3.
  - El más cercano es el de fuera; el de dentro les queda a unos 9. Lo derriban, vuelven a su casilla y no cruzan el
    muro. El de fuera sigue en pie.
  - Sin el arreglo falla: «el de dentro sigue en pie». Falla también si se quita solo la elección del objetivo
    (`castleTarget`).

- **En Stonehill**, con el mundo limpio: brecha con el atajo y repliegue al patio con el atajo. La moral los lleva
  después a la torre.
  - **Primera versión** (sin mirar el campo de andar de ahora): los de la torre bajan a por los de dentro y llegan hasta
    la puerta; de 35 invasores quedan 6. Pero los 6 y un aliado se quedan quietos en el borde oeste del patio, fuera de
    la caja. Dos soldados se quedan en la cornisa y la puerta no se repara.
  - **Con el arreglo:** de 36 invasores queda 1 en un minuto, atascado fuera del muro, en la ladera (el caso de abajo);
    la red de seguridad lo retira. En el descanso se reparan los 6 bloques y la puerta se cierra a los 14 s. Los 9
    cuerpo a cuerpo vuelven a la puerta, sin avisos de «Andar».

## Revisión de cierre de la Fase 5

Un workflow de 13 agentes (unos 860.000 tokens) revisó todo lo de 2026-12-11: esto, el cuerno, los objetos, a quién
atacan los invasores y la reconexión. Se confirmaron 6 fallos y se descartó 1. Los de esta pieza:

- **El hueco de la brecha contaba como fuera.** El interior se calculó con el muro en pie, así que el invasor que un golpe
  devolvía al hueco dejaba de estar dentro, y el replegado lo soltaba, se daba la vuelta y recibía sin responder.
  Ahora, quien ya persigue no suelta al que está en el hueco del muro (`Battle.inBreach`). Para elegir objetivo sigue
  contando solo el interior, así que no salen a por los de fuera.
- **Descartado:** que la persecución con el buscador del juego deje al aliado en un callejón de la torre. El objetivo se
  mueve por el campo, y en cuanto sale del castillo el aliado vuelve con `WalkTo`.

Los otros 5 están en [ordenes-y-cuerno.md](ordenes-y-cuerno.md), «Después», y en la reconexión (`DevReconnect`).

## Lo que queda

- **La caja del campo de andar no cubre todo el castillo de Stonehill.** El patio sigue al oeste de x -337, y la caja
  acaba ahí: es la de los puntos del mapa más 12 bloques. Un invasor o un aliado que se va allí queda fuera del campo.
  Se puede agrandar la caja (por ejemplo, a la zona del castillo), pero pesa en memoria y hay que medirlo.
- **El invasor atascado en la ladera**, fuera del muro, junto a donde suben las escaleras de mano (-276, 121, 200). Salió
  en las dos partidas de Stonehill de hoy. En la de Limbers (el 694) estuvo más de 3 minutos sin que la red de seguridad
  lo retirara. En la de prueba lo retiró a los 106 s. Se mira aparte.
- **Medir con el PC despejado.**
