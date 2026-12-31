package com.bydmate.app.data.vehicle

import com.bydmate.app.data.automation.ActionDispatcher
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

class RoofShadeTest {

    private val sealion06 = 201
    private val sunroof = listOf("天窗打开100", "天窗打开50", "天窗打开0", "天窗停止", "天窗通风", "天窗舒适打开")

    @Test
    fun `on a Sealion 06 every sunroof command becomes a sunshade command the app knows`() {
        assertEquals(
            listOf("遮阳帘打开", "遮阳帘打开50", "遮阳帘关闭", "遮阳帘停止", "遮阳帘打开50", "遮阳帘打开"),
            sunroof.map { RoofShade.forThisCar(it, sealion06) },
        )
        sunroof.forEach {
            val action = CommandTranslator.resolve(RoofShade.forThisCar(it, sealion06)).single().actionName
            assertEquals(it, "sunshade", action.substringBefore('_'))
        }
    }

    @Test
    fun `other cars and a car not known yet keep their sunroof`() {
        listOf(null, 207, 260).forEach { car ->
            assertFalse(RoofShade.hasNoSunroof(car))
            sunroof.forEach { assertEquals(it, RoofShade.forThisCar(it, car)) }
        }
    }

    @Test
    fun `other commands stay as they are`() {
        listOf("遮阳帘打开", "主驾打开100", "车门解锁", "开后备箱")
            .forEach { assertEquals(it, RoofShade.forThisCar(it, sealion06)) }
    }

    @Test
    fun `the sunroof speed limit does not hold the sunshade`() {
        assertNotNull(ActionDispatcher.speedGateBlockReason("天窗打开100", 120))
        assertNull(ActionDispatcher.speedGateBlockReason(RoofShade.forThisCar("天窗打开100", sealion06), 120))
    }
}
