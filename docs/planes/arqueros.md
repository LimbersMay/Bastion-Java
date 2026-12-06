# Plan: arqueros de los dos bandos (Fase 3)

Plan de diseño hecho por Astra (Codex, `gpt-6.2-astra`, high, solo lectura) el 2026-12-06, comprobado por Claude
y decidido por Limbers. Las rutas y líneas citadas son del momento en que se escribió.

## Decisiones de Limbers (2026-12-06)

1. **Daño de las flechas:** las cifras de Bedrock (aliado 5, invasor 4), calibradas para que el impacto haga esos
   puntos de verdad. Si en partida los arqueros apenas influyen, se sube al escalón intermedio (7/6).
2. **Fuego amigo:** la flecha que da a alguien de su bando (tropas o jugador) se para sin herir. Es una pequeña
   trampa aceptada a propósito.
3. **Torre de Stonehill** (25,1 bloques de la puerta con alcance 24): si en la prueba casi no dispara, se sube el
   alcance de los arqueros aliados.
4. **Refuerzo arquero sin plaza en lo alto:** espera en el patio.

### Tras la primera partida en Stonehill (2026-12-06)

5. **Torre:** con alcance 28 el arquero de la torre siguió sin soltar ni una flecha: el problema era la vista (no ve
   el pie de la puerta), no el alcance. Se vuelve a 24 y el arquero **baja al puesto alto del pasaje**
   (-310.5, 128, 203.5); la torre deja de ser puesto `high`.
6. **Empate al final de la oleada** (arqueros invasores tirando desde fuera, soldados aliados quietos en su puesto):
   **las dos cosas.** Los arqueros invasores sin escolta y con fuego ineficaz entran andando; y si a los soldados
   aliados les disparan sin poder responder, sale un grupo pequeño a por el arquero y vuelve a su puesto, dejando
   siempre a alguien de guardia. Diseño encargado a Astra.

## Plan de Astra

## 1. Resumen

El aliado nace en el puesto alto que le asigna Stonehill, dispara desde allí y vuelve andando si lo desplazan.  
El invasor avanza con la oleada, se detiene en cuanto tiene tiro y, con la puerta cerrada, da apoyo desde fuera.  
Ambos usan el arco y la flecha de Minecraft. El director elige al enemigo y el arquero comprueba alcance y visión al soltar la cuerda.  
Recomiendo empezar con las cifras de las fichas, proteger del fuego amigo y medir cuántos impactos hacen falta antes de subir el daño.  
La primera prueba en Stonehill debe comprobar la torre. Su arquero está a **25,1 bloques** del punto exterior de la puerta y su alcance es **24**.

## 2. Decisiones propuestas

1. **El aliado guarda su puesto incluso si el enemigo está justo debajo.** Los dos arqueros iniciales ya tienen coordenadas exactas que coinciden con puestos `high`. Uno cubre desde la torre a Y=149 y el otro desde el patio a Y=129. Conservaría ambas posiciones. El arquero gira, tensa y dispara, incluso a corta distancia si el enemigo sube. No persigue por las escaleras ni necesita moverse lateralmente junto al borde. Si un golpe lo desplaza, vuelve por un camino transitable. Los refuerzos salen del patio y caminan al `high` con plaza más cercano. Si todos están llenos, guardan el patio. Hoy `reinforcementPosts` excluye precisamente los `high`, por lo que registrar la entidad por sí solo la mandaría al puesto equivocado. [stonehill.json:44–83, 96–103](src/main/resources/data/bastion/maps/stonehill.json), [SiegeGame.kt:85–87, 109–117, 228–249](src/main/kotlin/dev/limbers/bastion/game/SiegeGame.kt), [GuardPostGoals.kt:32–50](src/main/kotlin/dev/limbers/bastion/unit/ai/GuardPostGoals.kt), [Bedrock postLogic.ts:10–37](../../addons/Bastion/scripts/systems/postLogic.ts).

2. **El invasor avanza mientras carece de tiro.** Con campo de flujo, sigue la ruta compartida al patio. En cuanto ve un blanco dentro de 20 bloques, se detiene y dispara desde donde está. Si lo pierde, retoma la marcha. Con la puerta cerrada y sin campo en su casilla, camina hacia `gate.outside` por navegación normal y espera allí si sigue sin ver a nadie. Reintenta una ruta fallida con pausa. Al abrirse la brecha usa el campo recalculado. Así llega a apoyar a los soldados, conserva el arco en la mano y nunca necesita picar con él. En Stonehill esto incorpora **5, 6 y 8 arqueros** a las tres oleadas, además de los soldados actuales. [Units.kt:6–15, 79–80](core/src/main/kotlin/dev/limbers/bastion/core/unit/Units.kt), [FlowFieldGoal.kt:18–44](src/main/kotlin/dev/limbers/bastion/unit/ai/FlowFieldGoal.kt), [SiegeGame.kt:186–204, 214–225](src/main/kotlin/dev/limbers/bastion/game/SiegeGame.kt), [stonehill.json:22–35, 108–124](src/main/resources/data/bastion/maps/stonehill.json).

3. **El director conserva sus turnos y distingue el alcance por rol.** Los soldados conservan los 16 bloques horizontales actuales. Para arqueros, la rejilla busca en horizontal hasta el radio de su ficha y su predicado comprueba distancia **3D**, enemigo vivo y visible. Un enemigo cercano tapado no debe ocultar a otro algo más lejano con tiro limpio. El invasor mantiene la prioridad actual de defensores y después jugadores vivos en supervivencia o aventura, aplicando también a estos el radio de 20 y la visión. Conservaría el blanco actual mientras siga siendo válido dentro de esa prioridad. Justo antes de disparar, el goal vuelve a comprobarlo. Esto evita tanto los tiros tras una pared recién colocada como los cambios de blanco cada medio segundo en plena carga. [Battle.kt:67–80, 117–150](src/main/kotlin/dev/limbers/bastion/director/Battle.kt), [SpatialGrid.kt:32–51](core/src/main/kotlin/dev/limbers/bastion/core/flow/SpatialGrid.kt), `RangedBowAttackGoal.java:70–90,123–135`, `Sensing.java:24–44`.

4. **Usaría un goal propio pequeño y la flecha vanilla.** En 26.3, `RangedBowAttackGoal<T extends Monster & RangedAttackMob>` persigue y se desplaza de lado. `SiegeUnit` hereda de `PathfinderMob`. Cambiar toda la familia a monstruos alteraría una decisión del proyecto y seguiría sin resolver el riesgo de caída. El goal propio puede reutilizar la carga vanilla de 20 ticks, la potencia del arco, la trayectoria del esqueleto, la dispersión por dificultad y la colisión real con bloques o entidades. **Fuego amigo recomendado:** la flecha puede chocar con un compañero, pero este no pierde vida y el blanco que tenía detrás queda protegido. Para la flecha aliada, el jugador también es compañero. Aplicaría la protección únicamente a flechas de arqueros Bastion mediante el evento de daño de Fabric, retirando la flecha en ese impacto para evitar rebotes. [SiegeUnit.kt:28–38](src/main/kotlin/dev/limbers/bastion/unit/SiegeUnit.kt), `RangedBowAttackGoal.java:12–29,86–135`, `AbstractSkeleton.java:160–176`, `AbstractArrow.java:460–501,585–588`, `ServerLivingEntityEvents.java:30–41,112–121`, Bedrock `ally_archer.json:1262–1286` e `invader_archer.json:613–632`.

5. **Mantendría la cadencia de la ficha y calibraría el daño por impacto.** Aliado, **30–40 ticks** entre sueltas, a **24 bloques**. Invasor, **40–60 ticks**, a **20 bloques**. Sortearía una vez el intervalo después de cada disparo e incluiría en él los 20 ticks de tensión. La primera flecha exige una carga completa. Perder la visión cancela la carga y cambiar de blanco no borra la espera pendiente. En Java, `setBaseDamage(5)` **no garantiza 5 puntos**. El impacto ordinario redondea hacia arriba la velocidad al impactar multiplicada por el daño base. Empezaría calibrando con `daño nominal / 1,6`, la velocidad de salida del esqueleto, y mediría el resultado a varias distancias y alturas. [Units.kt:54–80](core/src/main/kotlin/dev/limbers/bastion/core/unit/Units.kt), [ROADMAP.md:394–397](docs/ROADMAP.md), `AbstractSkeleton.java:160–172`, `AbstractArrow.java:417–428,667–668,710–711`, Bedrock `ally_arrow.json:22–35` e `invader_arrow.json:22–35`.

   | Opción para Limbers | Daño nominal aliado / invasor | Impactos aliados contra soldado invasor de 80 PV | Impactos invasores contra soldado aliado de 120 PV |
   |---|---:|---:|---:|
   | Ficha actual, recomendada para empezar | 5 / 4 | 16 | 30 |
   | Intermedia | 7 / 6 | 12 | 20 |
   | Duplicar con la vida | 10 / 8 | 8 | 15 |

   Son referencias aritméticas a vida nominal y sin armadura. En partida influyen la variación de vida de ±10 %, la trayectoria y los fallos. Mediría también contra un jugador de 20 PV sin armadura. Pasar de 4 a 8 cambia la referencia de **5 impactos a 3**, aunque el jugador nunca recibió el aumento de vida de las tropas. [SiegeUnit.kt:32–49](src/main/kotlin/dev/limbers/bastion/unit/SiegeUnit.kt), [Units.kt:55–80](core/src/main/kotlin/dev/limbers/bastion/core/unit/Units.kt).

6. **Usaría las cinco skins existentes y la pose de arco del modelo de jugador.** Comprobé los PNG de Bedrock. Son RGBA de 64×64, `ally_archer_0.png` a `ally_archer_3.png` e `invader_archer_0.png`. Se pueden copiar a `src/main/resources/assets/bastion/textures/entity/` con esos nombres. El registro de cliente ya recorre todas las entidades y `SiegeUnit` ya equipa `minecraft:bow`. Falta la pose de brazos. El renderer humanoide genérico dibuja el objeto, pero su `getArmPose` solo distingue la lanza y el reposo. Devolvería `BOW_AND_ARROW` para el brazo que usa el arco durante la tensión, y delegaría los demás casos al renderer actual. [BastionClient.kt:9–17](src/client/kotlin/dev/limbers/bastion/client/BastionClient.kt), [SiegeUnitRenderer.kt:20–37](src/client/kotlin/dev/limbers/bastion/client/SiegeUnitRenderer.kt), [SiegeUnit.kt:38–61](src/main/kotlin/dev/limbers/bastion/unit/SiegeUnit.kt), `HumanoidMobRenderer.java:36–54`, `AbstractSkeletonRenderer.java:35–38`, Bedrock `ally_archer.entity.json:11–14` e `invader_archer.entity.json:11`.

## 3. Diseño por archivos

| Archivo | Cambio propuesto |
|---|---|
| `core/unit/ArcherTiming.kt` y su JUnit | Conversión de segundos a ticks y cálculo de cuándo empezar la siguiente carga para soltar dentro del intervalo sorteado. Probar ambos extremos, primera carga y recuperación tras interrupción. `Units.kt` sigue siendo la única fuente de cifras. |
| `core/map/DefensePosts.kt` y su JUnit | Selección pura del puesto de refuerzo a partir del rol, origen, puestos y plazas ocupadas. Probar `high` más cercano, empate estable, capacidad, patio al llenarse y asignación actual de soldados. `DefensePost.slots` ya resuelve la capacidad. [MapDef.kt:135–149](core/src/main/kotlin/dev/limbers/bastion/core/map/MapDef.kt) |
| `unit/Defender.kt`, `Invader.kt`, nuevos `AllyArcher.kt` e `InvaderArcher.kt` | Abrir las dos clases de bando y crear subclases con sus propios `registerGoals()`. Así `Battle.add`, las rejillas y los repartos de `SiegeGame` siguen reconociendo a ambos. El constructor de `Mob` llama pronto a `registerGoals()`; leer la ficha al ejecutar el goal, nunca al construirlo. El arquero invasor omite `AssaultGoal`; hacer segura la consulta de ruta en `DebugView`, que hoy lee `invader.assault` directamente. [Invader.kt:45–63](src/main/kotlin/dev/limbers/bastion/unit/Invader.kt), [DebugView.kt:46–47](src/main/kotlin/dev/limbers/bastion/debug/DebugView.kt), `Mob.java:158–162`. |
| `unit/ai/ArcherBowGoal.kt`, `unit/ai/ApproachGateGoal.kt` | Compartir carga, orientación y disparo entre bandos. El disparo controla `MOVE` y `LOOK`. En el aliado desplazado tiene prioridad el regreso al puesto. En el invasor, el tiro válido precede al flujo y a la aproximación exterior. Fuera de batalla, selector local de enemigos por bando y visión. Evitar que `HurtByTargetGoal` asigne aliados o sustituya al director. |
| `unit/ArcherShot.kt`, `Bastion.kt` | Compartir `performRangedAttack` entre las dos subclases, crear una sola flecha en servidor y emitir un sonido por suelta. Para la protección propuesta, registrar una vez `ServerLivingEntityEvents.ALLOW_DAMAGE` y comprobar proyectil directo, tirador y bando de la víctima. |
| `director/Battle.kt`, `game/SiegeGame.kt`, `unit/BastionEntities.kt` | Usar el predicado existente de `SpatialGrid.nearest`, extender la búsqueda de jugadores y registrar solo los dos tipos nuevos con sus atributos. Conectar puesto y destino según rol. `WavePlan`, la barra y el cierre de oleada ya trabajan con órdenes y entidades registradas. |
| `client/SiegeUnitRenderer.kt` y los cinco PNG | Añadir la pose de tensión y los recursos. Los nombres de ambos arqueros ya existen en `es_es.json` y `en_us.json`, líneas 5 y 8. |

**Firmas verificadas en los JAR locales de 26.3**, expresadas de forma abreviada con los tipos reales:

| Uso | API y fuente |
|---|---|
| Tensar, mirar y soltar | `LivingEntity.startUsingItem(InteractionHand)`, `getTicksUsingItem(): int`, `stopUsingItem()`; `Sensing.hasLineOfSight(Entity): boolean`; `BowItem.getPowerForTime(int): float`; `RangedAttackMob.performRangedAttack(LivingEntity, float)`. `LivingEntity.java:3475,3572,3593`, `Sensing.java:24`, `BowItem.java:74`, `RangedAttackMob.java:6–10`. |
| Crear y lanzar | `ProjectileUtil.getMobArrow(LivingEntity, ItemStack, float, @Nullable ItemStack): AbstractArrow`; pasar `ItemStack(Items.ARROW)` explícito y el arco equipado. `ArrowItem.createArrow` construye `Arrow(Level, LivingEntity, ItemStack, @Nullable ItemStack)`. Después, `setBaseDamage(double)` y `Projectile.spawnProjectileUsingShoot(T, ServerLevel, ItemStack, double, double, double, float, float): T`. Reutilizar la puntería de `AbstractSkeleton`, incluida `rangedAttackUncertainty(Level)`. `ProjectileUtil.java:273–280`, `ArrowItem.java:17–19`, `Arrow.java:36–39`, `Projectile.java:248–258`, `AbstractSkeleton.java:160–176`. |
| Caminar, proteger y dibujar | `PathNavigation.moveTo(double,double,double,double): boolean`; `AllowDamage.allowDamage(LivingEntity, DamageSource, float): boolean`; `HumanoidMobRenderer.getArmPose(T, HumanoidArm): HumanoidModel.ArmPose`. `PathNavigation.java:173–177`, `ServerLivingEntityEvents.java:112–121`, `HumanoidMobRenderer.java:39–54`. |

## 4. GameTests propuestas

| Prueba | Estructura y criterio de éxito |
|---|---|
| `arqueroGuardaMuralla` | Plataforma a +4 con escalera transitable y un invasor quieto a 18 bloques horizontales. En 160 ticks aparece una `Arrow` cuyo dueño es el aliado, el invasor recibe un impacto y el aliado nunca baja de la plataforma. Desplazado dos bloques sobre ella, vuelve a ≤1,5 de su puesto. |
| `arqueroEligeBlancoVisible` | Dos invasores quietos, uno cercano tras piedra y otro visible a 22 bloques. El aliado elige al segundo. Cerrar la abertura durante la carga da **cero sueltas** durante 80 ticks de oclusión completa; al reabrir, vuelve a cargar y dispara. Incluir un blanco cuya distancia horizontal cabe pero cuya distancia 3D excede 24. |
| `arqueroAvanzaYApoya` | Calle con flujo, salida a 28 bloques y defensor quieto. El invasor reduce distancia, se detiene a ≤20 y dispara antes del contacto. Al retirar al defensor vuelve a avanzar. Variante con puerta cerrada, sin flujo exterior, llega cerca de `outside`, conserva el arco y rompe **cero bloques**; al abrir, cruza a pie. |
| `arqueroBuscaJugador` | Arena con un jugador de supervivencia incorporado al nivel a 18 bloques y uno creativo o espectador más cerca. Sin defensores visibles, el invasor apunta al primero y suelta una flecha; con solo jugadores excluidos, cero disparos en 100 ticks. La prueba actual de jugadores comprueba únicamente el selector a 16. |
| `flechaRespetaBando` | Pasillo estrecho. Interponer tras la suelta un soldado del mismo bando, y repetir con jugador delante de arquero aliado. Verificar colisión, cero pérdida de vida, cero daño al blanco posterior y ausencia de represalia. Repetir con un enemigo interpuesto y comprobar que este sí recibe el impacto. |
| `cadenciaDeArqueros` | Dos carriles aislados, blancos visibles e inmóviles. Registrar cinco sueltas por arquero. Primera carga ≥20 ticks y cada intervalo posterior dentro de 30–40 o 40–60 según bando. Medir ticks de **creación** del proyectil para excluir el tiempo de vuelo. |
| `partidaOleadas` y `partidaRefuerzos` | Actualizar las pruebas existentes. Con 4 soldados y 2 arqueros en tandas de 2, esperar salidas en **20, 20, 40, 40, 60, 60**, y victoria solo tras caer los seis. Mantener cobertura de `skipped` con un mago. Para refuerzos, montar patio, escalera, `front` y `high` con una plaza; verificar nacimiento en patio, llegada andando, plaza ocupada y reserva correcta. [BastionGameTest.kt:227–284, 347–362](src/gametest/kotlin/dev/limbers/bastion/test/BastionGameTest.kt) |

Como prueba de equilibrio, haría **20 duelos por bando** a 10 bloques y otra serie cerca del límite, en dificultad normal, con blanco sin armadura. Registraría vida inicial, sueltas, impactos, daño efectivo y segundos hasta caer. La aceptación automática debe comprobar que el proyectil y su daño funcionan. La mediana de impactos y las bajas en Stonehill son las que permitirán a Limbers elegir la potencia.

## 5. Rendimiento

El coste probable está en los candidatos adicionales de la rejilla, los rayos de visión cuando hay muchos enemigos tapados, las rutas fallidas hacia la puerta y las flechas activas. Aplicaría primero los filtros baratos de bando, vida y distancia; comprobaría visión del blanco elegido durante la carga. Conservaría el reparto actual del director y excluiría búsquedas autónomas simultáneas durante la batalla.

Mediría antes y después con `/bastion medir 150`, misma versión, dificultad, servidor, mapa y fase. Haría dos comparaciones: **igual número de tropas** sustituyendo soldados por arqueros para aislar el coste del rol, y **oleada real** para ver el coste que sentirá Limbers. Registraría TPS, media, p95, peor tick, unidades por bando, flechas activas, consultas de visión y reintentos de ruta. Separaría el arranque del campo de flujo del combate. Como referencia histórica, la última medición anotó **20 TPS, 2,03 ms de media, p95 3,70 ms y máximo 21 ms**. Si se repite el pico pendiente de 180 ms, perfilar con spark antes de atribuirlo a los arqueros. [ROADMAP.md:39–44, 315–327](docs/ROADMAP.md), [Bench.kt:43–64](src/main/kotlin/dev/limbers/bastion/debug/Bench.kt), [PRUEBAS-Y-MEDIDAS.md:63–80](docs/PRUEBAS-Y-MEDIDAS.md).

## 6. Riesgos y cómo detectarlos

- **Una torre con buena vista puede quedarse sin blancos a alcance.** Entre el primer arquero y `gate.outside` hay 24 bloques de desnivel, 4 en X y 6 en Z. La distancia entre los puntos del mapa es √628 ≈ **25,1**. Recorrería la subida en Stonehill registrando desde cada puesto el primer blanco visible, el primero a alcance y el primer impacto. Una almena también puede dejar ver la cabeza y aun así interceptar la flecha. [stonehill.json:24–30, 44–60](src/main/resources/data/bastion/maps/stonehill.json).
- **Varios refuerzos pueden empujarse en el borde.** Un puesto `high` admite dos por defecto. Comprobar en el mapa real el recorrido desde el patio y el espacio físico al llegar dos. Si una cornisa solo admite uno, propondría fijar `capacity: 1` en ese puesto. [MapDef.kt:145–149](core/src/main/kotlin/dev/limbers/bastion/core/map/MapDef.kt).
- **Una oleada puede quedarse con arqueros vivos esperando fuera.** Probar puerta cerrada, última unidad arquera y ausencia de blancos. Distinguir espera táctica de ruta fallida mediante posición, destino y progreso. La partida ya exige eliminar a todos los invasores; Limbers debe poder encontrar al último en la aproximación a la puerta. [SiegeGame.kt:133–145](src/main/kotlin/dev/limbers/bastion/game/SiegeGame.kt).
- **El servidor puede disparar bien mientras el cliente muestra el arco inmóvil.** En `runClient`, observar dos ciclos completos desde otro jugador: arco en mano, ambos brazos al tensar, modelo del arco cargándose y vuelta a reposo tras soltar o perder visión. Comprobar las cinco variantes y activar la vista de depuración junto a un arquero invasor.

## 7. Preguntas para Limbers

1. **¿Cuánto debe pesar una flecha en la batalla?** Empezar con **5/4**, probar **7/6** o duplicar a **10/8**. Recomiendo empezar con **5/4** y subir al escalón intermedio si las pruebas muestran que los arqueros apenas influyen.
2. **¿Qué pasa si te cruzas delante de un arquero aliado?** La flecha se detiene sin herirte, o puedes recibir daño accidental. Recomiendo **que se detenga sin herirte**. Puedes estorbar un disparo sin perder una vida compartida por un cruce.
3. **Si la torre apenas dispara, qué prefieres cambiar?** Mover ese puesto a una plataforma con tiro comprobado, ampliar el alcance de los aliados o conservarlo como defensa del interior. Recomiendo **probar ambos puestos primero y mover solo el que falle**, si hay una plataforma adecuada.
4. **¿Dónde espera un refuerzo arquero cuando se llenan los altos?** En el patio o en un puesto lateral, como permitía Bedrock. Recomiendo **el patio** para dejar los pasos estrechos a los soldados.

## 8. Orden de trabajo

1. **Pegamento y medición inicial.** Tomar la referencia sin arqueros y comprobar visualmente los dos puestos de Stonehill.
2. **Lógica pura delimitada, apta para Codex escribiendo.** Implementar y probar selección de puestos y cadencia en `core`. Limbers decide antes las reglas de reserva y daño.
3. **Pegamento con el juego.** Registrar las subclases, equipar arco, incorporar skins y pose. Comprobar nacimiento, atributos y depuración.
4. **Pegamento con el juego.** Completar primero el aliado de puesto, el disparo compartido, la selección visible y el fuego amigo. Pasar sus GameTests.
5. **Pegamento con el juego.** Añadir marcha del invasor, aproximación exterior, jugadores y refuerzos. Actualizar las dos GameTests de partida y verificar las tres oleadas.
6. **Verificación.** Ejecutar `./gradlew build`, cinco pasadas con `tools/gametest-5.sh`, series de daño, medición comparable y partida observada en Stonehill. Presentar los resultados a Limbers antes de fijar el equilibrio.

## 9. Lo que leí

- **Reglas y fase:** [AGENTS.md:12–25, 37–69](AGENTS.md), [ROADMAP.md:6–62, 315–327, 394–397](docs/ROADMAP.md), [ARQUITECTURA.md:8–16, 143–151](docs/ARQUITECTURA.md), [PORTAR-DESDE-BEDROCK.md:15–21, 103–117](docs/PORTAR-DESDE-BEDROCK.md), [PRUEBAS-Y-MEDIDAS.md:14–49, 63–80](docs/PRUEBAS-Y-MEDIDAS.md) y [gradle.properties:6–24](gradle.properties). Versiones comprobadas: Minecraft 26.3, Loader 0.20.1, Fabric API 0.165.2+26.3 y Kotlin 2.4.21.
- **Código del proyecto:** los archivos y líneas enlazados en las secciones anteriores, además de [BastionEntities.kt:24–44](src/main/kotlin/dev/limbers/bastion/unit/BastionEntities.kt), [Defender.kt:20–45](src/main/kotlin/dev/limbers/bastion/unit/Defender.kt), [AssaultGoal.kt:82–98, 275–283](src/main/kotlin/dev/limbers/bastion/unit/ai/AssaultGoal.kt), [WavePlan.kt:11–30](core/src/main/kotlin/dev/limbers/bastion/core/wave/WavePlan.kt) y [UnitsTest.kt:30–40](core/src/test/kotlin/dev/limbers/bastion/core/unit/UnitsTest.kt).
- **Bedrock:** [catalog.ts:105–120, 153–167](../../addons/Bastion/scripts/units/catalog.ts), [postLogic.ts:4–37](../../addons/Bastion/scripts/systems/postLogic.ts), [IA.md:475–480, 499–502](../../addons/Bastion/docs/IA.md), los dos JSON de arquero, sus dos proyectiles, las declaraciones de texturas y los cinco PNG indicados.
- **Fuentes locales de Minecraft y Fabric:** `Skeleton.java:17–23`, `AbstractSkeleton.java:151–176`, `RangedBowAttackGoal.java:12–138`, `RangedAttackMob.java:6–11`, `ProjectileUtil.java:273–280`, `ArrowItem.java:17–19`, `Arrow.java:27–39`, `AbstractArrow.java:417–501,585–588,667–711`, `Projectile.java:248–258,380–387` y las clases de navegación, visión, uso de objetos, renderizado y evento de daño citadas en la sección 3.

La entrega es de diseño en solo lectura. Las cifras de impactos de la tabla son estimaciones; las GameTests, el equilibrio y el rendimiento quedan por comprobar al implementar.
