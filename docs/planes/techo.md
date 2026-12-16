# Fase 7, bloque A: el techo de unidades

*2026-12-15. Plan de la fase en [fase-7.md](fase-7.md). Hecho y medido el mismo día.*

Antes de poner un tope o de hacer que las unidades lejanas piensen menos, saber cuántas aguanta el servidor y qué lo
frena.

## Lo que se cambió

- **La escena C se ensancha** (`debug.BattleScene`): hasta 200 por bando es la de siempre; con más, como mucho 10 filas
  por bando y tantas columnas como hagan falta, con una puerta de 6 por cada 20 columnas. Antes, con más de unas 400
  por bando, los invasores nacían encima del muro y de los defensores. `/bastion escena batalla <por bando>` admite
  hasta 1.000.
- **`/bastion partida empezar <mapa> <veces>`** (`core.map.MapScale`, con su prueba JUnit): las oleadas, las tandas, la
  tropa de brecha y los refuerzos multiplicados, sin tocar el mapa. Es para medir, no una dificultad.

## Cómo se midió

Mod 0.0.1, MC 26.3, servidor de desarrollo (`runServer`, con Lithium) en el PC de Windows de esta sesión, **sin
jugadores conectados**. PC despejado: se cerraron Chrome, uTorrent Web, Bing Wallpaper y Spotify; quedó VS Code. Las
órdenes, por un archivo que lee el servidor (`tail -f run/bastion.in | ./gradlew runServer`; en Windows no hay
`mkfifo`).

- **Llano:** la escena en el cielo (`execute positioned 1000 200 1000 rotated 0 0 run bastion escena batalla <n>`), con
  sus chunks cargados a la fuerza (`forceload add 880 990 1120 1130`), y `/bastion medir 60` nada más montarla. Script:
  `run/serie-escena.sh` (fuera del repositorio).
- **Partida:** Stonehill recién repuesto, `/bastion partida empezar stonehill <veces>`, las oleadas 1 y 2 saltadas con
  `/bastion partida descanso` y `/bastion medir 180` al empezar la 3 («Gran ofensiva»). Script: `run/serie-partida.sh`.
- **Qué pesa:** un perfil local con JFR (`jcmd <pid> JFR.start duration=45s settings=profile`) de la batalla de 1.000
  por bando, contando las muestras del hilo del servidor. Spark sube el informe a internet; JFR no.

## Resultados

**Llano** (los invasores caen todos en el minuto; la medida incluye el final, más tranquilo):

| Por bando | Ticks/s | ms por tick: media / p95 / peor | Al final |
|---|---|---|---|
| 200 | 20,00 | 4,16 / 7,44 / 29,7 | 0 invasores, 118 defensores |
| 400 | 20,00 | 6,33 / 11,28 / 19,6 | 0 y 235 |
| 600 | 20,00 | 9,54 / 16,65 / 25,3 | 1 y 347 |
| 800 | 20,00 | 13,27 / 23,12 / 123 (el guardado del mundo, 104 ms) | 2 y 447 |
| 1.000 | 20,00 | **15,56 / 27,89 / 50,9** | 0 y 596 |

**Stonehill, tercera oleada** (muro, brecha, escaleras, campos de flujo y refuerzos):

| Oleadas | Unidades en pie | Ticks/s | ms por tick: media / p95 / peor |
|---|---|---|---|
| ×8 | unas 460 (374 invasores y 85 aliados al final) | 20,00 | 10,54 / 15,70 / 38,7 |
| ×12 | unas 980 (849 y 142) | 20,00 | **18,69 / 24,57 / 67,2** (el guardado, 49 ms) |

**Qué pesa, con 2.000 unidades** (JFR, 1.617 muestras del hilo del servidor; una muestra puede contar en varias
filas):

| Qué | Parte del tick |
|---|---|
| Las tareas de las criaturas del juego (`GoalSelector`) | 26 % |
| Buscar rutas (`PathNavigation`, `PathFinder`) | 19 % |
| Moverse y chocar con los bloques | 16 % |
| Empujarse entre criaturas | 16 % (el método que más gasta: `collectPushableEntities`, 12 %) |
| Chunks y guardado | 5 % |
| Mandar las entidades a los clientes (sin jugadores) | 2,5 % |
| Nuestro director (`BattleDirector.tick`) | 3,9 % |

## Conclusiones

- **El techo no está cerca:** 2.000 unidades en el llano y unas 1.000 en Stonehill van a 20 ticks/s, con el p95 por
  debajo de 30 ms. Al ritmo de Stonehill (unos 0,025 ms de p95 por unidad), el p95 llegaría a 40 ms hacia las 1.600
  unidades: **unas 800 por bando**.
- **El tope por bando es 400** (`core.wave.FieldCap.DEFAULT`), la mitad del techo: deja sitio a los jugadores
  conectados (mandarles las entidades cuesta más con alguien mirando) y al cliente, que en el PC de Limbers corre en la
  misma máquina. Es la cifra que buscaba Bedrock: batallas de 400 por bando.
- **El bloque E (nivel de detalle) no hace falta ahora.** Con el tope, Stonehill ×12 va a 7 ms por tick (bloque B). Lo
  que pesa con miles de unidades es del juego (tareas, rutas, choques y empujones, unos dos tercios), no nuestro
  director (4 %). Si un mapa grande (Ice Castle) quiere más de 400 por bando, la palanca es esa: que las criaturas
  lejanas de todos los jugadores ejecuten sus tareas y busquen ruta cada pocos ticks.
- **Los picos de más de 50 ms son el guardado automático del mundo** (104 y 49 ms), no la batalla.
- **Falta medirlo en el PC de Limbers** (Arch Linux), con él conectado y mirando la batalla.
