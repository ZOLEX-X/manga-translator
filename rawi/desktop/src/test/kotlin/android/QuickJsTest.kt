package android

import app.cash.quickjs.QuickJs
import app.cash.quickjs.QuickJsException
import org.junit.jupiter.api.Assertions.assertArrayEquals
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows

class QuickJsTest {
    @Test
    fun runsModernScripts() {
        QuickJs.create().use { js ->
            // The shape of the seed script MangaTek runs: helpers, arrow functions, try/catch, JSON.stringify.
            val script = """
                function h(a){ return a.split('').reverse().join(''); }
                JSON.stringify([ (() => { try { return h('cba'); } catch (e) { return String(e); } })(), (x => x * 2)(21) ])
            """
            assertEquals("[\"abc\",42]", js.evaluate(script))
            assertEquals(3, js.evaluate("1 + 2"))
            assertEquals(1.5, js.evaluate("3 / 2"))
            assertEquals(true, js.evaluate("'a' < 'b'"))
            assertNull(js.evaluate("undefined"))
            assertArrayEquals(arrayOf<Any?>("a", 1), js.evaluate("['a', 1]") as Array<*>)
            js.evaluate("var kept = 7;")
            assertEquals(7, js.evaluate("kept"))
            assertThrows<QuickJsException> { js.evaluate("throw new Error('boom')") }
        }
    }
}
