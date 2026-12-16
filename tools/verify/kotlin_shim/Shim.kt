package org.junit

import kotlin.reflect.KClass

class NoneThrowable : Throwable()

@Retention(AnnotationRetention.RUNTIME)
@Target(AnnotationTarget.FUNCTION)
annotation class Test(val expected: KClass<out Throwable> = NoneThrowable::class)

@Retention(AnnotationRetention.RUNTIME)
@Target(AnnotationTarget.FUNCTION)
annotation class Before

@Retention(AnnotationRetention.RUNTIME)
@Target(AnnotationTarget.FUNCTION)
annotation class After

object Assert {
    @JvmStatic fun fail(message: String? = null): Nothing = throw AssertionError(message)
    @JvmStatic fun assertTrue(condition: Boolean) { if (!condition) throw AssertionError("expected true") }
    @JvmStatic fun assertTrue(message: String?, condition: Boolean) { if (!condition) throw AssertionError(message) }
    @JvmStatic fun assertFalse(condition: Boolean) { if (condition) throw AssertionError("expected false") }
    @JvmStatic fun assertFalse(message: String?, condition: Boolean) { if (condition) throw AssertionError(message) }
    @JvmStatic fun assertSame(expected: Any?, actual: Any?) { if (expected !== actual) throw AssertionError("expected same instance") }
    @JvmStatic fun assertNotSame(unexpected: Any?, actual: Any?) { if (unexpected === actual) throw AssertionError("expected different instances") }
    @JvmStatic fun assertNull(value: Any?) { if (value != null) throw AssertionError("expected null but was $value") }
    @JvmStatic fun assertNull(message: String?, value: Any?) { if (value != null) throw AssertionError("$message: $value") }
    @JvmStatic fun assertNotNull(value: Any?) { if (value == null) throw AssertionError("expected not null") }
    @JvmStatic fun assertNotNull(message: String?, value: Any?) { if (value == null) throw AssertionError(message) }
    @JvmStatic fun assertEquals(expected: Any?, actual: Any?) { if (expected != actual) throw AssertionError("expected <$expected> but was <$actual>") }
    @JvmStatic fun assertEquals(message: String?, expected: Any?, actual: Any?) { if (expected != actual) throw AssertionError("$message: expected <$expected> but was <$actual>") }
    @JvmStatic fun assertEquals(expected: Long, actual: Long) { if (expected != actual) throw AssertionError("expected <$expected> but was <$actual>") }
    @JvmStatic fun assertEquals(message: String?, expected: Long, actual: Long) { if (expected != actual) throw AssertionError("$message: expected <$expected> but was <$actual>") }
    @JvmStatic fun assertEquals(expected: Double, actual: Double, delta: Double) { if (expected.compareTo(actual) != 0 && Math.abs(expected - actual) > delta) throw AssertionError("expected <$expected> but was <$actual> delta $delta") }
    @JvmStatic fun assertEquals(message: String?, expected: Double, actual: Double, delta: Double) { if (expected.compareTo(actual) != 0 && Math.abs(expected - actual) > delta) throw AssertionError("$message: expected <$expected> but was <$actual>") }
    @JvmStatic fun assertEquals(expected: Float, actual: Float, delta: Float) { if (expected.compareTo(actual) != 0 && Math.abs(expected - actual) > delta) throw AssertionError("expected <$expected> but was <$actual> delta $delta") }
    @JvmStatic fun assertEquals(message: String?, expected: Float, actual: Float, delta: Float) { if (expected.compareTo(actual) != 0 && Math.abs(expected - actual) > delta) throw AssertionError("$message: expected <$expected> but was <$actual>") }
    @JvmStatic fun assertArrayEquals(expected: ShortArray, actual: ShortArray) { if (!expected.contentEquals(actual)) throw AssertionError("arrays differ") }
    @JvmStatic fun assertArrayEquals(expected: IntArray, actual: IntArray) { if (!expected.contentEquals(actual)) throw AssertionError("arrays differ") }
    @JvmStatic fun assertArrayEquals(expected: LongArray, actual: LongArray) { if (!expected.contentEquals(actual)) throw AssertionError("arrays differ") }
    @JvmStatic fun assertArrayEquals(expected: ByteArray, actual: ByteArray) { if (!expected.contentEquals(actual)) throw AssertionError("arrays differ") }
    @JvmStatic fun assertArrayEquals(expected: Array<out Any?>, actual: Array<out Any?>) { if (!expected.contentDeepEquals(actual)) throw AssertionError("arrays differ") }
    @JvmStatic fun assertArrayEquals(expected: FloatArray, actual: FloatArray, delta: Float) {
        if (expected.size != actual.size) throw AssertionError("length")
        for (i in expected.indices) if (Math.abs(expected[i] - actual[i]) > delta) throw AssertionError("arrays differ at $i")
    }
    @JvmStatic fun assertArrayEquals(expected: DoubleArray, actual: DoubleArray, delta: Double) {
        if (expected.size != actual.size) throw AssertionError("length")
        for (i in expected.indices) if (Math.abs(expected[i] - actual[i]) > delta) throw AssertionError("arrays differ at $i")
    }
}
