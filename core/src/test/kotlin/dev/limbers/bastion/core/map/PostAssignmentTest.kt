package dev.limbers.bastion.core.map

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows

class PostAssignmentTest {
	private val from = Pos(10.0, 20.0, 30.0)

	@Test
	fun `a ranged ally chooses the nearest high post in three dimensions`() {
		val posts = listOf(
			DefensePost(from, PostKind.FRONT),
			DefensePost(Pos(10.0, 26.0, 30.0), PostKind.HIGH),
			DefensePost(Pos(13.0, 21.0, 31.0), PostKind.HIGH),
			DefensePost(Pos(11.0, 21.0, 36.0), PostKind.HIGH),
		)
		assertEquals(2, PostAssignment.choose(posts, listOf(0, 0, 0, 0), ranged = true, from = from))
	}

	@Test
	fun `equally distant high posts favor the first in map order`() {
		val posts = listOf(
			DefensePost(Pos(12.0, 22.0, 30.0), PostKind.HIGH),
			DefensePost(Pos(8.0, 22.0, 30.0), PostKind.HIGH),
		)
		assertEquals(0, PostAssignment.choose(posts, listOf(0, 0), ranged = true, from = from))
	}

	@Test
	fun `a ranged ally skips the nearest high post when full`() {
		val posts = listOf(
			DefensePost(Pos(10.0, 21.0, 30.0), PostKind.HIGH),
			DefensePost(Pos(10.0, 22.0, 30.0), PostKind.HIGH),
		)
		assertEquals(1, PostAssignment.choose(posts, listOf(2, 1), ranged = true, from = from))
	}

	@Test
	fun `there is no assignment when all posts are full`() {
		val posts = listOf(DefensePost(from, PostKind.HIGH), DefensePost(from, PostKind.FRONT))
		assertNull(PostAssignment.choose(posts, listOf(2, 3), ranged = true, from = from))
		assertNull(PostAssignment.choose(posts, listOf(2, 3), ranged = false, from = from))
	}

	@Test
	fun `a melee ally skips high posts and follows map order`() {
		val posts = listOf(
			DefensePost(from, PostKind.HIGH),
			DefensePost(Pos(15.0, 20.0, 30.0), PostKind.SIDE),
			DefensePost(Pos(11.0, 20.0, 30.0), PostKind.FRONT),
		)
		assertEquals(1, PostAssignment.choose(posts, listOf(0, 0, 0), ranged = false, from = from))
		assertEquals(2, PostAssignment.choose(posts, listOf(0, 2, 0), ranged = false, from = from))
		assertNull(PostAssignment.choose(posts, listOf(0, 2, 3), ranged = false, from = from))
	}

	@Test
	fun `explicit capacity overrides the default for each post`() {
		val posts = listOf(
			DefensePost(Pos(10.0, 21.0, 30.0), PostKind.HIGH, capacity = 1),
			DefensePost(Pos(10.0, 22.0, 30.0), PostKind.HIGH, capacity = 3),
			DefensePost(from, PostKind.SIDE),
		)
		assertEquals(1, PostAssignment.choose(posts, listOf(1, 2, 0), ranged = true, from = from))
		assertNull(PostAssignment.choose(posts, listOf(1, 3, 0), ranged = true, from = from))
	}

	@Test
	fun `there must be one occupancy count per post`() {
		val posts = listOf(DefensePost(from, PostKind.HIGH))
		assertThrows<IllegalArgumentException> {
			PostAssignment.choose(posts, emptyList(), ranged = true, from = from)
		}
		assertThrows<IllegalArgumentException> {
			PostAssignment.choose(posts, listOf(0, 0), ranged = false, from = from)
		}
	}
}
