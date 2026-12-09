# Plan: daño en área repartido (mago invasor y pirómano aliado)

*Plan de Claude (Opus 5.5) del 2026-12-08. Qué se hizo con él, al final.*

## Contexto y decisión de Limbers (2026-12-08)

Tras ver al mago con modelo propio, Limbers pidió que los magos hagan daño en área, pero controlado: **el daño se
reparte entre los que alcanza** (opción 1 de tres: repartir, decreciente con porcentajes, o dejarlo). Y que **los
aliados también** dañen en área a los enemigos.

El mago ya hacía daño en área: su proyectil explota con potencia 1, como la bola del Ghast y el `arcane_bolt` de
Bedrock. Lo nuevo es el reparto, y que el pirómano aliado, que hoy no explota, también lo haga.

## Qué cambia para el jugador

- **Mago invasor:** la explosión de su proyectil reparte su daño entre los aliados (y jugadores) que alcanza: solo
  junto al impacto, hasta 15; si alcanza a tres a la misma distancia, un tercio cada uno.
- **Pirómano aliado:** su bola explota igual (potencia 1, sin romper bloques ni prender fuego) y reparte el daño entre
  los invasores que alcanza. A los aliados y jugadores no les hace daño.
- **Se ve el área:** al explotar sale un anillo de partículas del tamaño del área (2 bloques de radio): morado el del
  mago, naranja el del pirómano.
- El golpe directo (6) se queda. Ojo, regla del juego: el golpe y la explosión llegan en el mismo tick y el juego no
  los suma (tras un golpe, la criatura es invulnerable 10 ticks a daños menores o iguales y del mayor solo recibe la
  diferencia), así que el que recibe el golpe directo se lleva el mayor de los dos, no la suma.

## Lo leído y por qué

- `ServerExplosion.hurtEntities` (26.3, `javap -c`): candidatos = `level.getEntities(fuente, caja del centro ±
  (diámetro + 1))`, fuera los que `ignoreExplosion`, fuera los que están a más de un diámetro (distancia a sus pies);
  a cada uno que `shouldDamageEntity`, `getEntityDamageAmount` y `hurtServer`. **Para repartir hay que saber cuántos
  son antes de herir al primero**: se cuentan antes de `level.explode`, con el mismo filtro.
- `ExplosionDamageCalculator.getEntityDamageAmount`: `(i² + i) / 2 · 7 · diámetro + 1`, con `i = (1 − d / diámetro) ·
  visibilidad` y diámetro = 2 · potencia. Con potencia 1: 15 en el centro, unos 6 a 1 bloque, unos 3 a 1,5 y nada a
  más de 2.
- `unit/ArcaneBolt.kt` (`Blast`), `unit/AllyBolt.kt`: el cálculo de la explosión del mago se saca a una clase común.
- Bedrock: `ally_bolt.json` no explota (solo `impact_damage` 6); `arcane_bolt.json` explota con potencia 1. La del
  pirómano usa la misma potencia que la del mago: es lo que pidió Limbers («igual para los aliados») y la cifra del
  juego para una bola (el Ghast).
- AGENTS.md, «Solo los enemigos destruyen»: la explosión aliada no rompe bloques ni prende fuego (`ExplosionInteraction
  .NONE`, resistencia infinita). Se actualiza el paréntesis del pirómano con la decisión de hoy.

## Diseño

- **`core/unit/AreaDamage.kt`** (lógica pura, JUnit): `explosion(power, distance, seen)` (la fórmula del juego, para
  las pruebas) y `share(damage, victims)` (el reparto: `damage / victims`, sin cambio con 0 o 1).
- **`unit/BoltBlast.kt`**: el `ExplosionDamageCalculator` de los lanzadores (sin romper bloques, resistencia infinita
  para que los rayos acaben en el primer paso, sin empujar los escombros, daño solo a quien diga `hurts`, y el daño del
  juego repartido entre las víctimas), y `explode(bolt, level, at, power, hurts, color)`, que cuenta las víctimas con
  el filtro del juego, explota y dibuja el anillo (`sendParticles` de polvo de color, 32 puntos a 2 bloques).
- **`ArcaneBolt.impact`**: muerde el muro y llama a `BoltBlast.explode` (hiere a aliados y jugadores).
- **`AllyBolt.impact`** (nuevo): `BoltBlast.explode` con la misma potencia (hiere solo a invasores).
- El empuje sigue siendo el del juego para todos (también a los del bando que lanza), como ya hacía el mago.

## Riesgos

- **El pirómano aliado se vuelve más fuerte**: hoy da 6 por bola; con la explosión, el blanco se lleva hasta 15 si
  está solo, y los de alrededor reciben su parte. Puede cambiar el equilibrio de Stonehill. Se mira jugando.
- **El empuje de la bola aliada** llega a los aliados y al jugador que estén a 2 bloques del impacto (sin daño).
- **Rendimiento**: una explosión por bola del pirómano (antes no explotaba) y una consulta de entidades más; el
  anillo, un solo mensaje. Medido abajo, en «Qué se hizo».

## Pruebas

- JUnit de `AreaDamage` (la fórmula en 0, 1 y 2 bloques; el reparto).
- GameTest `explosionSeReparte`: una explosión del mago con un aliado solo y otra con tres aliados a la misma
  distancia: cada uno de los tres pierde un tercio de lo que pierde el solo; el invasor de al lado, nada.
- GameTest `bolaAliadaHiereEnArea`: una bola del pirómano entre dos invasores y un aliado: los dos invasores pierden
  vida (repartida), el aliado no; sin bloques rotos ni fuego.
- Se ajustan `piromanoGuardaMuralla` (el daño por bola ya no es 6 exacto) y se comprueba que `bolaRespetaBando` y
  `bolaNoRompeNiQuema` siguen.

## Qué se hizo

2026-12-08, en la rama `feature/identidad-mago`. Se implementó lo del plan, con estos cambios tras la revisión de
Astra:

- **Recuento con la explosión real.** Las víctimas ya no se cuentan antes de `level.explode`, sino dentro del
  calculador (`BoltBlast.count`), la primera vez que el juego pide un daño, con `center()`, `radius()` y la fuente de
  la propia explosión, la consulta sin predicado del juego (sin espectadores), `ignoreExplosion`, la distancia, y solo
  las criaturas vivas y no invulnerables que `hurts` acepta (un jugador en creativo no se lleva parte del reparto).
- **Filtros positivos.** El área del mago hiere solo a tropas aliadas y jugadores; la del pirómano, solo a invasores.
  Aldeanos y animales ni se hieren ni cuentan en el reparto.
- **La bola aliada no empuja objetos** (`pushesObjects = false`): un marco o un cuadro empujados se caen (el juego los
  rompe en `BlockAttachedEntity.push`), y los aliados no rompen nada. La del mago empuja como el juego.
- **El anillo, un solo mensaje** (`unit/BlastRing.kt`, a los jugadores a 32 bloques) que dibuja el cliente
  (`client/BlastRingClient.kt`), en vez de 32 paquetes de partículas por jugador.
- **Pruebas más estrictas:** `explosionSeReparte` exige 6,25 exacto (la cifra del juego a 1 bloque) y 2,08 a cada uno
  de los tres, con un aldeano al lado que no se hiere; `bolaAliadaHiereEnArea` añade una tabla y un marco junto al
  impacto, y se comprobó que la prueba falla si la bola aliada empuja objetos; `piromanoGuardaMuralla` vuelve a exigir
  6 exacto por bola (la explosión ahí queda por debajo de 6 y sumadas serían 7 o más).

**Segunda revisión de Astra** (6 hallazgos, todos comprobados en el código del juego y aceptados):

- **Jugador en creativo o en pacífico:** `Player.hurtServer` no le hace nada (por `abilities.invulnerable`, o porque la
  explosión escala con la dificultad), pero `isInvulnerableTo` no lo cuenta: se llevaba parte del reparto. Ya no
  cuenta.
- **Equipos:** el juego salta a quien el equipo del proyectil no deja herir (`doTeamsAllowDamage`); el recuento
  también.
- **Soportes de armadura:** con `mobGriefing` (como viene una partida), la bola aliada los empujaba. Ya no.
- **`explosionSeReparte` con proyectiles de verdad:** caen al suelo cuatro, dos del mago y dos del pirómano, y el
  reparto exacto se mira en los dos bandos (antes la prueba llamaba a `BoltBlast` con su propio filtro). Con un
  jugador en creativo de verdad (en el mundo y con el cliente cargado: si no, el juego ya lo hace invulnerable) y un
  soporte de armadura junto a la bola aliada, con `mobGriefing`.
- **El comentario de `AllyBolt`:** la bola del Ghast rompe bloques solo con `mobGriefing` activado, no siempre.
- **La medida**, abajo.

Cada arreglo se comprobó quitándolo un momento: la prueba falla sin él (el marco se cae, el aliado solo pierde 3,125
con el creativo al lado, el soporte se mueve). Así salió que el soporte necesita unos ticks para moverse tras el
empuje, y que el jugador de `makeMockPlayer` no sirve (no está en el mundo).

De paso se arregló `escombrosSaltanDelMuro` (del commit anterior): vigila una caja enorme y contaba los escombros de
`magosAbrenElMuro`, que corre a la vez al lado (falló una vez, 15 escombros en vez de 6). Ahora solo cuenta los que
nacen en la cruz mordida.

Resultados (GameTest, 43 pruebas, 5 de 5 pasadas): `explosionSeReparte`, los solos pierden 6,25 (un aliado y un
invasor) y cada uno de los tres, 2,08, en los dos bandos; `bolaAliadaHiereEnArea`, los invasores pierden 6,0 (golpe
directo) y 1,7 (explosión); `piromanoGuardaMuralla`, 6,0 por bola.

**Medida** (2026-12-08 14:59, Windows, Stonehill, 240 s con `bastion medir`, servidor de desarrollo solo): 20,00
ticks/s, media 2,14 ms/tick, p95 4,24, peor 532,67. El mismo día, sin el daño en área: 2,13 y 1,90 ms (con el mago
propio) y 2,92 ms (el código de antes del mago): dentro de lo que varía este PC. No se contaron los impactos.
