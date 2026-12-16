import java.lang.reflect.InvocationTargetException
import org.junit.After
import org.junit.Before
import org.junit.NoneThrowable
import org.junit.Test

fun main(args: Array<String>) {
    var pass = 0
    var fail = 0
    for (name in args) {
        val cls = Class.forName(name)
        for (method in cls.declaredMethods) {
            val test = method.getAnnotation(Test::class.java) ?: continue
            val instance = cls.getDeclaredConstructor().newInstance()
            try {
                for (b in cls.declaredMethods) if (b.getAnnotation(Before::class.java) != null) b.invoke(instance)
                method.invoke(instance)
                if (test.expected != NoneThrowable::class) throw AssertionError("expected exception")
                pass++
            } catch (e: InvocationTargetException) {
                val cause = e.cause
                if (test.expected != NoneThrowable::class && test.expected.java.isInstance(cause)) pass++
                else { fail++; println("FAIL ${cls.simpleName}.${method.name}: $cause") }
            } catch (e: Throwable) {
                fail++
                println("FAIL ${cls.simpleName}.${method.name}: $e")
            } finally {
                for (a in cls.declaredMethods) if (a.getAnnotation(After::class.java) != null) try { a.invoke(instance) } catch (ignored: Throwable) {}
            }
        }
    }
    println("PASS $pass FAIL $fail")
    System.exit(if (fail == 0) 0 else 1)
}
