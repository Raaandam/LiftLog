package com.liftlog.app.widget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.view.View
import android.widget.RemoteViews
import com.liftlog.app.*
import com.liftlog.app.widget.Widgets.tint
import java.time.LocalDate
import java.time.format.DateTimeFormatter

/**
 * Logs today's workout from the home screen: one exercise at a time, with arrows to move between
 * them. The class name is kept so widgets placed by earlier versions keep working.
 */
class WorkoutWidget : AppWidgetProvider() {
    override fun onUpdate(c: Context, manager: AppWidgetManager, ids: IntArray) = refresh(c)
    override fun onReceive(c: Context, intent: Intent) {
        super.onReceive(c,intent)
        if(intent.action != ACTION) return
        val data = intent.data ?: return
        val parts = data.pathSegments
        Palette.load(c)
        val journal = Journal.get(c)
        val state = state(c)
        val armed = state.getString("armed",null)
        state.edit().remove("armed").apply()
        var everything = false
        if(data.host=="set") {
            if(parts.size != 3) return
            val session = parts[0].toLongOrNull() ?: return
            val set = parts[1].toLongOrNull() ?: return
            val move = journal.row(set)?.move
            journal.widgetAction(session,set,parts[2])
            // Stay on this exercise, even once complete, so its logged sets remain in view.
            if(parts[2]=="log" && move!=null) state.edit().putLong("move",move).apply()
        } else {
            val action = parts.getOrNull(0) ?: return
            val first = parts.getOrNull(1)?.toLongOrNull() ?: return
            val second = parts.getOrNull(2)?.toLongOrNull() ?: 0
            if(action=="start") {
                state.edit().remove("move").apply()
                if(journal.routines().any { it.id==first }) journal.startRoutine(first, second.takeIf { it>0 })
                everything = true
            } else {
                // Buttons drawn for a workout that has since ended do nothing.
                if(journal.active()?.id!=first) { refresh(c); return }
                val rows = journal.rows(first)
                val moves = rows.map { it.move }.distinct()
                when(action) {
                    "prev","next" -> if(moves.isNotEmpty()) {
                        val index = moves.indexOf(current(c,rows)) + if(action=="next") 1 else -1
                        state.edit().putLong("move",moves[Math.floorMod(index,moves.size)]).apply()
                    }
                    "undo" -> rows.lastOrNull { it.move==second && it.done }?.let { journal.setDone(it.id,false) }
                    // Removing and finishing need a second tap.
                    "remove" -> if(armed=="remove:$first:$second") journal.removeMove(first,second)
                        else state.edit().putString("armed","remove:$first:$second").apply()
                    "finish" -> if(rows.any { it.done }) {
                        if(armed=="finish:$first") { journal.finish(first); everything = true }
                        else state.edit().putString("armed","finish:$first").apply()
                    }
                }
            }
        }
        if(everything) Widgets.refresh(c) else refresh(c)
        c.sendBroadcast(Intent(CHANGED).setPackage(c.packageName))
    }

    companion object {
        const val CHANGED="com.liftlog.app.WORKOUT_CHANGED"
        private const val ACTION="com.liftlog.app.LOG_SET"
        private val BUTTONS = listOf(R.id.widget_prev,R.id.widget_next,R.id.weight_minus,R.id.widget_unit,R.id.weight_plus,R.id.reps_minus,
            R.id.reps_plus,R.id.widget_option1,R.id.widget_option2,R.id.widget_option3,R.id.widget_undo,R.id.widget_add,
            R.id.widget_remove,R.id.widget_finish)
        private val OPTIONS = listOf(R.id.widget_option1,R.id.widget_option2,R.id.widget_option3)
        /** The button shape behind each option: its box, then the tinted background. */
        private val OPTION_BOXES = listOf(R.id.widget_option1_box to R.id.widget_option1_back,
            R.id.widget_option2_box to R.id.widget_option2_back, R.id.widget_option3_box to R.id.widget_option3_back)

        private fun state(c: Context) = c.getSharedPreferences("workout_widget",0)
        /** The exercise on show: the chosen one, else the first with a set left to log. */
        fun current(c: Context, rows: List<SetRow>): Long? {
            val saved = state(c).getLong("move",-1)
            return rows.firstOrNull { it.move==saved }?.move ?: (rows.firstOrNull { !it.done } ?: rows.firstOrNull())?.move
        }

        private fun send(c: Context, path: String): PendingIntent = PendingIntent.getBroadcast(c,0,
            Intent(c,WorkoutWidget::class.java).setAction(ACTION).setData(Uri.parse("liftlog://$path")),PendingIntent.FLAG_IMMUTABLE)

        fun refresh(c: Context) {
            val ids = Widgets.ids(c,WorkoutWidget::class.java)
            if(ids.isEmpty()) return
            AppWidgetManager.getInstance(c).updateAppWidget(ids,build(c))
        }

        internal fun build(c: Context): RemoteViews {
            Palette.load(c)
            val journal = Journal.get(c)
            val views = RemoteViews(c.packageName,R.layout.workout_widget)
            views.tint(R.id.widget_back,Palette.ground)
            views.tint(R.id.widget_primary_back,Palette.accent)
            views.setTextColor(R.id.widget_complete,Palette.ground)
            views.setTextColor(R.id.widget_title,Palette.accent)
            listOf(R.id.widget_exercise,R.id.widget_weight,R.id.widget_reps).forEach { views.setTextColor(it,Palette.ink) }
            listOf(R.id.widget_previous,R.id.widget_position).forEach { views.setTextColor(it,Palette.muted) }
            BUTTONS.forEach { views.setTextColor(it,Palette.accent); views.setViewVisibility(it,View.GONE) }
            views.setViewVisibility(R.id.widget_controls,View.GONE)
            views.setViewVisibility(R.id.widget_footer,View.GONE)
            views.setViewVisibility(R.id.widget_spacer,View.GONE)
            views.setViewVisibility(R.id.widget_logged,View.GONE)
            views.setViewVisibility(R.id.widget_primary_box,View.VISIBLE)
            OPTION_BOXES.forEach { (box,back) -> views.setViewVisibility(box,View.GONE); views.tint(back,Palette.raised) }
            views.setTextViewText(R.id.widget_position,"")
            fun button(view: Int, title: String?, action: PendingIntent) {
                views.setViewVisibility(view,View.VISIBLE)
                if(title!=null) views.setTextViewText(view,title)
                views.setOnClickPendingIntent(view,action)
            }
            fun primary(title: String, action: PendingIntent) {
                views.setTextViewText(R.id.widget_complete,title)
                views.setOnClickPendingIntent(R.id.widget_complete,action)
            }
            val open = Widgets.open(c,MainActivity.OPEN_WORKOUT)
            views.setOnClickPendingIntent(R.id.widget_title,open)
            views.setOnClickPendingIntent(R.id.widget_exercise,open)

            val workout = journal.active()
            if(workout==null) { idle(c,journal,views,::button); primary("Open LiftLog",open); return views }

            val rows = journal.rows(workout.id)
            val moves = rows.map { it.move }.distinct()
            val move = current(c,rows)
            val armed = state(c).getString("armed",null)
            views.setTextViewText(R.id.widget_title,workout.name)
            views.setViewVisibility(R.id.widget_footer,View.VISIBLE)
            button(R.id.widget_add,"+ Add",Widgets.open(c,MainActivity.ADD_EXERCISE))
            if(rows.any { it.done }) button(R.id.widget_finish,if(armed=="finish:${workout.id}") "Confirm" else "Finish",send(c,"do/finish/${workout.id}"))
            if(move==null) {
                views.setTextViewText(R.id.widget_exercise,"No exercises yet")
                views.setTextViewText(R.id.widget_previous,"Add one to start logging.")
                primary("Add exercise",Widgets.open(c,MainActivity.ADD_EXERCISE))
                return views
            }
            val sets = rows.filter { it.move==move }
            val unit = journal.exerciseUnit(move)
            if(moves.size>1) {
                button(R.id.widget_prev,null,send(c,"do/prev/${workout.id}"))
                button(R.id.widget_next,null,send(c,"do/next/${workout.id}"))
                views.setTextViewText(R.id.widget_position,"${moves.indexOf(move)+1}/${moves.size}")
            }
            button(R.id.widget_remove,if(armed=="remove:${workout.id}:$move") "Confirm" else "Remove",send(c,"do/remove/${workout.id}/$move"))
            if(sets.any { it.done }) button(R.id.widget_undo,"Undo",send(c,"do/undo/${workout.id}/$move"))
            views.setTextViewText(R.id.widget_exercise,sets.first().name)
            val set = sets.firstOrNull { !it.done }
            // Shown even while empty, so the buttons do not move when the first set is logged.
            views.setViewVisibility(R.id.widget_logged,View.VISIBLE)
            val logged = sets.filter { it.done }
            views.setTextColor(R.id.widget_logged,if(logged.isEmpty()) Palette.muted else Palette.good)
            views.setTextViewText(R.id.widget_logged,if(logged.isEmpty()) "Logged sets appear here"
                else loggedList(logged,unit,lines(c,set==null)))
            if(set==null) {
                views.setTextViewText(R.id.widget_previous,"All ${plural(sets.size,"set")} logged")
                if(rows.any { !it.done }) primary("Next exercise ›",send(c,"do/next/${workout.id}"))
                else primary(if(armed=="finish:${workout.id}") "Tap again to finish" else "Finish workout",send(c,"do/finish/${workout.id}"))
                return views
            }
            val detail = if(set.includeBody) {
                journal.latestBodyWeight()?.let { "  ·  +${unit.display(it)} ${unit.label} body weight" }
                    ?: "  ·  No body weight recorded"
            } else set.previousKg?.let { "  ·  Last ${unit.display(it)} × ${set.previousReps}" }.orEmpty()
            views.setTextViewText(R.id.widget_previous,"Set ${set.number} of ${sets.size}$detail")
            views.setViewVisibility(R.id.widget_controls,View.VISIBLE)
            views.setTextViewText(R.id.widget_weight,unit.display(set.inputKg))
            button(R.id.widget_unit,unit.label,send(c,"set/${workout.id}/${set.id}/${unit.other().label}"))
            views.setContentDescription(R.id.widget_unit,"Weight unit ${unit.label}. Tap to switch.")
            views.setTextViewText(R.id.widget_reps,"${set.reps} reps")
            listOf(R.id.weight_minus to "lighter", R.id.weight_plus to "heavier", R.id.reps_minus to "less", R.id.reps_plus to "more")
                .forEach { (view,action) -> button(view,null,send(c,"set/${workout.id}/${set.id}/$action")) }
            primary("✓ Log set",send(c,"set/${workout.id}/${set.id}/log"))
            return views
        }

        /** How many lines of logged sets the smallest placed widget can show. */
        private fun lines(c: Context, complete: Boolean): Int {
            val manager = AppWidgetManager.getInstance(c)
            val height = Widgets.ids(c,WorkoutWidget::class.java)
                .map { manager.getAppWidgetOptions(it).getInt(AppWidgetManager.OPTION_APPWIDGET_MAX_HEIGHT) }
                .filter { it>0 }.minOrNull() ?: 250
            // The header, names and padding take about 105dp; a complete exercise also frees the controls.
            val share = if(complete) 0.46f else 0.35f
            return ((height-105)*share/18).toInt().coerceIn(1,6)
        }
        /**
         * One logged set per line, or two when they do not fit. If even that is too many, the
         * latest sets are kept and the earlier ones counted.
         */
        internal fun loggedList(sets: List<SetRow>, unit: UnitMode, lines: Int): String {
            fun entry(set: SetRow) = "✓ ${set.number}:  ${unit.display(set.kg)} ${unit.label} × ${set.reps}"
            if(sets.size<=lines) return sets.joinToString("\n",transform = ::entry)
            val pairs = sets.chunked(2).map { it.joinToString("      ",transform = ::entry) }
            if(pairs.size<=lines) return pairs.joinToString("\n")
            if(lines==1) return entry(sets.last())+"   (+${sets.size-1})"
            val shown = pairs.takeLast(lines-1)
            val hidden = sets.size-sets.chunked(2).takeLast(lines-1).sumOf { it.size }
            return (listOf("+$hidden earlier")+shown).joinToString("\n")
        }

        /** With no workout running: today's routines, or what a rest day can make up. */
        private fun idle(c: Context, journal: Journal, views: RemoteViews, button: (Int,String?,PendingIntent) -> Unit) {
            views.setTextViewText(R.id.widget_title,"LiftLog · today")
            val cycle = journal.activeCycle()
            val today = journal.todayRecord()
            val names = journal.routines().associate { it.id to it.name }
            val todo = today.routines.filter { it !in today.done && it in names }
            val owed = journal.owed()
            val options: List<Pair<String,String>>
            val heading: String
            val detail: String
            when {
                cycle==null -> { heading = "No active cycle"; detail = "Create one in LiftLog to see today's routines."; options = emptyList() }
                today.state==DayState.NONE -> { heading = cycle.name; detail = "This cycle has not started yet."; options = emptyList() }
                today.routines.isEmpty() -> {
                    heading = "Rest day"
                    detail = if(owed.isEmpty()) "Nothing to make up." else "Make up a missed workout:"
                    val short = DateTimeFormatter.ofPattern("d MMM")
                    options = owed.map { "Make up ${names[it.routine]} · ${LocalDate.ofEpochDay(it.date).format(short)}" to "do/start/${it.routine}/${it.date}" }
                }
                todo.isEmpty() -> { heading = "Done for today"; detail = "All of today's routines are logged."; options = emptyList() }
                else -> {
                    heading = "Today's workout"; detail = "Day ${cycle.dayIndex(today.date)+1} of ${cycle.days.size} · ${cycle.name}"
                    options = todo.map { "Start ${names[it]}" to "do/start/$it" }
                }
            }
            views.setTextViewText(R.id.widget_exercise,heading)
            views.setTextViewText(R.id.widget_previous,detail)
            OPTIONS.zip(options).forEachIndexed { i,(view,option) ->
                views.setViewVisibility(OPTION_BOXES[i].first,View.VISIBLE)
                button(view,option.first,send(c,option.second))
            }
            // Choices fill the widget; the heading still opens the app. With none, show a modest Open button.
            views.setViewVisibility(if(options.isEmpty()) R.id.widget_spacer else R.id.widget_primary_box,
                if(options.isEmpty()) View.VISIBLE else View.GONE)
        }
    }
}
