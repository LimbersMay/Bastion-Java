# Plan: el pirómano aliado (Fase 3)

Plan de diseño hecho por Astra (Codex, `gpt-6.2-astra`, high, solo lectura) el 2026-12-06, comprobado por Claude.
Las rutas y líneas citadas son del momento en que se escribió.

## Decisión de Limbers (2026-12-06)

- **Los aliados no destruyen el castillo; solo los enemigos.** El pirómano dispara como en Bedrock: daño directo,
  sin explosión ni fuego. La bola de fuego que se lleva bloques del muro será la de los magos invasores (Fase 4).

## Comprobación de Claude

- Cumple la decisión: proyectil propio sin explosión ni fuego, con `mobGriefing` en cualquiera de sus valores.
- Cifras de Bedrock (daño 6 del proyectil, golpe 2, cadencia de 3-4 s, alcance 32 y 40 tras la brecha, velocidad
  1,6) y del juego (carga del Ghast: aviso a los 10 ticks y suelta a los 20). Sin teletransportes: si lo apartan,
  vuelve andando a su puesto; los puestos que haya que cambiar se cambian en el mapa.
- «Flota» quiere decir que no se hunde en el agua (`minecraft:behavior.float` de Bedrock).
- **Estado:** implementado el 2026-12-06, cuando Limbers lo pidió (ver «Qué se hizo»).

## Qué se hizo (Claude, 2026-12-06)

- Como en el plan: `AllyBolt` (bola propia sin explosión ni fuego, 6 de daño, 1,6 bloques por tick), `Pyromancy`
  (salida y línea de tiro), `PyromancerFireballGoal`, `AllyPyromancer`, `Ranged.breachRadius` y `Battle.breached`;
  skins `ally_wizard_0..3` como `ally_pyromancer_0..3`.
- **Cambios sobre el plan:** se reutiliza `ArcherTiming` (la carga del Ghast dura lo mismo que tensar el arco) en vez
  de un `PyromancerTiming`; sin el grito del Ghast a los 10 ticks (en una persona sonaba raro): al soltar, el sonido
  del Blaze; sin la etiqueta `redirectable_projectile`; el fuego amigo se prueba con un soldado (los jugadores de
  prueba no están en el mundo), y el alcance de 40 tras la brecha con JUnit (la estructura de prueba mide 23 bloques).
- **Stonehill:** el pirómano de la torre hizo 1 bola en la oleada 1, como predijo el plan; se movió al lado del
  arquero del patio (-312.5, 129, 208.5). El del pasaje, a la casilla de al lado del arquero (-310.5, 128, 202.5).
- **Revisión de Astra:** 8 puntos, 7 arreglados (ver el ROADMAP); el de los puestos al recargar el mundo, descartado
  por ahora porque afecta a todos los defensores y la partida tampoco sobrevive a una recarga.



## Plan de Astra

**Usaría un proyectil propio, `bastion:ally_bolt`.** Es lo que dispara el pirómano de Bedrock. Tiene aspecto de bola de Ghast, vuela recto y hace **6 de daño directo**. El **2** de la ficha corresponde al golpe cuerpo a cuerpo. La bola desaparece al primer choque, sin explosión ni incendio. Así se conserva el comportamiento original y la puerta de roble de Stonehill queda a salvo. `catalog.ts:91–103`, `ally_wizard.json:1117–1123`, `ally_bolt.json:17–42`, `stonehill.json:31–35`.

### 1. Diseño por archivo

| Archivo | Cambio propuesto |
|---|---|
| `core/…/unit/Units.kt` | Conservar `Role.CASTER`, vida base **60** (30 de Bedrock × 2 de Java, con la variación al nacer), golpe **2**, velocidad **0,24**, vara de blaze y cuatro skins. Darle `Ranged(3.0, 4.0, 32.0, 6.0)` y un alcance tras brecha de **40**. Ajustar la validación que hoy exige que todo tirador sea arquero. El mago invasor puede seguir sin ataque implementado. `Units.kt:14–21,39–45,55–77`, `SiegeUnit.kt:42–52`. |
| `core/…/unit/PyromancerTiming.kt` | Lógica pura para decidir cuándo empieza la carga y cuándo puede soltar. Recibe el tick, el intervalo y si conserva tiro. Cambiar de blanco cancela la carga y conserva la espera desde el último disparo, para impedir dos bolas seguidas. Modelo de cadencia existente en `ArcherTiming.kt:11–22`. |
| `unit/AllyPyromancer.kt`, `unit/ai/PyromancerFireballGoal.kt` | Subclase de `Defender`. Flota, vuelve **andando** si lo apartan de su puesto y, una vez allí, gira, carga y dispara. El regreso tiene prioridad sobre el tiro. Fuera de batalla busca invasores visibles. En batalla manda el director. `AllyArcher.kt:16–41`, `GuardPostGoals.kt:36–54`, Bedrock `docs/IA.md:282–284`. |
| `unit/AllyBolt.kt`, `BastionEntities.kt`, `BastionClient.kt` | Derivar la bola de `Fireball`, registrar su tipo por separado y usar el renderer vanilla de objeto luminoso con carga ígnea. Registrar al **pirómano** en `BastionEntities.ALL` para que nazca tanto en la guarnición como en los refuerzos. Basta con las clases del juego y Fabric. `Fireball.java:18–32,68–70`, `EntityRenderers.java:129`, `BastionEntities.kt:21–50`, `SiegeGame.kt:179–185,332–343`. |

### 2. Proyectil y tiro limpio

- **Impacto.** Portar los valores del `ally_bolt` de Bedrock: caja **0,5 × 0,5**, velocidad inicial **1,6 bloques/tick**, gravedad **0**, inercia **1** en aire y agua, dispersión **0**, daño fijo **6** antes de armadura y empuje normal al acertar. En Java, inicializar la velocidad explícitamente, poner aceleración a cero y sobrescribir ambas inercias. Usar daño de proyectil e impedir que la bola prenda, incluso en el choque con madera o TNT. Conservar la posibilidad de devolverla de un golpe mediante la etiqueta vanilla `redirectable_projectile`. `ally_bolt.json:17–42`, `AbstractHurtingProjectile.java:72–96,102–120,141–155`, `DamageSources.java:230`, `Player.java:1001–1006`.
- **Por qué descartar `LargeFireball`.** El Ghast usa potencia **1**. Su bola aplica **6** al contacto y además llama a `explode`. Con `mobGriefing=true` puede romper bloques y prender fuego. Con la regla desactivada conserva la explosión sobre entidades. Poner potencia cero aún pasa por esa ruta. El proyectil aliado puede resolver el impacto directamente, con la regla del mundo en cualquiera de sus dos valores. `Ghast.java:45–47`, `LargeFireball.java:31–49`, `ServerLevel.java:1227–1236`, `ServerExplosion.java:234–246`.
- **Tiro limpio.** Usar el mismo origen para decidir y disparar: a la altura de los ojos menos **0,2** (adaptación del desplazamiento de Bedrock), hacia el centro del cuerpo. Trazar un segmento hasta el blanco contra formas de colisión y comprobar qué entidad intercepta primero. Así una almena bajo la línea de los ojos o el arquero del puesto compartido pueden tapar el tiro. Revalidarlo al soltar. El Ghast materializa la bola **4 bloques** por delante, distancia que en una muralla permitiría saltarse el parapeto. `ally_bolt.json:35–40`, `Ghast.java:361–374`, `ProjectileUtil.java:63–83`.
- **Fuego amigo.** Extraer de `Archery.kt` la etiqueta de bando y la identificación de jugadores como aliados. Si alguien se cruza *después* del disparo, la bola choca, desaparece y lo protege también de daño y empuje. Conservar el bando de lanzamiento aunque desaparezca el tirador o alguien desvíe la bola. El filtro actual solo reconoce `AbstractArrow`. `Archery.kt:91–122`, `Projectile.java:317–329`.

### 3. Cadencia, alcance y director

**Un disparo cada 60–80 ticks** (3–4 s de Bedrock), a **32 bloques antes de la brecha y 40 después**, medidos en 3D. Bedrock cambia de patrulla a combate al abrirse la puerta. `SiegeGame` debe comunicar ese estado a `Battle` tanto al iniciar con una puerta ya abierta como al producirse la brecha. Para anunciar el tiro, adoptaría la carga del Ghast: aviso en el tick **10** y suelta en el **20**, incluidos en el intervalo. `ally_wizard.json:19–38,80–99`, `scripts/systems/allies.ts:5–14`, `SiegeGame.kt:164–167,282–286`, `Ghast.java:351–375`.

En `Battle.kt`, generalizar `archerTarget` para recibir la comprobación de tiro de cada arma. Conservar el invasor actual mientras siga expuesto. Si se tapa, elegir en la rejilla el más cercano con tiro limpio. Sin candidato, el pirómano espera. La ficha `ranged` también hace que quede fuera del recuento y de la selección de `GuardSortie`, y que sus refuerzos pidan un puesto alto libre o vayan al patio. `Battle.kt:55–58,194–213,263–283,314–320`, `SiegeGame.kt:332–343`.

### 4. Skins

Usaría **las cuatro** `ally_wizard_0..3.png` de Bedrock, copiadas en Java como `assets/bastion/textures/entity/ally_pyromancer_0..3.png`. Son cuatro PNG de 64 × 64 del mismo personaje que el catálogo llama «Pirómano aliado». El renderer ya forma la ruta con el ID de ficha y elige la variante guardada al nacer. `catalog.ts:91–103`, `ally_wizard.entity.json:9–16`, `BastionClient.kt:16`, `SiegeUnitRenderer.kt:27–36,43–44`.

### 5. Pruebas de aceptación

| Prueba | Estructura y criterio de éxito |
|---|---|
| **JUnit de ficha y cadencia** | Verificar golpe **2** y proyectil **6** por separado, los límites **32/40**, primera suelta tras **20 ticks de carga**, intervalos de **60/80** en ambos extremos y cancelación al perder el tiro sin adelantar la siguiente suelta. Extender `UnitsTest.kt:23–40` y seguir `ArcherTimingTest.kt:12–30`. |
| **GameTest de puesto y director** | Plataforma, parapeto y dos invasores inmóviles, el cercano tapado y el lejano expuesto. En **200 ticks** debe acertar al menos dos veces al expuesto desde arriba. Al cerrar el hueco, cero nuevas sueltas. Al abrirlo, reanuda. En un pasillo recto con blanco a **36 bloques**, solo abre fuego tras brecha. Modelo en `BastionGameTest.kt:241–254,294–310`. |
| **GameTest de impacto y castillo** | Disparar una bola real contra un blanco sin armadura junto a otro: el primero pierde **6**, el segundo conserva su vida. Repetir contra tablones y TNT con `mobGriefing` activado y desactivado. Deben quedar los bloques, sin fuego ni TNT cebada, y desaparecer la bola. |
| **GameTest de aliados y guardia** | Cruzar un soldado y, por separado, un jugador delante de una bola ya en vuelo. Comprobar vida y posición intactas, proyectil retirado y enemigo de detrás ileso. En la escena de salida, el pirómano permanece en su puesto y tampoco cuenta como el soldado que debe quedarse guardando. Modelo en `BastionGameTest.kt:266–281,466–479`. |

### 6. Coste y puestos de Stonehill

Mantendría la selección repartida en el ciclo actual de **10 ticks** y la caché de tiro de **5 ticks** para el mismo blanco. El coste a vigilar es recorrer candidatos a 40 bloques cuando todos están tapados. Filtrar primero por bando, vida y distancia 3D, y después comprobar bloques y entidades. Medir antes y después con `/bastion medir 120` en la oleada 2, anotando unidades, media, p95 y peor tick. La referencia registrada es **1,39 ms de media, p95 2,68 ms, peor 37 ms**. `Battle.kt:297–319`, `ArcherBowGoal.kt:48–64,108`, `docs/ROADMAP.md:27–31`.

**Dejaría el primer pirómano en la torre durante una partida de comprobación.** El arquero registró cero flechas incluso a 28 bloques. Eso acredita el problema en la puerta, pero el pirómano tiene otro alcance y trayectoria. Contaría por puesto los invasores en alcance, tiros tapados, sueltas y aciertos antes y después de la brecha. Si la torre sigue sin cubrir la subida ni el pasaje, cambiaría **su punto inicial para la siguiente partida** a una casilla comprobada del patio con vista al acceso. Para el segundo, probaría una casilla contigua libre: hoy nace exactamente encima del arquero. Ambas coordenadas nuevas deben verificarse en el mundo. `docs/ROADMAP.md:45–46,57–58`, `stonehill.json:59–62,81–84`.

Plan elaborado en solo lectura. Las pruebas y las medidas del pirómano quedan pendientes de implementación.

## Revisión de Astra (2026-12-06)

Revisión en solo lectura de la implementación, antes del commit. Lo que se hizo con cada punto, en «Qué se hizo».

1. **Alta · Una bola aliada puede hacer explotar parte del castillo.** Si hay un cristal del End entre el pirómano y un invasor, `canHit` da el tiro por limpio porque el cristal no es una criatura aliada. Al impactar, la bola llama a `hurtServer` sobre el cristal. En Minecraft 26.3 eso provoca una explosión de potencia 6 que rompe bloques incluso con `mobGriefing=false`. El GameTest de tablones y TNT solo cubre impactos contra bloques. [AllyBolt.kt:44](src/main/kotlin/dev/limbers/bastion/unit/AllyBolt.kt) · [Pyromancy.kt:52](src/main/kotlin/dev/limbers/bastion/unit/Pyromancy.kt)

2. **Media · La espera entre disparos se congela al perder el blanco.** Si el último invasor se tapa justo tras una suelta y la puerta queda vacía durante diez segundos, el siguiente invasor todavía debe esperar casi todo el intervalo de 3–4 s para recibir el primer tiro. El contador solo baja en `tick()` mientras la tarea tiene tiro. Además, con tiro continuo, una espera de 40 ticks produce una suelta a los **59**: el tick que deja la espera en cero también cuenta como primero de carga. El GameTest acepta desde 58. [PyromancerFireballGoal.kt:81](src/main/kotlin/dev/limbers/bastion/unit/ai/PyromancerFireballGoal.kt) · [BastionGameTest.kt:409](src/gametest/kotlin/dev/limbers/bastion/test/BastionGameTest.kt)

3. **Media · Un invasor nuevo hereda la carga del anterior.** Si el director sustituye un blanco tapado por otro visible cuando la carga lleva 19 ticks, el pirómano puede disparar al segundo en el tick siguiente. El cambio de objetivo recalcula la línea de tiro y conserva `charge`. El plan exige reiniciar la carga al cambiar de blanco. [PyromancerFireballGoal.kt:52](src/main/kotlin/dev/limbers/bastion/unit/ai/PyromancerFireballGoal.kt)

4. **Media · Un compañero cercano puede tapar un tiro que sí pasa.** Si la trayectoria pasa a 0,2 bloques del costado de un soldado situado a dos bloques del pirómano, la comprobación ensancha su caja 0,3 y descarta el tiro. A esa distancia la bola real aún tiene margen cero según `ProjectileUtil.computeMargin`. Mientras ambos mantengan el puesto, el pirómano puede dejar de disparar por ese pasillo. [Pyromancy.kt:53](src/main/kotlin/dev/limbers/bastion/unit/Pyromancy.kt)

5. **Media · El pirómano pierde el puesto al recargar el mundo.** Las unidades sobreviven al cierre del servidor. Al volver a entrar, el pirómano conserva su skin, pero `post` vuelve a `null`. Si un golpe lo aparta de la plataforma, la tarea de regreso ya no tiene destino. [AllyPyromancer.kt:34](src/main/kotlin/dev/limbers/bastion/unit/AllyPyromancer.kt) · [Defender.kt:25](src/main/kotlin/dev/limbers/bastion/unit/Defender.kt) · [SiegeUnit.kt:87](src/main/kotlin/dev/limbers/bastion/unit/SiegeUnit.kt)

6. **Media · Fuera de batalla puede fijar al jugador como enemigo.** En supervivencia y dificultad normal, si el jugador golpea al pirómano y permanece a la vista, la represalia tiene prioridad sobre buscar invasores. El pirómano gasta sus disparos en el jugador, que sale ileso, mientras ignora a un invasor visible. El filtro de fuego amigo actúa al impactar, demasiado tarde para la selección. [AllyPyromancer.kt:38](src/main/kotlin/dev/limbers/bastion/unit/AllyPyromancer.kt) · [Pyromancy.kt:52](src/main/kotlin/dev/limbers/bastion/unit/Pyromancy.kt)

7. **Media · El pirómano recibe daño por fuego.** Si arde el suelo de su puesto, pierde vida y puede morir allí. El registro usa el constructor común sin inmunidad al fuego, aunque esa inmunidad figura entre las reglas de juego acordadas para los aliados. [BastionEntities.kt:32](src/main/kotlin/dev/limbers/bastion/unit/BastionEntities.kt) · [PORTAR-DESDE-BEDROCK.md:135](docs/PORTAR-DESDE-BEDROCK.md)

8. **Baja · El GameTest del castillo cambia una regla del mundo.** Si se ejecuta `bolaNoRompeNiQuema` en un nivel con `mobGriefing=false`, la prueba lo activa para todo el nivel y lo deja activado al terminar. También afecta a las pruebas que compartan nivel y se estén ejecutando a la vez. [BastionGameTest.kt:474](src/gametest/kotlin/dev/limbers/bastion/test/BastionGameTest.kt)

Revisión en solo lectura, contrastada con las fuentes locales de Minecraft 26.3. Los registros existentes muestran cinco pasadas de 27 GameTests en verde. No ejecuté una compilación ni pruebas nuevas.
