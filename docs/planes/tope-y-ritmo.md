# Fase 7, bloque B: tope, reservas, presupuesto y ritmo

*2026-12-15. Plan de la fase en [fase-7.md](fase-7.md); el tope sale de [techo.md](techo.md). Hecho, medido y con sus
pruebas el mismo día. Falta que Limbers lo juegue.*

## Decisiones de Limbers (2026-12-15)

Las cuatro, con la recomendación del plan de la fase:

- **Costes:** soldado 1, arquero y mago 2. Las escaleras y el barco no cuestan más.
- **Ajuste del presupuesto:** sí, como mucho un 20 % arriba o abajo, por los jugadores y los aliados vivos.
- **Ritmo:** cuatro etapas: escaramuza (una parte pequeña), choque fuerte (la mayor), respiro de 20-30 s sin que salga
  nadie y nuevo empuje con el resto.
- **Derrota:** también sin aliados ni refuerzos, aunque queden vidas.

## Lo que se ha leído

| Dónde | Para qué |
|---|---|
| `core.wave.WavePlan`, `game.SiegeGame` (`startWave`, `spawnDue`, `callBreachTroops`, `reinforce`, `watchStall`, `updateBar`) | Cómo salían las oleadas: todas las órdenes a la lista `pending` con su tick, por tandas fijas, sin tope |
| `core.game.Siege` | La derrota solo llegaba por las vidas (`PlayerDied`) |
| `core.unit.Units`, `core.map.MapDef`, `MapValidator` | Dónde van el coste (la ficha) y lo nuevo del mapa |
| Las GameTest de la partida (`partidaOleadas`, `partidaRefuerzos`, `testMap`) | Cuentan con las tandas seguidas a ticks exactos: el ayudante de prueba elige las tandas seguidas y sin ajuste |
| Bedrock: `docs/ROADMAP.md` (Fase 4), `docs/IA.md` | La idea: «mismo tope para cada bando, y una reserva que entra por grupos conforme caen», presupuesto por costes, ritmo por etapas, regla de derrota |

## Cómo quedó

- **Coste en la ficha** (`UnitDef.cost`): 1 por defecto; el arquero y el mago invasores, 2.
- **Presupuesto** (`core.wave.WaveBudget`): los grupos de la oleada en el mapa dan **la mezcla**, y su coste es el
  presupuesto base (o `budget` en la oleada, si el mapa lo pone). Con el presupuesto del mapa sale la oleada del mapa
  tal cual (lo comprueba una prueba con los mapas reales). El ajuste: +10 % por cada jugador de más (sin jugadores o
  con uno, nada) y un 10 % por cada guarnición entera de aliados vivos de más o de menos frente a los del mapa, todo
  entre 0,8 y 1,2. El presupuesto ajustado se gasta con la mezcla del mapa, y lo que sobra al redondear compra las
  unidades que aún se pueden pagar.
- **Ritmo** (`core.wave.WaveRelease`): cada grupo se reparte entre la escaramuza (15 %), el choque (50 %) y el empuje
  (el resto), redondeando sobre lo acumulado; dentro de cada etapa, cada grupo repartido a lo largo de ella (los magos y
  los arqueros no salen todos al final). El choque empieza cuando ha caído la mitad de la escaramuza o 20 s después de
  su último hombre; el respiro, de 20 a 30 s al azar por oleada, cuenta desde la última tanda del choque. El
  `pacing: "steady"` del mapa vuelve a las tandas seguidas de antes.
- **Tope** (`core.wave.FieldCap`, 400 por bando; un mapa puede poner `fieldCap`): una tanda sale solo si cabe entera,
  así que la reserva entra por grupos al caer los de delante. La tropa de brecha, a su hora y mientras quepa. Los
  refuerzos aliados, igual (`WavePlan.reinforcementsDue`).
- **Derrota sin tropas** (`SiegeEvent.AlliesLost`, efecto `Routed`): en plena oleada, sin aliados en pie y sin
  refuerzos por salir. Solo en mapas con tropas (aliados al empezar o refuerzos). Título: «Derrota. Sin tropas».
- **En la barra**, «respiro» durante el respiro; en `/bastion partida estado`, la etapa y el tope. En el registro, el
  presupuesto de cada oleada con su ajuste, y cada cambio de etapa.

## Pruebas

- JUnit: `WaveBudgetTest` (costes, ajuste entre 0,8 y 1,2, presupuesto gastado entero con la mezcla, los mapas reales
  sin cambiar), `WaveReleaseTest` (las tandas seguidas iguales que `WavePlan`; el reparto 15/50/35; el choque al caer la
  mitad o a los 20 s; el respiro; el tope que espera a la tanda entera; un tope menor que la tanda; los refuerzos con
  tope), `SiegeTest` (la derrota sin tropas, solo en plena oleada), `MapScaleTest`.
- GameTest: **`topeEnElCampo`** (tope de 4, oleada de 12 en tandas de 2: nunca más de 4 en pie, y las tandas entran
  enteras al caer dos), **`oleadaPorEtapas`** (escaramuza, choque, respiro de 20-30 s y empuje, en ese orden) y
  **`derrotaSinTropas`**. 77 GameTest, **5 pasadas de 5** en verde.

## Medido

Mismo PC y servidor que [techo.md](techo.md), despejado y sin jugadores.

- **Stonehill normal** (`/bastion medir 240` nada más empezar): **20,01 ticks/s, 1,23 ms de media, p95 2,20 ms, peor
  45 ms**. La referencia de la mañana, sin el bloque B: 1,14 / 2,58 / 41. Igual.
- **Stonehill ×12, tercera oleada:** **nunca más de 400 invasores en pie** (mirado cada 10 s con `partida estado`);
  **7,25 ms de media, p95 11,36, peor 32,6**, frente a 18,69 / 24,57 / 67 sin tope.

## Lo que se vio, para contárselo a Limbers

- **Las oleadas duran más:** el respiro son 20-30 s más por oleada, y la escaramuza va por delante del grueso. En la
  barra pone «respiro».
- **Con las oleadas multiplicadas (×12), las tandas son de 96** y esperan a que quepan enteras, así que se ven ratos
  largos con 300 en pie y 500 esperando. Con las tandas de los mapas (5 a 8) no pasa.
- **El invasor rezagado de la ladera de Stonehill** (apuntado en la Fase 5) sigue ahí: la oleada 1 tarda en cerrarse
  hasta que la red de seguridad lo retira. No es del bloque B.
