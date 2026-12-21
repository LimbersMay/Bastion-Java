# Fase 5: combate orgánico, en bloques

*2026-12-09. Plan de la fase entera; cada bloque tiene su plan detallado aparte cuando empieza.*

**Cerrada el 2026-12-11**, tras jugarla Limbers: torre-por-pisos.md, replegados-defienden-el-castillo.md y la sección
«Después» de ordenes-y-cuerno.md. Falta la medida de rendimiento con el PC despejado.

La Fase 5 del [ROADMAP](../ROADMAP.md) son seis puntos que en Bedrock eran su Fase 3. La regla de
[PORTAR-DESDE-BEDROCK.md](../PORTAR-DESDE-BEDROCK.md) es **probar antes de portar**: cada punto, solo si en Java hace
falta. Leído el código de Java y de Bedrock, los seis no están en la misma situación:

| Punto | ¿Hace falta en Java? | Por qué |
|---|---|---|
| Moral: repliegue al patio y a la torre (`moraleLogic`) | **Sí** | Es una regla de Limbers que se mantiene. Hoy los soldados aliados se quedan en su puesto de la puerta hasta morir, aunque entren 46: no hay defensa por capas |
| Postura (`stanceLogic`) | **Ahora no** | Su «no salir del castillo» y «aguantar en su sitio» ya lo hacen los puestos de Java: el aliado solo pelea a 6 bloques de su puesto y vuelve a él. Hará falta con la orden de salida (bloque B), que es la única que los saca |
| Puestos (`postLogic`) | **Ya está** | `core.map.PostAssignment` desde la Fase 3 |
| Órdenes con objetos en la mano | **Sí** | Regla de Limbers. En Java el jugador aún no puede mandar nada |
| Cuerno de rescate y escolta (`rescueLogic`) | **Sí** | Regla de Limbers |
| Monstruos del juego en el castillo (`intruderLogic`) | **Probarlo primero** | Hoy los aliados de una batalla solo miran a los invasores. Ver si en una partida de noche entran monstruos |
| Grupos contra la «bolita» (`squadLogic`) | **Probarlo primero** | En Bedrock, repartir objetivos **no** deshizo la bolita; solo la reserva la redujo, y cambia quién gana (`../Bastion/docs/IA.md`, «Grupos en campo abierto»). Java elige enemigo distinto (rejilla, vista) y la pelea es en la brecha. Se mide antes de portar nada |

## Bloques, en este orden

1. **Bloque A: la moral y el repliegue** (plan en [moral.md](moral.md)). Los grupos de soldados aliados superados y
   castigados se repliegan al patio y luego a la torre; los invasores van tras ellos; en el descanso vuelven a su
   puesto. Primero porque es lo que más cambia una partida de Stonehill (12 aliados contra 46) y no depende de nada.
   Porta de `squadLogic` solo el agrupar (`regroup`), que la moral necesita: el reparto de objetivos y la reserva no.
2. **Bloque B: el jugador manda.** Las órdenes con objetos en la mano (retirada a los puestos, salida al ataque y
   defender), la postura que hace falta con la salida (aguantar con el doble de enemigos delante) y el cuerno con su
   escolta de 4. Se apoya en el bloque A: la retirada y el repliegue usan el mismo «correr a un sitio sin pararse».
3. **Bloque C: intrusos.** Una partida en Stonehill de noche, para ver si entran monstruos y qué hacen los aliados. Si
   hace falta, `intruderLogic` (la zona del castillo) y que los aliados vayan a por ellos después de los invasores.
4. **Bloque D: la bolita.** Medir en una GameTest de campo abierto (30 contra 50, como en Bedrock) los vecinos a 3
   bloques de quien pelea, y en Stonehill en la brecha. Si sale como en Bedrock, se porta la reserva (1,5 grupos
   activos por grupo enemigo); si no, se apunta que no hizo falta.

Cada bloque, con su GameTest, las 5 pasadas y la medida con el PC despejado (todos tocan IA). Astra revisa una vez al
final de cada bloque. Al final de cada uno, Limbers lo juega.

## Lo que se ha visto al leer, para contárselo a Limbers

- **En Java los aliados no se curan en el descanso.** En Bedrock, el descanso curaba a los vivos y reponía a los
  caídos del mapa (`siegeManager.restoreAllies`). Aquí no se hace ni lo uno ni lo otro, y los refuerzos son lo único
  que repone. Con la moral se nota más: un grupo que acaba la oleada 1 herido empieza la 2 ya «castigado». Es una
  decisión suya (cambia cómo se juega); de momento no se toca. **Hecho el 2026-12-10** (Limbers: «aplica tus
  recomendaciones»): los vivos se curan del todo al empezar el descanso, como en Bedrock; los caídos no se reponen,
  porque ya lo hacen los refuerzos (`SiegeGame.healAllies`, GameTest `aliadosSeCuranEnElDescanso`).
- **El último reducto de los tiradores** (Bedrock: si solo quedan arqueros y pirómanos en lo alto y nadie llega, bajan
  al patio) no se porta: en Java la red de seguridad de la oleada (`WaveStall`) ya retira a los invasores atascados.

## Cómo quedó (2026-12-10)

- **A, la moral:** hecho ([moral.md](moral.md)).
- **B, las órdenes y el cuerno:** hecho ([ordenes-y-cuerno.md](ordenes-y-cuerno.md)).
- **C, los intrusos:** hecho tras comprobar en Stonehill que hacía falta ([intrusos.md](intrusos.md)).
- **D, la bolita:** medida y **no hizo falta**. Java, sin grupos, ya pelea como Bedrock con la reserva
  ([bolita.md](bolita.md)).
- La revisión de cada bloque la hizo un workflow de varios agentes, no Astra.
- Queda la medida de rendimiento con el PC despejado y que Limbers lo juegue todo.
