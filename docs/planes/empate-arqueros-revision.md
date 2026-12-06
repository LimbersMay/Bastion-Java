# Revisión del empate de los arqueros (Astra)

Revisión de Astra (Codex, `gpt-6.2-astra`, high, solo lectura) del 2026-12-06 sobre la implementación de
[empate-arqueros.md](empate-arqueros.md). Lo hecho con ella, al final.

### Importantes

1. **Una salida puede bloquear todas las siguientes.** `SortieGoal` comprueba la ida, pero un soldado puede bajar un desnivel de dos bloques que luego no puede subir. Al terminar la persecución, su ID queda en `returning` y toda la guarnición deja de hacer salidas. Incluso en llano, el combate ordinario tiene prioridad sobre el regreso. Comprobar que el camino se puede recorrer en ambos sentidos y dar prioridad al regreso hasta quedar a 1,5 bloques del puesto. [GuardPostGoals.kt:106](src/main/kotlin/dev/limbers/bastion/unit/ai/GuardPostGoals.kt#L106) · [Defender.kt:35](src/main/kotlin/dev/limbers/bastion/unit/Defender.kt#L35) · [GuardSortie.kt:46](core/src/main/kotlin/dev/limbers/bastion/core/game/GuardSortie.kt#L46)

2. **Una derrota deja órdenes sin director.** Al perder se conservan las unidades. `stop` solo borra `battle`. Un guardia puede seguir persiguiendo al tirador después de los 300 ticks. Un arquero que estaba en `ADVANCE` pierde el flujo y queda sin arco ni ataque cuerpo a cuerpo. Al desvincular las unidades en `stop` y `stopAll`, cancelar la salida y reiniciar el estado del arquero para que recupere su IA autónoma. [SiegeGame.kt:209](src/main/kotlin/dev/limbers/bastion/game/SiegeGame.kt#L209) · [Battle.kt:131](src/main/kotlin/dev/limbers/bastion/director/Battle.kt#L131) · [InvaderArcher.kt:51](src/main/kotlin/dev/limbers/bastion/unit/InvaderArcher.kt#L51)

3. **El arquero que ya entró puede volver a salir o quedarse parado.** `INSIDE` elige al defensor más cercano por distancia horizontal y altura. Puede volver tras un guardia que salió o fijarse en uno detrás de una pared. En el segundo caso, basta con que ese blanco siga vivo para desactivar la marcha al patio, aunque el arquero no pueda golpearlo. Filtrar los blancos por lado interior y por posibilidad de golpe o ruta completa. Si falla la persecución, liberar el movimiento y seguir el flujo. [Battle.kt:203](src/main/kotlin/dev/limbers/bastion/director/Battle.kt#L203) · [Battle.kt:218](src/main/kotlin/dev/limbers/bastion/director/Battle.kt#L218) · [InvaderArcher.kt:48](src/main/kotlin/dev/limbers/bastion/unit/InvaderArcher.kt#L48)

4. **La armadura puede mantener fuera al arquero por error.** En la versión fijada de Fabric, `damageTaken` es anterior a la reducción por armadura y encantamientos. Una flecha de 4 contra un jugador con armadura y tres fallos bastan para declarar eficaz una ventana que quitó menos de 4 PV. Guardar la salud previa al impacto y acreditar la pérdida real a esa flecha. Mantener `AFTER_DEATH` para la baja. [Archery.kt:119](src/main/kotlin/dev/limbers/bastion/unit/Archery.kt#L119) · [ArcherAdvance.kt:61](core/src/main/kotlin/dev/limbers/bastion/core/unit/ArcherAdvance.kt#L61)

### Menores

5. **El radio del puesto se confunde con la capacidad de responder.** Un tirador en una cornisa dentro del radio puede disparar sin activar la salida, aunque el destinatario no lo alcance y otro guardia sí tenga camino. A la inversa, si el tirador entra en alcance ordinario durante la persecución, la salida sigue ocupada. Comprobar golpe o ruta en el primer caso y devolver cada participante a la guardia ordinaria cuando esta pueda hacerse cargo. [Battle.kt:58](src/main/kotlin/dev/limbers/bastion/director/Battle.kt#L58) · [Battle.kt:241](src/main/kotlin/dev/limbers/bastion/director/Battle.kt#L241)

6. **Los tiradores caducados siguen costando búsquedas.** Con un único guardia nunca se inicia una salida. Cada arquero que le disparó deja una entrada en `recent` durante el resto de la batalla, y `trigger` las recorre cada diez ticks. Además, si el primer candidato acaba de morir, el director omite también al siguiente candidato vivo en esa revisión. Purgar las entradas caducadas y continuar la selección al encontrar un tirador muerto. [GuardSortie.kt:39](core/src/main/kotlin/dev/limbers/bastion/core/game/GuardSortie.kt#L39) · [Battle.kt:253](src/main/kotlin/dev/limbers/bastion/director/Battle.kt#L253)

7. **La prueba de entrada puede pasar sin cruce ni golpe.** Tras cuatro sueltas y el cambio a `ADVANCE`, la muerte del arquero satisface las dos aserciones restantes, incluso si murió fuera. Registrar el cruce físico y después un golpe suyo al defensor. Exigir ambos hechos en ese orden. [BastionGameTest.kt:416](src/gametest/kotlin/dev/limbers/bastion/test/BastionGameTest.kt#L416) · [BastionGameTest.kt:421](src/gametest/kotlin/dev/limbers/bastion/test/BastionGameTest.kt#L421)

Revisión estática en solo lectura. Las cinco pasadas y las medidas de Stonehill son las comunicadas para esta revisión.

## Qué se hizo (Claude, 2026-12-06)

- **1, arreglado en parte:** el soldado que lleva más de 20 s volviendo sin llegar deja de contar como fuera
  (`GuardSortie.stuck`) y no bloquea las salidas siguientes; mientras vuelve, el director no le da enemigo. No se
  comprueba la ruta de vuelta antes de salir (costaría una segunda búsqueda por participante).
- **2, arreglado:** al terminar la batalla se cancelan las salidas y los arqueros invasores vuelven a `SUPPORT`.
- **3, arreglado:** dentro, el arquero solo elige enemigos a la vista y que no estén en una salida; sin enemigo a
  la vista sigue el flujo.
- **4, arreglado:** se acredita la vida que de verdad se pierde (tras armadura y absorción).
- **6, arreglado:** se olvidan los tiradores caducados o muertos.
- **7, arreglado:** la prueba exige el cruce de la puerta y un golpe después.
- **5, pendiente:** el radio del puesto sigue siendo la medida de «puede responder».
