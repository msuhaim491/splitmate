package dev.suhaim.splitmate

import java.time.LocalDate

fun example(): Group {
    val names = listOf("Ayan","Sara","Zain","Hiba")
    val today = LocalDate.now()
    return Group("Hunza getaway",names,listOf(
        Entry("Dinner by the lake", 480000, "Sara",names,"Food"),
        Entry("Jeep rental", 620000, "Ayan",names,"Travel",today.minusDays(1)),
        Entry("Coffee & snacks", 165000, "Hiba",names.takeLast(3),"Food",today.minusDays(2)),
        Entry("Guest house", 1200000, "Ayan",names,"Stay",today.minusDays(3))
    ))
}
