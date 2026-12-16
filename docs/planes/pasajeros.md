# Fase 6, bloque B: pasajeros (y sin balsa de más plazas)

*2026-12-15. Plan y resultado del bloque B de la [Fase 6](fase-6.md). Limbers: «acepto todas tus recomendaciones».*

## Decisiones

- **Sin balsa propia de más plazas.** El barco del juego, de 2 plazas, basta: los invasores se juntan de dos en dos
  (escena B: 6 soldados en 3 barcos, 3,5 s). Una balsa propia sería un modelo, una entidad y una física nuevos sin que
  ninguna prueba lo pida. Se vuelve a mirar si en Old Fallen Castle los barcos se quedan cortos.
- **Arqueros y magos cruzan de pasajeros.** Con `boat` en su grupo no llevan barco: van a la orilla, esperan mirando al
  agua y suben al barco de un soldado que los espera. Quien rema espera hasta 3 s a quien viene a embarcar a menos de 6
  bloques, y el pasajero va por la orilla hasta el barco que espera (a 6 bloques de su casilla, no a 3 como el que
  lleva el suyo). Es lo que haría un jugador sin barco.
- **Su propio campo, «de pasajeros»** (`Battle.passengerFlow`): andar y cruzar en barco, sin picar en ningún sitio ni
  poner escaleras, porque no saben hacer ninguna de las dos cosas. Lo siguen si les llega. Con la puerta cerrada, si
  el agua no lleva al otro lado, no les llega y siguen como siempre: el campo de acercamiento y la puerta.

## Lo que se ha leído

- `InvaderArcher.registerGoals`, `InvaderMage.registerGoals`: no llaman a las tareas del soldado. Las de barco van
  ahora en `Invader.addBoatGoals`, que llaman las tres clases.
- `Battle.flowFor`: los que no pican siguen el de acercamiento o el de andar. Se añade el de pasajeros antes, solo si
  les llega.
- `SiegeGame` repartía `boat` solo a los que pican: ahora a todos.

## Pruebas

- GameTest `arquerosCruzanDePasajeros`: 3 soldados con barco y 3 arqueros de pasajeros en el lago sin rodeo. Los 6
  en tierra al otro lado en 40 s o menos, y ningún arquero pone un barco. **Resultado: 3,5 s, en los 3 barcos de los
  soldados.**

## Pendiente

- Un pasajero que llega a la orilla cuando ya no queda ningún barco por salir espera allí. Si en 60 s no hay barco,
  la red de seguridad de la oleada (`WaveStall`) lo retira.
