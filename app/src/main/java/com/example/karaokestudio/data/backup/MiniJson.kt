package com.example.karaokestudio.data.backup

object MiniJson {

    const val MAX_CHARS = 8_000_000
    private const val MAX_DEPTH = 32

    fun write(value: Any?): String = StringBuilder().also { append(it, value) }.toString()

    private fun append(out: StringBuilder, value: Any?) {
        when (value) {
            null -> out.append("null")
            is Boolean -> out.append(value.toString())
            is Int, is Long -> out.append(value.toString())
            is Double -> {
                require(value.isFinite()) { "number is not finite" }
                out.append(value.toString())
            }
            is String -> appendString(out, value)
            is Map<*, *> -> {
                out.append('{')
                var first = true
                for ((key, item) in value) {
                    if (!first) out.append(',')
                    first = false
                    appendString(out, key.toString())
                    out.append(':')
                    append(out, item)
                }
                out.append('}')
            }
            is Iterable<*> -> {
                out.append('[')
                var first = true
                for (item in value) {
                    if (!first) out.append(',')
                    first = false
                    append(out, item)
                }
                out.append(']')
            }
            else -> throw IllegalArgumentException("unsupported value ${value::class.simpleName}")
        }
    }

    private fun appendString(out: StringBuilder, text: String) {
        out.append('"')
        for (char in text) {
            when {
                char == '"' -> out.append("\\\"")
                char == '\\' -> out.append("\\\\")
                char == '\n' -> out.append("\\n")
                char == '\r' -> out.append("\\r")
                char == '\t' -> out.append("\\t")
                char == '\b' -> out.append("\\b")
                char == '\u000C' -> out.append("\\f")
                char < ' ' -> out.append(String.format("\\u%04x", char.code))
                else -> out.append(char)
            }
        }
        out.append('"')
    }

    fun parse(text: String): Any? {
        require(text.length <= MAX_CHARS) { "document is too large" }
        val reader = Reader(text)
        val value = reader.value(0)
        reader.skipSpace()
        require(reader.atEnd()) { "unexpected data after the document" }
        return value
    }

    private class Reader(val text: String) {
        var position = 0

        fun atEnd(): Boolean = position >= text.length

        fun skipSpace() {
            while (position < text.length && text[position].isWhitespace()) position++
        }

        fun value(depth: Int): Any? {
            require(depth <= MAX_DEPTH) { "document is nested too deeply" }
            skipSpace()
            require(!atEnd()) { "unexpected end" }
            return when (val c = text[position]) {
                '{' -> obj(depth)
                '[' -> array(depth)
                '"' -> string()
                't' -> literal("true", true)
                'f' -> literal("false", false)
                'n' -> literal("null", null)
                else -> if (c == '-' || c.isDigit()) number() else throw IllegalArgumentException("unexpected character at $position")
            }
        }

        private fun literal(word: String, result: Any?): Any? {
            require(text.startsWith(word, position)) { "bad literal at $position" }
            position += word.length
            return result
        }

        private fun number(): Any {
            val start = position
            if (text[position] == '-') position++
            while (position < text.length && (text[position].isDigit() || text[position] in ".eE+-")) position++
            val token = text.substring(start, position)
            return token.toLongOrNull() ?: token.toDoubleOrNull() ?: throw IllegalArgumentException("bad number $token")
        }

        private fun string(): String {
            position++
            val out = StringBuilder()
            while (true) {
                require(position < text.length) { "unterminated string" }
                val c = text[position++]
                when (c) {
                    '"' -> return out.toString()
                    '\\' -> {
                        require(position < text.length) { "unterminated escape" }
                        when (val e = text[position++]) {
                            '"', '\\', '/' -> out.append(e)
                            'n' -> out.append('\n')
                            'r' -> out.append('\r')
                            't' -> out.append('\t')
                            'b' -> out.append('\b')
                            'f' -> out.append('\u000C')
                            'u' -> {
                                require(position + 4 <= text.length) { "bad unicode escape" }
                                out.append(text.substring(position, position + 4).toInt(16).toChar())
                                position += 4
                            }
                            else -> throw IllegalArgumentException("bad escape $e")
                        }
                    }
                    else -> out.append(c)
                }
            }
        }

        private fun array(depth: Int): List<Any?> {
            position++
            val items = ArrayList<Any?>()
            skipSpace()
            if (position < text.length && text[position] == ']') {
                position++
                return items
            }
            while (true) {
                items.add(value(depth + 1))
                skipSpace()
                require(!atEnd()) { "unterminated array" }
                when (text[position++]) {
                    ',' -> continue
                    ']' -> return items
                    else -> throw IllegalArgumentException("bad array at $position")
                }
            }
        }

        private fun obj(depth: Int): Map<String, Any?> {
            position++
            val items = LinkedHashMap<String, Any?>()
            skipSpace()
            if (position < text.length && text[position] == '}') {
                position++
                return items
            }
            while (true) {
                skipSpace()
                require(!atEnd() && text[position] == '"') { "object key expected at $position" }
                val key = string()
                skipSpace()
                require(!atEnd() && text[position++] == ':') { "colon expected" }
                items[key] = value(depth + 1)
                skipSpace()
                require(!atEnd()) { "unterminated object" }
                when (text[position++]) {
                    ',' -> continue
                    '}' -> return items
                    else -> throw IllegalArgumentException("bad object at $position")
                }
            }
        }
    }
}
