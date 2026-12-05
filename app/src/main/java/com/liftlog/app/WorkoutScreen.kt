package com.liftlog.app

import android.view.Gravity
import android.view.HapticFeedbackConstants
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.TextView
import com.liftlog.app.widget.Widgets

/**
 * The live log: one card per exercise with a sets control and a weight, reps and tick row for
 * every set. A ticked set is locked until it is long pressed.
 */
internal fun MainActivity.workoutScreen() {
    val session = journal.active() ?: run { screen = "Train"; trainScreen(); return }
    val all = journal.rows(session.id)
    val mode = journal.unit
    val latestBody = if(all.any { it.includeBody }) journal.latestBodyWeight() else null
    heading(session.name)
    val done = all.filter { it.done }
    cue("${done.size} of ${all.size} sets  ·  Volume ${mode.total(done.sumOf { it.kg*it.reps })} ${mode.label}")
    if(all.isEmpty()) cue("Add an exercise to start logging.")

    val weights = mutableMapOf<Long,EditText>()
    val inputs = mutableMapOf<Long,List<EditText>>()
    all.groupBy { it.move }.forEach { (move,sets) ->
        val inputUnit = journal.exerciseUnit(move)
        val c = body.card()
        val name = c.row()
        name.text(sets.first().name,17,Palette.ink,true).fill()
        name.button("✕",Style.QUIET) {
            val logged = sets.count { it.done }
            confirm("Remove for today?",sets.first().name+" will be left out of this workout only. Your routine stays the same." +
                if(logged>0) " "+plural(logged,"logged set")+" will be deleted." else "") {
                journal.removeMove(session.id,move); changed()
            }
        }.contentDescription = "Remove "+sets.first().name
        val title = c.row()
        title.text("Sets  ",13,Palette.muted).fill()
        title.stepper("sets",WHOLE,{ sets.size.toString() },{ step ->
            if(step>0) { journal.addSet(session.id,move); changed() }
            else if(journal.removeSet(session.id,move)) changed()
            else toast(if(sets.size==1) "Use ✕ to remove the exercise" else "Long press a logged set to unlock it first")
        },{ false }).apply { isEnabled = false; setTextColor(Palette.ink) }.apply {
            layoutParams = LinearLayout.LayoutParams(dp(36),-1)
        }

        val last = sets.filter { it.previousKg!=null }
        c.text(if(last.isEmpty()) "First time" else "Last  " + last.joinToString("  ·  ") {
            inputUnit.display(it.previousKg!!)+" × "+it.previousReps
        },12,Palette.muted)
        if(sets.first().includeBody && sets.any { !it.done }) {
            if(latestBody!=null) c.text("Additional weight + ${inputUnit.display(latestBody)} ${inputUnit.label} body weight",12,Palette.muted)
            else {
                c.text("No body weight recorded. Only additional weight will count.",12,Palette.muted)
                c.button("Log body weight",Style.QUIET) { logBodyWeight() }
            }
        }

        val header = c.row(6)
        fun head(value: String, weight: Float) = header.text(value,11,Palette.muted).apply { gravity = Gravity.CENTER }.fill(weight)
        header.text("SET",11,Palette.muted).width = dp(28)
        header.button(inputUnit.label.uppercase(),Style.QUIET) {
            journal.setExerciseUnit(move,inputUnit.other()); changed()
        }.apply {
            contentDescription = "Weight unit for ${sets.first().name}, ${inputUnit.label}. Tap to switch."
            setPadding(0,0,0,0)
        }.fill(1.15f)
        head("REPS",1f)
        header.text("",11).width = dp(48)

        sets.forEachIndexed { index,set ->
            val number = index+1
            val line = c.row(6)
            line.text(number.toString(),14,Palette.muted).width = dp(28)
            if(set.done) lockedSet(line,set,number,inputUnit) else {
                var followers = listOf<Long>()
                fun store(kg: Double) {
                    journal.setWeight(set.id,kg,followers)
                    // Reflect the carried weight in the sets below without redrawing the screen.
                    followers.forEach { weights[it]?.reload() }
                    Widgets.logging(this)
                }
                val weight = line.stepper("weight for set $number",DECIMAL,
                    { inputUnit.display(journal.row(set.id)?.inputKg ?: set.inputKg) },
                    { step ->
                        followers = journal.followers(set.id)
                        val kg = journal.row(set.id)?.inputKg ?: set.inputKg
                        store((kg+step*journal.weightStep(inputUnit)/inputUnit.factor).coerceIn(0.0,MAX_KG))
                    },
                    { text ->
                        val kg = parseNumber(text)?.let { it/inputUnit.factor }?.takeIf { it in 0.0..MAX_KG }
                        if(kg!=null) store(kg)
                        kg!=null
                    },
                    { followers = journal.followers(set.id) })
                weights[set.id] = weight
                weight.stretch(1.15f)
                val reps = line.counter("reps for set $number",1..MAX_REPS,{ journal.row(set.id)?.reps ?: set.reps },{
                    journal.setReps(set.id,it); Widgets.logging(this)
                })
                reps.stretch(1f)
                inputs[set.id] = listOf(weight,reps)
                line.button("✓") {
                    if(inputs.getValue(set.id).any { it.error!=null }) toast("Check the weight and reps")
                    else { journal.setDone(set.id,true); changed() }
                }.apply {
                    contentDescription = "Log set $number"; setTextColor(Palette.muted); setPadding(0,0,0,0)
                    layoutParams = LinearLayout.LayoutParams(dp(48),dp(46))
                }
            }
        }
    }

    body.button("+ Add exercise") { pick(all.map { it.move }.toSet()) { journal.addMove(session.id,it); changed() } }
    body.button("Finish workout",Style.PRIMARY) {
        // Read again: weights and reps may have been edited since the screen was drawn.
        val rows = journal.rows(session.id)
        val logged = rows.count { it.done }
        if(logged==0) toast("Tick at least one set first")
        else {
            val skipped = rows.size-logged
            confirm("Save workout?","Save "+plural(logged,"logged set")+" to history." + if(skipped>0) " "+plural(skipped,"unticked set")+" will be dropped." else "") {
                journal.finish(session.id); Widgets.refresh(this); go("History")
            }
        }
    }
    body.button("Discard workout",Style.QUIET) {
        confirm("Discard workout?","Discard this session and its sets?") { journal.discard(session.id); Widgets.refresh(this); go("Train") }
    }
}

private fun MainActivity.lockedSet(line: LinearLayout, set: SetRow, number: Int, mode: UnitMode) {
    val box = LinearLayout(this).apply { gravity = Gravity.CENTER_VERTICAL; background = rounded(Palette.locked,10) }
    line.addView(box, LinearLayout.LayoutParams(0,dp(46),1f))
    fun value(text: String, weight: Float) = box.text(text,16,Palette.ink,true).apply { gravity = Gravity.CENTER }.fill(weight)
    val weight = mode.display(set.kg)+" "+mode.label
    value(if(set.bodyKg==null) weight else "$weight total",1.15f)
    value(set.reps.toString()+" reps",1f)
    box.addView(TextView(this).apply {
        text = "✓"; textSize = 18f; gravity = Gravity.CENTER; setTextColor(Palette.ground)
        background = rounded(Palette.accent,10)
    }, LinearLayout.LayoutParams(dp(48),-1))
    box.contentDescription = "Set $number logged, ${mode.display(set.kg)} ${mode.label}, ${set.reps} reps. Long press to edit."
    box.setOnClickListener { toast("Long press to edit") }
    box.setOnLongClickListener {
        // Vibrate before redrawing: the automatic feedback is lost once this row leaves the screen.
        it.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
        journal.setDone(set.id,false); changed(); true
    }
}

/** Lets a stepper share a row's width in proportion to [weight]. */
private fun EditText.stretch(weight: Float) {
    val box = parent as LinearLayout
    box.layoutParams = LinearLayout.LayoutParams(0,context.dp(46),weight).apply { marginEnd = context.dp(6) }
}
