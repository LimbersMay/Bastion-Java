# Puerta reforzada de Stonehill (2026-12-08)

Plan de Claude (Opus 5.5), sin parada para aprobarlo (AGENTS.md). Lo pidió Limbers el 2026-12-08, tras ver el mago:

- **La puerta reforzada:** de las tres salidas para que los soldados no abran la puerta a los 30 s, sin que ningún
  mago llegue a dispararle (ROADMAP, «Fase 4, bloque A»), eligió la puerta reforzada, con la cifra de Bedrock: 15 s
  por bloque.
- **Que la puerta parezca del castillo:** «un muro así en la entrada no encaja para nada con el castillo, no parece
  que forme parte de él».

## Lo que se leyó

- **El mundo limpio de Stonehill** (`run/mundos-limpios/stonehill`), bloque a bloque, con un lector de regiones en
  Python sin dependencias (fuera del repo, en el scratchpad de la sesión). El arco de la puerta este tiene 3 de fondo:
  - La cara exterior está en x -284 y la interior en x -286, de ladrillo de piedra.
  - En medio, en x -285, va la puerta de madera del propio castillo, de tablones y escalones de abeto. Una hoja está
    cerrada (z 201..205, de y 125 a 134) y hay un poste de roble oscuro en z 206. La otra hoja está abierta hacia el
    pasaje (z 211, de x -288 a -286).
  - El hueco del arco va de z 202 a z 211 y de y 125 a y 133-134, con el remate de losas. En x -285 sube una casilla
    más (y 135, z 207..209), como la ranura de un rastrillo.
  - Hay palancas, botones y barrotes de hierro dentro del arco: el adorno del mecanismo de la puerta.
- **El muro actual** (`stonehill.json`): una caja de x -284 a -282, de y 125 a 130 y de z 201 a 212, de roble oscuro.
  - Dos de sus tres capas, x -283 y x -282, quedan **fuera del arco, delante de la fachada**: sobresale 2 bloques y es
    más ancho que el hueco (z 201 a 212, sin jambas que lo enmarquen).
  - Solo mide 6 de alto, mientras que el arco llega a 9-10: por encima queda un hueco de 3-4 bloques.
  - Viene de Bedrock (`scripts/maps/stonehill-castle.ts`, la misma caja). En Java se mantuvo fuera del arco por el poste
    de x -285: en Bedrock, las explosiones lo volaban y la brecha se abría con 7 bloques rotos.
- **Bedrock**, `scripts/systems/digLogic.ts`: `GATE_WALL_HITS = 15`, golpes de un segundo, de ahí los 15 s por bloque.
- **El juego** (26.3):
  - `Digging.ticksToBreak` usa la fórmula del jugador: dureza × 30 / velocidad de la herramienta.
  - El soldado invasor lleva hacha de hierro, de velocidad 6, y el bloque tiene que estar en
    `minecraft:mineable/axe` para que cuente.
  - `BlockBehaviour.Properties`: `strength`, `sound` y `noLootTable`, y `setId` para registrar.
  - El formato de los recursos es el de `spruce_planks`: `blockstates`, `models/block`, `items`.
- **El código:**
  - `GateWalls`, porque un bloque es muro si está en la caja y es del material del tramo.
  - `WallLogic.findOpening`, porque la brecha se busca a ras de suelo o con un escalón, por todo el grosor.
  - `LevelCells`, porque el coste de picar se pasa a pasos.
  - Las GameTest usan sus propios muros de roble oscuro y no dependen de Stonehill. `MapFormatTest` comprueba el
    volumen de la caja.

## Decisiones

1. **Un bloque propio, `bastion:reinforced_gate`: tablones de abeto con herrajes de hierro**, la madera de la puerta
   del castillo.
   - **Por qué un bloque propio y no una regla de «15 s en la puerta»:** con dureza 60, el juego tarda lo mismo para
     todos. Un jugador con hacha de hierro también tarda 15 s, y las rutas lo cuentan solas. Es lo realista: la puerta
     es más dura de verdad, sin un tiempo especial para los invasores.
   - **Las cifras:**
     - Dureza 60: 60 × 30 / 6 = 300 ticks con hacha de hierro, 15 s, la cifra de Bedrock.
     - Resistencia a explosiones 5, la de la puerta de hierro del juego. Nuestras explosiones no rompen bloques, así
       que solo cuenta con TNT.
     - Sonido de madera.
     - Sin botín: es escenario, y los soldados la pican sin soltar objetos.
     - No arde, porque no se registra como inflamable.
   - **La textura** la hace un generador en `tools/modelos/puerta_reforzada.py`, como el arte del mago. Lleva tablas
     verticales con los tonos de la madera de abeto del castillo, una banda de hierro con clavos y juntas oscuras.
     Repetida bloque a bloque, se ve como un portón con flejes.
2. **El muro va dentro del arco**: caja de x -286 a -284, de y 125 a 135 y de z 201 a 212, solo sobre aire, como
   siempre.
   - Llena el hueco entero hasta el remate y queda a ras de la fachada, enmarcado por las jambas. La cara exterior es
     la de x -284.
   - **El poste y la hoja del castillo se quedan** (no son aire), y la hoja abierta del pasaje también. No se toca
     ningún bloque del castillo.
   - **El riesgo de Bedrock no existe aquí:** el proyectil del mago solo se lleva bloques del muro y las explosiones no
     rompen nada, así que el poste no salta.
   - La hoja de abeto del castillo (z 201..205, en x -285) es madera normal dentro de la caja de la puerta, y los
     soldados la pican rápido. Aun así, en esas columnas hay que abrir las dos capas reforzadas, por delante y por
     detrás.
   - El muro se levanta de nuevo en cada partida.
3. **Lo que cambia al jugar:**
   - Un soldado tarda 15 s por bloque. Para un hueco de 2 de alto por 3 de grosor necesita 6 bloques, unos 90 s solo,
     o menos si hay varios en la misma columna. Así los magos llegan y su proyectil importa.
   - **Riesgo a mirar:** el campo de asalto cuenta el tiempo de picar como coste. La puerta pasa de unos 6 pasos por
     bloque a 60, así que los soldados que llevan escalera pueden preferir otra parte de la muralla. Es lo realista,
     pero hay que verlo en Stonehill.

## Pruebas

- **GameTest `puertaReforzadaTarda`:**
  - El bloque, con el hacha de hierro del soldado, tarda 300 ticks.
  - Un soldado invasor pica una puerta reforzada de 1 de grosor y 2 de alto y llega al otro lado.
  - No pasa antes de 2 × 300 ticks desde que empieza a picar.
- `MapFormatTest`: el volumen de la caja nueva (3 × 11 × 12).
- `./gradlew build` y `tools/gametest-5.sh 5`.
- Medida de Stonehill con `/bastion medir 240`, antes y después: el coste mayor en las rutas puede pesar.

## Qué se hizo

- **Lo del plan:** el bloque `bastion:reinforced_gate` (`world/BastionBlocks.kt`), su textura
  (`tools/modelos/puerta_reforzada.py`, tablas de abeto largas con un fleje de hierro y un clavo por tabla) y el muro
  de Stonehill dentro del arco.
- **Primera medida:** brecha a los 2 min 17 s de la oleada, pero **solo por los magos**. Se vieron dos cosas, la
  segunda confirmada por Astra:
  - **Picar no funcionaba con bloques duros.** Al llegar a la puerta, el soldado pedía al buscador la ruta corta del
    paso que pide el campo. Con 60 pasos por bloque, el buscador probaba antes todos los rodeos más baratos y agotaba
    sus 800 nodos. El soldado planeaba entonces su ruta entera, de 1.850 nodos, y a los 5 s volvía al campo, así que
    empezaba su bloque de cero cada 5-6 s y nunca acababa ninguno. Además, los que se amontonaban detrás lo empujaban
    fuera del alcance del bloque, y también empezaba de cero. Con tablones de 0,5 s, desde el bloque A, no se notaba.
  - **Todos picaban el mismo bloque** (Limbers: «sí me molesta»): el campo los manda a todos por la columna más
    barata.
- **Arreglos:**
  - `core.route.FieldSteps.follow`: los pasos especiales que pide el campo se reconstruyen con `Moves`, con las mismas
    reglas y costes que el campo, en vez de buscarlos. Las rutas pasan a 1-4 nodos.
  - `FieldSteps.alongside` y `Invader.digClaim`: quien encuentra su bloque cogido por otro abre otra columna a su lado,
    y la termina aunque el campo, desde ella, le mande andar (`committed`), salvo que ya haya brecha.
  - `leftDig`: si lo apartan a mitad de un bloque, al volver sigue donde lo dejó (el mismo bloque en la misma casilla).
- **La hoja de madera del castillo** (x -285) era el punto débil: con los soldados picando bien, la brecha llegaba al
  minuto, por la columna con 2 bloques reforzados y 2 de abeto. **Limbers eligió la opción A** (2026-12-08): el tramo
  del mapa la sustituye por la puerta reforzada al levantarse (`Wall.replace`, solo en la capa de en medio y solo
  madera; la hoja abierta del pasaje no se toca). El muro pasa de 232 a 301 bloques.
- **Resultado en Stonehill** (2026-12-08, servidor de desarrollo, Stonehill repuesto, oleada 1):
  - Brecha a **1 min 49 s** de la oleada (antes de la puerta reforzada, a los 30 s).
  - Muro al 44 %; los 5 magos, unas 20 sueltas cada uno.
  - 41 bloques distintos picados; 14 veces abre un soldado otra columna.
- **Medida, pendiente:** el PC de Windows estaba cargado (Chrome y Notion, más de un núcleo cada uno; la máquina entre
  el 35 y el 100 % de CPU con el servidor al 2-5 %), y salieron ticks de 100-500 ms en combate. Un perfil con Java
  Flight Recorder (200 s de partida) dio el hilo del servidor ocupado 6,4 s en total, unos 1,6 ms por tick, sin nada
  nuestro que destaque, y pausas de memoria de 23 ms como mucho. La única medida limpia, antes de los arreglos, dio
  media 1,79 ms y p95 4,27, sin ticks lentos en combate. Repetirla con el PC despejado.
- **Revisiones de Astra:**
  - **Primera** (4 seguros y 2 dudosos):
    - Lo de picar, confirmado y arreglado (arriba).
    - La explicación de la columna blanda, adoptada.
    - Mejor prueba, hecha: dureza 60, el tiempo de cada bloque y la puerta de 2 de grosor.
    - El muro se rellena distinto entre partidas sobre el mismo mundo: con la opción A ya no importa.
    - El tiro oblicuo del mago contra el poste, sin comprobar: el poste ya es muro.
  - **Segunda** (5):
    - `leftDig` pasaba los golpes a un bloque distinto puesto en la misma casilla: arreglado.
    - Descartados por ahora:
      - Las capas del muro viejo en un mundo jugado con la versión anterior: se repone el mundo.
      - Una columna lateral inaccesible o sin salida: solo con paredes raras junto al muro, que en Stonehill no hay.
      - La prueba del reparto podría contar una reserva como golpe: la mutación demostró que falla sin el reparto.
- **Pruebas:**
  - GameTest nuevas: `puertaReforzadaTarda`, `picarNoPierdeLosGolpes` y `puertaReforzadaSeReparte`.
  - `muroSeLevanta`, con la sustitución.
  - Cada una falla si se quita su arreglo, salvo los reinicios de Stonehill, que el arena pequeña no reproduce.
  - JUnit: `FieldStepsTest` (6) y la de `replace` en `MapFormatTest`.
  - 46 GameTest, 5 de 5 pasadas.
