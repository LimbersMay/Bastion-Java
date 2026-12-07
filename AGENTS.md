# Reglas de trabajo en Bastion (Java)

Se suman a las globales de Limbers (`~/.claude/CLAUDE.md`): sin subagentes (salvo Codex, abajo), sin atribución a
Claude (ni línea `Co-Authored-By` en los commits ni en los PR), nunca commit en `main` ni con `git add -A` o
`git add .` (archivos por nombre), y respuestas en español.

**Commits sin preguntar (Limbers, 2026-12-06):** en este proyecto los commits se hacen sin pedirle OK, con el resto
de reglas (rama propia, `./gradlew build` y GameTests en verde, revisión de Codex si hay código). **Push, PR y merge,
solo cuando él lo pida.**

## Codex (permitido por Limbers, 2026-12-06; reparto ampliado el mismo día)

En este proyecto se puede usar Codex (el plugin de Codex de Claude Code) como única excepción a «sin subagentes».
El reparto busca **ahorrar Opus**: Codex hace el trabajo pesado de leer e investigar, y Claude no lo repite.

- **Diseño (Astra: `--model gpt-6.2-astra --effort high`, solo lectura):** para cada pieza nueva, Astra lee
  Bedrock, las fuentes del juego y el código, y propone el plan (clases, pruebas, riesgos y preguntas para
  Limbers). Debe citar los archivos y líneas que leyó y el porqué de cada decisión, para poder comprobarlo sin
  repetir su investigación. Claude no hace un plan paralelo: comprueba el de Astra contra estas reglas (realismo,
  sin teletransportes, cifras del juego), se lo explica a Limbers en palabras llanas y **Limbers decide**.
- **Diagnósticos difíciles** (Astra, solo lectura): por ejemplo, picos de rendimiento.
- **Revisor** (Astra): antes de proponer un commit con código, Codex revisa los cambios. Lo que encuentre se
  comprueba antes de tocar nada, y se le cuenta a Limbers qué se arregló y qué se descartó.
- **Tareas sueltas y bien delimitadas** (Codex escribiendo): por ejemplo, portar un módulo de lógica pura de
  Bedrock con sus pruebas. Su trabajo se revisa y se prueba (`./gradlew build`) antes de juntarlo.
- **Claude:** comprueba los planes, habla con Limbers, escribe el pegamento con el juego, lanza pruebas y juego,
  mide y pone al día la documentación.
- **Los planes y revisiones de Astra se guardan** en [docs/planes/](docs/planes/), uno por pieza, con la fecha y
  lo que se hizo con ellos, para tenerlos de referencia (Limbers, 2026-12-06).
- **Cómo llamar a Astra.** El CLI está en `~/.local/bin/codex` (la terminal puede no tenerlo en el `PATH`). En
  segundo plano y con la salida a un archivo:
  `PATH="$HOME/.local/bin:$PATH" node ~/.claude/plugins/cache/openai-codex/codex/1.0.6/scripts/codex-companion.mjs task --fresh --model gpt-6.2-astra --effort high "$(cat encargo.md)" > salida.txt 2>&1`.
  La respuesta va tras la línea «Turn completed». **Una tarea a la vez:** dos a la vez fallaron.
  En el PC de Windows el plugin está en `C:/Users/limbe/.claude/plugins/...` (aunque la sesión corra con otro usuario)
  y el CLI en `C:/Users/limbe/AppData/Roaming/npm` (eso, en el `PATH`).
- **Cupo de Codex:** si dice «You've hit your usage limit», Limbers tiene dos cuentas. `tools/codex-cuenta.sh`
  (copia de `~/.local/bin/codex-cuenta`) guarda y cambia la sesión: `lista`, `usar <nombre>`, `nueva <nombre>`.
  Cambiar de cuenta es cosa suya: díselo y que lo haga él.
- **Codex no decide:** el diseño y las fases los decide Limbers. Las reglas de este archivo valen igual para lo
  que haga Codex: sin commits, push ni subidas de versión, y sin tocar el proyecto de Bedrock.

## Con Limbers

- No es experto en UI/UX ni en modding de Java. Explica en palabras llanas, da opciones con una recomendación y
  decide él.
- Lo que busca es **realismo**: que la invasión se sienta real. Ante dos soluciones, prefiere la que hace que las
  unidades actúen por sí mismas (colocar, picar, remar) frente a la que el juego hace por ellas (teletransportar,
  poner bloques mágicamente, empujar). Si no hay más remedio que hacer trampa, se dice y se pregunta.
- **Con la decisión tomada, el plan de Astra se implementa sin volver a preguntar** (Limbers, 2026-12-06). Solo se
  pregunta si hace falta de verdad: una trampa inevitable, una decisión de diseño nueva o algo que contradiga lo que
  él decidió. Las dudas de Astra se resuelven con la cifra del juego o de Bedrock, y se le cuenta después.
- **Cifras del juego por defecto** (2026-11-07): picar tarda lo que a un jugador con esa herramienta, los daños y
  alcances parten de vanilla o de Bedrock. Nada de factores inventados sin preguntar.
- **Solo los enemigos destruyen** (2026-12-06): ninguna unidad o arma aliada rompe ni quema bloques (el pirómano
  aliado dispara sin explosión ni fuego). La destrucción es de los invasores (picar, magos contra el muro).
- **Tras cada cambio en el juego, cierra el cliente de desarrollo que lanzaste y vuelve a lanzarlo** con la última
  versión, para que pruebe sin hacer nada (`./gradlew runClient --args="--quickPlayMultiplayer localhost:25565
  --username Limbers"`, con el servidor de desarrollo en marcha; ver «Al retomar» del ROADMAP). Si él abrió un
  juego por su cuenta, no lo cierres sin preguntar.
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
- Cada cambio que pueda pesar, medido con el banco de rendimiento antes y después.
- `./gradlew build` y las pruebas deben pasar antes de proponer un commit.

## Referencias

- Proyecto de Bedrock: `../Bastion` (solo lectura salvo que Limbers pida algo allí). En el PC de Arch de Limbers
  está en `../../addons/Bastion` (`~/Documents/sideProjects/Minecraft/addons/Bastion`).
- Lo aprendido en Bedrock: `../Bastion/docs/IA.md`. Investigación de rutas y escalada:
  `../Bastion/docs/refs/rutas-y-escalada.md`.
