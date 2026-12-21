# Fase 7: guerra progresiva y gran escala, en bloques

*2026-12-15. Plan de la fase entera; cada bloque tiene su plan detallado aparte cuando empieza.*

**Cómo va (2026-12-20):** A y B hechos ([techo.md](techo.md), [tope-y-ritmo.md](tope-y-ritmo.md)); E no hace falta por
ahora (el techo está hacia las 800 por bando y el tope es 400). El C (lugares) y el D (Ice Castle), hechos el
2026-12-20 ([lugares.md](lugares.md), [ice-castle.md](ice-castle.md)), con la revisión de cierre
([revision-fase-7.md](revision-fase-7.md)). **Fase cerrada a falta de que Limbers la juegue.**

La Fase 7 del [ROADMAP](../ROADMAP.md) son cuatro puntos:

- «lugares»: varios puntos que defender por mapa, con retirada entre ellos (pedido por Limbers en Bedrock);
- tope de unidades en el campo y reservas; presupuesto por oleada; ritmo por etapas;
- nivel de detalle: las unidades lejanas piensan menos;
- batallas más largas y con más unidades, para ver el techo; varios frentes (Ice Castle).

De Bedrock se mira `hunt` (parte). La regla de [PORTAR-DESDE-BEDROCK.md](../PORTAR-DESDE-BEDROCK.md) sigue valiendo:
**probar antes de portar**. Por eso la fase empieza midiendo, y el nivel de detalle se hace solo si la medida lo pide.

## Lo que se ha leído

| Dónde | Qué | Para qué |
|---|---|---|
| ROADMAP de Java, escena C (2026-11-07) | 400 unidades a 20 ticks/s; en terreno real con Lithium, 14 ms de media y p95 24 ms. **Nuestro código es el 2-3 % del tick**: lo que pesa es del juego (mover y chocar criaturas con el terreno, 13-25 %, y los chunks, 28-35 %) | El techo no está en nuestros directores. Un nivel de detalle que solo piense menos en `BattleDirector` no ganaría casi nada: tendría que frenar lo del juego (tareas y navegación de las criaturas lejanas). Antes, medir dónde está el techo |
| `debug.BattleScene`, `command.BastionCommands` | `/bastion escena batalla[-terreno] [por bando]` admite hasta 1.000 por bando, en filas de 20. El llano mide 111 de fondo y los defensores empiezan en la fila 86 | Con más de unas 400 por bando, los invasores nacerían encima de los defensores: el bloque A tiene que ensanchar la escena |
| `director.BattleDirector.tick` | Rejillas de 8 bloques, enemigo para una décima parte de las unidades por tick | Ya reparte el trabajo por turnos: escala bien con el número de unidades |
| `core.wave.WavePlan`, `game.SiegeGame` (`startWave`, `spawnDue`, `reinforce`) | La oleada entera sale por tandas fijas (`batchSize` cada `batchIntervalTicks`), sin tope en el campo. Los refuerzos aliados reponen hasta `minField` desde una reserva por oleada | El tope y la reserva de los invasores van aquí: la tanda sale solo si hay sitio en el campo |
| `core.map.MapDef` | Un solo castillo por mapa: puertas, puestos, patio (`rallyPoints`), torre (`keep`), salida, refuerzos | Los «lugares» son el cambio de formato más grande de la fase |
| `game.DefenseLines`, `core.morale`, `core.squad` | Capas de la defensa: campo, patio y torre | La retirada entre lugares continúa esta escalera: tras la torre de un lugar, el lugar amigo más cercano |
| `core.unit.Units` | Ninguna unidad tiene coste | Tampoco en Bedrock («el coste se añade en la Fase 4», nunca se añadió). Los costes son decisión de Limbers |
| Bedrock: `docs/ROADMAP.md` (Fases 4, 5 y 6), `docs/IA.md` («Primer paso de la Fase 4», «Coste en batallas grandes», «la caza») | El diseño de los lugares (zona, puestos, reunión, último reducto, guarnición, base principal; cuatro reglas comunes) y lo que quedó por decidir. El tope igual para los dos bandos con reserva por grupos. El ritmo por etapas. La regla de derrota | Lo que se porta como idea, no como código: allí nunca se hizo |
| Bedrock: `scripts/systems/hunt.ts`, `huntLogic.ts` | La caza: sin meta fija, quien no alcanza a nadie va a por el enemigo vivo más cercano; rastros compartidos por hasta 12 | En Java ya está casi todo (el invasor elige al más cercano, `HUNT_RADIUS`, y `WaveStall` de red de seguridad). Lo que falta, la «parte»: con varios lugares, que los invasores sin enemigo en el suyo vayan al siguiente lugar con defensores. Los rastros no hacen falta: lo hace el campo de flujo |
| `../Bastion/assets/worlds/` | **`Ice Castle 1.1.mcworld` (54 MB) ya está ahí**, y la carpeta de The Combat Castle. Bedrock no tiene mapa de Ice Castle (solo Stonehill, Old Fallen Castle, Combat Castle y la demo) | Limbers no tiene que descargar nada. El mapa de Ice Castle se hace desde cero, mirando el terreno |
| `SiegeGame.MAX_FLOW_CELLS` (4 millones) y `FLOW_BUDGET_NANOS` (4 ms por tick) | Los campos de flujo cubren la caja del mapa entera | En Ice Castle (castillo de 290 de alto, aldeas) la caja puede no caber: un campo por lugar |

## Bloques, en este orden

1. **Bloque A: el techo.** Antes de construir topes o niveles de detalle, saber dónde está el límite y qué lo pone.
   - Ensanchar la escena C para que quepan 600, 800 y 1.000 por bando sin nacer encima del otro bando, y medirla en
     terreno real (con Lithium, como en noviembre) con `/bastion medir` y Spark.
   - Una partida larga en Stonehill con oleadas más grandes (un multiplicador de depuración en `partida empezar`, que
     no toca el mapa), para ver el techo con muros, escaleras y campos de flujo, no solo en el llano.
   - Resultado: **el tope por bando** (las unidades con las que el servidor se mantiene a 20 ticks/s con el p95 por
     debajo de 40 ms, para dejar margen a los picos), y **qué lo pone** según Spark: si es lo del juego (moverse,
     chocar, navegación), el nivel de detalle tiene sentido; si son los chunks, no.
   - Pequeño en código, pero se mide con el PC despejado.
   - **Hecho el 2026-12-15** ([techo.md](techo.md)): 2.000 unidades en el llano y unas 1.000 en Stonehill van a 20
     ticks/s con el p95 por debajo de 30 ms. Tope de 400 por bando. Lo que pesa es del juego, no nuestro director.
2. **Bloque B: tope, reservas, presupuesto y ritmo** (`core.wave`, pruebas JUnit; y `SiegeGame`).
   - **Tope:** cada bando, como mucho N unidades en el campo (la cifra del bloque A). La oleada sale mientras haya
     sitio; lo que no cabe espera en la reserva y **entra por grupos** cuando caen los de delante, no de uno en uno.
     Los refuerzos aliados, igual.
   - **Presupuesto por oleada:** puntos que se gastan en unidades según su coste. Ajuste moderado según los aliados
     vivos y los jugadores, si Limbers lo quiere (abajo).
   - **Ritmo por etapas:** escaramuza, choque fuerte, respiro y nuevo empuje dentro de cada oleada.
   - **Regla de derrota** (abierta desde Bedrock): perder también sin aliados ni reservas, si Limbers lo quiere.
   - Los mapas de hoy sin estos campos siguen saliendo igual (prueba JUnit). GameTests: «nunca más de N invasores en
     el campo» y «la reserva entra por grupos al caer los de delante». Grande: toca la partida.
   - **Hecho el 2026-12-15** ([tope-y-ritmo.md](tope-y-ritmo.md)), con las decisiones de Limbers de abajo. Falta que lo
     juegue.
3. **Bloque C: lugares** (`core.map`, `core.morale`, `game.DefenseLines`, `BattleDirector`).
   - Formato: cada mapa declara sus lugares (castillo, aldea, torre de vigía...), cada uno con su zona, sus puestos, su
     punto de reunión, su último reducto si lo tiene y su guarnición; uno es la base principal. **Los mapas de hoy son
     un mapa con un solo lugar**, convertido al leerlo: no se reescriben y se comportan igual (lo comprueban las
     pruebas).
   - Las cuatro reglas de Bedrock: defender su lugar sin salir de su zona; aguantar en desventaja (en Java ya lo hacen
     los puestos); si los superan, retirarse dentro de su lugar y luego, **andando**, al lugar amigo más cercano que aún
     tenga tropas o a la base principal; y los refuerzos, al lugar que más los necesite.
   - La parte de `hunt`: los invasores sin enemigo en su lugar van al siguiente lugar con defensores (un campo de flujo
     hacia él), en vez de quedarse en el patio vacío.
   - La zona de intrusos, por lugar.
   - GameTest con una estructura pequeña de dos lugares: «los aliados superados en A llegan andando a B» y «los
     invasores van tras ellos». Grande.
4. **Bloque D: Ice Castle y varios frentes.**
   - Convertir el mundo (`tools/mundo.sh convertir`), su copia limpia y mirar el terreno: aldeas, accesos, dónde
     defender y por dónde atacar.
   - Su mapa en JSON con lugares (aldeas y castillo) y varios frentes de invasores, con el tope y el ritmo del bloque
     B.
   - Campos de flujo por lugar si la caja entera no cabe (el «plan grueso por zonas» de
     [ARQUITECTURA.md](../ARQUITECTURA.md)): entre lugares, el camino grueso; dentro, el campo fino.
   - La batalla larga de la fase, medida.
   - **Hecho el 2026-12-20** ([ice-castle.md](ice-castle.md)): dos puertas que caen cada una por su cuenta, cuatro
     lugares, la nieve fina y las alfombras con su altura real en los campos. No hizo falta partir el campo por lugar:
     las tablas van por páginas y solo ocupan lo que se pisa. 600 s de Ice Castle, a 20 ticks/s con 2,44 / 6,23 / 47 ms
     (media, p95 y peor tick) y hasta 85 invasores en pie.
5. **Bloque E, solo si A o D lo piden: nivel de detalle.** Las unidades lejanas a todos los jugadores piensan menos:
   sus tareas y su navegación del juego, cada pocos ticks en vez de en cada uno, y el director les busca enemigo con
   menos frecuencia. Sin teletransportes ni atajos: siguen andando y peleando, solo deciden más despacio. Si el
   bloque A dice que el techo son los chunks y no las criaturas, no se hace y se apunta por qué.
   - **Cerrado sin hacer** (2026-12-20): con Ice Castle a 2,3 ms por tick, tampoco el bloque D lo pide.
   - **No hace falta por ahora** (2026-12-15, [techo.md](techo.md)): con el tope de 400, Stonehill ×12 va a 7 ms por
     tick. Lo que pesa con miles de unidades sí son las criaturas (tareas, rutas, choques y empujones); si Ice Castle
     pide más de 400 por bando, se hace con eso.

Cada bloque grande (B, C, D y E), con su plan aparte, su GameTest, las 5 pasadas (`tools/gametest-5.sh`) y la medida
con el PC despejado. La revisión, una vez al final de la fase. Al final de cada bloque jugable (B en Stonehill, C y D
en Ice Castle), Limbers lo juega.

## Lo que decide Limbers

Cifras que no existen en el juego ni en Bedrock, o cosas que cambian cómo se juega. Cada una con la recomendación.
**Las del bloque B, decididas el 2026-12-15, y las del C, el 2026-12-20: todas, las recomendadas.**

| Bloque | Pregunta | Recomendación |
|---|---|---|
| B | **Coste de cada unidad** para el presupuesto | Soldado 1; arquero y mago 2 (en Bedrock los magos estaban topados a 1 de cada 4, y los dos atacan de lejos o abren el muro). Llevar escaleras o barco, sin coste extra |
| B | **¿El presupuesto cambia con los aliados vivos y los jugadores?** | Sí, con moderación: como mucho un 20 % arriba o abajo |
| B | **Cómo es el ritmo** dentro de la oleada | Cuatro etapas: escaramuza (una parte pequeña), choque fuerte (la mayor), respiro sin salidas (unos 20-30 s) y nuevo empuje con el resto |
| B | **¿Se pierde también sin aliados ni reservas?** | Sí: con lugares, quedarse sin tropas es perder la guerra aunque queden vidas |
| C | Las órdenes del jugador (retirada, ataque), ¿a todo el mapa o al lugar donde está? | Al lugar donde está el jugador; fuera de todos, a todos |
| C | ¿Cuándo «aún tiene tropas» un lugar? | Por fuerza frente a los invasores cercanos, como ya mide la moral, no por número a secas |
| C | ¿Se recupera un lugar caído? | No durante la oleada; en el descanso, los aliados vuelven a sus lugares (como hoy vuelven a sus puestos) |

El tope por bando no se pregunta: sale de la medida del bloque A.

## Riesgos

- **Ice Castle es enorme** (54 MB, castillo de 290 de alto): convertirlo, cargar sus chunks y calcular sus campos puede
  pesar más que la batalla. Por eso el bloque D mide antes de jugar, y los campos van por lugar.
- **Los lugares tocan casi todo** (moral, puestos, refuerzos, intrusos, órdenes, formato del mapa). La conversión
  automática de los mapas de hoy, con pruebas, es lo que evita romper Stonehill y Old Fallen Castle.
- **Retirarse a otro lugar es una caminata larga**: tiene que salir andando por el terreno real (`WalkTo`, campo de
  andar hacia el lugar), sin teletransporte. Si no hay camino, se dice y se pregunta.
