# Reglas de trabajo en Bastion (Java)

Se suman a las globales de Limbers (`~/.claude/CLAUDE.md`): sin subagentes ni workflows (salvo Codex como revisor,
abajo), sin atribución a Claude (ni línea `Co-Authored-By` en los commits ni en los PR), nunca commit en `main` ni
con `git add -A` o `git add .` (archivos por nombre), y respuestas en español.

**Commits sin preguntar (Limbers, 2026-12-06):** en este proyecto los commits se hacen sin pedirle OK, con el resto
de reglas (rama propia, `./gradlew build` y GameTests en verde, y la revisión de Astra al cerrar un bloque grande).
**Push, PR y merge, solo cuando él lo pida.**

## Modelos y reparto (Limbers, 2026-12-06)

La cuenta de Claude de este proyecto tiene cupo de sobra y la de Codex, mucho menos: el diseño y el código los hace
Claude, y Astra revisa.

- **Modelo principal: Fable 5.2 con esfuerzo `high`**, que diseña e implementa en la misma sesión (cada traspaso
  entre modelos pierde detalle). Si el cupo aprieta, Opus 5.5 con `/model`.
- **El proceso, según el tamaño del cambio** (Limbers, 2026-12-08: «vamos demasiado lento y sin plan»):
  - **Pequeño** (arte, cifras, datos de mapas, textos, documentación): `./gradlew build` con las pruebas una vez y
    commit. Sin plan escrito, sin Astra, sin medida y sin las 5 pasadas.
  - **Grande** (IA, rutas, partida, algo que pueda pesar): plan escrito, GameTest, 5 pasadas y medida. Astra revisa
    **una sola vez, al final del bloque**, no en cada pieza, y se le piden solo errores reales.
  - **Se mide solo si se toca IA o rutas, y con el PC despejado** (sin Chrome ni Notion tirando de la CPU: el
    2026-12-08 ensuciaron la medida con ticks de 100-500 ms).
  - **Cada sesión empieza con un plan corto a la vista**, el de «Para la próxima sesión» del ROADMAP, y se sigue. Lo
    que aparezca por el camino se apunta y se le cuenta a Limbers, en vez de perseguirlo sin más.
- **Plan escrito, sin parada para aprobarlo** (Limbers, 2026-12-07), en los cambios grandes. Claude lee Bedrock, las
  fuentes del juego y el código antes de escribir nada, y deja el plan en `docs/planes/`: clases, pruebas, riesgos,
  y los archivos y líneas que leyó con el porqué de cada decisión. Lo comprueba contra estas reglas (realismo, sin
  teletransportes, cifras del juego) y lo implementa. **Solo pregunta lo que es decisión de Limbers:** una trampa
  inevitable, una cifra que no existe en el juego ni en Bedrock, o algo que cambie cómo se juega. La parada para
  que juegue al final de cada bloque se mantiene.
- **Sin workflows ni subagentes de Claude** (Limbers, 2026-12-06). El único que se usó, la revisión del bloque A de
  la Fase 4, fueron 9 agentes, 14 minutos y unos 820.000 tokens. Si algo parece necesitarlo de verdad, se pregunta
  antes y se dice el coste.
- **Revisor: Astra** (Codex, solo lectura), al final de cada bloque grande (arriba). Se le pide que mire errores, estas
  reglas y rendimiento, con archivo y línea. Lo que encuentre se comprueba antes de tocar nada, y se le cuenta a
  Limbers qué se arregló y qué se descartó.
- **Mientras se mide, nada más en marcha:** ni Astra, ni otro `./gradlew`, ni búsquedas pesadas. Solo hay un
  servidor de desarrollo, y lo que corre a la vez en el mismo PC ensucia los ticks lentos de la medida.
- **Astra no decide:** el diseño y las fases los decide Limbers. Las reglas de este archivo valen igual para lo que
  haga: sin commits, push ni subidas de versión, y sin tocar el proyecto de Bedrock.
- **Los planes y revisiones se guardan** en [docs/planes/](docs/planes/), uno por pieza, con la fecha y lo que se
  hizo con ellos, para tenerlos de referencia (Limbers, 2026-12-06).

### Cómo llamar a Astra

Astra (`--model gpt-6.2-astra --effort high`) hizo también los planes hasta el 2026-12-06 (los que hay en
`docs/planes/`); desde entonces solo revisa, salvo que Limbers pida otra cosa.

- **La orden.** El CLI está en `~/.local/bin/codex` (la terminal puede no tenerlo en el `PATH`). En segundo
  plano y con la salida a un archivo:
  `PATH="$HOME/.local/bin:$PATH" node ~/.claude/plugins/cache/openai-codex/codex/1.0.6/scripts/codex-companion.mjs task --fresh --model gpt-6.2-astra --effort high "$(cat encargo.md)" > salida.txt 2>&1`.
  La respuesta va tras la línea «Turn completed». **Una tarea a la vez:** dos a la vez fallaron.
  En el PC de Windows el plugin está en `C:/Users/limbe/.claude/plugins/...` (aunque la sesión corra con otro usuario)
  y el CLI en `C:/Users/limbe/AppData/Roaming/npm` (eso, en el `PATH`).
- **Cupo:** si dice «You've hit your usage limit», Limbers tiene dos cuentas. `tools/codex-cuenta.sh` (copia de
  `~/.local/bin/codex-cuenta`) guarda y cambia la sesión: `lista`, `usar <nombre>`, `nueva <nombre>`. Cambiar de
  cuenta es cosa suya: díselo y que lo haga él.

## Con Limbers

- No es experto en UI/UX ni en modding de Java. Explica en palabras llanas, da opciones con una recomendación y
  decide él.
- Lo que busca es **realismo**: que la invasión se sienta real. Ante dos soluciones, prefiere la que hace que las
  unidades actúen por sí mismas (colocar, picar, remar) frente a la que el juego hace por ellas (teletransportar,
  poner bloques mágicamente, empujar). Si no hay más remedio que hacer trampa, se dice y se pregunta.
- **Con la decisión tomada, el plan aprobado se implementa sin volver a preguntar** (Limbers, 2026-12-06). Solo se
  pregunta si hace falta de verdad: una trampa inevitable, una decisión de diseño nueva o algo que contradiga lo que
  él decidió. Las dudas del plan se resuelven con la cifra del juego o de Bedrock, y se le cuenta después.
- **Cifras del juego por defecto** (2026-11-07): picar tarda lo que a un jugador con esa herramienta, los daños y
  alcances parten de vanilla o de Bedrock. Nada de factores inventados sin preguntar.
- **Solo los enemigos destruyen** (2026-12-06): ninguna unidad o arma aliada rompe ni quema bloques (la bola del
  pirómano aliado explota para hacer daño en área, pero sin romper bloques ni prender fuego, 2026-12-08). La
  destrucción es de los invasores (picar, magos contra el muro).
- **El daño en área se reparte** entre los que alcanza (Limbers, 2026-12-08), en los dos bandos: la cifra del juego
  dividida entre las víctimas, no la cifra entera a cada una.
- **Tras cada cambio en el juego, reinicia solo el servidor de desarrollo** con la última versión (Limbers,
  2026-12-11). El cliente de desarrollo vuelve a entrar solo (`client/DevReconnect.kt`: lo intenta cada 3 s), así
  que Limbers sigue jugando sin pulsar nada. Cierra y vuelve a lanzar el cliente solo si cambia algo del cliente
  (modelos, texturas, animaciones, `src/client`), o si no está abierto: `./gradlew runClient
  --args="--quickPlayMultiplayer localhost:25565 --username Limbers"`, con el servidor en marcha (ver «Al retomar»
  del ROADMAP). Si él abrió un juego por su cuenta, no lo cierres sin preguntar.
- Juega en **Arch Linux**. Cualquier instrucción de instalación o de ejecución es para Linux. Desarrollar en Windows
  también vale: este repo se creó desde Windows.

## Al empezar una sesión

1. Lee [docs/ROADMAP.md](docs/ROADMAP.md), «Dónde nos quedamos».
2. Si vas a tocar IA o rutas, lee [docs/ARQUITECTURA.md](docs/ARQUITECTURA.md) y lo que corresponda de
   [docs/PORTAR-DESDE-BEDROCK.md](docs/PORTAR-DESDE-BEDROCK.md).
3. Comprueba la versión fijada de Minecraft, Fabric y las librerías (`gradle.properties`, cuando exista). **No
   subas de versión sin preguntar:** cada subida puede romper Mixins y APIs.

## Al terminar una sesión

- Actualiza «Dónde nos quedamos» en [docs/ROADMAP.md](docs/ROADMAP.md): fecha, qué se hizo, qué se midió y qué
  sigue.
- Lo que se mida (ticks/s, ms por tick, unidades) se apunta con fecha, versión y cómo se midió, como en el proyecto
  de Bedrock.
- Haz el commit (archivos por nombre). Formato: `<type>(<scope>): <subject>`, cuerpo y pie.

## Código

- **Kotlin**, con la lógica de juego **separada del juego**: el cálculo (rutas, grupos, moral...) va en clases sin
  dependencias de Minecraft, con pruebas JUnit rápidas. El «pegamento» con el juego va aparte. Es lo que mejor
  funcionó en Bedrock (`*Logic.ts`).
- Comentarios y documentación en **español**. Nombres de código en inglés, como en el proyecto de Bedrock.
- **Mixins solo cuando no haya otra vía:** primero la API de Fabric o subclases (`Goal`, `PathNavigation`,
  `NodeEvaluator` propios). Cada Mixin, con un comentario de por qué hace falta.
- Nada de teletransportes para mover tropas, salvo como último recurso registrado en el log. En Bedrock eran la
  norma, y aquí son la excepción.

## Pruebas y medidas

- Cada comportamiento nuevo, con su **GameTest**: una estructura pequeña y un criterio de éxito («el invasor llega
  arriba en 30 s»). Ver [docs/PRUEBAS-Y-MEDIDAS.md](docs/PRUEBAS-Y-MEDIDAS.md).
- Cada cambio que pueda pesar (IA, rutas), medido con el banco de rendimiento antes y después, con el PC despejado.
- `./gradlew build` y las pruebas deben pasar antes de proponer un commit.

## Referencias

- Proyecto de Bedrock: `../Bastion` (solo lectura salvo que Limbers pida algo allí). En el PC de Arch de Limbers
  está en `../../addons/Bastion` (`~/Documents/sideProjects/Minecraft/addons/Bastion`).
- Lo aprendido en Bedrock: `../Bastion/docs/IA.md`. Investigación de rutas y escalada:
  `../Bastion/docs/refs/rutas-y-escalada.md`.
