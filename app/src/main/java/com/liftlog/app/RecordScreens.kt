package com.liftlog.app

import android.graphics.drawable.GradientDrawable
import android.view.View
import android.widget.LinearLayout
import com.liftlog.app.widget.GraphWidget
import com.liftlog.app.widget.Widgets
import java.text.DateFormat
import java.util.Date

internal fun MainActivity.historyScreen() {
    heading("History")
    val sessions = journal.history()
    val totals = journal.totals()
    val mode = journal.unit
    if(sessions.isEmpty()) cue("Your finished workouts will appear here.")
    sessions.forEach { s ->
        val c = body.card()
        c.text(day(s.started),13,Palette.muted)
        c.text(s.name,18,Palette.ink,true)
        totals[s.id]?.let { c.text(plural(it.sets,"set")+"  ·  Volume ${mode.total(it.volume)} ${mode.label}",13,Palette.muted) }
        c.setOnClickListener { historyId = s.id; go("Detail") }
    }
}

internal fun MainActivity.detailScreen() {
    val s = journal.history().find { it.id==historyId } ?: run { screen = "History"; historyScreen(); return }
    val mode = journal.unit
    val rows = journal.rows(s.id)
    heading(s.name)
    cue(DateFormat.getDateTimeInstance(DateFormat.MEDIUM,DateFormat.SHORT).format(Date(s.started)) +
        "  ·  Volume ${mode.total(rows.sumOf { it.kg*it.reps })} ${mode.label}")
    val groups = rows.groupBy { it.move }
    groups.values.forEach { sets ->
        val c = body.card()
        val move = sets.first()
        c.text(move.name,17,Palette.ink,true)
        c.text("Volume ${mode.total(sets.sumOf { it.kg*it.reps })} ${mode.label}",13,Palette.muted)
        sets.forEachIndexed { i,set ->
            c.text("Set ${i+1}     ${mode.display(set.kg)} ${mode.label} × ${set.reps}")
            set.bodyKg?.let { c.text("${mode.display(set.inputKg)} + ${mode.display(it)} ${mode.label} body weight",12,Palette.muted) }
        }
        c.button("Delete exercise",Style.QUIET) {
            val message = if(groups.size==1) "${move.name} is the last exercise. Deleting it will delete the workout."
                else "Delete ${move.name} and its logged sets from this workout?"
            confirm("Delete exercise?",message) {
                journal.deleteLoggedExercise(s.id,move.move)
                Widgets.refresh(this)
                if(journal.rows(s.id).isEmpty()) go("History") else draw(true)
            }
        }
    }
    if(journal.active()==null) body.button("Repeat workout",Style.PRIMARY) {
        // Repeating a routine's workout starts that routine, so it still counts toward it.
        val routine = s.routine?.takeIf { id -> journal.routines().any { it.id==id } }
        if(routine!=null) journal.startRoutine(routine) else journal.start(s.name,groups.keys.toList())
        Widgets.refresh(this); go("Workout")
    }
    body.button("Delete workout",Style.QUIET) {
        confirm("Delete workout?","Delete ${s.name} and all its logged sets from history?") {
            journal.deleteWorkout(s.id)
            Widgets.refresh(this)
            go("History")
        }
    }
}

internal fun MainActivity.settingsScreen() {
    heading("Settings")
    section("Colours")
    Theme.entries.chunked(3).forEach { group ->
        val line = body.row(6)
        group.forEach { theme ->
            line.button((if(Palette.theme==theme) "✓ " else "")+theme.label) {
                Palette.choose(this,theme); Widgets.refresh(this); recreate()
            }.apply {
                // Each choice previews its own two colours.
                background = GradientDrawable().apply {
                    setColor(theme.ground); cornerRadius = dp(12).toFloat()
                    setStroke(dp(if(Palette.theme==theme) 3 else 1),theme.accent)
                }
                setTextColor(theme.accent); setPadding(0,0,0,0)
                contentDescription = theme.label+" colours"
            }.fill()
        }
        // Keep the buttons in a short last row the same width as the others.
        repeat(3-group.size) { line.addView(View(this), LinearLayout.LayoutParams(0,1,1f).apply { marginEnd = dp(6) }) }
    }
    section("Weight unit")
    val units = body.row()
    UnitMode.entries.forEach { u -> units.button(u.label,if(journal.unit==u) Style.PRIMARY else Style.SOFT) { journal.unit = u; changed() }.fill() }
    cue("Your saved weights convert when you switch units.")
    section("Weight step")
    cue("How much − and + change a weight while logging, in the app and the widget.")
    val steps = body.card()
    UnitMode.entries.forEachIndexed { i,u ->
        val line = steps.row(if(i==0) 0 else 8)
        line.text(u.label+" step").fill()
        // The buttons here adjust the step itself in quarters of a kilogram or halves of a pound.
        val fine = if(u==UnitMode.KG) 0.25 else 0.5
        line.stepper(u.label+" weight step",DECIMAL,{ formatValue(journal.weightStep(u)) },{ direction ->
            journal.setWeightStep(u,(journal.weightStep(u)+direction*fine).coerceIn(WEIGHT_STEPS))
        },{ text ->
            val step = parseNumber(text)?.takeIf { it in WEIGHT_STEPS }
            if(step!=null) journal.setWeightStep(u,step)
            step!=null
        }).widen()
    }
    section("Prefilled values")
    cue("Used when you add an exercise. You can always change them in a routine or while logging.")
    val c = body.card()
    val sets = c.row()
    sets.text("Sets").fill()
    sets.counter("default sets",1..MAX_SETS,{ journal.defaultSets },{ journal.defaultSets = it }).widen()
    val reps = c.row(8)
    reps.text("Reps per set").fill()
    reps.counter("default reps",1..MAX_REPS,{ journal.defaultReps },{ journal.defaultReps = it }).widen()
    section("Home screen widgets")
    cue("Add them here, or touch and hold your home screen and choose Widgets.")
    body.button("Add workout logging widget") { Widgets.pinLogging(this) }
    body.button("Add punctuality widget") { Widgets.pinPunctuality(this) }
    body.button("Add graph widget") { GraphWidget.pin(this,graph) }
    body.button("Add body weight widget") { Widgets.pinWeight(this) }
    cue("The graph widget starts with the graph you viewed last. Its Edit button changes it and adds more graphs.")
}
