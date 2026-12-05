package com.liftlog.app

import android.app.AlertDialog
import android.app.Dialog
import android.content.ClipData
import android.content.Intent
import android.net.Uri
import android.text.TextUtils
import android.view.Window
import android.widget.LinearLayout
import android.widget.ScrollView
import com.liftlog.app.widget.Widgets
import java.io.ByteArrayOutputStream

internal const val OPEN_PLAN_FILE = 30

internal fun MainActivity.shareRoutines(routines: List<Entry>) {
    val picked = BooleanArray(routines.size)
    val dialog = AlertDialog.Builder(this).setTitle("Share routines")
        .setMultiChoiceItems(routines.map { it.name }.toTypedArray(),picked) { _,index,checked -> picked[index] = checked }
        .setNegativeButton("Cancel",null).setPositiveButton("Share",null).show()
    dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener {
        val ids = routines.filterIndexed { index,_ -> picked[index] }.map { it.id }
        if(ids.isEmpty()) toast("Select at least one routine") else {
            dialog.dismiss()
            sharePlan(journal.sharedPlan(ids))
        }
    }
}

internal fun MainActivity.sharePlan(plan: SharedPlan) {
    val title = plan.cycle?.name ?: plan.routines.singleOrNull()?.name ?: "Training routines"
    val bytes = plan.encode().toByteArray(Charsets.UTF_8)
    if(bytes.size>SharedPlan.MAX_BYTES) { toast("This plan is too large to share as one file"); return }
    val file = try { PlanFileProvider.publish(this,title,bytes) }
        catch(_: java.io.IOException) { toast("Couldn’t create the plan attachment"); return }
    val caption = buildString {
        appendLine("LiftLog · $title")
        plan.cycle?.let { appendLine("${plural(it.days.size,"day")} in the cycle") }
        appendLine(plan.routines.take(8).joinToString(", ") { it.name })
        append("Open the attached plan in LiftLog to preview and add it.")
    }
    val send = Intent(Intent.ACTION_SEND).apply {
        type = PlanFileProvider.MIME_TYPE
        putExtra(Intent.EXTRA_STREAM,file)
        putExtra(Intent.EXTRA_TEXT,caption)
        putExtra(Intent.EXTRA_TITLE,title)
        clipData = ClipData.newUri(contentResolver,title,file)
        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    }
    startActivity(Intent.createChooser(send,"Share LiftLog plan"))
}

internal fun MainActivity.pickPlanFile() {
    startActivityForResult(Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
        addCategory(Intent.CATEGORY_OPENABLE)
        type = "*/*"
    },OPEN_PLAN_FILE)
}

internal fun MainActivity.openPlanFile(uri: Uri?) {
    planReadRequest++
    planFile = uri
    planPreview = null
    importedStart = null
    planReadFailed = uri==null
    go("Import")
    if(uri!=null) readPlanFile(uri)
}

internal fun MainActivity.readPlanFile(uri: Uri) {
    val request = ++planReadRequest
    Thread {
        val plan = try {
            require(uri.scheme=="content")
            val content = requireNotNull(contentResolver.openInputStream(uri)).use { input ->
                val bytes = ByteArrayOutputStream()
                val buffer = ByteArray(8192)
                while(true) {
                    val read = input.read(buffer)
                    if(read==-1) break
                    require(bytes.size()+read<=SharedPlan.MAX_BYTES)
                    bytes.write(buffer,0,read)
                }
                bytes.toString(Charsets.UTF_8.name())
            }
            SharedPlan.decode(content)
        } catch(_: Exception) { null }
        runOnUiThread {
            if(!isDestroyed && !isFinishing && planReadRequest==request && screen=="Import") {
                planPreview = plan
                planReadFailed = plan==null
                draw(true)
            }
        }
    }.start()
}

internal fun MainActivity.importScreen() {
    val shared = planPreview
    val cycle = shared?.cycle
    heading(if(cycle!=null) "Shared cycle" else "Shared routines")
    if(shared==null) {
        cue(if(planReadFailed) "This file couldn’t be opened as a LiftLog plan." else "Opening the shared plan…")
        if(planReadFailed) body.button("Choose a plan file",Style.PRIMARY) { pickPlanFile() }
        return
    }
    if(cycle!=null) {
        val start = importedStart ?: cycle.start
        val card = body.card()
        card.text(cycle.name,22,Palette.ink,true)
        card.text("${plural(cycle.days.size,"day")} · ${plural(shared.routines.size,"routine")}",13,Palette.muted)
        card.button("Day 1 · ${date(start)}") { pickDate("Day 1 falls on",start) { importedStart = it; draw(true) } }
        cycle.days.forEachIndexed { day, routines ->
            val plan = routines.joinToString(" + ") { shared.routines[it].name }.ifEmpty { "Rest" }
            card.text("Day ${day+1}  $plan",14)
        }
        body.button("Add cycle and routines",Style.PRIMARY) { importPlan(shared,start) }
    } else {
        cue(plural(shared.routines.size,"routine"))
        body.button("Add to my routines",Style.PRIMARY) { importPlan(shared) }
        body.button("Add to a cycle…") { chooseImportCycle(shared) }
    }
    section("Preview")
    shared.routines.forEach { routine ->
        val card = body.card()
        card.text(routine.name,18,Palette.ink,true)
        card.text(routine.exercises.joinToString("\n") { exercise ->
            exercise.name+" · "+scheme(exercise.reps)+if(exercise.includeBody) " · Add body weight" else ""
        },14)
    }
}

private fun MainActivity.importPlan(plan: SharedPlan, start: Long = journal.today(),
                                    day: Pair<Long,Int>? = null, newCycle: String? = null) {
    fun add() {
        val imported = try { journal.importSharedPlan(plan,start,day,newCycle) }
            catch(_: IllegalArgumentException) { toast("This plan contains invalid or duplicate exercises"); return }
        catalog.clear()
        catalog.addAll(journal.library())
        planFile = null
        planPreview = null
        Widgets.refresh(this)
        go("Train")
        toast("Added ${plural(imported.size,"routine")}" + if(plan.cycle!=null || day!=null || newCycle!=null) " to a cycle" else "")
    }
    val duplicates = journal.duplicateRoutineNames(plan)
    if(duplicates.isEmpty()) add() else warnAboutDuplicates(duplicates,::add)
}

private fun MainActivity.warnAboutDuplicates(names: List<String>, add: ()->Unit) {
    val dialog = Dialog(this)
    dialog.requestWindowFeature(Window.FEATURE_NO_TITLE)
    val panel = column().apply {
        background = rounded(Palette.surface,16)
        setPadding(dp(20),dp(16),dp(20),dp(12))
    }
    val single = names.size==1
    panel.text(if(single) "Routine already saved" else "Routines already saved",21,Palette.ink,true)
    panel.text(if(single) "Adding this routine will create a copy." else "Adding these routines will create copies.",14,Palette.muted)
    val matches = column().apply {
        background = rounded(Palette.raised,10)
        setPadding(dp(12),dp(8),dp(12),dp(8))
        names.forEach { name -> text(name,15,Palette.ink,true).apply { maxLines = 2; ellipsize = TextUtils.TruncateAt.END } }
    }
    panel.addView(ScrollView(this).apply { addView(matches) },LinearLayout.LayoutParams(-1,if(names.size>4) dp(136) else -2).apply {
        topMargin = dp(10)
    })
    val actions = panel.row(12)
    actions.button("Cancel",Style.QUIET) { dialog.dismiss() }.fill()
    actions.button("Add anyway",Style.PRIMARY) { dialog.dismiss(); add() }.fill()

    dialog.setContentView(panel)
    dialog.window?.setBackgroundDrawableResource(android.R.color.transparent)
    dialog.show()
    dialog.window?.setLayout(minOf(resources.displayMetrics.widthPixels-dp(32),dp(440)),-2)
}

private fun MainActivity.chooseImportCycle(plan: SharedPlan) {
    val cycles = journal.cycles()
    AlertDialog.Builder(this).setTitle("Add to a cycle")
        .setItems((cycles.map { it.name }+"Create a cycle").toTypedArray()) { _,index ->
            val cycle = cycles.getOrNull(index)
            if(cycle==null) {
                val wrapper = column().apply { setPadding(dp(20),0,dp(20),0) }
                val name = field(plan.routines.singleOrNull()?.name.orEmpty(),"Cycle name")
                wrapper.addView(name)
                val dialog = AlertDialog.Builder(this).setTitle("Create a cycle").setView(wrapper)
                    .setNegativeButton("Cancel",null).setPositiveButton("Create",null).show()
                dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener {
                    val title = name.text.toString().trim()
                    if(title.isEmpty()) name.error = "Enter a cycle name"
                    else { dialog.dismiss(); importPlan(plan,newCycle=title) }
                }
            } else {
                val names = journal.routines().associate { it.id to it.name }
                val days = cycle.days.mapIndexed { day,routines ->
                    "Day ${day+1} · " + routines.mapNotNull(names::get).joinToString(" + ").ifEmpty { "Rest" }
                }
                AlertDialog.Builder(this).setTitle(cycle.name).setItems(days.toTypedArray()) { _,day ->
                    importPlan(plan,day=cycle.id to day)
                }.setNegativeButton("Cancel",null).show()
            }
        }.setNegativeButton("Cancel",null).show()
}
