package de.krichel.bonbonexplosion

import org.junit.Assert.assertEquals
import org.junit.Test

class DaheimTest {
    @Test
    fun adresseWirdErgaenzt() {
        assertEquals("http://192.168.178.20:8420", daheimAdresse(" 192.168.178.20/ "))
        assertEquals("http://flurserver:9000", daheimAdresse("flurserver:9000"))
        assertEquals("http://flurserver:8420", daheimAdresse("http://flurserver"))
        assertEquals("https://daheim.example.org", daheimAdresse("https://daheim.example.org/"))
    }
}
