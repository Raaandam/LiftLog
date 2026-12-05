package com.liftlog.app

import android.app.Activity
import android.app.AlertDialog
import android.app.DatePickerDialog
import android.content.*
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.view.*
import android.widget.*
import com.liftlog.app.widget.Widgets
import com.liftlog.app.widget.WorkoutWidget
import java.text.DateFormat
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.util.Date

/** One routine exercise while it is being edited. */
class DraftItem(val move: Long, val reps: MutableList<Int>, var includeBody: Boolean)

/** Holds navigation and editing state. Each screen is drawn by an extension in its own file. */
class MainActivity : Activity() {
    companion object {
        const val OPEN_WORKOUT = "workout"
        const val ADD_EXERCISE = "add"
        const val OPEN_GRAPH = "graph"
        const val SPEC = "spec"
        const val LOG_WEIGHT = "weight"
        /** Screens that show logged data, redrawn when a widget may have changed it. */
        private val LIVE = setOf("Workout","Train","Progress","Body","Graph")
    }
    internal val journal by lazy { Journal.get(this) }
    internal val catalog by lazy { journal.library().toMutableList() }
    internal var screen = "Train"
    internal lateinit var body: LinearLayout
    private var scroll: ScrollView? = null
    /** The screen the window was last built for. */
    private var shown: String? = null
    internal var routineId: Long? = null
    internal var routineDraftId: Long? = null
    internal var draftName = ""
    internal val draft = mutableListOf<DraftItem>()
    internal var cycleId: Long? = null
    internal var cycleName = ""
    internal var cycleStart = 0L
    /** Routine ids per cycle day; an empty day is a rest day. */
    internal val cycleDays = mutableListOf<MutableList<Long>>()
    internal var historyId = 0L
    internal var graph = GraphSpec(Kind.BODY)
    internal var planFile: Uri? = null
    internal var planPreview: SharedPlan? = null
    internal var importedStart: Long? = null
    internal var planReadFailed = false
    internal var planReadRequest = 0
    private val changes = object: BroadcastReceiver() {
        override fun onReceive(c: Context, i: Intent) { if(screen in LIVE) draw(true) }
    }

    override fun onCreate(state: Bundle?) {
        Palette.load(this)
        setTheme(Palette.theme.style)
        super.onCreate(state)
        screen = state?.getString("screen") ?: if(journal.active()!=null) "Workout" else "Train"
        state?.let { saved ->
            if(screen=="Routine") {
                val id = saved.getLong("routine",-1)
                val cached = saved.getLong("routineDraft",-1).takeIf { it>=0 }?.let(journal::routineDraft)
                loadRoutine(cached,if(id<0) null else journal.routines().firstOrNull { it.id==id })
            }
            cycleId = saved.getLong("cycle",-1).takeIf { it>=0 }
            cycleName = saved.getString("cycleName").orEmpty()
            cycleStart = saved.getLong("cycleStart")
            saved.getStringArray("days")?.forEach { day -> cycleDays.add(day.split(',').mapNotNull { it.toLongOrNull() }.toMutableList()) }
            historyId = saved.getLong("detail")
            saved.getString("graph")?.let { GraphSpec.decode(it) }?.let { graph = it }
            planFile = saved.getString("planFile")?.let(Uri::parse)
            importedStart = saved.getLong("importedStart",Long.MIN_VALUE).takeIf { it!=Long.MIN_VALUE }
            planReadFailed = saved.getBoolean("planReadFailed")
        }
        draw()
        if(state==null) handle(intent)
        else if(screen=="Import" && !planReadFailed) planFile?.let { readPlanFile(it) }
    }
    override fun onSaveInstanceState(out: Bundle) {
        super.onSaveInstanceState(out)
        out.putString("screen",screen); out.putLong("routine",routineId ?: -1)
        out.putLong("routineDraft",routineDraftId ?: -1)
        out.putLong("cycle",cycleId ?: -1); out.putString("cycleName",cycleName); out.putLong("cycleStart",cycleStart)
        out.putStringArray("days",cycleDays.map { it.joinToString(",") }.toTypedArray())
        out.putLong("detail",historyId); out.putString("graph",graph.encode())
        out.putString("planFile",planFile?.toString())
        importedStart?.let { out.putLong("importedStart",it) }
        out.putBoolean("planReadFailed",planReadFailed)
    }
    override fun onStart() {
        super.onStart()
        if(Build.VERSION.SDK_INT>=33) registerReceiver(changes, IntentFilter(WorkoutWidget.CHANGED),RECEIVER_NOT_EXPORTED)
        else @Suppress("DEPRECATION") registerReceiver(changes,IntentFilter(WorkoutWidget.CHANGED))
        if(screen in LIVE) draw(true)
    }
    override fun onStop() { unregisterReceiver(changes); Widgets.refresh(this); super.onStop() }
    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        if(!handle(intent)) go(if(journal.active()!=null) "Workout" else "Train")
    }
    @Deprecated("Platform document picker result")
    @Suppress("DEPRECATION")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode,resultCode,data)
        if(requestCode==OPEN_PLAN_FILE && resultCode==RESULT_OK) openPlanFile(data?.data)
    }

    /** Opens an incoming plan or the place a widget asked for. */
    private fun handle(intent: Intent): Boolean {
        val session = journal.active()
        when(intent.action) {
            Intent.ACTION_VIEW -> openPlanFile(intent.data)
            Intent.ACTION_SEND -> {
                val stream = runCatching {
                    if(Build.VERSION.SDK_INT>=33) intent.getParcelableExtra(Intent.EXTRA_STREAM,Uri::class.java)
                    else @Suppress("DEPRECATION") intent.getParcelableExtra<Uri>(Intent.EXTRA_STREAM)
                }.getOrNull()
                openPlanFile(stream ?: intent.clipData?.takeIf { it.itemCount>0 }?.getItemAt(0)?.uri)
            }
            OPEN_WORKOUT -> go(if(session!=null) "Workout" else "Train")
            ADD_EXERCISE -> {
                go(if(session!=null) "Workout" else "Train")
                if(session!=null) pick(journal.rows(session.id).map { it.move }.toSet()) { journal.addMove(session.id,it); changed() }
            }
            OPEN_GRAPH -> intent.getStringExtra(SPEC)?.let { GraphSpec.decode(it) }?.let { graph = it; go("Graph") }
            LOG_WEIGHT -> { go("Progress"); logBodyWeight() }
            else -> return false
        }
        // Handled once: rotating the screen must not repeat it.
        intent.action = null
        return true
    }

    internal fun go(target: String) { screen = target; draw() }
    internal fun changed() { Widgets.refresh(this); draw(true) }
    /** Shows the current screen. [keep] refreshes the one already on show without moving it. */
    internal fun draw(keep: Boolean = false) {
        hideKeyboard(window.decorView)
        if(keep && screen==shown) {
            // Only the content is replaced: swapping the whole window flickers and loses the scroll position.
            (scroll?.parent as? View)?.requestFocus()
            body.removeAllViews()
            fill()
            // A screen with nothing left to show switches to another, which needs its own bottom bar.
            if(screen!=shown) draw()
            return
        }
        val root = column().apply { setBackgroundColor(Palette.ground); isFocusableInTouchMode = true }
        root.fitSystemBars()
        setContentView(root)
        systemBarIcons(window)
        root.requestFocus()
        val bar = root.row().apply { setPadding(dp(18),dp(8),dp(10),0) }
        bar.text("LiftLog",18,Palette.accent,true).fill()
        bar.button("Settings",Style.QUIET) { go("Settings") }
        body = column().apply { setPadding(dp(16),dp(6),dp(16),if(screen=="Library") 0 else dp(24)) }
        // The exercise list scrolls by itself; every other screen scrolls as a page.
        if(screen=="Library") { scroll = null; root.addView(body, LinearLayout.LayoutParams(-1,0,1f)) }
        else scroll = ScrollView(this).also { it.addView(body); root.addView(it, LinearLayout.LayoutParams(-1,0,1f)) }
        fill()
        shown = screen
        val nav = root.row().apply { setPadding(dp(8),dp(4),dp(2),dp(4)) }
        val current = when(screen) { "Detail" -> "History"; "Graph","Body" -> "Progress"; "Workout","Routine","Cycle","Import" -> "Train"; else -> screen }
        listOf("Train","Progress","History","Library").forEach { tab ->
            nav.button(tab,if(tab==current) Style.SOFT else Style.QUIET) { go(tab) }.apply {
                if(tab!=current) setTextColor(Palette.muted)
                textSize = 13f; setPadding(0,0,0,0)
            }.fill()
        }
    }
    /** Adds the current screen's content. */
    private fun fill() {
        when(screen) {
            "Workout" -> workoutScreen()
            "History" -> historyScreen()
            "Detail" -> detailScreen()
            "Routine" -> routineScreen()
            "Cycle" -> cycleScreen()
            "Import" -> importScreen()
            "Progress" -> progressScreen()
            "Graph" -> graphScreen()
            "Body" -> bodyScreen()
            "Settings" -> settingsScreen()
            "Library" -> libraryScreen()
            else -> trainScreen()
        }
    }

    internal fun heading(value: String) { body.text(value,28,Palette.ink,true).setPadding(0,dp(4),0,dp(6)) }
    internal fun cue(value: String) { body.text(value,14,Palette.muted).setPadding(0,0,0,dp(10)) }
    internal fun section(title: String, action: String? = null, click: () -> Unit = {}) {
        val line = body.row(14)
        line.text(title,18,Palette.ink,true).fill()
        if(action!=null) line.button(action,Style.QUIET,click)
    }
    internal fun moveName(id: Long) = catalog.first { it.id==id }.name
    internal fun day(at: Long): String = DateFormat.getDateInstance(DateFormat.MEDIUM).format(Date(at))
    internal fun date(epochDay: Long): String = LocalDate.ofEpochDay(epochDay).format(DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM))
    internal fun toast(message: String) { Toast.makeText(this,message,Toast.LENGTH_SHORT).show() }
    internal fun confirm(title: String, message: String, yes: () -> Unit) { AlertDialog.Builder(this).setTitle(title).setMessage(message)
        .setNegativeButton("Cancel",null).setPositiveButton("Confirm") { _,_ -> yes() }.show() }
    /** A calendar pop-up. [initial] and the result are epoch days. */
    internal fun pickDate(title: String, initial: Long, latest: Long? = null, chosen: (Long) -> Unit) {
        val start = LocalDate.ofEpochDay(initial)
        DatePickerDialog(this,{ _,year,month,dayOfMonth -> chosen(LocalDate.of(year,month+1,dayOfMonth).toEpochDay()) },
            start.year,start.monthValue-1,start.dayOfMonth).apply {
            latest?.let { datePicker.maxDate = startOf(it+1)-1 }
            // The title replaces the large date header, so keep it short.
            setMessage(title)
        }.show()
    }

    @Deprecated("Platform navigation")
    @Suppress("DEPRECATION")
    override fun onBackPressed() {
        when(screen) { "Train" -> super.onBackPressed(); "Detail" -> go("History"); "Graph","Body" -> go("Progress"); else -> go("Train") }
    }
}
