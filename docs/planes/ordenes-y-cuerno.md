# Fase 5, bloque B: el jugador manda (órdenes y cuerno)

*2026-12-09. Plan de Claude (Opus 5.5), sin parada para aprobarlo (AGENTS.md). Reparto de la fase en
[fase-5.md](fase-5.md).*

## Qué se quiere

El jugador da órdenes a los aliados con objetos en la mano, como en Bedrock (su Fase 3):

- **Pluma, «Orden: retirada»**: todos corren a su puesto sin pararse a pelear y, al llegar, lo defienden.
- **Vara de blaze, «Orden: al ataque»**: los aliados cuerpo a cuerpo salen a por el invasor más cercano, esté donde
  esté. Si no hay ninguno al que se pueda llegar andando, esperan junto a la puerta, por dentro.
- **Cuerno de cabra, «Cuerno de rescate»**: acude una escolta de 4 aliados que se queda con el jugador hasta el fin de
  la oleada. Se puede tocar una vez por minuto, y si se toca agachado, se despide a la escolta.
- **El cuerno automático**: si rodean a un jugador (3 invasores a 5 bloques), acuden hasta 6 aliados a ayudarle, y
  vuelven cuando queda libre o pasados 30 s.

«Defender» es lo normal: cada uno en su puesto. La retirada lleva a ese estado. La salida dura hasta que el jugador
manda retirada o hasta que acaba la oleada.

## Lo leído y por qué

| Archivo | Líneas | Para qué |
|---|---|---|
| `../Bastion/scripts/systems/orders.ts` | entero | Órdenes `defend`/`retreat`/`sortie`, cifras (`RETREAT_MAX_TICKS` 45 s, `POST_LEASH` 16), la escolta exenta, `deploy` de los refuerzos |
| `../Bastion/scripts/systems/rescue.ts` | entero | El cuerno: automático y en la mano, completar, despedir agachado, fin de la oleada |
| `../Bastion/scripts/systems/rescueLogic.ts` | entero | Cifras: radio 5, rodeado con 3, alcance 40, 6 aliados, 30 s, pausa 30 s, libre a 8; cuerno en la mano 4, sin alcance ni duración, pausa 60 s; `ENGAGED` 6, `ESCORT_LEASH` 10, `ESCORT_ARRIVED` 4 |
| `../Bastion/tests/rescueLogic.test.ts` | entero | Las pruebas que se portan a JUnit |
| `../Bastion/scripts/systems/stanceLogic.ts` | entero | La postura: ver «Lo que no se porta» |
| `../Bastion/scripts/game/siegeManager.ts` | 300-330, 583-650, 700-790 | `orderAllies` (pausa de 10 ticks, sonido de la incursión), `holdTheLine` (sin postura con la salida ni en la escolta), `rescueCandidates`, `checkSortieDone` |
| `../Bastion/scripts/systems/loadout.ts`, `constants.ts` 146-154, `strings.ts` 40-80 | — | Los objetos (pluma, vara de blaze, cuerno de cabra), sus nombres y textos |
| `../Bastion/tools/units/behavior.ts` | 300-340 | `sortieHunt`: a por el invasor más cercano hasta 256 bloques; sin ninguno, espera en el punto de salida; `ESCORT_ENGAGE` 6, `GUARD_RANGE` 10 |
| `src/main/.../director/Battle.kt` | entero | Dónde se elige el enemigo de cada aliado; la salida de la guardia (`GuardSortie`) |
| `src/main/.../game/SiegeGame.kt` | entero | Fases, refuerzos (`lines.join`), descanso (`lines.recall`, `startRepairs`) |
| `src/main/.../game/DefenseLines.kt`, `unit/ai/FallBackGoal.kt` | enteros | El «correr a un sitio sin pararse» del bloque A, que la retirada reutiliza |
| `src/main/.../unit/Defender.kt`, `unit/ai/GuardPostGoals.kt` | enteros | Los puestos: `GuardPostMeleeGoal` (pelea a `postRadius` del puesto) y `ReturnToPostGoal` |
| `core/.../flow/SpatialGrid.kt` | entero | Coste de buscar al invasor más cercano a 128 bloques (unas 1.000 casillas por consulta) |

## Decisiones (con la cifra de Bedrock o el porqué)

1. **La retirada lleva a cada uno a su puesto actual.** Si se replegó por la moral, ese puesto es su casilla del patio
   o de la torre. En Bedrock la orden deshacía el repliegue, pero allí los puestos estaban dentro del castillo. En
   Java los puestos son los de la puerta, de donde la moral los sacó, y la orden los devolvería a la horda. Corren
   (+30 %, como el repliegue) y no se paran a pelear, salvo un tajo al pasar. A los 45 s se quedan donde estén,
   como en Bedrock (`RETREAT_MAX_TICKS`).
2. **A la salida van los cuerpo a cuerpo** (soldados y guerreros). Los arqueros y los pirómanos se quedan en sus
   puestos altos. En Bedrock salían todos, pero en Java los tiradores no tienen nada para cazar andando y desde lo
   alto ya disparan a quien se acerca. **Se le cuenta a Limbers**, y cambiarlo es fácil.
3. **En la salida solo se va a por invasores a los que se puede llegar andando**: los que alcanza el campo de andar
   (el de los invasores hacia el patio, que no cruza el muro). Con el muro en pie, los aliados esperan dentro de la
   puerta (`sortiePoint`, o su puesto si el mapa no tiene), como en Bedrock cuando no había nadie. Tras la brecha, salen
   al valle. Hasta 128 bloques (Bedrock, 256; la caja de Stonehill no pasa de 128 desde la puerta).
4. **Se termina la salida al acabar la oleada**: los aliados vuelven andando a su puesto, con el aviso de Bedrock
   («No queda ningún invasor: los aliados vuelven al castillo»).
5. **Los refuerzos que llegan durante la salida salen también** (Bedrock, `deploy`).
6. **La escolta no obedece las órdenes generales** (Bedrock, decisión de Limbers del 2026-11-07), ni la moral la
   repliega, ni sale con la guardia. Al terminar, cada escolta vuelve a la orden vigente: a su puesto, a la línea de
   la moral o a la salida.
7. **Quién acude al cuerno**: aliados cuerpo a cuerpo vivos, que no estén peleando (ningún invasor a 6 bloques), ni
   corriendo, ni replegados, ni reparando, ni en el agua, ni ya en otra escolta. Los más cercanos. Bedrock prefería
   la reserva de su director de grupos, que en Java no existe (bloque D, si hace falta).
8. **El escolta va hacia su jugador hasta estar a 4 bloques, y desde ahí vigila**: pelea con el invasor más cercano
   al jugador a 10 bloques. Si el jugador se aleja más de 10, vuelve a seguirle, corriendo. Estas son las cifras de
   Bedrock.
9. **Los objetos llevan una marca propia** (datos del objeto): una pluma cualquiera no da órdenes. Se entregan al
   empezar la partida a los jugadores del nivel, sin vaciarles el inventario, y solo los que no tienen ya.
   `/bastion partida objetos` los vuelve a dar. El cuerno es el de cabra del juego, que ya suena solo al tocarlo.
10. **Una orden cada 10 ticks como mucho** (Bedrock, `ORDER_COOLDOWN_TICKS`), con el sonido del cuerno de la
    incursión del juego.

## Lo que no se porta

- **La postura (`stanceLogic`).** En Bedrock no se aplica con la salida («ahí decide el jugador») ni a la escolta. Con
  la orden de defender, sus dos reglas («no salir del castillo» y «aguantar en su sitio») ya las cumplen los puestos
  de Java: cada aliado pelea a 6 bloques de su puesto y vuelve a él. No queda ningún caso en el que haga falta.
- **Los marcadores invisibles** de Bedrock. En Java el aliado va a una posición sin necesitar una entidad.

## Clases

**`core` (sin Minecraft, con JUnit):**

- `core.orders.Rescue`: `RescueOptions`, `RESCUE_DEFAULTS`, `HORN_ESCORT`, `foesAround`, `isSurrounded`,
  `pickRescuers`, `rescueOver`, `EscortMode` y `escortStep`, con las cifras de `rescueLogic.ts`.
- `core.orders.Escorts`: las escoltas de cada jugador (quién va con quién, si vino por el cuerno automático o por el
  de la mano, cuánto le queda de pausa a cada jugador, cuánto lleva el rescate automático). Devuelve qué hacer:
  `call` (cuerno en la mano: llamada, completar, despedir, pausa, nadie libre, completa) y `tick` (rescates
  automáticos que empiezan y terminan, caídos). Las identidades de los jugadores son `UUID`.
- `core.orders.Order`: `DEFEND` y `SORTIE`.

**Pegamento (`src/main`):**

- `game.AllyOrders`: la orden vigente, `retreat()`, `sortie()`, `deploy(refuerzo)`, `endWave()`. Reparte las casillas
  de espera de la salida junto a `sortiePoint` (`SpawnCells`, como el patio).
- `game.HornEscorts`: aplica `Escorts` al mundo: marca y desmarca a los escoltas (`Defender.escort`), avisa por el
  chat, toca el cuerno automático y, al despedirlos, los devuelve a la orden vigente.
- `game.OrderItems`: crea los tres objetos con su nombre, su descripción y su marca, los entrega, y registra
  `UseItemCallback`. Solo actúa en el servidor y en el nivel de una partida.
- `Defender`: `hunting` (sale a la caza), `huntSpot` (dónde espera en la salida), `escort` (el jugador al que
  escolta), `escortMode`. Los objetivos de los puestos miran su «ancla»: el jugador si escolta, nada si caza (pelea
  donde sea) y su puesto si no.
- `unit.ai.EscortGoal`: sigue al jugador con el margen de `escortStep`.
- `Battle`: el enemigo del escolta (el invasor más cercano a su jugador, a 10 bloques) y el del que caza (el más
  cercano al que llega el campo de andar, a 128 bloques).
- `SiegeGame`: crea `AllyOrders` y `HornEscorts`. Una vez por segundo en la oleada, `HornEscorts.tick`. Al empezar el
  descanso, por este orden: despedir las escoltas, terminar la salida, `lines.recall()` y `startRepairs()`. Los
  refuerzos, con `orders.deploy`.
- `BastionCommands`: `/bastion partida orden retirada|ataque`, para probar desde la consola, y `/bastion partida
  objetos`.

## Pruebas

**JUnit** (`core`): las 11 de `rescueLogic.test.ts` y las de `Escorts`: llamar, completar sin pasarse de 4, despedir
agachado, la pausa de 60 s, nadie libre sin gastar el cuerno, el rescate automático que termina al quedar libre y a
los 30 s, y que un caído deja de contar.

**GameTest** (estructura `arena`, 5 pasadas en las de movimiento):

1. `retiradaVuelvenCorriendo`: 3 soldados cazando a 12 bloques de su puesto, con la orden de retirada, vuelven a su
   puesto sin saltos, y en el camino no pelean.
2. `salidaVaAPorElInvasor`: un invasor quieto a 14 bloques de los puestos, al alcance del campo de andar. Sin orden,
   nadie sale. Con la salida, los soldados llegan hasta él.
3. `salidaEsperaTrasElMuro`: el invasor tras un muro sin paso. Con la salida, los soldados esperan en el punto de
   salida y no van a por él.
4. `cuernoLlamaEscolta`: un jugador simulado a 15 bloques. Al tocar el cuerno llegan 4 a su lado, un quinto se queda
   en su puesto y otro toque no llama a nadie (pausa). Agachado, los despide y vuelven a su puesto.
5. `cuernoAutomaticoRodeado`: 3 invasores junto a un jugador simulado. Acuden aliados, y cuando caen los invasores,
   vuelven.
6. `escoltaNoObedeceOrdenes`: con escolta, la orden de salida no la mueve.

**En Stonehill:** objetos en la mano: la salida con el muro en pie (esperan dentro de la puerta), la brecha y la
salida (salen al valle), la retirada y el cuerno.

## Riesgos

- **Rendimiento.** Hasta 12 cazadores buscando enemigo a 128 bloques cada medio segundo: unas 1.000 casillas de rejilla
  por consulta, poco. Lo que más puede pesar es el buscador de caminos del juego: `MeleeAttackGoal` pide ruta cada
  4-11 ticks y la corta a 32 bloques. Se mide con el banco (`/bastion medir`) antes y después.
- **Muchos esperando en el mismo punto** se empujan: cada uno lleva su casilla (`SpawnCells`).
- **Jugador simulado en las GameTests:** `makeMockServerPlayerInLevel` está en el nivel. Se usa ya en otra prueba.

## Resultados

*2026-12-09.*

**Hecho como en el plan.** Un cambio: el jugador simulado del juego en las GameTests (`makeMockServerPlayerInLevel`)
siempre dice estar en creativo, y el cuerno, como en Bedrock, no ayuda a quien está en creativo. Las pruebas encienden
`HornEscorts.helpsCreative`, que solo existe para ellas.

**Pruebas.** JUnit de `core.orders`: 19, en verde. GameTest: 62 (7 nuevas: `retiradaVuelvenCorriendo`,
`salidaVaAPorElInvasor`, `salidaEsperaTrasElMuro`, `cuernoLlamaEscolta`, `cuernoAutomaticoRodeado`,
`cuernoNoCuentaLosDeFuera` y `escoltaNoObedeceOrdenes`). En dos tandas de 5 pasadas, cada tanda tuvo una pasada con
un fallo, y los dos fallos fueron en pruebas que este cambio no toca:

- `muroSeRepara` (bloque C de la Fase 4): un soldado, ya en su casilla, «no ve o no alcanza» un bloque de arriba del
  hueco y lo da por imposible para todo el descanso (`RepairWallGoal.walkTo`). Quedan 4 de 8 sin poner.
- `puertaDeMaderaSeAbre` (bloque A): el invasor mata al aliado junto a la puerta y se queda en x 13,3 sin seguir el
  campo. Las pasadas buenas tardan entre 117 y 223 ticks.

Las dos se apuntan para investigarlas aparte (AGENTS.md: lo que sale por el camino se apunta y se cuenta).

**En Stonehill** (servidor de desarrollo, órdenes por consola):

- La orden de ataque, con el muro en pie: los 8 cuerpo a cuerpo esperan en el punto de salida, dentro de la puerta,
  cada uno en su casilla.
- Tras la brecha, los 8 pelean en la puerta con los que entran, y a los 20 s la moral los repliega al patio. Los
  refuerzos que llegan durante la orden salen a cazar.
- La retirada: 5 aliados a sus puestos. La oleada se vence. La red de seguridad retira a un invasor en la cueva ya
  conocida (-276, 120, 201).
- En el descanso, los replegados vuelven, 3 soldados reparan y la puerta queda cerrada.
- El cuerno no se ha probado en Stonehill, porque hace falta un jugador: queda para cuando Limbers juegue.

**Medida:** pendiente. Estaban abiertos Chrome, Edge y Teams, y la regla pide el PC despejado.

**Revisión** (workflow de la cuenta de Luz García: 3 revisores y un verificador por hallazgo, 14 agentes). Los 10
hallazgos se confirmaron, y eran 6 fallos distintos. Todos arreglados:

1. Quien volvía de la salida de la guardia y pasaba a cazar o a escoltar seguía contando como «de vuelta»: el director
   le dejaba sin enemigo hasta 20 s, y la guardia no podía volver a salir. Ahora se da por vuelto (`Battle.tickSortie`).
2. `DefenseLines.join` pisaba el puesto de antes guardado. Pasaba con un escolta que volvía tras una retirada que no
   llegó, y en el descanso iba a un sitio cualquiera. Ahora no lo pisa, como `fallBack`.
3. Las casillas de espera de la salida no se soltaban. Al repetir la orden, o con refuerzos y bajas, se agotaban y
   todos iban al mismo bloque. Ahora libres son las que no tiene ningún otro que siga cazando. La prueba repite la
   orden.
4. Si el jugador moría y reaparecía en menos de un segundo, el escolta seguía al jugador muerto. Ahora pasa al nuevo,
   por su identificador.
5. El cuerno automático y el enemigo del escolta contaban a los invasores del otro lado del muro cerrado. Ahora se
   usa el mismo criterio que la moral (`Battle.inside`). Lo comprueba la prueba nueva `cuernoNoCuentaLosDeFuera`.
6. Con un objeto de órdenes en cada mano, una pulsación podía dar dos órdenes. Ahora la izquierda no cuenta si la
   derecha ya lleva uno.

Astra no ha revisado esta vez.

## Después: lo que vio Limbers al jugarlo (2026-12-11)

Limbers: «Nunca hay aliados disponibles y durante el descanso ya ni se puede usar, aunque solo queden 2 enemigos, nunca
viene nadie por mí y los enemigos ni me atacan». Y que los objetos estén siempre a mano al empezar.

- **Los objetos no le llegaron.** Solo se daban a quien estaba dentro del mapa al empezar la partida, y él la empezó
  desde fuera. Ahora:
  - al empezar, se dan a todos los jugadores del mundo;
  - al morir con una partida en marcha se quitan antes de que caigan al suelo (`OrderItems.strip`);
  - al reaparecer o al entrar en el servidor se dan otra vez (`SiegeGames`).
- **El cuerno no traía a nadie.** Acudían solo los cuerpo a cuerpo sin un invasor a 6 bloques y sin replegar: la regla
  de Bedrock (`ENGAGED`, solo los del campo). En Stonehill los de la puerta siempre están peleando, y los demás acaban
  replegados. **Decisión de Limbers:** al cuerno de la mano acuden los 4 cuerpo a cuerpo más cercanos aunque estén
  peleando o replegados (`HornEscorts.hornCandidates`). Solo se quedan los que reparan, los que corren a replegarse y
  los que están en el agua. Al despedirlos vuelven a la línea de la moral. El cuerno automático sigue con la regla de
  Bedrock. Prueba nueva: `cuernoSacaDeLaPelea`.
- **Los invasores no le atacaban.** El jugador solo contaba si no tenían ningún aliado a 16 bloques. En Bedrock, aliados y
  jugadores van en los mismos filtros de `nearest_attackable_target` (`invader_soldier.json`), y se ataca al más cercano.
  Ahora es igual (`BattleDirector.meleeTarget`). No tiene GameTest: el jugador simulado de las pruebas siempre dice
  estar en creativo, y a ese no se le ataca.
- **En el descanso el cuerno no sirve**, a propósito: la escolta dura hasta el fin de la oleada, y en el descanso no
  quedan invasores. Así se le explicó.

**Revisión de cierre de la Fase 5** (workflow de 13 agentes; ver también replegados-defienden-el-castillo.md). Fallos
confirmados y arreglados de esta parte:

1. **Un jugador tapado le ganaba a un aliado a la vista.** El invasor elegía al jugador más cercano aunque estuviera
   tras el muro, y dejaba la pelea que tenía delante. Ahora el que se ve va antes, y entre dos iguales, el más cercano.
2. **El tótem de la inmortalidad.** Los objetos se quitan en `ALLOW_DEATH`, que llega antes del tótem. Si el tótem lo
   salvaba, se quedaba sin ellos. Ahora se apunta a quién se le quitaron y, si al final del tick sigue vivo, se le
   devuelven. También se le dan al reaparecer en otra dimensión.
3. **El cuerno desde fuera del mapa o en creativo** sacaba a 4 de su pelea, y el repaso del segundo siguiente los
   soltaba. Ahora el cuerno de la mano pide lo mismo que el automático: estar en el mapa y en supervivencia o aventura.
4. **La reconexión de desarrollo** (`client/DevReconnect.kt`) tenía dos fallos.
   - Con dos clientes con el mismo nombre se echaban uno a otro sin fin. Ahora se rinde si lo echan 5 veces seguidas
     nada más entrar.
   - Al salir a mano no olvidaba el servidor, y una conexión fallida a otro te devolvía a localhost. Ahora lo olvida al
     volver al menú o a la lista de servidores.
