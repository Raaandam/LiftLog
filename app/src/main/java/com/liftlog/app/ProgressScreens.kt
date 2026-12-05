package com.liftlog.app

import android.annotation.SuppressLint
import android.app.AlertDialog
import android.content.Context
import android.content.res.ColorStateList
import android.graphics.Canvas
import android.view.MotionEvent
import android.view.View
import android.widget.CheckBox
import android.widget.LinearLayout
import com.liftlog.app.widget.GraphWidget
import com.liftlog.app.widget.Widgets

/** The current cycle's attendance circles. Touch a day to read it. */
@SuppressLint("ViewConstructor")
private class CycleView(context: Context, private val days: List<DayRecord>, private val today: Long,
                        private val onTap: (Int) -> Unit) : View(context) {
    override fun onDraw(canvas: Canvas) =
        Attendance.grid(canvas,width.toFloat(),height.toFloat(),resources.displayMetrics.density,days,today)
    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(event: MotionEvent): Boolean {
        if(event.action==MotionEvent.ACTION_UP) {
            val grid = Attendance.layout(days.size,width.toFloat(),height.toFloat(),resources.displayMetrics.density)
            val row = (event.y/(height.toFloat()/grid.rows)).toInt().coerceIn(0,grid.rows-1)
            val column = (event.x/(width.toFloat()/grid.columns)).toInt().coerceIn(0,grid.columns-1)
            val index = row*grid.columns+column
            if(index in days.indices) onTap(index)
        }
        return true
    }
}

internal fun MainActivity.progressScreen() {
    heading("Progress")
    val mode = journal.unit
    val routines = journal.routines()
    val names = routines.associate { it.id to it.name }

    val today = journal.today()
    val days = journal.cyclePass()
    val calendar = body.card()
    calendar.text("Punctuality",13,Palette.muted)
    if(days.isEmpty()) calendar.text("Create a cycle on the Train screen to track each day.",14)
    else {
        calendar.text(journal.activeCycle()!!.name+"  ·  "+date(days.first().date)+" to "+date(days.last().date),14)
        val detail = calendar.text("Tap a day for details",12,Palette.muted)
        calendar.addView(CycleView(this,days,today) { index ->
            val day = days[index]
            val state = if(day.date<=today) Attendance.describe(day.state) else if(day.routines.isEmpty()) "Rest day" else "Coming up"
            val planned = if(day.routines.isEmpty()) "" else "  ·  " + day.routines.joinToString(", ") { id -> (names[id] ?: "Deleted routine") + if(id in day.done) " ✓" else "" }
            detail.text = "Day ${index+1}, "+date(day.date)+": "+state+planned
        }, LinearLayout.LayoutParams(-1,dp(76*((days.size+6)/7))))
        calendar.button("Add punctuality widget",Style.QUIET) { Widgets.pinPunctuality(this) }
    }

    section("Body weight")
    val weights = journal.bodyWeights()
    val weight = body.card()
    if(weights.isEmpty()) weight.text("Log your weight to follow it over time.",14)
    else weight.text(mode.display(weights.last().kg)+" "+mode.label,24,Palette.ink,true)
    val actions = weight.row(8)
    actions.button("Log weight",Style.PRIMARY) { logBodyWeight() }
    actions.button("Graph") { open(GraphSpec(Kind.BODY)) }
    if(weights.isNotEmpty()) actions.button("Entries",Style.QUIET) { go("Body") }

    val cycles = journal.cycles()
    if(cycles.isNotEmpty()) {
        section("Cycle volume")
        cycles.forEach { link(it.name,latest(Kind.CYCLE,it.id),GraphSpec(Kind.CYCLE,it.id)) }
    }
    if(routines.isNotEmpty()) {
        section("Routine volume")
        routines.forEach { link(it.name,latest(Kind.ROUTINE,it.id),GraphSpec(Kind.ROUTINE,it.id)) }
    }
    section("Exercises")
    val moves = journal.routineMoves()
    if(moves.isEmpty()) cue("Exercises saved in a routine get graphs here.")
    moves.forEach { move ->
        val top = journal.samples(Kind.TOP,move).lastOrNull()
        link(moveName(move), top?.let { "Last top weight ${mode.display(it.value)} ${mode.label}" } ?: "No workouts logged yet",
            // A movement logged only with bodyweight is followed by its reps.
            GraphSpec(if(top!=null && journal.samples(Kind.TOP,move).all { it.value==0.0 }) Kind.REPS else Kind.VOLUME,move))
    }
}

private fun MainActivity.latest(kind: Kind, id: Long): String {
    val last = journal.samples(kind,id).lastOrNull() ?: return "No workouts logged yet"
    return "Latest ${journal.unit.total(last.value)} ${journal.unit.label}"
}

/** Opens a graph, keeping the duration and tick boxes last used. */
private fun MainActivity.open(spec: GraphSpec) {
    graph = graph.copy(kind = spec.kind, id = spec.id)
    go("Graph")
}

private fun MainActivity.link(title: String, detail: String, spec: GraphSpec) {
    val c = body.card()
    c.text(title,17,Palette.ink,true)
    c.text(detail,13,Palette.muted)
    c.setOnClickListener { open(spec) }
}

/** The name shown above a graph, also used by the graph widget and its setup screen. */
fun Journal.graphTitle(spec: GraphSpec): String = when(spec.kind) {
    Kind.BODY -> "Body weight"
    Kind.CYCLE -> (cycles().firstOrNull { it.id==spec.id }?.name ?: "Deleted cycle") + " · cycle volume"
    Kind.ROUTINE -> (routines().firstOrNull { it.id==spec.id }?.name ?: "Deleted routine") + " · volume"
    else -> (library().firstOrNull { it.id==spec.id }?.name ?: "Exercise") + " · " + metricName(spec.kind).lowercase()
}

private fun metricName(kind: Kind) = when(kind) { Kind.TOP -> "Max weight"; Kind.ORM -> "Est. 1RM"; Kind.REPS -> "Reps"; else -> "Volume" }

internal fun MainActivity.graphScreen() {
    val spec = graph
    heading(journal.graphTitle(spec).substringBefore(" · "))
    if(spec.kind in setOf(Kind.VOLUME,Kind.TOP,Kind.ORM,Kind.REPS)) {
        val tabs = body.row()
        val bodyweight = journal.samples(Kind.TOP,spec.id).let { all -> all.isNotEmpty() && all.all { it.value==0.0 } }
        (listOf(Kind.VOLUME,Kind.TOP,Kind.ORM) + if(bodyweight || spec.kind==Kind.REPS) listOf(Kind.REPS) else emptyList()).forEach { kind ->
            tabs.button(metricName(kind),if(spec.kind==kind) Style.PRIMARY else Style.SOFT) { graph = spec.copy(kind = kind); draw(true) }
                .apply { textSize = 13f; setPadding(0,0,0,0) }.fill()
        }
    }
    cue(when(spec.kind) {
        Kind.BODY -> "Each measurement on the date it was taken."
        Kind.CYCLE -> "Total routine volume for each pass through the cycle, dated from its day 1. The latest pass may still be in progress."
        Kind.ROUTINE -> "Weight × reps of every set, for each time you did this routine."
        Kind.VOLUME -> "Weight × reps of every set in one workout."
        Kind.TOP -> "Heaviest set in each workout."
        Kind.ORM -> "Highest one-rep max estimated from any set in the workout. An estimate, not a tested max."
        Kind.REPS -> "Total reps in each workout."
    })
    val plot = journal.plot(spec)
    val c = body.card()
    // One-rep max estimates are shown to two decimals; other values drop trailing zeros.
    fun reading(sample: Sample) = (if(spec.kind==Kind.ORM) String.format(java.util.Locale.US,"%,.2f",sample.value) else formatValue(sample.value)) +
        " " + plot.unit + "  ·  " + day(sample.at)
    val selected = c.text(plot.samples.lastOrNull()?.let(::reading) ?: " ",18,Palette.ink,true)
    c.chart(plot) { selected.text = reading(it) }

    graphOptions(body,spec) { graph = it; draw(true) }
    body.button("Add this graph to a widget") { GraphWidget.offer(this,graph) }
    if(spec.kind==Kind.BODY) body.button("Log weight",Style.PRIMARY) { logBodyWeight() }

    if(plot.samples.isNotEmpty()) section("Entries")
    plot.samples.asReversed().take(100).forEach { sample ->
        val line = body.card().row()
        line.text(day(sample.at),14,Palette.muted).fill()
        line.text((if(spec.kind==Kind.ORM) String.format(java.util.Locale.US,"%,.2f",sample.value) else formatValue(sample.value))+" "+plot.unit,16,Palette.ink,true)
    }
}

/** The duration choices and tick boxes shared by the graph screen and the widget setup. */
internal fun android.app.Activity.graphOptions(parent: LinearLayout, spec: GraphSpec, change: (GraphSpec) -> Unit) {
    val today = java.time.LocalDate.now().toEpochDay()
    fun label(day: Long) = java.time.LocalDate.ofEpochDay(day).toString()
    fun pick(title: String, initial: Long, chosen: (Long) -> Unit) {
        val date = java.time.LocalDate.ofEpochDay(initial)
        android.app.DatePickerDialog(this,{ _,y,m,d -> chosen(java.time.LocalDate.of(y,m+1,d).toEpochDay()) },
            date.year,date.monthValue-1,date.dayOfMonth).apply { setMessage(title) }.show()
    }
    fun custom() {
        val from = if(spec.range==Range.CUSTOM) spec.from else today-30
        pick("From",from) { first -> pick("To",if(spec.range==Range.CUSTOM) spec.to else today) { last ->
            change(spec.copy(range = Range.CUSTOM, from = minOf(first,last), to = maxOf(first,last)))
        } }
    }
    val ranges = parent.row()
    Range.entries.forEach { range ->
        ranges.button(range.label,if(spec.range==range) Style.PRIMARY else Style.SOFT) {
            if(range==Range.CUSTOM) custom() else change(spec.copy(range = range))
        }.apply { textSize = 12f; setPadding(0,0,0,0) }.fill(if(range==Range.CUSTOM) 1.6f else 1f)
    }
    if(spec.range==Range.CUSTOM) parent.button(label(spec.from)+"  to  "+label(spec.to),Style.QUIET) { custom() }
    fun tick(title: String, checked: Boolean, set: (Boolean) -> GraphSpec) {
        parent.addView(CheckBox(this).apply {
            text = title; isChecked = checked; textSize = 15f; setTextColor(Palette.ink); minHeight = dp(44)
            buttonTintList = ColorStateList.valueOf(Palette.accent)
            setOnCheckedChangeListener { _,value -> change(set(value)) }
        })
    }
    tick("Join the points",spec.join) { spec.copy(join = it) }
    tick("Best fit curve",spec.fit) { spec.copy(fit = it) }
}

internal fun MainActivity.bodyScreen() {
    heading("Body weight")
    val mode = journal.unit
    val entries = journal.bodyWeights()
    body.button("Log weight",Style.PRIMARY) { logBodyWeight() }
    body.button("Add body weight widget",Style.QUIET) { Widgets.pinWeight(this) }
    if(entries.isEmpty()) { cue("No entries yet."); return }
    cue("Long press an entry to delete it.")
    entries.asReversed().forEach { entry ->
        val c = body.card()
        val line = c.row()
        line.text(day(entry.at),14,Palette.muted).fill()
        line.text(mode.display(entry.kg)+" "+mode.label,17,Palette.ink,true)
        c.setOnLongClickListener {
            confirm("Delete entry?",mode.display(entry.kg)+" "+mode.label+" on "+day(entry.at)) { journal.deleteBodyWeight(entry.id); changed() }
            true
        }
    }
}

internal fun MainActivity.logBodyWeight() {
    val mode = journal.unit
    val box = column().apply { setPadding(dp(20),0,dp(20),0) }
    val last = journal.bodyWeights().lastOrNull()
    val input = field(last?.let { mode.display(it.kg) }.orEmpty(),"Weight in "+mode.label,DECIMAL); box.addView(input)
    val today = journal.today()
    var measured = today
    lateinit var dateButton: android.widget.Button
    dateButton = box.button("Measured today") {
        pickDate("Date measured",measured,today) { measured = it; dateButton.text = if(it==today) "Measured today" else "Measured "+date(it) }
    }
    val dialog = AlertDialog.Builder(this).setTitle("Body weight (${mode.label})").setView(box)
        .setPositiveButton("Save",null).setNegativeButton("Cancel",null).show()
    input.requestFocus()
    dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener {
        val kg = parseNumber(input.text.toString())?.let { it/mode.factor }?.takeIf { it>0 && it<=MAX_KG }
        if(kg==null) input.error = "Enter a valid weight" else {
            // Earlier dates are stored at midday so time-zone changes keep them on that date.
            journal.logBodyWeight(kg, if(measured==today) System.currentTimeMillis() else startOf(measured)+43_200_000L)
            dialog.dismiss(); changed()
        }
    }
}
