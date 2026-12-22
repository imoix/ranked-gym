package dev.rankedgym

import java.util.Locale

internal fun StatsReport22.title22(): String = if (english) "Ranked-gym · Period report" else "Ranked-gym · Отчёт за период"

internal fun StatsReport22.diaryTitle22(): String = if (english) "Completed workouts" else "Завершённые тренировки"

internal fun StatsReport22.diaryExplanation22(): String = if (english)
    "Work sets exclude warm-ups. A compound set counts once; its staged repetitions are added. Time means recorded movement time, not total workout duration. Dates without records are not filled in; a dash means no value recorded."
else
    "Разминка не входит в рабочие подходы. Составной подход считается одним, его повторы суммируются по этапам. Время означает записанное время движения, а не длительность тренировки. Дни без записей не заполняются, прочерк означает отсутствие значения."

internal fun StatsReport22.diaryValues22(row: StatsDiaryReportRow22): List<Pair<String, String>> = if (english) listOf(
    "Finished workouts" to row.workouts.toString(), "Work sets" to row.sets.toString(),
    "Recorded repetitions" to (row.reps?.toString() ?: "—"), "Recorded movement time, s" to (row.seconds?.toString() ?: "—"),
    "Recorded distance, m" to (row.metres?.let { statsReportAmount22(it, true) } ?: "—"),
) else listOf(
    "Завершено тренировок" to row.workouts.toString(), "Рабочие подходы" to row.sets.toString(),
    "Записанные повторы" to (row.reps?.toString() ?: "—"), "Записанное время движения, с" to (row.seconds?.toString() ?: "—"),
    "Записанная дистанция, м" to (row.metres?.let { statsReportAmount22(it, false) } ?: "—"),
)

internal fun StatsReport22.workSetTitle22(): String = if (english) "Work sets by day" else "Рабочие подходы по дням"

internal fun StatsReport22.chartExplanation22(): String = if (english)
    "Dots are observations, not trends. Hollow dots are partial values. The table keeps missing values visible without giving them a zero."
else "Точки показывают наблюдения, а не тренды. Пустой кружок означает неполное значение. В таблице пропуски не заменяются нулём."

internal fun StatsReport22.zeroRows22(): String =
    if (english) "No recorded data for this selection." else "Для этой выборки нет записанных данных."

internal fun StatsReport22.selectionNames22(): List<String> = buildList {
    if (filter.diary) add(diaryTitle22())
    if (filter.training != StatsReportTraining22.NONE)
        add(if (english) filter.training.en else filter.training.ru)
    if (filter.body) add(if (english) "Body measurements" else "Замеры тела")
    if (filter.nutrition) add(if (english) "Nutrition and water" else "Питание и вода")
    if (filter.game) add(if (english) "RP and recovery" else "RP и восстановление")
}

internal fun StatsReport22.canExport22(): Boolean =
    diary.size + charts.sumOf { it.points.size } <= 45_000 && charts.size <= 500 &&
        charts.sumOf { it.title.length } + diary.sumOf { row -> row.names.sumOf { it.length } } <= 2_000_000

internal fun statsReportFile22(report: StatsReport22): StatsReportFile22 {
    require(report.canExport22())
    val range = "${report.span.from}_${report.span.through}"
    return StatsReportFile22("Ranked-gym-report-$range.html", statsReportHtml22(report).toByteArray(Charsets.UTF_8))
}

internal fun statsReportHtml22(report: StatsReport22): String = buildString {
    val en = report.english
    fun word(ru: String, eng: String) = if (en) eng else ru
    fun el(name: String, value: String) {
        append('<').append(name).append('>').append(reportEscape22(value))
            .append("</").append(name).append(">\n")
    }
    append("""<!doctype html><html lang="${if (en) "en" else "ru"}"><head><meta charset="utf-8">
<meta name="viewport" content="width=device-width, initial-scale=1">
<meta http-equiv="Content-Security-Policy" content="default-src 'none'; style-src 'unsafe-inline'; base-uri 'none'; form-action 'none'">
""")
    el("title", report.title22())
    append("""<style>
:root{color-scheme:light dark}body{font:1rem/1.55 system-ui,sans-serif;margin:1.2rem auto;max-width:64rem;padding:0 .8rem;overflow-wrap:anywhere}
h1,h2,h3{line-height:1.25}section,figure{margin:1.5rem 0}ul{padding-inline-start:1.4rem}
table{border-collapse:collapse;width:100%;table-layout:fixed;margin:1rem 0}caption,th,td{padding:.4rem;text-align:start;vertical-align:top;overflow-wrap:anywhere}
th,td{border-bottom:1px solid #808080}caption{font-weight:600}svg{display:block;width:100%;height:auto;color:#5750be}
.axis{stroke:#808080;stroke-width:1}.point{fill:currentColor}.partial{fill:none;stroke:currentColor;stroke-width:2}
.scale{display:flex;flex-wrap:wrap;justify-content:space-between;gap:.3rem .9rem}
@media print {body{margin:0;max-width:none}h2,h3,caption{break-after:avoid}tr{break-inside:avoid}}
</style></head><body><main>
""")
    el("h1", report.title22())
    el("p", report.period.caption(en) + " · " + statsReportRange22(report.span, en))
    el("p", word("Разделы: ", "Sections: ") + report.selectionNames22().joinToString(", "))
    if (report.usesLegacyDate) el("p", report.legacyNote22())
    if (report.filter.game) el("p", report.gameNote22())
    if (report.filter.diary) {
        append("<section>\n")
        el("h2", report.diaryTitle22())
        if (report.diary.isEmpty()) el("p", report.zeroRows22()) else {
            el("p", report.diaryExplanation22())
            append("<ul>\n")
            report.diaryValues22(report.total).forEach { (label, value) -> el("li", "$label: $value") }
            append("</ul>\n")
            report.workSetPlot22()?.let { plot ->
                appendStatsReportSvg22(report, report.workSetTitle22(), plot)
            }
            // Tables remain two columns so large type and long names do not hide data on a phone.
            append("<table>")
            el("caption", word("Дни с завершёнными тренировками", "Days with finished workouts"))
            append("<thead><tr>")
            el("th", word("Дата", "Date")); el("th", word("Данные журнала", "Diary entries"))
            append("</tr></thead><tbody>\n")
            report.diary.forEach { row ->
                append("<tr>")
                append("<th scope=\"row\">").append(reportEscape22(statsReportDayText22(row.day, en) +
                    if (row.legacyDate) word(" (запасная зона)", " (fallback zone)") else "")).append("</th>")
                append("<td><ul>")
                report.diaryValues22(row).forEach { (label, value) -> el("li", "$label: $value") }
                row.names.forEach { el("li", it) }
                append("</ul></td></tr>\n")
            }
            append("</tbody></table>\n")
        }
        append("</section>\n")
    }
    if (report.filter.training != StatsReportTraining22.NONE || report.filter.body || report.filter.nutrition || report.filter.game) {
        append("<section>\n")
        el("h2", word("Графики и записанные значения", "Charts and recorded values"))
        if (report.charts.isEmpty()) el("p", report.zeroRows22()) else el("p", report.chartExplanation22())
        report.charts.forEach { chart ->
            el("h3", chart.title + " · " + chart.unit)
            statsReportPlot22(chart.points, report.span)?.let { appendStatsReportSvg22(report, chart.title, it) }
            append("<table>")
            el("caption", chart.title)
            append("<thead><tr>")
            el("th", word("Дата", "Date")); el("th", word("Значение · ", "Value · ") + chart.unit)
            append("</tr></thead><tbody>\n")
            chart.points.forEach { point ->
                append("<tr><th scope=\"row\">").append(reportEscape22(statsReportDayText22(point.day, en))).append("</th>")
                el("td", statsReportValue22(point, en))
                append("</tr>\n")
            }
            append("</tbody></table>\n")
        }
        append("</section>\n")
    }
    append("</main></body></html>\n")
}

private fun StringBuilder.appendStatsReportSvg22(report: StatsReport22, title: String, plot: StatsReportPlot22) {
    fun coord(value: Double): String = String.format(Locale.ROOT, "%.2f", value)
    val en = report.english
    append("<figure><figcaption>").append(reportEscape22(title)).append("</figcaption>\n")
    append("<svg viewBox=\"0 0 600 140\" role=\"img\" aria-label=\"").append(reportEscape22(title)).append("\">")
    append("<path class=\"axis\" fill=\"none\" d=\"M10 8V130H590\"/>\n")
    plot.dots.forEach { dot ->
        append("<circle cx=\"").append(coord(10 + dot.x * 580)).append("\" cy=\"").append(coord(130 - dot.y * 120))
            .append("\" r=\"3.6\" class=\"").append(if (dot.partial) "partial" else "point").append("\"/>\n")
    }
    append("</svg><p class=\"scale\"><span>")
    append(reportEscape22(statsReportRange22(report.span, en)))
    append("</span><span>").append(reportEscape22(statsReportAmount22(plot.lower, en)))
        .append(" – ").append(reportEscape22(statsReportAmount22(plot.upper, en))).append("</span></p></figure>\n")
}

internal fun reportEscape22(text: String): String = buildString {
    text.forEach { char -> when (char) {
        '&' -> append("&amp;")
        '<' -> append("&lt;")
        '>' -> append("&gt;")
        '"' -> append("&quot;")
        '\'' -> append("&#39;")
        else -> append(char)
    } }
}
