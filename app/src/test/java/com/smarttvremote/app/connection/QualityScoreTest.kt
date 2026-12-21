package com.smarttvremote.app.connection

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class QualityScoreTest {

    @Test
    fun `fresh connection with a fast handshake is excellent`() {
        assertEquals(
            QualityGrade.EXCELLENT,
            QualityScore.grade(ConnectionMetrics(handshakeMs = 250, connectedAt = 1_000)),
        )
        assertEquals(QualityGrade.EXCELLENT, QualityScore.grade(ConnectionMetrics(handshakeMs = 650)))
    }

    @Test
    fun `slower handshakes step the grade down`() {
        // 651..1200 ms costs 10 points (90 = Excellent).
        assertEquals(QualityGrade.EXCELLENT, QualityScore.grade(ConnectionMetrics(handshakeMs = 651)))
        assertEquals(QualityGrade.EXCELLENT, QualityScore.grade(ConnectionMetrics(handshakeMs = 1_200)))
        // 1201..2500 ms costs 20 points (80 = Good).
        assertEquals(QualityGrade.GOOD, QualityScore.grade(ConnectionMetrics(handshakeMs = 1_201)))
        assertEquals(QualityGrade.GOOD, QualityScore.grade(ConnectionMetrics(handshakeMs = 2_500)))
        // Above 2500 ms costs 35 points (65 = Good).
        assertEquals(QualityGrade.GOOD, QualityScore.grade(ConnectionMetrics(handshakeMs = 2_501)))
    }

    @Test
    fun `reconnects lower the grade`() {
        assertEquals(
            QualityGrade.EXCELLENT,
            QualityScore.grade(ConnectionMetrics(handshakeMs = 300, reconnects = 1)),
        )
        assertEquals(
            QualityGrade.GOOD,
            QualityScore.grade(ConnectionMetrics(handshakeMs = 300, reconnects = 2)),
        )
        assertEquals(
            QualityGrade.FAIR,
            QualityScore.grade(ConnectionMetrics(handshakeMs = 300, reconnects = 3)),
        )
        assertEquals(
            QualityGrade.FAIR,
            QualityScore.grade(ConnectionMetrics(handshakeMs = 300, reconnects = 4)),
        )
    }

    @Test
    fun `recorded failures lower the grade and are capped`() {
        assertEquals(
            QualityGrade.EXCELLENT,
            QualityScore.grade(ConnectionMetrics(handshakeMs = 300, failures = 1)),
        )
        assertEquals(
            QualityGrade.GOOD,
            QualityScore.grade(ConnectionMetrics(handshakeMs = 300, failures = 2)),
        )
        assertEquals(
            QualityGrade.GOOD,
            QualityScore.grade(ConnectionMetrics(handshakeMs = 300, failures = 3)),
        )
        // Beyond the cap nothing changes.
        assertEquals(
            QualityScore.grade(ConnectionMetrics(handshakeMs = 300, failures = 3)),
            QualityScore.grade(ConnectionMetrics(handshakeMs = 300, failures = 30)),
        )
    }

    @Test
    fun `combined problems produce poor links`() {
        assertEquals(
            QualityGrade.FAIR,
            QualityScore.grade(ConnectionMetrics(handshakeMs = 2_501, reconnects = 1)),
        )
        assertEquals(
            QualityGrade.POOR,
            QualityScore.grade(
                ConnectionMetrics(handshakeMs = 3_000, reconnects = 4, failures = 3),
            ),
        )
        assertEquals(
            QualityGrade.POOR,
            QualityScore.grade(
                ConnectionMetrics(handshakeMs = 3_000, reconnects = 40, failures = 30),
            ),
        )
    }

    @Test
    fun `active session counters do not affect quality`() {
        val base = QualityScore.grade(ConnectionMetrics(handshakeMs = 500))
        val busy = QualityScore.grade(
            ConnectionMetrics(
                handshakeMs = 500,
                connectedAt = 123,
                serverPings = 500,
                sentCommands = 10_000,
                lastPingAt = 9_999,
            ),
        )
        assertEquals(base, busy)
    }

    @Test
    fun `all grades have distinct human readable labels`() {
        val labels = QualityGrade.entries.map { it.label }
        assertTrue(labels.all { it.isNotBlank() })
        assertEquals(labels.size, labels.distinct().size)
    }
}
