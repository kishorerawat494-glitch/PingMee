package com.pingmee.app.ui.data

import org.junit.Assert.assertEquals
import org.junit.Test

class TaskIconRulesTest {
    private val rules=TaskIconRules(listOf(
        TaskIconRules.Term("groceries","groceries","en"),
        TaskIconRules.Term("groceries","किराना","hi"),
        TaskIconRules.Term("call","call","en"),
        TaskIconRules.Term("plants","plants","en"),
        TaskIconRules.Term("water","water","en"),
        TaskIconRules.Term("medicine","تناول الدواء","ar"),
        TaskIconRules.Term("call","電話する","ja"),
        TaskIconRules.Term("groceries","épicerie","fr")
    ))

    @Test fun specificTaskArtworkMatchesTitle(){
        assertEquals("groceries",rules.select("Pick up groceries","Personal","","en-IN"))
        assertEquals("call",rules.select("Call Mum","Personal","","en"))
        assertEquals("plants",rules.select("Water the plants","Personal","","en"))
    }

    @Test fun mixedAndRegionalTitlesSelectTheSameCatalog(){
        assertEquals("groceries",rules.select("कल किराना खरीदना","Personal","","hi-IN"))
        assertEquals("medicine",rules.select("وَتَنَاوُل الدواء","Health","","ar"))
        assertEquals("call",rules.select("明日電話する","Personal","","ja"))
        assertEquals("groceries",rules.select("Acheter à l’épicerie","Personal","","fr"))
    }

    @Test fun eventTypeAndSafeDefaultsWinWhereExpected(){
        assertEquals("birthday",rules.select("Call Mum","Personal","Birthday","en"))
        assertEquals("anniversary",rules.select("Call Mum","Personal","Anniversary","en"))
        assertEquals("event",rules.select("Call Mum","Personal","Other","en"))
        assertEquals("work",rules.select("Recall the outline","Work","","en"))
        assertEquals("general-reminder",rules.select("Recall the outline","Personal","","en"))
        assertEquals("shopping",rules.select("bazaar","Personal","","hi"))
    }
}
