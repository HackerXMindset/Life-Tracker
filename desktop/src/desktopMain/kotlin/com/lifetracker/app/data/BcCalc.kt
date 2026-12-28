package com.lifetracker.app.data

import java.math.BigDecimal
import java.math.RoundingMode

/**
 * The calculator on the Add screen, worked out the way BeeCount's keypad does it: left to right with no precedence, two
 * decimals at most, and "=" turns the sum into the number being typed. Plain data so it can be tested without a screen.
 */
data class BcCalc(
    /** What came before the pending operator. */
    val acc: BigDecimal? = null,
    val op: Char? = null,
    /** The number being typed, as typed ("0", "86.", "86.5"). */
    val operand: String = "0",
    /** False until a key was pressed for the number being typed, so a second operator replaces the first. */
    val typed: Boolean = false,
) {
    val pending: Boolean get() = op != null && acc != null

    fun digit(c: Char): BcCalc {
        if (!c.isDigit()) return this
        val dot = operand.indexOf('.')
        if (dot >= 0 && operand.length - dot - 1 >= 2) return this
        val next = if (operand == "0") c.toString() else operand + c
        return copy(operand = next, typed = true)
    }

    fun dot(): BcCalc {
        if (operand.contains('.')) return this
        return copy(operand = "$operand.", typed = true)
    }

    fun operator(o: Char): BcCalc {
        if (op != null && acc != null && !typed) return copy(op = o)
        val left = if (op != null && acc != null) apply(acc, op, number()) else number()
        return BcCalc(acc = left, op = o, operand = "0", typed = false)
    }

    /** "=": the sum becomes the number on the display (never negative, no needless zeros). */
    fun evaluate(): BcCalc {
        if (op == null || acc == null) return this
        val r = (if (typed) apply(acc, op, number()) else acc).abs()
        return BcCalc(operand = trim(r), typed = true)
    }

    fun backspace(): BcCalc {
        val next = operand.dropLast(1)
        return copy(operand = if (next.isEmpty() || next == "-") "0" else next, typed = true)
    }

    /** What the amount card shows. */
    fun display(): String {
        val shown = if (operand.contains('.')) operand else number().setScale(2).toPlainString()
        return if (pending) acc!!.setScale(2, RoundingMode.HALF_UP).toPlainString() + " " + op + " " + operand else shown
    }

    /** The amount to save: a pending sum is worked out first, and the amount is never negative. */
    fun value(): Double = when {
        pending -> (if (typed) apply(acc!!, op!!, number()) else acc!!).abs().toDouble()
        else -> number().abs().toDouble()
    }

    private fun number(): BigDecimal = operand.removeSuffix(".").toBigDecimalOrNull() ?: BigDecimal.ZERO

    companion object {
        fun of(amount: Double): BcCalc =
            if (amount <= 0.0) BcCalc() else BcCalc(operand = trim(BigDecimal(amount).setScale(2, RoundingMode.HALF_UP)), typed = true)

        private fun trim(v: BigDecimal): String = v.setScale(2, RoundingMode.HALF_UP).stripTrailingZeros().toPlainString()

        private fun apply(a: BigDecimal, op: Char, b: BigDecimal): BigDecimal = when (op) {
            '+' -> a.add(b)
            '-' -> a.subtract(b)
            '×' -> a.multiply(b)
            '÷' -> if (b.signum() == 0) a else a.divide(b, 2, RoundingMode.HALF_UP)
            else -> a
        }.setScale(2, RoundingMode.HALF_UP)
    }
}
