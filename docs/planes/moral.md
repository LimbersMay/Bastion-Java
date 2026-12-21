# Fase 5, bloque A: la moral y el repliegue

*2026-12-09. Plan de Claude (Opus 5.5), sin parada para aprobarlo (AGENTS.md). Fase entera en [fase-5.md](fase-5.md).*

## Qué se quiere

Hoy, en Stonehill, los 8 soldados aliados aguantan en sus puestos de la puerta (6 bloques de radio) hasta el último,
aunque por la brecha entren 46 invasores. La regla de Limbers que se mantiene de Bedrock (PORTAR-DESDE-BEDROCK.md,
«Reglas de juego»): **moral, repliegue al patio y luego a la torre**. Un grupo de soldados aliados **superado** (tiene
delante más del doble de vida enemiga que la suya) y **castigado** (le queda menos del 60 % de la fuerza que llegó a
tener) corre a la capa siguiente del castillo: de la puerta al patio y del patio a la torre. Allí vuelve a defender.
Los invasores siguen tras ellos. En el descanso, los replegados vuelven andando a su puesto.

Lo hacen las unidades: corren ellas mismas, por su camino, sin teletransporte.

## Lo leído, y por qué cada decisión

- `../Bastion/scripts/systems/moraleLogic.ts` (57 líneas): `isBroken`, `threatAround`, `nextLayer` y las cifras
  `MORALE_DEFAULTS` (radio 12, superado con menos de 0,5 de la amenaza, castigado por debajo de 0,6). **Se portan tal
  cual**, con sus 6 pruebas (`tests/moraleLogic.test.ts`).
- `../Bastion/scripts/systems/morale.ts` (96): la cuenta por grupo. La mayor vida de cada grupo (`peak`, la suma de la
  vida máxima de sus miembros, para que cuenten los caídos), 30 s de calma tras replegarse (primero tiene que llegar),
  y al romperse el grupo empieza de cero (`peak = own`). **Se porta a `core`** (en Bedrock tocaba entidades; aquí
  recibe números) con pruebas nuevas de esas tres reglas.
- `../Bastion/scripts/systems/squadLogic.ts` (277): la moral va por grupos, y los grupos salen de `regroup` (hasta 8,
  se suma quien está a 12 del centro, se va quien se aleja a 28, se juntan los pequeños cercanos). **Se porta solo
  `regroup`**, con sus 5 pruebas. El reparto de objetivos y la reserva (`assignTargets`) son del bloque D, y solo si
  la medida dice que hacen falta.
- `../Bastion/scripts/game/siegeManager.ts`, `directSquads` (666-711): cada segundo, solo en la oleada; se agrupan los
  aliados cuerpo a cuerpo (ni tiradores ni jugadores); quien ya está en la última capa no se agrupa (resiste); quien
  regresa del agua o acude a un cuerno va a lo suyo. En el descanso, `restoreAllies` → `orders.recall`: los
  replegados vuelven a su sitio y se borra la cuenta de la moral.
- `../Bastion/scripts/systems/orders.ts`, `fallBack` y `tick`: el replegado corre a su capa «sin pararse a pelear»; en
  `tools/units/behavior.ts` (`retreatTargeting`) solo responde a un enemigo a 5 bloques. Si a los 45 s no ha llegado,
  se queda donde está y pelea. Del patio, al punto de reunión más cercano (10 bloques de margen).
- Java: `director/Battle.kt` (el director: a quién pega cada uno, la salida de la guardia), `unit/Defender.kt` y
  `unit/ai/GuardPostGoals.kt` (el puesto: pelea a 6 bloques y vuelve), `game/SiegeGame.kt` (aliados, refuerzos,
  reparación, campos de flujo hacia el patio `flowGoals`), `core/map/SpawnCells.kt` (casillas libres alrededor de un
  punto), `unit/Invader.kt` y `unit/ai/FlowFieldGoal.kt` (el invasor sin enemigo a la vista sigue el campo hasta el
  patio y allí se para).

## Diseño

### `core` (sin Minecraft, con JUnit)

- `core.squad.Squads.regroup(previous, units, options)`: el `regroup` de Bedrock. `SquadUnit(id, side, x, y, z,
  groupable)`, `Squad(slot, side, members)`, `SquadOptions(size 8, join 12, leave 28, slots 16)`.
- `core.morale.MoraleLogic`: `Layer` (FIELD, COURTYARD, KEEP), `threatAround`, `isBroken`, `nextLayer`, y
  `MoraleOptions(radius 12, breakRatio 0.5, woundedBelow 0.6, cooldownTicks 600)`.
- `core.morale.MoraleTracker.check(now, squads, enemies, hasCourtyard, hasKeep)`: el `Morale.check` de Bedrock con
  números. Cada miembro trae su vida, su vida máxima y su capa; devuelve los repliegues (`Rout(members, to)`), cada
  miembro a la capa siguiente a la suya.

### El juego

- **`game/DefenseLines.kt`** (lo de `directSquads` y `fallBack`), una por partida:
  - Cada segundo de oleada agrupa a los soldados aliados que pueden replegarse: cuerpo a cuerpo, vivos, sin salida
    de la guardia ni reparación en curso, sin estar corriendo ya, y que no estén en la última capa.
  - **La amenaza:** los invasores vivos a 12 bloques (en horizontal, como en Bedrock) de algún miembro. **Cambio
    respecto a Bedrock:** con la puerta cerrada solo cuentan los que ya están dentro (el campo de andar llega hasta
    ellos). Si no, los arqueros invasores hieren a los de la puerta y, con la horda al otro lado del muro, se
    replegarían al patio antes de la brecha.
  - Con cada repliegue: un aviso en el chat («3 aliados superados se repliegan al patio», el texto de Bedrock) y una
    línea en el registro con la vida, la mayor vida y la amenaza.
  - **La línea:** la capa más honda a la que se ha replegado alguien en esta oleada. Los refuerzos se suman a ella (a
    sus puestos si la línea sigue en la puerta; si no, al patio o a la torre). En Bedrock iban siempre a los puestos
    de la puerta, aunque allí ya solo hubiera invasores.
  - **En el descanso** (antes de elegir a los reparadores): cada replegado vuelve a su puesto de antes, andando, y la
    cuenta de la moral y la línea empiezan de cero.
- **Dónde se ponen:** en el patio, repartidos entre sus puntos del mapa; en la torre, junto a su punto. Cada uno en
  una casilla propia alrededor del punto (`SpawnCells`, 5x5, con suelo, seca y libre), para que no se empujen todos
  hacia el mismo bloque (`ReturnToPostGoal` los quiere a 1,5).
- **`FallBackGoal`** (prioridad 1 del aliado, como la salida): corre a su casilla. **Velocidad 1,3, la del jugador
  corriendo** (el sprint del juego: +30 %). En Bedrock andaban a su paso. Sin pararse: si tiene un invasor al alcance
  del brazo y a la vista, le da un tajo al pasar (un golpe por segundo, como `MeleeAttackGoal`), como el «enemigo a 5»
  de Bedrock. Al llegar (a 1,5) defiende ese sitio como su puesto. A los 45 s sin llegar, se queda donde está y pelea
  (Bedrock). Mientras corre, el director no le da enemigo y no sale con la guardia.
- **Los invasores van tras ellos:** hoy el campo de flujo lleva al patio, y el invasor sin enemigo a 16 bloques se
  queda allí. Cuando la línea cae a la torre, los campos (el de andar y los de asalto) se recalculan con la torre de
  meta, por tandas como en la brecha. En el descanso vuelven al patio. Sin esto, los aliados de la torre y los
  invasores del patio (a unos 25 bloques en Stonehill) no se encontrarían y la oleada acabaría en la red de seguridad.

## Pruebas

- JUnit: las 6 de `moraleLogic.test.ts`, las 5 de `regroup` de `squadLogic.test.ts`, y del `MoraleTracker`: la mayor
  vida cuenta a los caídos, 30 s sin volver a romperse, empieza de cero al romperse, cada miembro a la capa siguiente
  a la suya y nadie se repliega desde la última.
- GameTest (llano de la arena, 5 pasadas las que se mueven):
  - `moralRepliegaAlPatio`: 3 soldados aliados al 30 % de vida en su puesto y 6 invasores sin arma ni golpe (para que
    no los maten antes de ver nada). Se repliegan al patio, llegan corriendo y sin saltos (ningún paso de más de 1,5
    bloques en un tick).
  - `moralAguantaEntero`: lo mismo con la vida entera: nadie se repliega en 7 s.
  - `repliegadosVuelvenEnElDescanso`: tras replegarse se vence la oleada; en el descanso vuelven andando a su puesto
    y ya no constan como replegados.
  - `invasoresVanTrasLaTorre`: con los aliados ya en el patio y heridos, se repliegan a la torre y el campo de andar
    pasa a tener la torre de meta.

## Riesgos

- **Que se rompan demasiado pronto o demasiado tarde.** Las cifras son las de Bedrock, que Limbers jugó. Si en
  Stonehill no se rompen nunca (la vida por 2 cuenta igual en los dos bandos, así que las proporciones no cambian),
  se mira con el registro de cada comprobación.
- **Sin curación en el descanso** (ver [fase-5.md](fase-5.md)): en la oleada 2 los heridos de la 1 se rompen antes.
- **Que la torre no tenga camino a pie** desde el patio en Stonehill. Se mira en el servidor de desarrollo; si no lo
  tiene, el campo no llega y se apunta.
- **Coste:** agrupar a 8-20 aliados una vez por segundo es nada. Recalcular los campos hacia la torre cuesta lo que la
  brecha (por tandas, 4 ms por tick), como mucho una vez por oleada. Se mide con el PC despejado.

## Resultados (2026-12-09, en pausa a petición de Limbers)

- **Hecho y en verde:** `core.squad.Squads` y `core.morale` con sus JUnit; `game.DefenseLines`, `FallBackGoal`, el
  director sin enemigo para quien corre, los refuerzos que se suman a la línea y los campos que cambian a la torre. 5
  GameTest nuevas (las 4 del plan y `puertaDeMaderaSeAbre`): 55 en total, 5 de 5 pasadas seguidas.
- **Visto en Stonehill** (servidor de desarrollo, sin jugador, brecha forzada): la moral salta. Oleada 1: 7 aliados al
  patio a los 20 s de la brecha y 8 a la torre 30 s después. Oleada 2: 7 al patio y 6 a la torre.
- **Encontrado y arreglado al probarlo:**
  - **La torre tiene una puerta de madera cerrada** (losa en y 128 y puerta en 129-130, en x -318, z 193). Los aliados
    no sabían abrirla (5 de 6 se quedaban en z 194 hasta los 45 s) y el campo hacia la torre solo cubría 211 casillas:
    los invasores se quedaban parados en el patio hasta la red de seguridad. Ahora **las unidades abren ellas mismas
    las puertas de madera** (`SiegeUnit.openDoorAhead`, con el brazo y el sonido del juego; las de hierro no), la
    navegación del juego cuenta con abrirlas y el campo las trata como paso (`LevelCells`). Como en Bedrock (v0.1.21).
  - **En el descanso nadie reparaba el muro:** los replegados estaban a unos 35 bloques de la puerta y la ruta del
    juego se corta a 32 (su alcance de seguir), así que «sin camino». `RepairWallGoal.walksTo` dice ahora «no se sabe»
    más allá de ese alcance: vuelve andando a su puesto y lo comprueba al acercarse.
- **Retomado el 2026-12-09 por la tarde.**
  - **Con las puertas, en Stonehill** (una partida, brecha forzada): con el muro en pie el campo de andar sigue sin
    llegar fuera (0 de 4 puntos de salida; las puertas abiertas solo amplían el interior, de 1.552 a 2.424 casillas).
    Brecha; a los 21 s, 8 aliados al patio; 30 s después, 3 a la torre. El campo hacia la torre llega ya a los 4 puntos
    (7.012 casillas; antes, 211) y nadie se queda en la puerta de la sala. Oleada vencida a los 3 min 53 s de la brecha,
    sin la red de seguridad. En el descanso vuelven los 12, reparan 4 y la puerta se cierra a los 15 s.
  - **Otro estancamiento visto antes del arreglo:** con los replegados del patio peleando solo a 6 bloques, los
    arqueros y magos invasores que habían entrado tiraban desde unos 10 sin que nadie fuera a por ellos (más de 700
    flechas). Arreglado con la cifra de Bedrock: en el patio y en la torre pelean a 16 bloques de su casilla (la
    «Defensa» de `orders.ts`), y en el descanso vuelven a los 6 de su puesto (`DefenseLines.RALLY_RADIUS`).
- **Revisión** (Limbers, 2026-12-09: en esta cuenta se permiten workflows). La hizo un workflow de Claude y no Astra:
  5 revisores (moral, puertas, traducción de Bedrock, pruebas y reparación) y un verificador por hallazgo que intentaba
  refutarlo. De 14 hallazgos se confirmaron 5, todos arreglados:
  1. **`peak = own` sí cambiaba el juego.** Lo había quitado diciendo que en Bedrock no tenía efecto, y era un error mío:
     al romperse, la mayor vida pasa a ser la vida máxima de los que quedan, y los caídos dejan de contar. Repuesta,
     con su JUnit.
  2. **Un grupo nuevo heredaba la mayor vida de otro** si cogía su número (en Java quien corre sale de los grupos y el
     número queda libre): unos refuerzos enteros podían replegarse a la torre nada más llegar. `MoraleTracker` empieza
     de cero cuando el número no comparte a nadie con el de antes. Con su JUnit.
  3. **Los refuerzos sumados a la línea recibían todos el mismo puesto de la puerta** (el recuento de plazas miraba
     `post`, que en los replegados es la casilla del patio) y tras el descanso se amontonaban en él. Ahora cuenta el
     puesto al que vuelve cada uno (`homePost ?: post`).
  4. **El reparador lejano perdía la orden al acercarse:** el juego corta la búsqueda por lo andado (no en línea
     recta) y, mientras vuelve a su puesto, devuelve ese camino guardado. `walksTo` da «no se sabe» con un camino de
     otro destino o cortado por el alcance (`walkedDistance`), y entonces espera un rato antes de volver a mirar.
  5. **`moralAguantaEntero` no probaba lo que decía:** 3 enteros contra 6 no estaban superados. Ahora es 1 contra 6.
  - Descartados con su razón (falta de prueba, no fallo; o un caso que no se da en el proyecto): la amenaza con la
    puerta cerrada, refuerzos y vuelta del campo al patio sin GameTest propia, la invulnerabilidad de las pruebas, las
    partidas que no se paran si una prueba falla, la hoja de una puerta suelta que tapa el paso de lado, y la búsqueda
    de camino repetida del reparador (de todos modos se añadió la espera).
- **55 GameTest, 5 de 5 pasadas.** JUnit de `core` en verde.
- **Pendiente:** la medida con el PC despejado (seguían abiertos Chrome, Edge y Teams) y que Limbers lo juegue.
  `noCierraConAliadoFuera`, que falló una vez antes de los arreglos, ha pasado las 10 pasadas siguientes.

## Después: la torre por pisos (2026-12-10)

Jugando, Limbers vio que los replegados a la torre se amontonaban en la sala de abajo dando vueltas, sin subir. El
punto de la torre de este plan estaba en esa sala, un callejón sin salida. Arreglado en
[torre-por-pisos.md](torre-por-pisos.md).
