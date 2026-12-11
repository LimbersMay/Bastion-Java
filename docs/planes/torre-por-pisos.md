# La torre por pisos: el repliegue sube (arreglo del bloque A de la Fase 5)

2026-12-10. Escrito por Claude (Opus 5.5) tras jugarlo Limbers.

## El fallo

Limbers, jugando en Stonehill: «Cuando se repliegan en la torre se meten todos aquí a dar vueltas, ninguno sube». La
captura es de la sala de la planta baja de la torre del homenaje.

## Lo que se encontró

Leí los bloques de la torre directamente de los archivos del mundo, con un script de Python (Anvil y NBT, formato de
26.3), y busqué caminos a pie con una búsqueda en anchura, como anda un mob:

- **La sala de abajo es un callejón sin salida.** Ocupa x -331..-316, z 184..193, con el suelo a y 127. No tiene
  escalera por dentro. El punto `keep` del mapa, que puse yo en el bloque A, estaba en su centro.
- **A los pisos de arriba se sube por fuera.** Desde el patio, una escalera (x -317, z 201 a 196) lleva a la puerta del
  piso 2 (x -322, z 193, suelo a y 135).
- Del piso 2 al 3 (suelo a y 140) sube una escalera de madera en la esquina noreste (x -317..-316, z 188 a 184). Su
  salida está en z 184: el resto del hueco lo cierra una barandilla de trampillas abiertas.
- El piso 4 (suelo a y 145) tiene una escala de mano. El buscador de caminos del juego no la usa, así que ese piso no
  cuenta.

En una partida con el atajo nuevo (`/bastion partida repliegue torre`) se vio el fallo de fondo, aparte de la sala:

- **El buscador del juego se rinde.** Con el alcance de los aliados (32), la búsqueda se acaba dentro de la sala, que
  queda justo debajo de la casilla. El juego da entonces el camino al punto más cercano en línea recta: encima de la
  mesa, bajo su casilla, para siempre. Llegaron 4 de 8.
- **La barandilla de trampillas.** El buscador cree que se cruzan (un fallo conocido de Minecraft), y un soldado se
  quedó empujándola.
- **La vuelta en el descanso.** Uno se quedó en el rellano del piso 2, y la reparación del muro descartaba a los
  soldados del piso 3 («no tiene camino hasta detrás del muro»).

## Lo que se ha hecho

1. **`MapDef.keep` es una lista: un punto por piso**, del primero al último. Stonehill tiene dos: el piso 2
   (-321.5, 136, 188.5) y el piso 3 (-320.5, 141, 188.5), en el centro de cada piso y lejos de las escaleras.
2. **Los replegados se reparten entre los pisos por turnos.** A cada uno le toca una casilla en el 9x9 alrededor del
   punto de su piso, sin nadie en las casillas de al lado (`SpawnCells` con `spacing`). Antes iban en un 5x5 pegados,
   y se empujaban sin parar: era el «dar vueltas».
   - Las casillas ocupadas se sacan cada vez de los puestos de los aliados vivos de esa capa: las de los muertos
     quedan libres.
   - Si su piso está lleno, se prueba el otro. Después, sin separación, y solo al final el punto del piso.
3. **Los invasores van al último piso** (`SiegeGame.flowGoals`): suben por la escalera de fuera y por el piso 2, y
   pelean con los replegados de cada piso por el camino.
4. **`WalkTo`: cuando el camino del juego no llega, un aliado da unos pasos por el campo de andar** de la partida, y
   vuelve a probar. El campo da bien la vuelta porque trata las trampillas abiertas como pared.
   - Si el campo le acerca a su casilla, pasos hacia ella.
   - Si el camino ni siquiera avanza, pasos hacia la meta del campo: el patio, o la torre con la línea en ella. Desde
     ahí el buscador ya llega.
   - Lo usan el repliegue (`FallBackGoal`, también cuando lleva 3 s sin acercarse) y la vuelta al puesto
     (`ReturnToPostGoal`: refuerzos que van a la torre y replegados que vuelven en el descanso).
   - Siempre andando, con el buscador del juego hasta cada paso: sin teletransportes.
   - Si no hay paso posible y el camino no avanza, deja un aviso «Andar: … no avanza» en el registro, como mucho cada
     10 s por unidad, para ver dónde se atasca.
5. **La vuelta del descanso pasa por el patio** (`Defender.via`). Quien estaba en la torre baja primero al punto del
   patio más cercano y desde ahí va a su puesto. Sin esto, algunos acababan en el paseo de ronda, que no tiene salida
   (encima del pasadizo, en -296, 134, 203), o en el rellano del piso 2. El punto de paso se borra al llegar a 2,5
   bloques o si se repliega otra vez. Con escolta no cuenta.
6. **Reparar el muro:** el soldado lejos de detrás del muro (en un piso de la torre) ya no se da por perdido. Se vuelve
   a mirar al bajar.
7. **Atajo de pruebas:** `/bastion partida repliegue patio|torre`, como los de brecha y descanso.

## Pruebas

- **GameTest `torrePorPisos`:** una plataforma a 3 bloques con escalones. 4 replegados: 2 arriba y 2 abajo, sin nadie
  pegado, y el campo de los invasores lleva arriba.
  - Se repliegan con el atajo, en la cuenta atrás y sin invasores. La primera versión usaba la moral en plena oleada,
    y en 1 de 5 pasadas los de arriba bajaban a pelear (el radio de 16 del patio cubre toda la arena).
- **GameTest `repliegueSaleDeDebajo`:** el soldado está bajo la plataforma, en una sala cuya única salida obliga a dar
  la vuelta, con el alcance bajado a 6.
  - Sin `WalkTo` falla como en Stonehill: «sigue en y 1.0», justo debajo.
  - Con `WalkTo` sube en 151 ticks.
- **En Stonehill**, con el atajo, partiendo del mundo limpio:
  - Los 8 cuerpo a cuerpo llegan: 4 al piso 2 y 4 al piso 3. A los 20 s siguen en su casilla.
  - Tras la brecha, los invasores suben por la escalera de fuera, y los del piso 2 bajan unos escalones a pararlos.
  - En el descanso, con el punto de paso del patio, a los 40 s están todos en la puerta. Los reparadores ponen los 6
    bloques que faltaban y la puerta se cierra.
- 69 GameTests, 5 pasadas seguidas en verde, y `./gradlew build` en verde.

## Revisión

Un workflow de 11 agentes (unos 827.000 tokens) revisó el cambio y otros intentaron refutar cada hallazgo:

- **Confirmado y arreglado:** las casillas de la torre se acababan. Era un 3x3 por piso con separación, y las de los
  muertos no se liberaban, así que los siguientes iban todos al punto del centro. Ahora: 9x9, casillas de los vivos y
  los otros pisos (punto 2 de arriba).
- **Descartados, 7.** Uno se apunta: la zona del castillo para los intrusos encogió un poco, porque el punto de la
  torre ya no está en la sala de abajo, y la esquina noroeste de la torre queda fuera. Se vigila al jugar de noche.

Una segunda revisión, solo de lo cambiado después (3 agentes, unos 240.000 tokens), confirmó 2 fallos del punto de paso.
Los dos están arreglados:

- **El reparador conservaba el punto de paso.** Bajaba de la torre, la reparación se lo llevaba antes de llegar al
  patio y, al acabar, volvía al patio a buscarlo, a veces ya en la oleada siguiente. Ahora el punto se borra al empezar
  a reparar, con la retirada y con la caza. No se borra al empezar la oleada: quien aún baja lo necesita.
- **El escolta liberado al vencer con la línea en la torre** quedaba apuntado como de la torre, y bajaba al patio sin
  haber estado allí. Ahora la línea vuelve al campo (`recall`) antes de liberar a los escoltas.

## Lo que queda

- **El piso 4 no se usa**, por la escala de mano. Si Limbers quiere que suban hasta arriba del todo, habría que hacer
  que los aliados trepen escalas: eso es otro trabajo.
- **Los tiradores no se repliegan**, como antes (solo los cuerpo a cuerpo).
