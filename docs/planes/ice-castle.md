# Fase 7, bloque D: Ice Castle y varios frentes

*2026-12-20. Plan de la fase en [fase-7.md](fase-7.md); los lugares, en [lugares.md](lugares.md). Limbers: «continúa hasta
finalizar toda la fase 7».*

## El terreno

`Ice Castle 1.1.mcworld`, convertido con Chunker 1.21.0 en 9 s (69 MB, 1.424 × 1.392 bloques). Mirado con un lector de
regiones propio (en el bloc de notas de la sesión) y una búsqueda a pie sobre los bloques:

- **El castillo**, en una meseta (suelo a y 115-116): de x -2755 a -2583 y de z 7 a 245. Dos puertas iguales, al **oeste**
  (x -2745, abierta, por donde sube el camino) y al **este** (x -2594, con un rastrillo de muretes de piedra bajado).
  Detrás de cada una, **un patio**; los dos dan al **gran salón** (x -2672, z 126). Con las dos tapadas no hay otra entrada.
- **La aldea**, abajo al oeste (y 69-77): casas a los lados de un cruce de caminos en x -2950, a unos 210 pasos de la
  puerta. Cuesta arriba, se sube andando sin cortes.
- **Al este** de la puerta, la misma meseta, sin casas. De una puerta a la otra por fuera hay unos 430 pasos.

## Cómo se juega

| Lugar | Quién lo ataca |
|---|---|
| **La aldea**, fuera del muro | El frente del oeste, lo primero |
| **El patio del oeste**, tras su puerta | El frente del oeste, cuando cae la aldea y abre la puerta |
| **El patio del este**, tras la suya | El frente del este, desde el principio |
| **El gran salón** (la base), con su piso alto de reducto | Los dos, cuando caen los patios |

- **Cifras:** las oleadas de Stonehill y Old Fallen Castle (25, 46 y 68) **por frente**: 50, 92 y 136. La guarnición, la
  de Stonehill (12) en cada patio, 8 en la aldea y 6 en el salón; los refuerzos, el doble que en Stonehill. Las puertas,
  de bloque reforzado y tres capas, como la de Stonehill. Sin escaleras de mano: la muralla mide 20.

## Lo que hay que cambiar en el código

La partida admite varias puertas en el mapa, pero da por hecho que solo hay una:

- **Cada puerta por su cuenta.** Al abrirse la segunda no pasaba nada (ni aviso, ni campos nuevos, ni su tropa de brecha).
  Ahora se vigila cada una: aviso con su nombre, campos al día y su tropa.
- **La puerta de cada invasor es la más cercana**, no la primera del mapa.
- **Con una puerta abierta, la otra sigue cerrada:** los invasores de delante de la cerrada no cuentan como «dentro» para la
  moral, y sus magos y arqueros siguen con su puerta en vez de rodear el castillo. Los soldados, que pican, eligen solos
  con su campo de asalto lo que cueste menos.
- **Reparar:** un equipo por puerta rota.
- **Memoria de los campos.** La caja de este mapa son unos 5 millones de casillas, y cada campo reservaba la caja entera,
  aunque solo se pise una pequeña parte. Pasan a guardarse por páginas, solo las que se usan. Así no hace falta partir el
  mapa en un campo por lugar.

## Pruebas

- JUnit: los campos por páginas (las pruebas de `FlowField` y `FlowGraph` de siempre), y el mapa en `RealMapsTest`.
- GameTest `dosPuertasCadaUnaPorSuCuenta`.
- En el servidor: `/bastion mapa ice-castle comprobar`, una partida entera y la medida.
