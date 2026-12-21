# Fase 7, bloque C: lugares

*2026-12-20. Hecho el mismo día, con sus pruebas y medido en Stonehill. Plan de la fase en [fase-7.md](fase-7.md). Idea de Limbers (2026-11-07, Bedrock `docs/IA.md`, «lugares en
vez de un solo castillo»): un mapa con aldeas y soldados en cada una, que defienden la suya y, si los superan, se retiran
a la más cercana que aún resista, o a la base.*

## Decisiones de Limbers (2026-12-20)

Las tres recomendadas:

- **Órdenes del jugador:** al lugar donde está; fuera de todos, a todo el mapa.
- **«Aún tiene tropas»:** por fuerza frente a los invasores cercanos, como la moral, no por número.
- **Un lugar caído** no se recupera durante la oleada; en el descanso, los aliados vuelven a sus lugares.

## Lo que se ha leído

| Dónde | Para qué |
|---|---|
| `game.DefenseLines`, `core.morale.Morale` | El repliegue: una sola línea, un patio y una torre por mapa |
| `game.AllyOrders`, `HornEscorts`, `Intruders`, `core.map.BaseZone` | Órdenes a todos, un punto de salida y una zona de intrusos por mapa |
| `game.SiegeGame` (`flowGoals`, `lineChanged`, `reinforce`, `postFor`, `startRepairs`, `alliesOutside`) | Los campos llevan a un solo patio; la reparación supone que todo aliado es de dentro |
| `director.Battle` (`inside`, `castle`, `sieging`, `flowFor`), `unit.ai.WalkTo`, `FallBackGoal`, `MageBoltGoal` | «Dentro» es «el campo de andar llega»: con una aldea fuera del muro deja de ser verdad |
| Bedrock, `docs/IA.md`, «Primer paso de la Fase 4» | Las cuatro reglas, iguales para todos los lugares |

## Cómo queda

- **Formato.** Los datos de siempre del mapa (aliados, puestos, patio, torre, salida) son los de la **base principal**, y
  `places` añade los demás lugares, cada uno con los suyos. Un mapa sin `places` es un mapa con un solo lugar: no se
  reescribe ninguno y no cambia nada en ellos. La zona de cada lugar es el cilindro que envuelve sus puntos (`BaseZone`,
  lo que ya había). Las puertas son de la base.
- **Cada aliado es de un lugar** (`Defender.site`) y cada lugar tiene su línea (puesto, reunión, último reducto).
- **Retirada.** Superado, primero dentro de su lugar; en la última capa, al lugar más cercano **andando** (por los pasos
  del campo, no en línea recta) que resista; si no hay ninguno, a la base, si se llega. Sin camino, aguanta donde está.
  De la base no se va nadie: es el último sitio.
- **«Resiste»:** la vida de los suyos es al menos la mitad de la vida de los invasores a 12 bloques de ellos: las dos
  cifras de la moral.
- **Cae** el lugar sin soldados en pie cuando los últimos se han ido o cuando entran invasores. Un arquero en lo alto de
  una torre no lo sostiene: si no, los invasores se quedarían al pie para siempre.
- **Los invasores van al lugar en pie más cercano.** Un solo campo con varias metas (el centro de cada lugar en pie); al
  caer uno, se quita su meta y se recalcula por tandas. Cada frente va así al que le queda más cerca, sin calcular un
  campo por lugar.
- **Los aliados, un campo por lugar** (solo con varios): sirve para saber a cuál se llega andando y a qué distancia, y
  para ir de uno a otro (`WalkTo`; el buscador del juego no pasa de 32 bloques). El de la base con la puerta cerrada es
  además «el interior del castillo».
- **Muro y aldea fuera:** los invasores de fuera amenazan a los aliados de fuera, no a los de dentro; el mago que puede
  llegar andando a un lugar en pie pelea allí en vez de tirar al muro; repara el muro gente de dentro, y los de la aldea
  no impiden cerrarlo.
- **Refuerzos:** al lugar atacado con menos fuerza frente a lo que tiene encima; sin ninguno atacado, al que más
  guarnición ha perdido. Nunca a uno caído ni a uno al que no se llega andando.
- **Intrusos y órdenes,** por la zona de cada lugar.

## Pruebas

- JUnit: `PlacesTest` (refugio, refuerzo, en qué lugar está un punto), `MoraleTest`, `MapFormatTest` y `BaseZoneTest` con
  un mapa de varios lugares, y los mapas de hoy con uno solo.
- GameTest: `superadosLleganAlOtroLugar`, `invasoresSiguenAlSiguienteLugar`, `vuelvenASuLugarEnElDescanso`,
  `ordenSoloEnSuLugar`, `refuerzoAlLugarQueLoNecesita`, `aldeaFueraDelMuro`.
- **83 GameTest, 5 pasadas de 5** en verde.

Lo que encontraron las pruebas: un soldado de la aldea y otro de la base, con el muro en medio pero a 5 bloques, formaban
el mismo grupo de moral, y el de la base huía por los invasores de fuera. Los grupos se hacen ahora por lugar.

## Medido

2026-12-20, mod 0.0.1, MC 26.3, servidor de desarrollo con Lithium en el PC de Windows, sin jugadores, Stonehill recién
repuesto, `/bastion medir 240` con la partida ya montada. **El PC no estaba despejado:** Notion gastaba un 10 % de la CPU.
Por eso se midió también la versión anterior, en las mismas condiciones. Una medida de cada una:

| Versión | ticks/s | Media | p95 | Peor |
|---|---|---|---|---|
| Bloque B (`995a4ed`) | 20,00 | 1,24 ms | 2,64 ms | 43 ms |
| Con lugares (`d7246bb`) | 20,00 | 1,32 ms | 2,93 ms | 58 ms |

La diferencia, 0,08 ms de media, cabe en lo que cambia una batalla a otra. **Con varios lugares no se ha medido:** ningún
mapa los tiene aún. Se mide en el bloque D, con Ice Castle.

## Cómo se escribe en un mapa

```json
"baseName": "el castillo",
"places": [
	{
		"id": "aldea", "name": "la aldea",
		"allies": [{ "unit": "ally_soldier", "at": [10.5, 64, 5.5] }],
		"defensePosts": [{ "at": [12.5, 64, 8.5], "kind": "front" }],
		"rallyPoints": [[9.5, 64, 5.5]]
	}
]
```

`rallyPoints` es obligatorio en cada lugar (y en la base, si hay `places`); `keep` y `sortiePoint`, opcionales.

## Riesgos

- **Memoria:** un campo por lugar, del tamaño de la caja entera (8 bytes por casilla). Con Ice Castle puede ser mucho:
  se mira en el bloque D.
- **Un arquero en lo alto no sostiene su lugar:** con los soldados caídos, los invasores pasan de largo y él sigue tirando.
- **Lugares lejanos:** correr al otro lugar puede pasar de 45 s; el plazo crece con la distancia.
