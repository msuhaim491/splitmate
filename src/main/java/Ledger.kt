package dev.suhaim.splitmate

import java.math.BigDecimal
import java.time.LocalDate
import java.time.YearMonth
import java.util.Locale
import java.util.UUID

val categories = listOf("Food", "Travel", "Stay", "Shopping", "Other")
fun id() = UUID.randomUUID().toString()
fun parseMoney(input: String): Long? {
    if (!input.matches(Regex("[0-9]{1,9}([.][0-9]{1,2})?"))) return null
    return BigDecimal(input).movePointRight(2).longValueExact().takeIf { it > 0 }
}
fun money(paisa: Long): String = "Rs " + String.format(
    Locale.US, if (paisa % 100L == 0L) "%,.0f" else "%,.2f", BigDecimal.valueOf(paisa, 2)
)
fun clean(value: String, limit: Int) = value.isNotBlank() && value.length <= limit &&
    value.trim() == value && value.none { it.isISOControl() }

data class Entry(
    val title: String,
    val amount: Long,
    val payer: String,
    val people: List<String>,
    val category: String,
    val date: LocalDate = LocalDate.now(),
    val key: String = id()
) {
    val payment get() = category == "Transfer"
    init {
        require(clean(title, 44) && amount in 1..99_999_999_999L)
        require(people.isNotEmpty() && people.distinct() == people)
        require(category in categories || (payment && people.size == 1 && payer !in people))
        require(date.year in 1900..2200 && UUID.fromString(key).toString() == key)
    }
    // Split whole paisa. Earlier selected members get the remainder one paisa at a time.
    fun shares() = people.mapIndexed { index, member ->
        member to (amount / people.size + if (index < amount % people.size) 1L else 0L)
    }.toMap()
}

data class Transfer(val from: String, val to: String, val amount: Long) {
    fun record() = Entry("Settlement", amount, from, listOf(to), "Transfer")
}

data class Group(
    val name: String,
    val members: List<String>,
    val entries: List<Entry> = emptyList(),
    val removed: Set<String> = emptySet(),
    val key: String = id()
) {
    init {
        require(clean(name,32) && UUID.fromString(key).toString() == key)
        require(members.size in 2..20 && members.all { clean(it,20) })
        require(members.distinctBy { it.lowercase() } == members)
        require(entries.size + removed.size <= 10000)
        require(entries.distinctBy { it.key } == entries)
        require(removed.all { UUID.fromString(it).toString() == it })
        require(entries.all { it.payer in members && members.containsAll(it.people) && it.key !in removed })
    }

    fun add(entry: Entry) = copy(entries = listOf(entry) + entries)
    fun drop(entry: Entry) = copy(entries = entries - entry, removed = removed + entry.key)
    fun merge(other: Group): Group {
        require(key == other.key && name == other.name)
        val deleted = removed + other.removed
        val rows = (entries + other.entries).filterNot { it.key in deleted }.distinctBy { it.key }
        return copy(members = (members + other.members).distinct(), entries = rows, removed = deleted)
    }

    fun balances(): Map<String, Long> {
        val net = members.associateWith { 0L }.toMutableMap()
        for (e in entries) {
            net[e.payer] = net.getValue(e.payer) + e.amount
            e.shares().forEach { (who, share) -> net[who] = net.getValue(who) - share }
        }
        return net
    }

    fun suggestions(): List<Transfer> {
        val result = mutableListOf<Transfer>()
        val net = balances().toMutableMap()
        while (true) {
            val from = net.minBy { it.value }.key
            val to = net.maxBy { it.value }.key
            val amount = minOf(-net.getValue(from), net.getValue(to), 99_999_999_999L)
            if (amount == 0L) return result
            result += Transfer(from, to, amount)
            net[from] = net.getValue(from) + amount
            net[to] = net.getValue(to) - amount
        }
    }

    fun spending(month: YearMonth? = null) = entries.filter {
        !it.payment && (month == null || YearMonth.from(it.date) == month)
    }.sumOf { it.amount }
}


