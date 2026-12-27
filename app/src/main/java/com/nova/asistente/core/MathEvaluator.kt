package com.nova.asistente.core

import java.text.DecimalFormat
import kotlin.math.pow

/** Evaluador aritmético seguro por descenso recursivo (sin eval ni scripts externos). */
object MathEvaluator {
    fun tryExtractExpression(input: String): String? {
        val normalized = input
            .lowercase()
            .replace(",", ".")
            .replace("×", "*")
            .replace("x", "*")
            .replace("÷", "/")
            .replace("por", "*")
            .replace("entre", "/")
            .replace("dividido", "/")
            .replace("más", "+")
            .replace("mas", "+")
            .replace("menos", "-")
            .replace("elevado a", "^")
        val cleaned = normalized.replace(Regex("[^0-9+\\-*/().^ ]"), " ")
            .replace(Regex("\\s+"), "")
            .trim()
        if (cleaned.isEmpty()) return null
        val hasDigit = cleaned.any { it.isDigit() }
        val hasOp = cleaned.any { it in "+-*/^" }
        return if (hasDigit && (hasOp || Regex("^[0-9.()]+$").matches(cleaned))) cleaned else null
    }

    fun evaluate(expr: String): Double? {
        return try {
            val parser = Parser(expr.replace(" ", ""))
            val value = parser.parseExpression()
            if (parser.pos != parser.str.length || value.isNaN() || value.isInfinite()) null else value
        } catch (_: Throwable) {
            null
        }
    }

    fun format(value: Double): String {
        return if (value % 1.0 == 0.0 && kotlin.math.abs(value) < 1e12) {
            value.toLong().toString()
        } else {
            DecimalFormat("#.######").format(value)
        }
    }

    private class Parser(val str: String) {
        var pos = 0

        private fun ch(): Char = if (pos < str.length) str[pos] else '\u0000'
        private fun eat(target: Char): Boolean {
            if (ch() == target) {
                pos++
                return true
            }
            return false
        }

        fun parseExpression(): Double {
            var x = parseTerm()
            while (true) {
                x = when {
                    eat('+') -> x + parseTerm()
                    eat('-') -> x - parseTerm()
                    else -> return x
                }
            }
        }

        private fun parseTerm(): Double {
            var x = parseFactor()
            while (true) {
                x = when {
                    eat('*') -> x * parseFactor()
                    eat('/') -> x / parseFactor()
                    else -> return x
                }
            }
        }

        private fun parseFactor(): Double {
            if (eat('+')) return parseFactor()
            if (eat('-')) return -parseFactor()
            val startPos = pos
            var x: Double
            if (eat('(')) {
                x = parseExpression()
                if (!eat(')')) throw IllegalArgumentException("Paréntesis sin cerrar")
            } else if (ch().isDigit() || ch() == '.') {
                while (ch().isDigit() || ch() == '.') pos++
                x = str.substring(startPos, pos).toDouble()
            } else {
                throw IllegalArgumentException("Carácter inesperado: ${ch()}")
            }
            if (eat('^')) x = x.pow(parseFactor())
            return x
        }
    }
}
