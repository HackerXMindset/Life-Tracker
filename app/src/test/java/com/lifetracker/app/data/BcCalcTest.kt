package com.lifetracker.app.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class BcCalcTest {
    private fun press(vararg keys: Char): BcCalc =
        keys.fold(BcCalc()) { c, k ->
            when (k) {
                '.' -> c.dot()
                '=' -> c.evaluate()
                '<' -> c.backspace()
                '+', '-', '×', '÷' -> c.operator(k)
                else -> c.digit(k)
            }
        }

    @Test
    fun startsAtZeroWithTwoDecimals() {
        assertEquals("0.00", BcCalc().display())
        assertEquals(0.0, BcCalc().value(), 0.0)
    }

    @Test
    fun aWholeNumberShowsTwoDecimalsAndATypedPointShowsWhatWasTyped() {
        assertEquals("86.00", press('8', '6').display())
        assertEquals("86.", press('8', '6', '.').display())
        assertEquals("86.5", press('8', '6', '.', '5').display())
    }

    @Test
    fun aLeadingZeroIsReplacedAndOnlyTwoDecimalsAreKept() {
        assertEquals("5.00", press('0', '5').display())
        assertEquals("0.00", press('0', '0').display())
        assertEquals("1.23", press('1', '.', '2', '3', '4').display())
        assertEquals("1.2", press('1', '.', '.', '2').display())
    }

    @Test
    fun sumsRunLeftToRightWithNoPrecedence() {
        // 2 + 3 × 4 is (2 + 3) × 4
        assertEquals(20.0, press('2', '+', '3', '×', '4').value(), 0.0)
        assertEquals("5.00 × 4", press('2', '+', '3', '×', '4').display())
        assertEquals("20", press('2', '+', '3', '×', '4', '=').operand)
    }

    @Test
    fun equalsClearsTheOperatorAndTrimsZeros() {
        val r = press('1', '2', '.', '5', '0', '+', '0', '.', '5', '=')
        assertFalse(r.pending)
        assertEquals("13", r.operand)
        assertEquals(13.0, r.value(), 0.0)
        assertEquals("13.00", r.display())
    }

    @Test
    fun dividingByZeroKeepsTheDividend() {
        assertEquals(7.0, press('7', '÷', '0', '=').value(), 0.0)
    }

    @Test
    fun divisionRoundsToTwoDecimals() {
        assertEquals(3.33, press('1', '0', '÷', '3', '=').value(), 0.0)
    }

    @Test
    fun theAmountIsNeverNegative() {
        assertEquals(7.0, press('3', '-', '1', '0').value(), 0.0)
        assertEquals("7", press('3', '-', '1', '0', '=').operand)
    }

    @Test
    fun aSecondOperatorReplacesTheFirstInsteadOfMultiplyingByZero() {
        val c = press('5', '×', '+')
        assertEquals('+', c.op)
        assertEquals(5.0, c.value(), 0.0)
    }

    @Test
    fun backspaceRemovesOneCharacterOfTheNumberBeingTyped() {
        assertEquals("1.2", press('1', '.', '2', '3', '<').display())
        assertEquals("0.00", press('7', '<').display())
        val c = press('9', '+', '4', '<')
        assertEquals("9.00 + 0", c.display())
        assertTrue(c.pending)
    }

    @Test
    fun anAmountBeingEditedStartsAsTheSavedNumber() {
        assertEquals("349", BcCalc.of(349.0).operand)
        assertEquals("86.5", BcCalc.of(86.5).operand)
        assertEquals(BcCalc(), BcCalc.of(0.0))
    }
}
