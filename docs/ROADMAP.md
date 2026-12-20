# Roadmap de Bastion (Java)

**Empieza aquí en cada sesión.** Dice dónde nos quedamos, qué sigue y en qué fase va la migración. Al terminar una
sesión, actualiza «Dónde nos quedamos».

## Dónde nos quedamos

*Última actualización: 2026-12-20. **Fase 7 cerrada** (rama `feature/fase-7-guerra`, sin push), a falta de que
Limbers la juegue. **Bloque D, Ice Castle** ([planes/ice-castle.md](planes/ice-castle.md)): dos puertas que caen y se
reparan cada una por su cuenta, cuatro lugares (la aldea, los dos patios y el gran salón), invasores por el oeste y
por el este, y la nieve fina y las alfombras con su altura real en los campos, que ya no atascan a nadie en el camino
nevado. **Revisión de cierre** de toda la fase ([planes/revision-fase-7.md](planes/revision-fase-7.md)): Astra encontró
15 puntos, 14 ciertos; se arreglan 13 (el más serio, un invasor atascado con el campo lleno podía colgar la oleada), uno
lo para el validador y uno se descarta. **Medido** después, con el PC despejado: Ice Castle 600 s a 20 ticks/s con
2,28 / 6,01 / 42 ms (media, p95 y peor), dos oleadas vencidas y ningún atascado retirado; Stonehill 240 s, 1,27 / 2,76 /
38 ms. **Una partida entera** de Ice Castle con el reloj acelerado, sin jugadores: tres oleadas, y en la tercera (136
invasores contra 24 aliados) derrota por quedarse sin tropas, como decidió Limbers; nadie atascado. **Para jugar:** `tools/mundo.sh reponer ice-castle && tools/mundo.sh usar ice-castle` y `/bastion partida
empezar ice-castle` (y lo mismo con `stonehill` para el bloque B). Limbers decidió dejar
sin reparar la puerta de un patio caído, y dejar para más adelante que reparar desde dentro no llegue a la capa de fuera
del muro. **Siguiente:** que Limbers juegue las Fases 6 y 7; la Fase 8 (unidades nuevas), cuando él lo diga. El push, los
PR y la fusión, cuando él lo pida.
Antes, 2026-12-20: **Fase 7, bloque C (lugares) hecho** ([planes/lugares.md](planes/lugares.md)), con las tres
decisiones de Limbers: un mapa puede tener varios lugares que defender, con retirada andando de uno a otro.
Antes, 2026-12-15: **Fase 7, bloques A y B hechos** (rama `feature/fase-7-guerra`, sobre
`feature/fase-6-agua`, sin push). Plan de la fase en [planes/fase-7.md](planes/fase-7.md). **A, el techo**
([planes/techo.md](planes/techo.md)): 2.000 unidades en el llano y unas 1.000 en Stonehill van a 20 ticks/s con el p95
por debajo de 30 ms; tope de 400 por bando. **B, tope, reservas, presupuesto y ritmo**
([planes/tope-y-ritmo.md](planes/tope-y-ritmo.md)), con las cuatro decisiones de Limbers: las oleadas salen en etapas
(escaramuza, choque, respiro de 20-30 s y empuje), con un presupuesto que se ajusta un 20 % como mucho, nunca más de
400 por bando en el campo, y se pierde también sin tropas. El bloque E (nivel de detalle) no hace falta por ahora.
Falta que Limbers juegue la Fase 6 y el bloque B (`tools/mundo.sh reponer stonehill && tools/mundo.sh usar stonehill`,
y `/bastion partida empezar stonehill`). El `.mcworld` de Ice Castle ya está en `../Bastion/assets/worlds/`.
Antes, 2026-12-15: **Fase 6 (agua), los tres bloques hechos** (rama `feature/fase-6-agua`, sobre
`feature/fase-5-moral`, sin push): los invasores con barco ponen el barco del juego en el agua, reman y desembarcan
ellos mismos (bloque A, [planes/barcos.md](planes/barcos.md)); arqueros y magos cruzan de pasajeros (bloque B,
[planes/pasajeros.md](planes/pasajeros.md)); y Old Fallen Castle está jugable, con un ataque por el lago que
desembarca al pie de la roca y la sube con escaleras (bloque C, [planes/old-fallen-castle.md](planes/old-fallen-castle.md)).
Revisión de cierre hecha (7 fallos confirmados y arreglados, detalle en el plan de Old Fallen Castle).
**Medido** el 2026-12-15 con el PC despejado (abajo). **Siguiente sesión: la Fase 7** (guerra progresiva y gran
escala, más abajo), por decisión de Limbers. Queda pendiente que lo juegue (`tools/mundo.sh reponer old-fallen-castle &&
tools/mundo.sh usar old-fallen-castle`, y `/bastion partida empezar old-fallen-castle`) y la medida con el PC despejado
(Fases 5 y 6 sin medir). El push, el PR y la fusión, cuando Limbers lo pida.
Antes, 2026-12-11: **La Fase 5 está cerrada** (rama `feature/fase-5-moral`, sobre `feature/arte-soldados`, sin push):
Limbers la jugó y se arregló lo que vio, con la revisión de cierre.
Antes, 2026-12-08: **La Fase 3 y el arreglo del arquero en el arroyo están en `main`** (PR #3 y #4
fusionados). Sin PR aún, una rama sobre otra: `docs/reparto-fable-workflows` → `feature/fase-4-muro-magos` (**bloque
A**: muro, brecha y magos) → `feature/fase-4-escaleras-flujo` (**bloque B**: campo de asalto, escaleras y campo por
zonas) → `feature/identidad-mago` (**el mago con modelo propio**, los escombros y el daño en área) →
`feature/puerta-reforzada` (**la puerta reforzada**) → `feature/arte-soldados` (**el arte propio de todas las
tropas** y el **bloque C**: reparar el muro). Se fusionan cuando Limbers lo pida. Estas sesiones se trabajaron
desde **Windows** (ver «Desarrollar en Windows», abajo).*

- **Fase 7, bloque D: Ice Castle y varios frentes (2026-12-20). Hecho, falta que Limbers lo juegue.**
  - **El mapa:** dos puertas (oeste y este) con su tropa de brecha de 12 cada una, la aldea fuera del muro, un patio tras
    cada puerta y el gran salón de base; invasores alternando oeste y este; oleadas de 50, 92 y 136 (las de Stonehill
    por frente). `comprobar`: 124 de 124 puntos bien.
  - **Varias puertas:** cada una se vigila, avisa con su nombre, trae su tropa y tiene su equipo de reparación (los
    soldados a 32 bloques o menos). Los magos y arqueros de una puerta cerrada siguen con su muro aunque otra esté
    abierta, y también si el hueco de la suya queda en alto y no se cruza a pie.
  - **El suelo real:** la nieve fina y las alfombras ya no cuentan como bloque entero, el campo no ofrece subidas de más
    de 1,25 y las unidades andan hasta la altura real del suelo (saltan de una losa a la nieve).
  - **Los campos, por páginas:** solo ocupan las páginas que se pisan; tope de la caja, 8 millones de casillas.
  - **Pruebas:** `SurfaceTest`, el mapa en `RealMapsTest` y 4 GameTest nuevas (87 en total), 5 pasadas de 5.
  - **Medido** (2026-12-20, mod 0.0.1, MC 26.3, servidor de desarrollo sin jugadores, **con Notion gastando un 11 % de
    la CPU**): Ice Castle 600 s, **20,00 ticks/s, 2,44 ms de media, p95 6,23 ms, peor 47 ms**, con hasta 85 invasores y
    las oleadas 1 y 2 vencidas. Stonehill 240 s: 1,52 / 3,22 / 57 y 1,25 / 2,36 / 39, igual que en el bloque C.
  - **Revisión de cierre de la fase** ([planes/revision-fase-7.md](planes/revision-fase-7.md)): 13 arreglos. Medido
    después con el **PC despejado** (Chrome y Notion cerrados; Teams, Edge, uTorrent Web y Spotify abiertos, en reposo):
    Ice Castle 600 s, **20,00 ticks/s, 2,28 / 6,01 / 42 ms**; Stonehill 240 s, **20,00 ticks/s, 1,27 / 2,76 / 38 ms**.
  - **Partida entera** de Ice Castle (`tick sprint`, sin jugadores): tres oleadas; en la tercera, derrota sin tropas.

- **Fase 7, bloque C: lugares (2026-12-20). Hecho; se ve en Ice Castle (bloque D).**
  - **Formato:** `places` en el mapa añade lugares a la base principal, cada uno con su guarnición, sus puestos, su punto
    de reunión y su último reducto. Los mapas de siempre no se tocan.
  - **Decisiones de Limbers:** las órdenes van al lugar donde está el jugador (fuera de todos, a todo el mapa); un lugar
    «aún tiene tropas» por fuerza, como la moral; y un lugar caído no se recupera hasta el descanso.
  - **Reglas:** los superados se van andando al lugar más cercano que resista, o a la base; un lugar sin soldados cae y
    los invasores siguen al siguiente; los refuerzos van al que más los necesita; cada lugar tiene su zona de intrusos.
  - **Pruebas:** `PlacesTest` y 6 GameTest nuevas (83 en total), 5 pasadas de 5.
  - **Medido** en Stonehill (2026-12-20, mod 0.0.1, MC 26.3, servidor de desarrollo sin jugadores, **con Notion gastando
    un 10 % de la CPU**): **20,00 ticks/s, 1,32 ms de media, p95 2,93 ms, peor 58 ms**; la versión anterior, en las mismas
    condiciones, 1,24 / 2,64 / 43. Con varios lugares, sin medir hasta el bloque D.

- **Fase 7, bloques A y B: el techo y el ritmo de las oleadas (2026-12-15). Hechos, falta que Limbers juegue el B.**
  - **El techo** ([planes/techo.md](planes/techo.md)): la escena C admite hasta 1.000 por bando (más ancha, con una
    puerta por cada 40 bloques) y `/bastion partida empezar <mapa> <veces>` multiplica las oleadas para medir.
  - **Medido** (2026-12-15, mod 0.0.1, MC 26.3, servidor de desarrollo con Lithium en el PC de Windows, sin jugadores,
    PC despejado: cerrados Chrome, uTorrent Web, Bing Wallpaper y Spotify): llano con 1.000 por bando, **20 ticks/s,
    15,6 ms de media, p95 27,9 ms**; Stonehill ×12 en la tercera oleada (unas 980 unidades), **20 ticks/s, 18,7 ms, p95
    24,6 ms**. Los picos de más de 50 ms, el guardado del mundo. Qué pesa (JFR): las tareas de las criaturas del juego
    26 %, buscar rutas 19 %, chocar con bloques 16 %, empujarse 16 %; nuestro director, 4 %.
  - **Tope, presupuesto y ritmo** ([planes/tope-y-ritmo.md](planes/tope-y-ritmo.md)): coste en la ficha, presupuesto con
    la mezcla del mapa y ajuste de ±20 %, oleadas por etapas, tope de 400 por bando con la reserva por tandas, y derrota
    sin tropas. GameTests `topeEnElCampo`, `oleadaPorEtapas` y `derrotaSinTropas`; 77 GameTests, 5 pasadas de 5.
  - **Medido** igual: Stonehill normal, **1,23 ms de media, p95 2,20 ms** (antes, 1,14 y 2,58); Stonehill ×12, nunca más
    de 400 invasores en pie y **7,25 ms, p95 11,36 ms**.

- **Fase 6, bloques B y C: pasajeros y Old Fallen Castle (2026-12-15). Hechos, falta que Limbers lo juegue.**
  - Sin balsa propia de más plazas: arqueros y magos con `boat` esperan en la orilla y cruzan de pasajeros en el barco
    de un soldado, con su propio campo («de pasajeros»: andar y barco, sin picar ni escaleras). GameTest
    `arquerosCruzanDePasajeros` (3,5 s).
  - Old Fallen Castle, con los datos de Bedrock y lo nuevo: de cada oleada, 6, 12 y 18 soldados con barco y escaleras
    salen de la orilla este del lago, desembarcan al pie de la roca y la suben hasta la explanada de la puerta, donde
    pican el muro con los del puente.
  - Al probarlo salieron seis cosas, arregladas (detalle en el plan): el lago a medio convertir (agua corriente encima
    del agua, que hunde los barcos; se asienta con las reglas del juego al empezar, `world/WaterSettling.kt`), las
    esquinas del camino, los barcos desviados, todos al mismo sitio de la playa, el barco vacío que tapaba la orilla
    (el que rema lo recoge al bajar, como un jugador) y los que ya han bajado cerrando el paso.
  - En la partida: los 4 barcos de la oleada 1 cruzan en unos 8 s y desembarcan en 4 s; los 6 de la oleada 2, en 10 s.
  - **Medido** (2026-12-15, mod 0.0.1, MC 26.3, servidor de desarrollo sin jugadores, PC despejado: sin Chrome, Edge,
    Teams ni Notion; `/bastion medir 240` nada más empezar la partida). Mide las Fases 5 y 6 juntas:
    - **Stonehill:** **20,00 ticks/s, 1,14 ms por tick de media, p95 2,58 ms, peor 41 ms** (oleadas 1 y 2; al final, 11
      invasores y 12 defensores). El 2026-12-08, con Chrome y Notion abiertos, daba 1,6-3,1 de media y peores de
      490-830 ms.
    - **Old Fallen Castle:** **20,00 ticks/s, 1,21 ms de media, p95 2,88 ms, peor 67,5 ms** (oleada 1 entera y el
      principio de la 2, con 46 invasores y 12 barcos cruzando; el peor tick, al desembarcar el segundo barco de la
      oleada 2, con 8 chunks cargados en ese tick). Los campos: el de barcos, 8.228 casillas en 22 ms repartidos en 5
      ticks; montar la partida, 143 ms una vez.

- **Fase 6, bloque A: barcos (2026-12-15). Hecho, falta que Limbers lo vea.** Plan y resultado en
  [planes/barcos.md](planes/barcos.md); la fase, en [planes/fase-6.md](planes/fase-6.md).
  - El agua entra en el campo de flujo para quien lleva barco (`UnitCount.boat`): embarcar, remar y desembarcar son
    pasos con coste (`Moves`), y hay un campo más, «de barcos». Cada uno elige entre el agua y el rodeo por coste.
  - El invasor saca el barco de roble del juego, lo pone en el agua y sube, o sube al de un compañero que espera (van
    de dos en dos). El remero lo lleva con los mandos del barco del juego desde el servidor, sin Mixin. Desembarcan
    solo en orillas a la altura del agua: en una más alta el juego deja al pasajero encima del barco, y saltar desde
    ahí acababa en el agua. Van sentados (postura nueva `misc.sit`).
  - GameTests `soldadosCruzanElLagoEnBarco` (6 al otro lado de un lago de 14 bloques en 3,5 s, en 3 barcos) y
    `conBarcoCruzanSinBarcoRodean`. 73 GameTests, 5 pasadas en verde. Sin medir.
  - Para verlo: `./gradlew runClientPruebas`, entrar en un mundo plano y
    `/test run bastion-gametest:bastion_game_test_soldados_cruzan_el_lago_en_barco`.
  - **Old Fallen Castle convertido** con Chunker (`tools/mundo.sh convertir`). En la orilla este del lago (x ≈ 88,
    z -432..-376) hay playas bajas para embarcar; al pie este de la roca del castillo (x 10..22, z -476..-446), otras para
    desembarcar, pero de ahí al castillo hay unos 40 bloques de pared.

- **Cierre de la Fase 5 (2026-12-11).** Revisión de cierre con un workflow de 13 agentes (unos 860.000 tokens) sobre
  todo lo de hoy: 6 fallos confirmados y arreglados, 1 descartado (detalle en los dos planes de abajo). También: la
  reconexión del cliente de desarrollo (`client/DevReconnect.kt`): tras cada cambio se reinicia solo el servidor y el
  cliente vuelve a entrar solo (regla nueva en AGENTS.md). 71 GameTests, 5 pasadas en verde. Sin medir: el PC no
  estaba despejado.

- **El cuerno, los objetos y a quién atacan los invasores (2026-12-11), al jugarlo Limbers.** Los objetos de las
  órdenes se dan a todos al empezar, no se pierden al morir y vuelven al reaparecer. Al cuerno de la mano acuden los 4
  cuerpo a cuerpo más cercanos aunque estén peleando o replegados (decisión de Limbers). Los invasores van a por el
  más cercano, sea aliado o jugador, como en Bedrock. Detalle en [planes/ordenes-y-cuerno.md](planes/ordenes-y-cuerno.md),
  «Después».

- **Los replegados defienden todo el castillo (2026-12-11).** «¿Por qué hay soldados que no pelean aún cuando los
  enemigos ya invadieron el castillo?» Los replegados solo peleaban a 16 bloques de su casilla, como en Bedrock.
  Limbers eligió que vayan a por cualquier invasor de dentro del castillo al que lleguen andando. Lo de dentro es el
  campo de andar con la puerta cerrada, y además tiene que llegar el de ahora. Con 8 invasores o menos, el registro dice
  dónde está cada uno. Plan y pruebas en
  [planes/replegados-defienden-el-castillo.md](planes/replegados-defienden-el-castillo.md). Comprobado en Stonehill: de
  36 invasores queda 1 en un minuto, y la puerta se repara en el descanso. Quedan dos cosas apuntadas: la caja del campo
  no cubre el oeste del patio de Stonehill, y un invasor se atasca en la ladera junto a las escaleras de mano.

- **La torre por pisos (2026-12-10), lo primero que vio Limbers al jugar la Fase 5.** «Cuando se repliegan en la torre
  se meten todos aquí a dar vueltas, ninguno sube.» El punto de la torre estaba en la sala de abajo, un callejón sin
  salida, y el buscador de caminos del juego se rendía dentro. Ahora la torre del mapa son sus pisos (en Stonehill, el
  2 y el 3, a los que se sube por la escalera de fuera), los replegados se reparten entre ellos sin nadie pegado, los
  invasores suben al último y, si el camino del juego no llega, los aliados dan unos pasos por el campo de andar
  (`WalkTo`). Plan y pruebas en [planes/torre-por-pisos.md](planes/torre-por-pisos.md). Comprobado en Stonehill con
  el atajo nuevo `/bastion partida repliegue torre`: suben los 8, pelean en la escalera y vuelven en el descanso
  (pasando por el patio). Dos revisiones con workflow: 3 fallos reales, arreglados. Falta medirlo con el PC despejado
  y que Limbers lo juegue. El piso 4 no se usa: se sube por una escala de mano, y el buscador del juego no las usa.

- **Fase 5, bloques C y D, y lo que quedaba (2026-12-10). Hecho, falta que Limbers lo juegue.**
  - **C, los monstruos del juego en el castillo** ([planes/intrusos.md](planes/intrusos.md)). Probado antes en
    Stonehill de noche: entraban creepers y los aliados los miraban. Ahora el monstruo que entra en la zona del castillo,
    o que hiere a un jugador, es un intruso. El aliado va a por él (a 16 bloques de su puesto) cuando no tiene invasor
    al que atacar; los tiradores le disparan.
  - **D, la «bolita»** ([planes/bolita.md](planes/bolita.md)). Medida con la prueba de campo de Bedrock
    (`/bastion escena campo`): 30 contra 50, cuatro peleas. 5,6 a 6,4 vecinos y 9 a 14 % con 5 o más enemigos encima,
    lo mismo que Bedrock conseguía con la reserva de 1,5. **No se porta nada.**
  - **Los aliados vivos se curan del todo al empezar el descanso**, como en Bedrock (`restoreAllies`). Los caídos no se
    reponen: lo hacen los refuerzos.
  - **Las dos pruebas frágiles, arregladas** (las investigó un workflow). `muroSeRepara` era un fallo del juego: con dos
    reparadores, el que iba por delante ponía el bloque de dentro tapando el de fuera que el otro aún no había puesto, y
    ese quedaba emparedado. Ahora se respeta «de fuera hacia dentro» también entre soldados (`WallRepair.behind`).
    `puertaDeMaderaSeAbre` era de la prueba: el aliado y el invasor iban en la misma batalla y se mataban en la puerta.
  - Revisado con un workflow (8 agentes): 3 fallos reales, arreglados. El más serio: un monstruo pegado al muro por
    fuera contaba como intruso, y el soldado de la puerta se quedaba aplastado contra el muro. Ahora solo va a por los
    intrusos a los que llega andando.
  - 67 GameTest (5 nuevas). 5 de 5 pasadas en verde, sin las dos frágiles.
  - **Pendiente:** la medida de rendimiento con el PC despejado (de los bloques A a C; hoy había Chrome, Edge y Teams
    abiertos). **Para Limbers:** jugar la Fase 5 entera; el cuerno solo se ha probado en GameTest.
  - **Siguiente:** lo que Limbers vea al jugarla. Después, la Fase 6 (agua) u otra cosa, cuando él lo decida.

- **Fase 5, bloque B: el jugador manda (2026-12-09). Hecho, falta que Limbers lo juegue.** Plan, decisiones y
  resultados en [planes/ordenes-y-cuerno.md](planes/ordenes-y-cuerno.md).
  - Tres objetos con marca propia, que se dan al empezar la partida (y con `/bastion partida objetos`): la **pluma**
    (retirada: todos corren a su puesto sin pararse), la **vara de blaze** (al ataque: los cuerpo a cuerpo salen a por
    el invasor más cercano al que se llegue andando; con el muro en pie esperan dentro de la puerta) y el **cuerno de
    cabra** (escolta de 4 hasta el fin de la oleada, una vez por minuto; agachado, se despide). Si rodean a un jugador
    (3 invasores a 5 bloques), acuden 6 solos.
  - La postura (`stanceLogic`) no se porta: lo cubren los puestos.
  - **En Stonehill:** con el muro en pie, los 8 de la salida esperan en el punto de salida; tras la brecha pelean en la
    puerta y la moral los repliega al patio; la retirada y el descanso, bien. El cuerno, solo en GameTest (hace falta un
    jugador).
  - 62 GameTest (7 nuevas). Revisado con un workflow (14 agentes): 6 fallos reales, arreglados. En cada tanda de 5
    pasadas falló una vez una prueba de los bloques anteriores que este cambio no toca: `muroSeRepara` y
    `puertaDeMaderaSeAbre`. **Arregladas el 2026-12-10** (arriba).
  - **Pendiente:** la medida con el PC despejado. **Para Limbers:** la salida es solo de los cuerpo a cuerpo (en
    Bedrock salían también los tiradores), y la retirada lleva al puesto actual (el replegado, al patio o la torre).

- **Fase 5, bloque A: la moral y el repliegue (2026-12-09). Hecho, falta que Limbers lo juegue.** Reparto de la fase
  en [planes/fase-5.md](planes/fase-5.md) (A moral, B órdenes y cuerno, C intrusos, D la bolita, solo si la medida lo
  pide). Plan, resultados y revisión en [planes/moral.md](planes/moral.md).
  - Los soldados aliados superados (más del doble de vida enemiga cerca) y castigados (menos del 60 % de su mejor
    momento) se repliegan al patio y luego a la torre, corriendo ellos mismos (+30 %, el sprint del juego). Allí pelean a
    16 bloques (la «Defensa» de Bedrock). Los refuerzos se suman a la línea, los invasores van tras ellos (los campos
    pasan a la torre) y en el descanso vuelven a su puesto. Un aviso en el chat con cada repliegue.
  - **Las unidades abren ellas mismas las puertas de madera** (la torre de Stonehill tiene una); las de hierro no.
  - **En Stonehill:** patio a los 21 s de la brecha, torre 30 s después, oleada vencida sin la red de seguridad,
    reparación y puerta cerrada a los 15 s del descanso.
  - Revisado con un workflow de varios agentes (Limbers: en la cuenta de Luz García se permiten): 5 fallos reales,
    arreglados. 55 GameTest, 5 de 5.
  - **Pendiente:** la medida con el PC despejado. **A mirar jugando:** si se repliegan demasiado pronto o tarde, y el
    aviso del chat. La cura en el descanso, hecha el 2026-12-10 (arriba).

- **Proceso según el tamaño del cambio (Limbers, 2026-12-08):** los cambios pequeños (arte, cifras, datos), con build
  y commit; los grandes (IA, rutas), con plan, pruebas y medida, y Astra una sola vez al final del bloque. Ver
  [AGENTS.md](../AGENTS.md), «Modelos y reparto».

- **Plan para las próximas sesiones (Limbers, 2026-12-08)**, en este orden:
  1. **El arte de las unidades**, 2 por sesión, como el mago (modelo y animaciones propios con GeckoLib, generados por
     `tools/modelos/*.py` y revisados en Blockbench). **Hecho (2026-12-08):** las seis tropas y el mago tienen arte
     propio. A mirar: los FPS con muchos en pantalla (la oleada 2 trae 46 invasores).
  2. **Bloque C de la Fase 4. Hecho (2026-12-08):** los aliados reparan el muro en el descanso y la puerta vuelve a
     cerrarse (abajo). **Limbers la jugó entera el 2026-12-08: «está todo bien». La Fase 4 está cerrada.**
  3. **Siguiente sesión: empezar la Fase 5** (combate orgánico, abajo), decisión de Limbers del 2026-12-08. Antes,
     plan escrito en `docs/planes/` como siempre en los cambios grandes.
  - **Invasores atascados (2026-12-08): red de seguridad, no arreglo de cada trampa.** En las partidas de Stonehill, 1 o
    2 soldados se quedaban en la cueva del risco de la subida (-275.5, 121, 202), por una escalera de otro invasor a la
    que faltaban los tramos de arriba, y otro encima de la hoja de la puerta del castillo: replaneaban el mismo paso sin
    fin y la oleada no acababa. **Decisión de Limbers:** la red de seguridad de la oleada (`WaveStall`, la del agua)
    retira también a los atascados en tierra: con todas las tandas fuera, si los que quedan llevan 60 s sin acercarse por
    su campo ni picar, poner escaleras o golpear, y en 45 s no ha pasado nada en la batalla (ni daño, ni bajas, ni muro
    roto), se retiran sin botín ni baja y se registra. GameTest `oleadaConAtascadoTermina`. Además, el invasor que lleva
    15 s sin acercarse por el campo pide releer la zona, planea su ruta y deja en el registro qué hacía («Sin acercarse
    por el campo…»), para ver cada trampa nueva. Desde el mundo limpio la cueva no atrapa: el soldado puesto allí sube
    a la puerta y la pica.
  - **Atajos de pruebas (2026-12-08, Limbers: «llevamos horas»):** `/bastion partida brecha` (abre un paso en la
    puerta), `/bastion partida descanso` (da la oleada por vencida), `/bastion partida invasor <unidad> <x y z>` y,
    desde el 2026-12-10, `/bastion partida repliegue patio|torre`.
    Probar la brecha y la reparación en Stonehill pasa de 8-10 min a 70 s con el servidor arrancando. **Forma de
    trabajar:** cada fallo, a una GameTest pequeña o a estos atajos; la partida entera y las 5 pasadas, una vez al final.
  - **Sin fecha:** la medida de la puerta reforzada y del bloque C con el PC despejado. El equilibrio de la oleada 2 y guardar la
    partida, tras la Fase 4. Lo que Limbers vea al jugar los bloques A y B. Los arqueros y pirómanos del patio que no
    ven la pelea de fuera (Fase 5, o mover sus puestos si él lo pide). La medida del arreglo del arroyo en el PC de
    Arch.

- **Bloque C: los aliados reparan el muro en el descanso (2026-12-08).** Plan, pruebas y revisión en
  [planes/reparar-muro.md](planes/reparar-muro.md). Al vencer una oleada, hasta 4 soldados aliados (los más cercanos al
  hueco) cogen 64 bloques de la puerta reforzada cada uno y la reparan ellos mismos, como un jugador: desde dentro y
  sin meterse en el hueco, con el bloque a 4,5 de los ojos y a la vista, pegado a un vecino sólido y uno cada 4 ticks
  (cifras del juego); de abajo arriba y de fuera hacia dentro, cada uno el suyo. Llevan martillo y un haz de tablones.
  Lo que no alcanzan desde el suelo lo dejan. Al empezar la oleada vuelven a su puesto aunque quede hueco. **La
  puerta vuelve a «cerrada»** cuando ya no hay paso (`GateRepaired`): los magos vuelven al muro, el pirómano a su
  alcance de patrulla y el campo de andar se recalcula; un hueco nuevo vuelve a ser brecha (la tropa de brecha sigue
  siendo una por partida). **No se cierra con un aliado fuera ni en el hueco:** el bloque que la cerraría se deja para
  cuando haya entrado. 3 GameTest nuevas (`muroSeRepara`, `noCierraConAliadoFuera`, `reparadoresVuelvenAlPuesto`), 49
  en total, 5 pasadas seguidas en verde.
  - **En Stonehill** (servidor de desarrollo, tras la brecha de la oleada 1 y 20 s de descanso): 4 soldados ponen unos
    40 bloques y la puerta queda cerrada a los 2 s; los que faltan son los altos (y 128-135, los muerden los magos) y los
    de fuera tapados por los de dentro, que desde el suelo del pasaje no se alcanzan ni se ven. Para llegar ahí hubo que
    arreglar: la casilla elegida con la altura de ojos de la unidad (1,53, no la del jugador), la vista a la cara del
    vecino donde se pega (no un rayo al centro), los últimos pasos derechos hasta la casilla, las casillas sin camino
    (encima de la hoja de la puerta) descartadas para todos, y sin reparar el soldado con el puesto en el huerto vallado.
  - **Arreglado de paso, una brecha falsa:** un mordisco del mago en el borde del arco (z 211) abría un túnel que daba
    contra la hoja abierta de la puerta del castillo; contaba como brecha con el 95 % del muro, el campo no llegaba
    fuera y la oleada se quedaba parada. `WallLogic.findOpening` exige ahora salida libre por las dos caras, y
    encuentra también el paso que tuerce dentro del muro (de la revisión de Astra, que se arregló entera salvo tres
    puntos descartados con su porqué en el plan).
  - **Sin medir:** el banco con el PC despejado (el bloque toca IA). Pendiente, como la puerta reforzada.

- **Los soldados con modelo propio (2026-12-08).** `tools/modelos/soldado.py` genera los dos con el mismo esqueleto y
  las mismas animaciones (reposo, andar, trepar, el tajo, sujetar la escalera, el haz a la espalda) y una textura por
  variante, que sustituye a la skin de Bedrock: **el invasor**, saqueador con casco de nasal, malla, pieles, sobreveste
  rojo roto con una garra negra y hacha (5 variantes, con o sin barba); **el aliado**, capacete de ala ancha, sobreveste
  azul con la cruz dorada, espada y escudo (4 variantes). El arma, el escudo y las escaleras van en el modelo, no como
  objetos en la mano. En el juego, `SiegeUnit` es un `GeoEntity` con tres controladores (`base`, `gear`, `action`); el
  tajo sale del golpe del juego (`swing`: pelear, picar y poner escalera), y el haz de escaleras, de un dato que el
  servidor manda al cliente (`Invader.carriesLadders`). El mago conserva los suyos. Build y 46 GameTests en verde.
  **A mirar jugando:** cómo se ven en la oleada 2 (46 invasores) y los FPS; si el tajo al picar o al poner la escalera
  se ve bien.
- **El resto de las tropas con modelo propio (2026-12-08):** `arquero.py` (los dos arqueros: el saqueador con capucha,
  capa, paño en la cara y arco recurvo; el del reino con gambesón azul, gorro con pluma y arco largo; los dos con
  carcaj, y tensan el arco con la pose del juego mientras lo usan), `guerrero.py` (placas, yelmo cerrado con cimera,
  hacha grande y tajo a dos manos) y `piromano.py` (túnica roja, mandil y guantes chamuscados, capucha de cuero y vara
  con brasero; al cargar le crece una llama en la mano que brilla en la oscuridad, y al soltar la empuja). Las armas
  van en guardia, inclinadas hacia arriba. **Todas las tropas tienen ya arte propio:** fuera el dibujador con el
  modelo de jugador (`SiegeUnitRenderer`) y las skins de Bedrock; `UnitRenderer` dibuja las seis, y la cabeza de todas
  (también la del mago) sigue la mirada. El arquero invasor pasa de 1 a 4 variantes. Build y 46 GameTests en verde.
  **A mirar jugando:** que la cabeza gire hacia donde mira (no al revés) y la pose de tensar el arco.

- **Puerta reforzada (2026-12-08).** Plan, revisiones de Astra y resultados en
  [planes/puerta-reforzada.md](planes/puerta-reforzada.md). Limbers eligió la puerta reforzada para que los soldados no
  abran la puerta antes de que lleguen los magos, y que **la puerta pareciera del castillo**.
  - **Bloque propio** `bastion:reinforced_gate`: tablones de abeto con flejes de hierro, dureza 60. Tarda 15 s con
    hacha de hierro, la cifra de Bedrock, igual para el soldado que para un jugador.
  - **Dentro del arco**, de cara a cara y hasta el remate. Antes sobresalía de la fachada y dejaba un hueco encima.
  - La madera de la puerta del castillo en medio del arco también se cambia por la reforzada (`Wall.replace`; opción A
    de Limbers).
  - **De paso, arreglado el picar** (venía del bloque A y no se notaba con tablones de 0,5 s):
    - Los soldados empezaban su bloque de cero cada pocos segundos.
    - Ahora el paso que pide el campo se reconstruye en vez de buscarse (`core.route.FieldSteps`).
    - Si los apartan, siguen donde lo dejaron.
    - Si su bloque ya lo pica otro, abren su propia columna (Limbers: que no se amontonen).
  - **En Stonehill:** brecha a 1 min 49 s de la oleada (antes, a los 30 s); los magos dejan el muro al 44 %. 46
    GameTest, 5 de 5 pasadas. **La medida, pendiente**, con el PC despejado (ver el plan).

- **Identidad propia del mago invasor (2026-12-08).** Plan, medidas y revisión de Astra en
  [planes/identidad-mago.md](planes/identidad-mago.md). Limbers (2026-12-08): el desarrollo se sentía monótono porque
  todas las unidades eran «jugadores con otra skin» con objetos del juego. Decidió probar con **una sola unidad
  completamente propia** antes de seguir, con el arte hecho por Claude.
  - **Modelo y animaciones propios con GeckoLib**: túnica con runas que brillan, capucha con los ojos brillando en la
    sombra, barba, bastón con un cristal que flota y gira. Reposo, andar, cargar (alza el bastón durante los 20 ticks
    de carga) y soltar (lo bate hacia delante). El proyectil es un orbe con esquirlas que giran y estela morada.
  - **Escombros**: los bloques que muerde el proyectil salen volando hacia fuera del cráter y se deshacen al caer
    (`world/Debris.kt`), sin colocarse ni soltar objetos.
  - **El arte sale de generadores** (`tools/modelos/*.py`, Python sin dependencias), revisados en **Blockbench con su
    MCP** (`blockbench-mcp-plugin`, en `http://localhost:3000/bb-mcp`; en Claude Code, `claude mcp add blockbench
    --transport http http://localhost:3000/bb-mcp`). Ojo en Windows: la configuración local se guarda por ruta del
    proyecto y VS Code la pide con `c:` en minúscula.
  - **A mirar jugando:** si el mago convence (para hacer igual las otras 6 unidades, que además quitaría las skins de
    terceros) y los FPS con muchos magos en pantalla.
  - **Visto por Limbers (2026-12-08):** «muchísimo mejor» que la skin con el proyectil del Ghast. Pidió el daño en área
    repartido, abajo.

- **Daño en área repartido, en los dos bandos (2026-12-08).** Plan, revisiones de Astra y medida en
  [planes/dano-en-area.md](planes/dano-en-area.md). Limbers: el daño de la explosión se reparte entre los que
  alcanza (la cifra del juego dividida entre las víctimas), y la bola del pirómano aliado también explota (sin romper
  bloques ni prender fuego). Regla nueva en [AGENTS.md](../AGENTS.md).
  - `core/unit/AreaDamage.kt` (la fórmula del juego y el reparto) y `unit/BoltBlast.kt` (la explosión de los
    lanzadores: hiere solo al otro bando, cuenta las víctimas como el juego, no rompe nada y la aliada no empuja
    objetos). Un anillo de polvo marca el área (morado el mago, naranja el pirómano), en un solo mensaje al cliente
    (`unit/BlastRing.kt`).
  - **A mirar jugando:** si el anillo gusta (se quita fácil; Limbers no lo pidió), y si el pirómano se ha vuelto
    demasiado fuerte (el blanco solo se lleva hasta 15 si la explosión le pilla cerca de los pies; el golpe directo y
    la explosión no se suman, el juego se queda con el mayor).

- **Fase 4, bloque B: campo de asalto, escaleras y campo por zonas (2026-12-07).** Plan en
  [planes/escaleras-y-flujo.md](planes/escaleras-y-flujo.md) y revisión de Astra en
  [planes/escaleras-y-flujo-revision.md](planes/escaleras-y-flujo-revision.md).
  - **Campo de asalto** (`core.flow.FlowGraph`): como el campo de flujo, pero cuenta picar (donde la partida deja) y
    trepar como costes, con los mismos movimientos que las rutas individuales (`core.route.Moves`, sacado de
    `RoutePlanner`). Con la puerta cerrada llega hasta el valle: los soldados lo siguen andando y solo planean una
    ruta corta para cruzar cada obstáculo (mediana de 3 casillas exploradas; antes, 1.300-2.400 por soldado).
  - **Por zonas:** al romperse o ponerse un bloque se vuelve a explorar solo lo de alrededor y se resuelve otra vez
    sin leer el mundo. Avisan quien pica, quien pone un tramo de escalera y el mordisco del proyectil; si alguien se
    atasca 3 s, se relee su zona (por si un jugador construyó).
  - **Escaleras** (decisión de Limbers): 1 de cada 5 soldados sale con 16 tramos (en el mapa, por grupo de la
    oleada). Los que llevan siguen su propio campo, que cuenta con escaleras de hasta 8 tramos; los demás trepan por
    las que quedan puestas. **En Stonehill las usaron para atajar la cuesta** (dos escaleras de 3 y 5 tramos en la
    subida), no para saltar la muralla.
  - **Arqueros y magos** suben hasta delante de la puerta por un **campo de acercamiento**, sin pedir rutas al
    buscador del juego.
  - **El soldado solo pelea cuerpo a cuerpo con quien ve.** Si su enemigo queda tras un muro, sigue el campo (que le
    lleva a picarlo) en vez de quedarse empujando la pared; y el director le da antes al que ve.
  - **Ceder el paso:** en una puerta de un bloque de ancho ya no se quedan dos empujándose sin entrar.
  - **Medido** (2026-12-07, mod 0.0.1, MC 26.3, PC de Windows, servidor en pacífico y sin jugadores, Stonehill recién
    repuesto, `/bastion medir 240`, el PC en reposo): **20,00 ticks/s, 1,46 ms de media, p95 2,78 ms; en combate,
    ningún tick de más de 50 ms** (con el bloque A había uno de 66 ms al salir la oleada). La media baila entre
    medidas (1,30 a 1,63 ms en cuatro, según si los chunks estaban ya en la caché del sistema: el montaje va de 105 a
    664 ms). Los campos de asalto: 5.586 y 5.763 casillas, unos 50 ms cada uno repartidos en 20-28 ticks de la cuenta
    atrás. Antes del campo de acercamiento había un tick de 65-87 ms a los 12 s de salir la oleada, en dos medidas.
  - **Revisión de Astra:** 12 hallazgos, 11 arreglados y 1 cubierto de otra forma. Detalle en el plan.
  - 4 GameTest nuevas (`soldadosSiguenElCampoHastaLaPuerta`, `escaleristaAbreOtroFrente`,
    `soldadoNoSeQuedaAnteElMuro`, `tiradoresSeAcercanALaPuertaPorElCampo`), 40 en total, 5 pasadas seguidas en
    verde; JUnit de `FlowGraph` (13, una con 60 rondas de cambios al azar), de las escaleras del mapa y de la altura
    exacta del buscador.
  - **A mirar jugando:** cada soldado pica por su columna hasta que una se abre (puede dejar la puerta hecha un
    colador); y si los que llevan escaleras deberían llevar más o menos.

- **Fase 4, bloque A: muro de la puerta, brecha y magos (2026-12-06).** Plan y revisión en
  [planes/muro-y-magos.md](planes/muro-y-magos.md).
  - **El muro:** la partida lo levanta al empezar, solo sobre aire (`GateWalls`; en Stonehill, 195 bloques de roble
    oscuro en el arco de la puerta). Con él puesto el campo de flujo no llega de fuera al patio. La barra de jefe
    dice cuánto queda en pie. `wallLogic` de Bedrock, portado a `core.wall.WallLogic` con sus 20 pruebas.
  - **El mago invasor** (`InvaderMage`, cifras de Bedrock): con la puerta cerrada se acerca y dispara al muro
    cuando lo tiene a 16 bloques y sin terreno en medio, cada 2-3 s; todos apuntan al mismo punto, que salta cada
    3 s. Con la puerta abierta avanza con la oleada y dispara a los defensores cada 3-5 s. Carga 20 ticks, como el
    pirómano. No pica, no pone escaleras y no pelea cuerpo a cuerpo.
  - **Su proyectil** (`ArcaneBolt`, se ve como una carga de viento): recto a 1,6 bloques por tick, quita 6 al que
    toca, se lleva el bloque tocado y sus 6 vecinos (solo los del muro) y explota con potencia 1: hiere a los aliados
    y jugadores cercanos, pero **no rompe nada más ni prende fuego**. A los invasores no les hace daño; el empuje de
    la explosión sí les llega, como a cualquiera (lo que hace el juego).
  - **La brecha:** un hueco de 2 de alto por todo el grosor, a ras de suelo o con un escalón (antes solo a ras). Se
    mira cada segundo y en cuanto un proyectil rompe muro.
  - **La tropa de brecha** (12 soldados en Stonehill) sale del valle al abrirse la puerta, por los puntos de
    aparición, en tandas como las de la oleada; ya no aparece dentro (decisión de Limbers). `breachSpawns` se
    quita del formato de los mapas.
  - **De paso:** las bolas del pirómano no apuntaban quién las lanzó (el daño no tenía atacante); ahora sí, como las
    del mago. Las dos bolas comparten base (`Bolt`, `BoltShot`, `BoltCharge`).
  - **Visto en Stonehill (el riesgo que el plan avisaba):** los soldados llegan antes y pican la puerta con las
    cifras del juego: **brecha a los 30 s de empezar la oleada, con el 97 % del muro en pie y sin que ningún mago
    le haya disparado.** Los magos salen los últimos de la oleada y suben más despacio. Tras la brecha sí disparan
    (el que más duró, 41 sueltas en 2 min 40 s). En la prueba, 3 magos solos abren un muro de 3 de grosor en 4,5-13,5 s.
    Salidas, a elegir por Limbers cuando lo vea: puerta reforzada (15 s por bloque, la cifra de Bedrock), muro de
    piedra (7,5 s por bloque con hacha, cifra del juego) o que los magos salgan los primeros.
  - **Medido** (2026-12-06, mod 0.0.1, MC 26.3, **PC de Windows**, servidor de desarrollo en pacífico y sin
    jugadores, Stonehill recién repuesto, `/bastion medir 240` desde antes de empezar hasta la oleada 2). Antes
    (sin muro ni magos): **20,00 ticks/s, 1,45 ms de media, p95 2,69 ms**; en combate, ningún tick de más de 50 ms.
    Después: **20,00 ticks/s, 1,30 ms de media, p95 2,31 ms**; en combate, **un tick de 66 ms** al salir la primera
    tanda: con la puerta cerrada el campo de flujo no llega al valle y los 5 soldados planean su ruta entera en el
    mismo tick (1.300-2.400 nodos cada una). Es el coste de este bloque y lo quita el B. Los ticks lentos del montaje
    no se comparan: el de antes (674 ms) cargó 33 chunks en frío y el de después (105 ms) los tenía ya cargados. Una
    primera medida de después dio además tres ticks de 60-104 ms en combate que no se repitieron: en ese momento
    arrancaba la revisión por workflow en el mismo PC.
  - **Revisión** (workflow de 3 revisores con Opus y comprobación; la última con workflow): 4 hallazgos confirmados
    y arreglados, 2 descartados y 2 menores atendidos. Detalle en el plan.
  - 6 GameTest nuevas (`muroSeLevanta`, `proyectilMuerdeElMuro`, `explosionHiereSoloAlEnemigo`,
    `magosAbrenElMuro`, `magoTrasLaBrecha`, `tropaDeBrechaSubeDesdeElValle`), 36 en total, 5 pasadas seguidas en
    verde; JUnit de `WallLogic`, la ficha del mago y su cadencia.

- **El arquero en el arroyo (2026-12-06).** Plan, diagnóstico y revisión de Astra en
  [planes/arquero-arroyo.md](planes/arquero-arroyo.md). La oleada espera a que no quede ningún invasor vivo, y el
  campo de flujo trata el agua como peligro: un arquero que caía al arroyo perdía la guía y empujaba una orilla de dos
  bloques sin poder subir. En tres capas:
  - **Que no caiga:** cada invasor de una tanda nace en su casilla (`SpawnCells`: el punto del mapa si está seco y
    libre; si no, la buena más cercana del 5x5), en vez de varios en el mismo punto empujándose. El campo de flujo
    solo mira dos casillas por delante en línea recta (antes recortaba esquinas).
  - **Que salga él solo:** tras 3 s en el agua sin avanzar un bloque (`WaterStuck`), busca una orilla a la que se
    pueda subir (un bloque sobre el agua como mucho; prefiere la que el campo de flujo une con la puerta) y nada
    hasta ella por el agua (`ShoreEscape`, `ShoreEscapeGoal`). Sale empujando el borde mientras flota, como en el
    juego. Si en 3 s no avanza, prueba otra. Sin teletransportes.
  - **Red de seguridad (trampa de último recurso, decisión de Limbers):** si han salido todas las tandas y los
    invasores que quedan están atrapados (45 s en el agua, atascados y sin orillas que probar) sin bajas, daño ni
    brecha en ese tiempo, la partida los retira sin botín ni baja y lo registra como aviso (`WaveStall`, la cifra de
    Bedrock).
  - 3 GameTest nuevas: `arqueroSaleDelArroyo` (la navegación del juego ya lo saca, en 12 s),
    `arqueroSaleDelArroyoSinGuia` (sale él solo por el escalón en 15,2 s) y `oleadaSinSalidaTermina` (retirado a
    los 46 s). 30 en total, en verde. JUnit de las cuatro piezas de `core`.
  - **Probado por Limbers** en Stonehill (Windows, con la versión de antes de la revisión): oleada 1 vencida en 2 min,
    ningún invasor atascado en el agua.

- **Desarrollar en Windows (2026-12-06).** Loom pide **Java 25**: si el del sistema es el 21, `JAVA_HOME` al de una
  IDE de JetBrains (p. ej. `.../Programs/Rider/jbr`) para cada `./gradlew`. Las órdenes `tools/*.sh`, en Git Bash. No
  hay `mkfifo`: las órdenes al servidor, desde el chat del juego (con `run/ops.json` para «Limbers»). `run/` se monta a
  mano: `tools/mundo.sh convertir "../Bastion/assets/worlds/Stonehill Castle - v1.4.mcworld" stonehill`, `reponer`, y
  `run/server.properties` (`level-name=stonehill`, `online-mode=false`, `difficulty=peaceful`) con `run/eula.txt`.
  El cliente y el servidor comparten `run/logs`: el aviso «Unable to delete file ... latest.log» es inofensivo.
  **Para medir sin jugadores**, `pause-when-empty-seconds=-1` en `run/server.properties`: con el 60 de fábrica el
  servidor se pausa al minuto y la medida no termina. Y las órdenes sí se pueden mandar sin `mkfifo`, con un archivo
  normal: `: > ordenes.txt; tail -f ordenes.txt | ./gradlew runServer --console=plain > servidor.log 2>&1 &` y
  luego `echo 'bastion medir 240' >> ordenes.txt`.

- **Al retomar:** el servidor de desarrollo lee órdenes de una tubería (FIFO), para poder mandárselas desde la
  terminal:
  ```bash
  tools/mundo.sh reponer stonehill              # Stonehill limpio
  mkfifo /tmp/bastion.in                        # (con rm -f antes si ya existe)
  tail -f /tmp/bastion.in | ./gradlew runServer --console=plain > /tmp/bastion-server.log 2>&1 &   # en segundo plano
  # En Windows (Git Bash) no hay mkfifo: un archivo normal vale igual, `: > run/bastion.in` y `>>` para cada orden.
  echo 'bastion partida empezar stonehill' > /tmp/bastion.in
  echo 'bastion medir 240' > /tmp/bastion.in    # banco: ms por tick y ticks lentos, al final en el registro
  echo 'stop' > /tmp/bastion.in                 # y luego matar el `tail -f`
  ```
  El juego de Limbers: `./gradlew runClient --args="--quickPlayMultiplayer localhost:25565 --username Limbers"`.
  El servidor de desarrollo está en pacífico (dispersión máxima de las flechas; los invasores no apuntan al jugador).
  Pruebas: `./gradlew build` (JUnit y GameTest) y `tools/gametest-5.sh 5` (5 pasadas seguidas). Si Limbers dejó
  los `.mcworld` en `~/Downloads`, convertirlos con `tools/mundo.sh convertir` y comprobar sus coordenadas.

- **Fase 3, el pirómano aliado (2026-12-06).** Plan de Astra en [planes/piromano.md](planes/piromano.md).
  - **Su bola de fuego** (`AllyBolt`, la `ally_bolt` de Bedrock): aspecto de la del Ghast, recta a 1,6 bloques por
    tick, quita 6 al primero que toca y desaparece **sin explotar ni prender fuego** (decisión de Limbers: solo los
    enemigos rompen el castillo; la bola del Ghast explota siempre, aunque `mobGriefing` esté desactivado). No hace
    nada a los bloques en que choca ni enciende la TNT. Fuego amigo: choca con el aliado sin herirle.
  - **Dispara desde su puesto** como el arquero: carga 20 ticks (los del Ghast) y suelta una cada 3-4 s, a 32
    bloques, o a 40 con la puerta abierta (`Battle.breached`, cifras de Bedrock). Antes de soltar comprueba la línea
    recta de la bola: ni bloques ni aliados en medio. No sale con la guardia. Skins: las 4 `ally_wizard` de Bedrock.
  - **Stonehill:** los dos pirómanos, al lado de los arqueros del patio (a un lado, para no taparse el tiro). En lo
    alto de la torre, como en Bedrock, hizo 1 bola en toda la oleada 1: desde allí no ve el pie de la puerta. En el
    patio, entre 5 y 20 bolas hasta la oleada 2 según la partida (según por dónde entren y dónde se pongan los
    refuerzos); el del pasaje, 23-24.
  - **Medido** (2026-12-06, mod 0.0.1, MC 26.3, servidor de desarrollo en pacífico y sin jugadores, Stonehill
    recién repuesto, `/bastion medir 240` desde antes de empezar hasta la oleada 2): **20,00 ticks/s, 2,22 ms de
    media, p95 3,77 ms, peor 70 ms**; tras los arreglos de la revisión, **20,00 ticks/s, 2,14 ms, p95 3,74 ms, peor
    55 ms**. Los ticks de más de 50 ms, solo al montar la partida y nacer los primeros aliados (antes, 58 ms en el
    mismo momento); ninguno en combate. La oleada 1 se vence por combate; la 2 sigue pudiendo con la guarnición.
  - **Revisión de Astra (8 puntos):** arreglados 7. La bola solo hiere a criaturas (un cristal del End herido
    explotaría; cuadros y soportes de armadura se romperían); la espera entre bolas sigue corriendo sin blanco y la
    carga empieza de nuevo con cada blanco; la comprobación de aliados en medio usa el margen del juego según la
    distancia; no responde a los golpes de los jugadores; **todos los aliados, inmunes al fuego** (regla de Bedrock
    que faltaba); la prueba deja `mobGriefing` como estaba. Descartado por ahora: al recargar el mundo los defensores
    pierden su puesto (pasa con todos, y la partida tampoco sobrevive a una recarga).
  - 4 GameTest nuevas (`piromanoGuardaMuralla`, `piromanoBuscaTiroLimpio`, `bolaRespetaBando`,
    `bolaNoRompeNiQuema`), 27 en total, 5 pasadas seguidas en verde; JUnit de la ficha y la cadencia.
  - **Visto en una partida:** un arquero invasor se quedó en el arroyo junto a su punto de salida, empujando la
    orilla, y la oleada 1 no terminaba. No es del pirómano: es agua (Fase 6), pero bloquea la oleada. Arreglado el
    mismo día (arriba, «El arquero en el arroyo»).

- **Fase 3, guerreros y picos (2026-12-06).**
  - **Guerreros aliados** con su ficha (más vida y golpe, no los empujan) y las skins de Bedrock. Guardan su
    puesto como el soldado, pero no salen con la guardia: se quedan en la puerta (GameTest `guerrerosNoSalen`).
  - **Picos al empezar** (diagnóstico de Astra en [planes/pico-180ms.md](planes/pico-180ms.md)): lo que pesaba era
    cargar chunks en frío (443-617 ms en un tick al hacer `partida empezar`) y el campo de flujo de una vez (206-267
    ms). Ahora la partida pide los chunks de dos en dos y espera a que carguen; el campo de flujo se calcula por
    tandas (4 ms por tick como mucho; `FlowFieldBuilder` en core, con JUnit) también al abrir brecha; y los aliados
    nacen de dos en dos. `/bastion medir` apunta los ticks de más de 50 ms con la hora, los chunks y el guardado.
  - **Medido** (2026-12-06, mod 0.0.1, MC 26.3, servidor de desarrollo en pacífico y sin jugadores, Stonehill
    recién repuesto): `/bastion medir 150` desde antes de empezar hasta la oleada 2: **20,01 ticks/s, 2,15 ms de
    media, p95 4,01 ms, peor 58 ms** (antes, 443-617 ms al empezar); los dos ticks de más de 50 ms, de los primeros
    aliados en la cuenta atrás. Luego `/bastion medir 120` en plena oleada 2 (29 invasores y 11 defensores al
    empezar): **20,00 ticks/s, 1,39 ms, p95 2,68 ms, peor 37 ms**, ningún tick de más de 50 ms.
  - **El pico de 180 ms de noviembre** fue en la escena `batalla-terreno` (400 unidades de golpe), que calcula el
    campo y hace nacer a todos en un tick: es una herramienta de medida y se deja como está.

- **Fase 3, los arqueros (2026-12-06).** Rama `feature/fase-3-arqueros`. Plan y revisiones de Astra en
  [planes/arqueros.md](planes/arqueros.md), [planes/arqueros-revision.md](planes/arqueros-revision.md) y
  [planes/empate-arqueros.md](planes/empate-arqueros.md).
  - **Flechas de verdad** lanzadas como las del esqueleto: daño de la ficha (aliado 5, invasor 4; cada acierto
    quita de 4 a 6), tensión de 20 ticks y cadencia de la ficha. Antes de soltar siguen la curva de la flecha: no
    tiran contra muros ni por aspilleras que solo dejan ver. Fuego amigo: la flecha se para sin herir a su bando.
  - **Aliado** en su puesto alto; los refuerzos arqueros van al alto libre más cercano o al patio. **Invasor:**
    avanza con el flujo (o hasta la puerta si está cerrada) y se para a disparar al tener tiro.
  - **Cuerpo a cuerpo solo contra enemigos a su altura** (±4 bloques): antes los soldados invasores se quedaban al
    pie de la torre mirando al arquero de arriba.
  - **Stonehill:** el arquero de la torre bajó al pasaje: desde arriba no ve el pie de la puerta (0 flechas en toda
    una partida, también con alcance 28). La torre ya no es puesto alto.
  - **El empate** (arqueros invasores tirando desde fuera y soldados aliados quietos en su puesto): los arqueros
    invasores sin escolta y con fuego ineficaz (4 flechas que quitan menos de 4) entran andando y pelean dentro con
    su golpe de 3; si a los soldados les disparan desde donde no alcanzan (2 flechas en 5 s), salen hasta 2 a por el
    tirador (siempre queda 1 guardando), como mucho 20 bloques y 15 s, y vuelven a su puesto.
  - **Medido** (2026-12-06, mod 0.0.1, MC 26.3, servidor de desarrollo en pacífico y sin jugadores, `/bastion
    medir 60` en la oleada 1): con los arqueros, **20,00 ticks/s, 2,39 ms de media, p95 4,21 ms, peor 20,7 ms**;
    con la salida y la entrada, **20,00 ticks/s, 1,55 ms, p95 2,10 ms, peor 19,5 ms**. La oleada 1 termina por
    combate; en la 2 (46 invasores) los aliados caen, como ya pasaba sin arqueros (faltan guerreros y pirómanos).
  - 22 GameTest (6 de arqueros y 4 del empate), 5 pasadas seguidas en verde; JUnit de `ArcherTiming`,
    `PostAssignment`, `ArcherAdvance` y `GuardSortie`.
  - **Pendiente:** el servidor de desarrollo está en pacífico (dispersión máxima de las flechas y los invasores no
    pueden apuntar al jugador: vanilla); el pirómano de la torre, comprobar su vista cuando tenga rol.

- **Fase 3, la partida (2026-12-06).** Rama `feature/fase-3-partida`.
  - **Lógica pura (portada por Codex, revisada y probada):** `core.game.Siege` (máquina de estados de la partida:
    fases, oleada, tiempo, brecha, vidas; devuelve los efectos que el juego debe aplicar) y `core.wave.WavePlan`
    (qué invasor sale, por qué punto y en qué tick; cuántos refuerzos hacen falta). 19 pruebas JUnit nuevas.
  - **Pegamento** (`game.SiegeGame` y `game.SiegeGames`): una partida por nivel; barra de jefe con fase, oleada,
    invasores que quedan y vidas; títulos al empezar cada oleada y al ganar o perder. La batalla de la partida no
    se acaba entre oleadas (`Battle.persistent`). Al empezar comprueba que el mundo sea el del mapa.
  - **Solo nacen las unidades con rol:** en Stonehill salen 15, 34 y 52 soldados invasores por oleada y 6 de los 12
    aliados; arqueros, magos, guerreros y pirómanos se saltan y se cuentan en el registro.
  - **Refuerzos aliados:** salen del patio y van andando a los puestos de la puerta (frente y lados).
  - **La zona de la batalla se mantiene cargada** durante la partida (42 chunks en Stonehill): sin un jugador cerca,
    el juego descargaba los chunks con las unidades dentro y la batalla las perdía. Con un ticket propio (como
    `/forceload`, pero no se guarda con el mundo: si el servidor se cae, no quedan chunks cargados).
  - **Invasores fuera del campo de flujo:** si el campo no llega a donde están (por ejemplo, con la puerta
    cerrada), planean su ruta, pican o escalan (`AssaultGoal`), en vez de quedarse quietos. Probado en la GameTest
    `partidaPuerta`: un invasor pica la puerta de tablones, la partida ve el hueco (brecha), recalcula el campo de
    flujo y el invasor llega al patio, 5 de 5.
  - **Muro de la puerta:** en el mundo de Stonehill la puerta está abierta; el muro de roble del mapa lo pondrá la
    partida en la Fase 4. Si la puerta ya está abierta al empezar, no se vigila la brecha.
  - **Medido** (2026-12-06, mod 0.0.1, MC 26.3, servidor de desarrollo sin jugadores, `/bastion medir 240` con la
    partida en marcha): oleada 1 vencida en 57 s (solo con los 6 aliados y sus refuerzos), descanso de 20 s y
    oleada 2; **20,00 ticks/s, 1,83 ms por tick de media, p95 3,57 ms, peor 47 ms**. Campo de flujo de Stonehill:
    6.034 casillas (caja 93x73x71) en 206 ms, una vez al empezar. Tras los arreglos de la revisión, otra vez
    (`/bastion medir 150`): oleada 1 vencida en 61 s; **20,00 ticks/s, 2,03 ms de media, p95 3,70 ms, peor 21 ms**.
  - Sin jugadores, los aliados pierden la oleada 2 y la partida espera: solo se pierde cuando mueren los jugadores.
    Por eso, sin defensores cerca, **los invasores van a por el jugador más cercano** (en supervivencia; no en
    creativo ni espectador).
  - **Revisión de Codex (13 puntos, todos comprobados y arreglados):** los invasores solo pican en los muros de la
    puerta y en las zonas de asedio del mapa (antes podían abrir túneles en la ladera); van a por los jugadores; una
    muerte solo cuenta si el jugador estaba dentro del mapa; la brecha solo cuenta a ras de suelo; los tickets no
    se guardan; también se cargan los puntos de aliados y refuerzos; al empezar se retiran las unidades sueltas de
    una partida anterior; la barra no reaparece al acabar; la partida va en la dimensión del mapa; las tropas nacen
    encima de una losa; tope de 4 millones de casillas para el campo de flujo; las unidades sin rol se saltan al
    montar la oleada; los refuerzos respetan las plazas de los puestos (sin sitio, al patio).
  - **Arreglo en las GameTest:** una prueba añadía tareas por tick desde dentro de otra tarea por tick y el servidor
    de pruebas se caía a veces. Y el duelo podía irse a por unidades de otra prueba (una vez duró 57,8 s): ahora
    los dos solo se pelean entre ellos.
  - El servidor de desarrollo se pausaba a los 60 s sin jugadores: `pause-when-empty-seconds=0` en
    `run/server.properties` (no va al repositorio).
  - Pruebas: 76 JUnit en `core` y 13 GameTest (5 nuevas: `partidaOleadas`, `partidaRefuerzos`, `partidaPuerta`,
    `picarSoloEnLaPuerta`, `invasorBuscaJugador`), 10 de 10 pasadas sin fallos (`tools/gametest-5.sh 10`); duelos
    de 7,1 a 8,8 s.

- **Fase 2, estructura y datos (2026-11-07).** Rama `feature/fase-2-estructura`.
  - **Módulo `core`** (Gradle, Kotlin sin Minecraft): rutas, campo de flujo y rejilla movidos allí con sus 37
    pruebas; va dentro del jar del mod (`include`). El mod se queda en la raíz. Paquetes del mod: `unit` (antes
    `entity`), `director` (antes `battle`), `debug` (escenas, `Bench`, `DebugView`), `map`, `world`, `command`.
  - **Ficha de unidades** (`core.unit.Units`): las 7 de Bedrock con sus cifras. El pirómano pasa a llamarse
    `ally_pyromancer` (en Bedrock, `ally_wizard`). Solo nacen los dos soldados, los únicos con comportamiento. Ids
    de entidad nuevos: `bastion:invader_soldier` y `bastion:ally_soldier` (los mundos con unidades viejas las
    pierden al cargar, con un aviso).
  - **Arreglo: el arma contaba dos veces.** El juego suma a cualquier criatura el arma de su mano. Hasta ahora el
    invasor pegaba 17 (9 + 8 del hacha) y el defensor 15 (10 + 5 de la espada). Ahora pegan lo de la ficha, 9 y 10.
  - **Variación** de Limbers (±10 % de vida al nacer y en cada golpe), como en Bedrock. Medido (GameTest
    `fichaDeUnidades`, 5 pasadas): invasores con 36,4 a 43,9 de vida; aliados con 54,1 a 65,8.
  - **Duelo** (GameTest `duelo`, un soldado contra otro en llano, mod 0.0.1): con la vida de Bedrock, **3,0 a
    4,7 s** desde el primer golpe (5 pasadas); la regla de Limbers es de 6 a 10,5 s. **Decidido por Limbers:** subir
    la vida. Con la vida por 2 (`Units.HEALTH_SCALE`, para todas las unidades), **7,0 a 9,5 s** (10 pasadas, gana
    siempre el aliado). La prueba exige ya de 6 a 10,5 s. Soldados: invasor 80 de vida (73-85 al nacer), aliado
    120 (109-126).
  - **Mapas en JSON** (`data/bastion/maps/<id>.json`, con comentarios): formato `core.map.MapDef`, lector
    `MapFormat` (kotlinx.serialization, que ya trae fabric-language-kotlin) y comprobaciones `MapValidator`. Sin
    los parches de Bedrock (rutas de subida y de regreso, bloqueos, muros retirados). Stonehill pasado con sus datos
    y comentarios de Bedrock; una prueba JUnit lo lee en cada build. El mod los carga al arrancar y con `/reload`.
  - **Stonehill comprobado sobre el mundo:** `/bastion mapa stonehill comprobar` da **43 de 43 puntos bien**
    (puerta, aparición, aliados, puestos, patio, torre, salida y refuerzos): en todos cabe alguien de pie sobre
    suelo firme. Chunker mantiene las coordenadas.
  - **`tools/mundo.sh`:** `convertir <mcworld> <id>` (descarga Chunker 1.21.0 una vez y comprueba su suma),
    `reponer <id>` (copia limpia sobre `run/<id>`) y `usar <id>` (el mundo del servidor de desarrollo). Copia limpia
    de Stonehill en `run/mundos-limpios/stonehill`.
  - **`/bastion ver rutas|campo|nada`** (`DebugView`): partículas con la ruta de cada invasor (verde andar, rojo
    picar, azul escalera) y el campo de flujo alrededor del jugador (color por distancia y hacia dónde manda).
  - Otras órdenes: `/bastion mapas` y `/bastion mapa <id> ir`.
  - Pruebas: 57 JUnit en `core` y 8 GameTest, 5 de 5 pasadas sin fallos.

- **Fases y estructura decididas por Limbers (2026-11-07).**
  - Las fases se rehacen para que **cada una termine con Stonehill jugable y mejor que antes**. Ver «Fases».
  - Estructura: la lógica pura va a un módulo de Gradle propio, `core`, que no ve Minecraft; los mapas, a archivos
    JSON; las unidades, a una ficha en Kotlin. Ver [ARQUITECTURA.md](ARQUITECTURA.md), «Estructura del código».
  - **De Bedrock se porta solo lo que haga falta, cuando haga falta.** Mucha de su lógica tapaba carencias de
    Bedrock. Antes de portar un módulo se prueba sin él en Java; si el problema no aparece, no se porta. Comprobado
    qué se puede reusar: ver [PORTAR-DESDE-BEDROCK.md](PORTAR-DESDE-BEDROCK.md), «Qué se puede reusar
    (comprobado)».

- **Escena C de la prueba inicial, hecha (2026-11-07).** Commits `eb2872d` (llano) y `6f64f78` (terreno real).
  - **Lógica pura con pruebas:** `logic/flow/FlowField.kt` (campo de flujo: Dijkstra al revés desde la meta, andar,
    subir un escalón, caer hasta 3; 7 pruebas) y `logic/flow/SpatialGrid.kt` (rejilla de 8 bloques para el enemigo
    más cercano; 5 pruebas).
  - **`battle/Battle.kt`:** la batalla y su director. Cada tick rellena las rejillas y asigna enemigo a una décima
    parte de las unidades (cada una revisa su objetivo cada 10 ticks, a 16 bloques). Las unidades de una batalla no
    usan el `NearestAttackableTargetGoal` del juego ni planean rutas propias (`AssaultGoal` se desactiva): los
    invasores siguen el campo (`FlowFieldGoal`) y pelean con `MeleeAttackGoal`; los defensores guardan su puesto
    (radio 14).
  - **`/bastion escena batalla [por bando]`** monta un llano de 111x52 con un muro y una puerta de 6, 200 invasores y
    200 defensores. **`/bastion medir [segundos]`** escribe ticks/s y ms por tick en `run/bastion-bench.txt`.
    Spark va en el entorno de desarrollo (`localRuntime`).
  - **Medido** (2026-11-07, mod 0.0.1, MC 26.3, servidor de desarrollo `runServer` en el PC de Limbers (8 hilos,
    35 GB), JDK 27, sin Lithium; Limbers conectado mirando la batalla; mundo plano; `/spark tps` en plena pelea, con
    las 400 unidades vivas):

    | Medida | Resultado | Bedrock (misma batalla de ~400) |
    |---|---|---|
    | Ticks/s | **20,0** estables | 7,5 (v0.1.24); 2-4 (v0.1.55) |
    | ms por tick (mín/mediana/p95/máx, 10 s) | 8,5 / 11,1 / 16,5 / 30,3 y 8,3 / 12,1 / 17,2 / 18,6 | — |
    | Campo de flujo (5.680 casillas) | 9-71 ms, una vez por batalla | — |
    | Pico al montar la escena (400 entidades y ~45.000 bloques) | 87 ms, una vez | — |

    El criterio era 20 ticks/s con el peor tick por debajo de 50 ms: **cumplido**. La batalla dura unos 45 s (mueren
    los 200 invasores; quedan 68-88 defensores), así que la medida de 2 minutos de `/bastion medir` incluye mucho rato
    de calma: lo representativo es la de Spark en plena pelea. La primera línea de `bastion-bench.txt` tiene la
    media mal (el primer tick se medía desde cero, ya corregido); su p95, 13,5 ms, sí vale.
  - **FPS en el PC de Limbers** (2026-11-07, cliente de desarrollo sin Sodium ni EntityCulling, mirando la batalla
    desde encima de la puerta): 150-200 en reposo, **80-90 en plena pelea**. Jugable; con Sodium debería subir.
  - **Sobre terreno real** (2026-11-07, `/bastion escena batalla-terreno`, mundo normal con semilla `bastion`,
    servidor en `execute positioned 39 67 51 rotated -90 0`, colinas y árboles, sin aplanar; Limbers conectado mirando;
    medido con `/bastion medir 60` y Spark durante la pelea entera):

    | Configuración | Ticks/s | ms por tick (media / p95 / peor) | Movimiento de criaturas | Chunks | Nuestro código |
    |---|---|---|---|---|---|
    | Llano, sin Lithium (Spark en plena pelea) | 20,0 | ~12 / 17 / 30 | — | — | — |
    | Terreno real, sin Lithium ([informe](https://spark.lucko.me/GmezQ3APPn)) | 20,0 | 23,3 / 37,6 / 102 | 25 % del tick | 28 % | 2,4 % |
    | Terreno real, con Lithium ([informe](https://spark.lucko.me/e3RQfad7dd)) | 20,0 | **14,4 / 24,2 / 71** | 13 % | 35 % | 3,1 % |
    | Castillo de Stonehill, con Lithium ([informe](https://spark.lucko.me/qA4X1wCmwO)) | 20,0 | **14,3 / 24,0 / 180** | — | — | ~3 % (0,9 % del total con espera) |

    - **Stonehill** (2026-11-07): `.mcworld` de Bedrock convertido con Chunker 1.21.0 (`--outputFormat JAVA_26_3`,
      4 s) a `run/stonehill` (fuera del repo). Las coordenadas coinciden con las de Bedrock: puerta este en x -283,
      z 206, suelo a 124. Batalla con `execute positioned -199 125 206 rotated 90 0 run bastion escena
      batalla-terreno`: los defensores quedan dentro del castillo y los invasores en el valle del este. Campo de flujo
      de 6756 casillas (caja 111x81x52) en 82 ms. En 60 s solo caen 12 unidades: el asalto avanza despacio.
      Un pico suelto de 180 ms (origen por mirar); la media y el p95, iguales que en terreno normal.

    - Con Lithium el tick baja un 40 %. Ojo: en la primera medida el mundo era nuevo y aún generaba terreno; en la de
      Lithium ya estaba generado. Parte de la mejora puede venir de ahí.
    - **El peor tick sigue por encima de 50 ms** (71 ms): picos sueltos, probablemente de chunks (guardado o carga).
      El p95 está muy por debajo. A vigilar en el mapa del castillo.
    - Lo que pesa es del juego (mover y chocar 400 criaturas con el terreno, los chunks), no nuestro (2-3 %).
    - La meta del campo de flujo era una fila; en terreno real cayó en la orilla de un lago y quedó aislada (32
      casillas). Ahora es toda la franja de los defensores. El agua sigue sin cruzarse (llegará con la escena B).
    - Lithium (servidor) y Sodium (cliente, beta para 26.3) van en el entorno de desarrollo (`localRuntime`).
  - **FPS de Limbers con Sodium** (2026-11-07, batalla de 400 en Stonehill, mirando en vivo): estables entre 150 y
    200 o más en plena pelea, sin tirones por debajo de 60. Sin Sodium, en el llano, eran 80-90.
  - **Queda para las fases siguientes:** el origen del pico de 180 ms en Stonehill; la batalla propia del castillo
    (meta en la puerta, defensores en las murallas; Fase 3); y una batalla más larga o con más unidades para ver
    dónde está el techo (Fase 7).
  - GameTest nueva `campoDeFlujo`: 10 invasores cruzan la puerta siguiendo el campo en ~4,7 s, 5 de 5.

- **Escena A de la prueba inicial, hecha (2026-11-07).** Rama `feature/prueba-inicial`.
  - **Buscador de rutas:** `routeLogic.ts` de Bedrock traducido a Kotlin (`logic/route/RoutePlanner.kt`), con sus
    25 pruebas JUnit (de `routeLogic.test.ts` y `ladderRoute.test.ts`), que pasan todas. Lee el mundo con
    `LevelCells`, que usa las propiedades reales del bloque (forma de colisión, dureza, si tiene inventario) en vez
    de los nombres. El coste de picar es el tiempo real de picar con su herramienta (`Digging`).
  - **Unidades:** `Invader` (hacha, escaleras que se gastan) y `Defender` (espada, con puesto fijo), con la ficha
    de Bedrock y las skins de soldado de Bedrock sobre el modelo de jugador del juego.
  - **`AssaultGoal`:** el invasor ejecuta su ruta él mismo. Camina con la navegación del juego. Pica con golpes,
    grieta por fases, partículas y sonido, y tarda lo mismo que un jugador con esa herramienta (decisión de
    Limbers: tablón con hacha de hierro en 0,5 s; con espada, más lento; piedra con pico, rápido). Pone la escalera tramo a tramo con la escalera en la mano, sube
    empujando contra la pared (la mecánica del juego) y golpea desde ella si tiene a su enemigo a tiro. Si le
    rompen la escalera, cae y vuelve a planear desde el suelo. Ningún teletransporte ni bloque puesto por el juego.
  - **Escena montable en el juego:** `/bastion escena escalera` y `/bastion escena picar` montan delante del
    jugador un patio cerrado con muros de 8 de alto (para que no se pueda rodear), la franja de tablones, el
    invasor y, en la de escalera, el defensor arriba. Limbers la vio en su PC el 2026-11-07 (12 escenas montadas).
  - **Medido** (2026-11-07, mod 0.0.1, Minecraft 26.3, GameTest con `tools/gametest-5.sh`, 5 pasadas):

    | Prueba | Criterio | Resultado (5 de 5) |
    |---|---|---|
    | `asaltoConEscalera` | Arriba en ≤ 30 s y el defensor herido | Arriba en 13,3-13,9 s, 8 tramos, defensor con 38 de 60 |
    | `asaltoPicando` | Al otro lado en ≤ 40 s | 7,4 s, 4 tablones picados (con tiempos del juego; 11,4 s con ×3) |
    | `escaleraDerribada` | Cae, sin flotar ni teletransporte | En el suelo 13 ticks después de romperla |
    | Sin trampas | Ningún salto de más de 1,5 bloques por tick | Cumplido en todas |

  - **Lo que costó**, para la próxima:
    - El juego deja a una criatura con objetivo y mucha vida tirarse desde muy alto (con 60 de vida, 43 bloques):
      el defensor saltaba del muro. `SiegeUnit.getMaxFallDistance` = 3.
    - Una escalera colocada con el invasor pegado a la pared le queda dentro del cuerpo y el tramo de encima le hace
      de techo. Antes de colocar, se centra en la casilla.
    - Trepando, si empuja hacia un punto cercano, en el aire oscila de lado a lado hasta salirse: empuja hacia un
      punto lejano dentro del muro (`PUSH_AHEAD`).
    - El defensor, sin puesto, perseguía al invasor por lo alto de los muros: ahora defiende su puesto
      (`GuardPostGoals`, idea de `postLogic`).
    - **El lanzador de GameTest de Fabric no repite las pruebas** aunque la anotación diga `maxAttempts = 5,
      requiredSuccesses = 5`. Para el «5 de 5»: `tools/gametest-5.sh`.
  - **Para verlas:** `./gradlew runClient`, mundo creativo con trucos y `/bastion escena ...`. También
    `./gradlew runClientPruebas` (el juego con las GameTest cargadas, para `/test run ...`), **sin probar todavía**.
  - **Visto por Limbers (2026-11-07), sin programarlo:** en la escena de escalera, el invasor golpeó al defensor
    arriba y los dos cayeron al patio del otro lado. El invasor volvió a planear desde allí, **picó la pared** para
    llegar hasta el defensor y lo mató. Es la prueba de que planear y actuar por sí mismo da comportamientos que en
    Bedrock habrían pedido parches.
  - **Decidido por Limbers (2026-11-07):** picar con los tiempos del juego, como un jugador; y que el defensor
    pueda tirar al invasor de la escalera se queda.
  - Las skins de Bedrock no tienen licencia de reutilización: valen para desarrollar, no para publicar.

- **Proyecto creado (2026-11-07)** a partir de la plantilla oficial de Fabric para 26.3, en Kotlin (Gradle con
  `build.gradle.kts`). Paquete `dev.limbers.bastion`, id `bastion`.
  - Versión de Minecraft: **26.3**, la que Limbers tiene instalada. Todas las piezas del stack tienen versión para
    ella (Sodium en beta). Ver «Versiones fijadas».
  - `./gradlew build` pasa (2 min 44 s la primera vez, con la descarga del juego). Dentro del `build` se ejecuta
    `runGameTest`, y la GameTest vacía `elMundoExiste` pasa. En el log salen `[bastion] Cargado`, GeckoLib 5.5.7 y
    Kotlin cargados.
  - Gradle y el juego de desarrollo corren con el **JDK 27** del sistema y compilan para Java 25. Ha funcionado sin
    instalar el JDK 25. Si algo falla por eso, `sudo pacman -S jdk25-openjdk`.
  - `runServer` arranca (`Done` en 2,6 s) y `runClient` llega al menú con el mod cargado. Limbers aceptó el EULA
    (`run/eula.txt`, fuera del repositorio); las GameTest lo aceptan en `build.gradle.kts` (`eula = true`).
  - Avisos sin importancia en el cliente de desarrollo: falta `flite` (narrador) y no hay sesión de Realms.
  - La primera vez, Loom puede fallar al descargar un recurso del juego («Unexpected file length»): es la red;
    basta con repetir.
  - Sin Mixins ni `mixins.json`: se añadirán cuando haga falta el primero.
- **Migración decidida por Limbers (2026-11-07).**
  - Jugará en Arch Linux y quiere realismo: invasores que pican muros con animación, ponen ellos mismos las
    escaleras, usan barcos de verdad y encuentran rutas sin rescates.
  - Más adelante: unidades aéreas y acuáticas, arietes y dragones.
  - En Bedrock la navegación es una caja negra y obligaba a parches. Motivos completos en
    [POR-QUE-JAVA.md](POR-QUE-JAVA.md).
- **Stack elegido:** Fabric + Kotlin + GeckoLib + GameTest + Spark, más Lithium, Sodium y EntityCulling para jugar.
  Ver [STACK.md](STACK.md).
- **Proyecto de Bedrock:** `../Bastion` (en el PC de Arch, `../../addons/Bastion`), versión 0.1.55, rama `feature/old-fallen-castle`. Queda como referencia.
  - Tiene **pendiente el commit de su Fase 3** (v0.1.44-0.1.55) cuando Limbers dé el OK.
  - En su v0.1.55 `reselect_targets` vuelve a estar puesto, así que la batalla grande va lenta (2-4 ticks/s), pero
    todo lo demás funciona como antes.
- **Siguiente paso:** la Fase 2, estructura y datos (ver «Fases»).

## Versiones fijadas

| Pieza | Versión | Fecha |
|---|---|---|
| Minecraft | 26.3 | 2026-11-07 |
| Fabric Loader / API / Loom | 0.20.1 / 0.165.2+26.3 / 1.19.4 | 2026-11-07 |
| Kotlin / `fabric-language-kotlin` | 2.4.21 / 1.14.2+kotlin.2.4.21 | 2026-11-07 |
| GeckoLib | 5.5.7 (`com.geckolib:geckolib-fabric-26.3`) | 2026-11-07 |
| Gradle | 9.8.2 (wrapper de la plantilla) | 2026-11-07 |
| JUnit | 5.13.4 | 2026-11-07 |
| JDK | Compila para 25; se ejecuta con el 27 del sistema | 2026-11-07 |

Para jugar en Prism con 26.3 (Modrinth, 2026-11-07): Sodium `mc26.3-0.9.3-beta.3` (beta), Lithium
`mc26.3-0.26.3`, Spark 1.10.187, EntityCulling 1.11.3. La fuente de verdad es `gradle.properties`.

## Fases

Decididas por Limbers el 2026-11-07. Las de Bedrock siguieron el orden en que salían los problemas; aquí la lógica
ya existe, así que se avanza por **rebanadas jugables**: cada fase termina con Stonehill jugable y mejor que antes,
y Limbers lo prueba en su PC antes de cerrarla.

En todas las fases:

- Cada comportamiento nuevo lleva su GameTest, y cada cambio que pueda pesar se mide antes y después.
- **Antes de portar un módulo de Bedrock, se prueba sin él.** Se porta solo si el problema aparece en Java, y solo
  la parte que haga falta. La columna «De Bedrock» dice qué se mira, no qué se copia.
- Tras cada cambio, el juego de Limbers se cierra y se vuelve a abrir con la versión nueva para que lo vea.

| Fase | Qué | De Bedrock |
|---|---|---|
| 0 ✅ | Planificación | — |
| 1 ✅ | Prueba inicial: escenas A y C | `routeLogic`, `ladderLogic` |
| **2** | **Estructura y datos** | `catalog`, `maps/*` |
| 3 | Primera partida jugable en Stonehill | `siegeState`, `wavePlan` |
| 4 | Muros y asedio | `wallLogic` |
| 5 | Combate orgánico | `squad`, `morale`, `stance`, `post`, `rescue`, `intruder` |
| 6 | Agua | — (los barcos de Bedrock no sirven) |
| 7 | Guerra progresiva y gran escala | `hunt` (parte) |
| 8 | Unidades nuevas | — |

### Fase 0: planificación (hecha, 2026-11-07)

- [x] Decidir la migración y el stack.
- [x] Guía completa para retomar: este documento y los demás de `docs/`.

### Fase 1: prueba inicial (hecha, 2026-11-07)

Criterios y escenas en [PRUEBA-INICIAL.md](PRUEBA-INICIAL.md).

- [x] Versiones elegidas y fijadas (26.3).
- [x] Proyecto creado; `build`, `runClient`, `runServer` y GameTest funcionan.
- [x] Escena A: escalera colocada por el invasor, picar con grieta, escalera derribada. GameTest 5 de 5. Limbers la
      vio y le convence.
- [x] Escena C: 400 unidades con campo de flujo y rejilla, a 20 ticks/s en llano, terreno real y Stonehill.
      150-200 FPS en el PC de Limbers con Sodium.
- [x] Limbers lo ve en su PC y decide seguir en Java.
- Escena B (barco): pasa a la Fase 6.

### Fase 2: estructura y datos

El esqueleto sobre el que crece todo. Casi sin juego nuevo, pero al cerrarla la escena A, la batalla de 400 y sus
GameTest funcionan igual que antes, sobre la estructura nueva.

- [x] Separar la lógica pura en el módulo `core` (Kotlin sin Minecraft, pruebas JUnit); el mod se queda en la
      raíz. Rutas, campo de flujo y rejilla movidos a `core`. Ver [ARQUITECTURA.md](ARQUITECTURA.md).
- [x] Reordenar los paquetes del mod: `unit`, `director`, `world`, `map`, `debug` (`game` llegó en la Fase 3).
- [x] Ficha de unidad en Kotlin con las 7 unidades de Bedrock, con la variación de ±10 %. Solo nacen los
      soldados. De paso, el arma ya no cuenta dos veces en el golpe, y la vida va por 2 (duelos de 7 a 9,5 s).
- [x] Mapas en JSON: formato, lector y comprobaciones. Stonehill con sus datos de Bedrock, 43 de 43 puntos bien
      sobre el mundo.
- [ ] Convertir Old Fallen Castle, The Combat Castle e Ice Castle con `tools/mundo.sh` y comprobar sus
      coordenadas. **Old Fallen Castle, hecho y con su mapa JSON (2026-12-15).** Los otros dos ya están en
      `../Bastion/assets/worlds/` (Ice Castle, `.mcworld`; The Combat Castle, carpeta). **Ice Castle, hecho y con su
      mapa JSON (2026-12-20, Fase 7, bloque D).** The Combat Castle, cuando se juegue.
- [x] Copia limpia de cada mundo convertido (`tools/mundo.sh`): hecha la de Stonehill.
- [x] Ver rutas y campos de flujo en el juego (`/bastion ver`). Falta que Limbers lo vea.

### Fase 3: primera partida jugable en Stonehill

- [x] Partida: cuenta atrás, oleadas, descanso, vidas compartidas, victoria y derrota (`siegeState`,
      `wavePlan`).
- [x] Oleadas desde los puntos de aparición del mapa, con las cifras de Limbers. Refuerzos aliados.
- [x] Batalla propia del castillo: meta en la puerta, defensores en las murallas y en la puerta. La meta es el
      patio; los aliados de tierra guardan la puerta y los arqueros y pirómanos disparan desde lo alto.
- [x] Invasores que siguen el campo de flujo hasta la puerta y pican cuando hace falta: donde el campo no llega
      planean su ruta y pican (GameTest `partidaPuerta`). Verlo con el muro de la puerta puesto y con escaleras
      pasa a la Fase 4 (muro de la puerta; escaleras dentro de la batalla grande).
- [x] Guerreros aliados (cuerpo a cuerpo, como el soldado), con las skins de Bedrock.
- [x] Arqueros de los dos bandos: arco, línea de visión y puestos en alto. Con la salida de la guardia y la
      entrada de los arqueros invasores sin escolta.
- [x] El pico de 180 ms visto en Stonehill: de dónde sale. Era de la escena de prueba; en la partida, los picos
      eran la carga de chunks y el campo de flujo al empezar, ya repartidos (peor tick 58 ms, en combate 37 ms).

### Fase 4: muros y asedio

- [x] Muro de la puerta, brecha y zona donde se puede picar (`wallLogic`). Falta que Limbers lo juegue.
- [x] Magos invasores contra el muro (el pirómano aliado ya está, Fase 3). Falta que Limbers lo juegue.
- [x] Escaleras dentro de la batalla grande: el campo de flujo cuenta picar y escalar como costes. Falta que Limbers
      lo juegue.
- [x] Recalcular el campo por zonas cuando se rompe o se pone un bloque.
- [x] Puerta reforzada en Stonehill (15 s por bloque, dentro del arco), con el picar arreglado.
- [x] Reparar el muro en el descanso, y la puerta vuelve a cerrarse. Jugado por Limbers (2026-12-08): fase cerrada.

### Fase 5: combate orgánico

Lo que en Bedrock era su Fase 3, que allí quedó sin cerrar. Cada punto, solo si en Java hace falta.

- [x] Grupos con objetivos repartidos y reserva (`squadLogic`), contra la «bolita»: medido, no hace falta (bloque D,
      ver planes/bolita.md).
- [x] Moral: repliegue al patio y a la torre (`moraleLogic`). Bloque A, ver planes/moral.md. Jugado: la torre por pisos y
      los replegados contra los de dentro del castillo (planes/torre-por-pisos.md, planes/replegados-defienden-el-castillo.md).
- [x] Postura y puestos de defensa (`stanceLogic`, `postLogic`): los puestos desde la Fase 3; la postura no hace falta
      (bloque B, ver planes/ordenes-y-cuerno.md).
- [x] Órdenes al ejército con objetos en la mano: retirada, salida y defender. Bloque B. Jugado: los objetos, siempre a
      mano.
- [x] Cuerno de rescate y escolta (`rescueLogic`). Bloque B. Jugado: al cuerno de la mano acuden los 4 más cercanos
      (decisión de Limbers del 2026-12-11).
- [x] Monstruos del juego dentro del castillo (`intruderLogic`). Bloque C, ver planes/intrusos.md.
- [x] Los aliados se curan en el descanso (`restoreAllies` de Bedrock, sin reponer a los caídos).

**Cerrada el 2026-12-11.** Falta medirla con el PC despejado. Apuntado para después: la caja del campo de andar no cubre
el oeste del patio de Stonehill, y un invasor se atasca en la ladera, fuera del muro, junto a las escaleras de mano.

### Fase 6: agua

- [x] Escena B: un invasor que embarca, rema y desembarca él mismo (2026-12-15, [planes/barcos.md](planes/barcos.md)).
- [x] Navegación anfibia y barcos de varias plazas: sin balsa propia, arqueros y magos cruzan de pasajeros (2026-12-15,
      [planes/pasajeros.md](planes/pasajeros.md)).
- [x] Old Fallen Castle con su lago: unos cruzan el agua y otros van por tierra (2026-12-15,
      [planes/old-fallen-castle.md](planes/old-fallen-castle.md)). Falta que Limbers lo juegue.

### Fase 7: guerra progresiva y gran escala

Plan por bloques en [planes/fase-7.md](planes/fase-7.md) (2026-12-15).

- [x] «Lugares»: varios puntos que defender por mapa, con retirada entre ellos (pedido por Limbers en Bedrock).
- [x] Tope de unidades en el campo y reservas; presupuesto por oleada; ritmo por etapas (bloque B, 2026-12-15,
      [planes/tope-y-ritmo.md](planes/tope-y-ritmo.md)). Falta que Limbers lo juegue.
- [x] Nivel de detalle: las unidades lejanas piensan menos. **Cerrado sin hacer** (2026-12-20): con el tope de 400 por
      bando no hace falta (ver [planes/techo.md](planes/techo.md)), y Ice Castle, el mapa más grande, va a 2,3 ms por
      tick. Si un mapa lo pide, se retoma.
- [x] Batallas con más unidades, para ver el techo (bloque A, 2026-12-15, [planes/techo.md](planes/techo.md)): tope de
      400 por bando.
- [x] Varios frentes (Ice Castle, bloque D, 2026-12-20, [planes/ice-castle.md](planes/ice-castle.md)). Falta que Limbers
      lo juegue.

### Fase 8: unidades nuevas

- [ ] Unidades aéreas y acuáticas.
- [ ] Unidad que trepa muros, como las arañas.
- [ ] Arietes y torres de asedio.
- [ ] Dragones (entidad de varias piezas).
- [ ] Civiles que huyen.
- [ ] Modelos y animaciones propias con GeckoLib (golpe, cargar escalera, remar).
- [ ] Arte definitivo y permiso de las skins antes de publicar.

## Decisiones tomadas

- **Migrar a Java con Fabric y Kotlin (Limbers, 2026-11-07).** Motivos en [POR-QUE-JAVA.md](POR-QUE-JAVA.md).
- **Realismo por encima de atajos:** las unidades hacen las cosas (colocar, picar, remar); el juego no las hace por
  ellas. Si no hay otra salida que hacer trampa, se pregunta.
- **Plataforma de juego:** PC con Arch Linux. La tablet ya no es objetivo.
- **Minecraft 26.3 (2026-11-07):** es la que Limbers tiene instalada y todo el stack tiene versión para ella.
- **Buscador de rutas: el de Bedrock portado, por tramos (2026-11-07).** Los tramos a pie van con la navegación
  del juego; picar y escaleras, con `AssaultGoal`. Funcionó en la escena A.
- **Paquete `dev.limbers.bastion`, id `bastion`** (la propuesta de la fase 0), y Gradle en Kotlin
  (`build.gradle.kts`).
- **Las reglas de juego de Bedrock se mantienen** salvo que Limbers diga otra cosa: ver
  [PORTAR-DESDE-BEDROCK.md](PORTAR-DESDE-BEDROCK.md).
- **Seguir en Java (Limbers, 2026-11-07)**, tras ver la prueba inicial: «mucho más realista ... con un esfuerzo
  mucho menor».
- **Fases por rebanadas jugables (Limbers, 2026-11-07):** ver «Fases».
- **Portar de Bedrock solo lo que haga falta (Limbers, 2026-11-07):** primero se prueba sin el módulo; mucha de
  esa lógica parcheaba carencias de Bedrock.
- **Vida por 2 para todas las unidades (Limbers, 2026-11-07):** para que un duelo entre soldados dure de 6 a
  10,5 s, la regla de Bedrock. Se sube la vida y no se baja el golpe.
- **Estructura (Limbers, 2026-11-07):** módulo `core` sin Minecraft, mapas en JSON y unidades en una ficha de
  Kotlin. Ver [ARQUITECTURA.md](ARQUITECTURA.md).
- **El muro lo reparan las unidades (Limbers, 2026-12-06):** en el descanso, los aliados van al muro y colocan los
  bloques ellos mismos; el juego no lo repone solo (en Bedrock era un `fill`). Cuántos reparan, a qué ritmo y qué
  pasa con lo que no dé tiempo, en el plan de esa pieza.
- **Mago invasor con las cifras de Bedrock (Limbers, 2026-12-06)** (`arcane_bolt.json`, `invader_wizard.json`,
  `wallLogic.ts`): proyectil recto a 1,6 bloques por tick, 6 al que toca, uno cada 2-3 s, a 16 bloques, y cada
  impacto se lleva el bloque tocado y sus 6 vecinos, solo los del muro. Su daño no cambia con la vida por 2, como
  las flechas. **La explosión hiere a los aliados cercanos** (potencia 1, la de la bola del Ghast; los aliados no
  son inmunes a las explosiones), pero de entrada **no rompe bloques fuera del muro ni prende fuego**: en Bedrock
  rompía madera del castillo, y en Java el fuego se extiende por la madera.
- **Los soldados pican el muro de la puerta con las cifras del juego (Limbers, 2026-12-06):** 0,5 s por tablón con
  hacha de hierro, y no los 15 s por bloque de Bedrock. A revisar cuando lo juegue (ver «Fase 4, bloque A»).
- **La tropa de brecha sube desde el valle (Limbers, 2026-12-06):** no aparece dentro del castillo.
- **El proyectil del mago se ve como una carga de viento (Limbers, 2026-12-06),** para distinguirlo de la bola aliada.
- **Escaleras: 1 de cada 5 soldados invasores sale con 16 tramos (Limbers, 2026-12-07),** la cifra de la escena de
  prueba. En el mapa, por grupo de la oleada (`ladders`).
- **Reparar el muro (Limbers, 2026-12-07):** hasta 4 soldados aliados, los más cercanos al muro, con un montón de
  64 tablones cada uno en cada descanso. Al empezar la oleada vuelven a su puesto aunque quede hueco.
- **Fable 5.2, sin workflows y Astra como revisor (Limbers, 2026-12-06):** ver [AGENTS.md](../AGENTS.md).
- **Puerta reforzada (Limbers, 2026-12-08):** el muro de la puerta es un bloque propio de 15 s por bloque con hacha de
  hierro (la cifra de Bedrock), dentro del arco y con el aspecto de la madera del castillo; la madera de la puerta
  del castillo en medio del arco también se refuerza (opción A). Sustituye a «0,5 s por tablón» de arriba.
- **Arte propio para todas las unidades (Limbers, 2026-12-08):** 2 por sesión, como el mago, antes del bloque C. La
  Fase 5, todavía no.
- **Proceso según el tamaño del cambio (Limbers, 2026-12-08):** ver [AGENTS.md](../AGENTS.md).
- **Presupuesto y ritmo de las oleadas (Limbers, 2026-12-15):** soldado 1 punto, arquero y mago 2; el presupuesto se
  ajusta como mucho un 20 % por los jugadores y los aliados vivos; cuatro etapas (escaramuza, choque, respiro de 20-30 s
  y empuje); y se pierde también sin aliados ni refuerzos. Ver [planes/tope-y-ritmo.md](planes/tope-y-ritmo.md).
- **La puerta de un patio caído no se repara (Limbers, 2026-12-20):** no quedan soldados cerca, y los de la base no
  salen a una puerta perdida. Ver [planes/ice-castle.md](planes/ice-castle.md).
- **Tope de 400 unidades por bando en el campo (2026-12-15),** de la medida del techo: la mitad de las unas 800 que
  aguanta el servidor. Ver [planes/techo.md](planes/techo.md).

## Decisiones abiertas

- **Flechas y proyectiles con la vida por 2:** sus daños no cambiaron. Las flechas (5 y 4) se dejaron como en
  Bedrock; si en partida los arqueros apenas influyen, subir a 7/6 (decisión de Limbers).
- **Mago invasor: ¿romper fuera del muro y prender fuego?** De entrada no (ver «Decisiones tomadas»). Volver a
  verlo cuando Limbers lo haya jugado: es lo menos realista de la decisión, y el mundo se repone con
  `tools/mundo.sh reponer`.

- **Barcos:** barco del juego dirigido por Mixin, o entidad balsa propia de varias plazas.
- **Modelos:** cuándo pasar del modelo humanoide del juego a modelos propios con GeckoLib.
