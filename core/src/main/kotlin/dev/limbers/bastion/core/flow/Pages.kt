package dev.limbers.bastion.core.flow

/*
 * Tablas del tamaño de la zona de un campo que solo ocupan lo que se usa (docs/planes/ice-castle.md). La zona de un mapa
 * grande tiene millones de casillas y se pisa una pequeña parte: el aire de arriba y la roca de abajo no tienen distancia.
 * Se guardan por páginas de 256 casillas seguidas (una tira del suelo), que se crean la primera vez que se escribe en ellas.
 */

private const val SHIFT = 8
private const val SIZE = 1 shl SHIFT
private const val MASK = SIZE - 1

private fun pagesFor(size: Int) = (size + MASK) ushr SHIFT

/** Enteros por casilla; -1 donde no se ha escrito. */
internal class IntPages(size: Int) {
	private val pages = arrayOfNulls<IntArray>(pagesFor(size))

	operator fun get(i: Int): Int {
		val p = pages[i ushr SHIFT]
		return if (p == null) -1 else p[i and MASK]
	}

	operator fun set(i: Int, value: Int) {
		val p = pages[i ushr SHIFT] ?: IntArray(SIZE) { -1 }.also { pages[i ushr SHIFT] = it }
		p[i and MASK] = value
	}

	/** Cuántas casillas cumplen `accept`, de las escritas. */
	fun count(accept: (Int) -> Boolean): Int = pages.sumOf { p -> p?.count(accept) ?: 0 }
}

/** Objetos por casilla; nulo donde no se ha escrito. */
internal class RefPages<T : Any>(size: Int) {
	private val pages = arrayOfNulls<Array<Any?>>(pagesFor(size))

	@Suppress("UNCHECKED_CAST")
	operator fun get(i: Int): T? = pages[i ushr SHIFT]?.get(i and MASK) as T?

	operator fun set(i: Int, value: T?) {
		val p = pages[i ushr SHIFT] ?: if (value == null) return else arrayOfNulls<Any?>(SIZE).also { pages[i ushr SHIFT] = it }
		p[i and MASK] = value
	}
}
