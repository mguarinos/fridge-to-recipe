package com.mguarinos.fridgetorecipe.domain.language

import com.mguarinos.fridgetorecipe.domain.model.AppLanguage
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class LanguageDetectorTest {
    @Test
    fun english() {
        assertEquals(
            AppLanguage.EN,
            LanguageDetector.detect("Tomato omelette. Beat the eggs. Heat the oil in a pan and cook for 5 minutes.")
        )
        assertEquals(AppLanguage.EN, LanguageDetector.detect("Chop the onion, then stir it into the rice."))
    }

    @Test
    fun french() {
        assertEquals(
            AppLanguage.FR,
            LanguageDetector.detect("Omelette aux tomates. Battez les œufs. Faites cuire dans une poêle pendant 5 min.")
        )
        assertEquals(AppLanguage.FR, LanguageDetector.detect("Coupez les poireaux puis ajoutez la crème et le sel."))
    }

    @Test
    fun spanish() {
        assertEquals(
            AppLanguage.ES,
            LanguageDetector.detect("Tortilla de tomate. Bate los huevos y cocina en una sartén durante 5 minutos.")
        )
        assertEquals(AppLanguage.ES, LanguageDetector.detect("Corta la cebolla y añade el arroz con el agua."))
    }

    @Test
    fun noSignal() {
        assertNull(LanguageDetector.detect(""))
        assertNull(LanguageDetector.detect("12345 !!!"))
        assertNull(LanguageDetector.detect("Omelette tomate mozzarella basilic"))
    }

    @Test
    fun evenMixIsUnclear() = assertNull(LanguageDetector.detect("the eggs and les oeufs"))
}
