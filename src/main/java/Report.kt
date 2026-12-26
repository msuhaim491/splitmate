package dev.suhaim.splitmate

import android.graphics.Paint
import android.graphics.Typeface
import android.graphics.pdf.PdfDocument
import java.io.OutputStream
import java.time.LocalDate
import java.time.YearMonth

fun report(group: Group, output: OutputStream) {
    val doc = PdfDocument()
    try {
        var page: PdfDocument.Page? = null
        var y = 800f
        var number = 0
        val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        fun line(label: String, amount: String = "", heading: Boolean = false) {
            if (y >= 781f) {
                page?.let { doc.finishPage(it) }
                page = doc.startPage(PdfDocument.PageInfo.Builder(595,842,++number).create())
                val canvas = checkNotNull(page).canvas
                paint.color = 0xff144e42.toInt()
                canvas.drawRect(0f,0f,595f,82f,paint)
                paint.color = 0xffdeff95.toInt()
                paint.textSize = 18f
                paint.typeface = Typeface.DEFAULT_BOLD
                canvas.drawText("SplitMate   /   Group statement",34f,35f,paint)
                paint.textSize = 11f
                paint.color = android.graphics.Color.WHITE
                canvas.drawText(group.name + "    •    " + LocalDate.now() + "    •    Page " + number,34f,61f,paint)
                y = 112f
            }
            val canvas = checkNotNull(page).canvas
            paint.typeface = if (heading) Typeface.DEFAULT_BOLD else Typeface.DEFAULT
            paint.color = if (heading) 0xff155648.toInt() else 0xff263834.toInt()
            paint.textSize = if (heading) 14f else 11f
            val width = 515f - paint.measureText(amount)
            val count = paint.breakText(label,true,width-12f,null)
            canvas.drawText(if (count<label.length) label.take(count)+"…" else label,34f,y,paint)
            canvas.drawText(amount,561f-paint.measureText(amount),y,paint)
            y += if (heading) 26f else 20f
        }
        line("Total expenses",money(group.spending()),true)
        line("Member balances",heading=true)
        group.balances().forEach { (who,net) -> line(who, money(net)) }
        line("Suggested payments",heading=true)
        val transfers = group.suggestions()
        if (transfers.isEmpty()) line("All settled")
        transfers.forEach { line(it.from+" to "+it.to,money(it.amount)) }
        line("Spending by month",heading=true)
        group.entries.filterNot { it.payment }.groupBy { YearMonth.from(it.date) }
            .toSortedMap().forEach { (month,rows) -> line(month.toString(),money(rows.sumOf { it.amount })) }
        line("Activity",heading=true)
        group.entries.sortedByDescending { it.date }.forEach {
            line(it.date.toString()+"   "+it.title+"   /   "+it.payer,money(it.amount))
            it.people.chunked(3).forEachIndexed { i, names ->
                line("    "+(if (i>0) "" else if (it.payment) "To   " else "Split   ")+names.joinToString())
            }
        }
        doc.finishPage(checkNotNull(page))
        doc.writeTo(output)
    } finally {
        doc.close()
    }
}


