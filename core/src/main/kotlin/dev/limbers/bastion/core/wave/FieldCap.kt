package dev.limbers.bastion.core.wave

/**
 * El tope de unidades de cada bando en el campo a la vez (Fase 7, bloques A y B, docs/planes/fase-7.md): el mismo para
 * los dos. Lo que no cabe espera en la reserva y entra por tandas conforme caen los de delante (`WaveRelease`, y los
 * refuerzos en `WavePlan.reinforcementsDue`). Un mapa puede poner otro (`MapDef.fieldCap`).
 */
object FieldCap {
	/**
	 * 400 por bando, de la medida del techo (bloque A, docs/planes/techo.md, 2026-12-15): Stonehill con unas 980 unidades
	 * va a 20 ticks/s con el p95 en 25 ms, y el llano con 2.000, en 28 ms. El techo (p95 de 40 ms) queda hacia las 800 por
	 * bando; el tope es la mitad, para dejar sitio a los jugadores conectados y al cliente, que en el PC de Limbers corre en
	 * la misma máquina. Es lo que en Bedrock se buscaba: batallas de 400 por bando.
	 */
	const val DEFAULT = 400
}
