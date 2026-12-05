package com.liftlog.app


import android.content.Intent
import android.database.sqlite.SQLiteDatabase
import android.graphics.Color
import android.net.Uri
import android.view.View
import android.widget.FrameLayout
import android.widget.TextView
import com.liftlog.app.widget.GraphWidget
import com.liftlog.app.widget.WeightWidget
import com.liftlog.app.widget.WorkoutWidget
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.SQLiteMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk=[33])
@SQLiteMode(SQLiteMode.Mode.NATIVE)
class WorkoutTest {
    private val app get() = RuntimeEnvironment.getApplication()
    private val journal get() = Journal.get(app)
    /** The date the journal believes it is, so tests can move through the calendar. */
    private var now = 20000L

    @Before fun clock() { journal.today = { now } }

    /** The journal is a process-wide singleton, so drop it between tests. */
    @After fun reset() {
        val field = Journal::class.java.getDeclaredField("instance").apply { isAccessible = true }
        (field.get(null) as Journal?)?.close()
        field.set(null,null)
    }

    private fun moves(count: Int) = journal.library().take(count).map { it.id }
    private fun routine(name: String, vararg moves: Long) =
        journal.saveRoutine(null,name,moves.map { PlanItem(it,listOf(10)) })
    /** Logs the first set of every exercise in the running workout and finishes it. */
    private fun logAndFinish(id: Long, kg: Double = 50.0) {
        journal.rows(id).distinctBy { it.move }.forEach { journal.update(it.id,kg,10,true) }
        journal.finish(id)
    }
    private fun complete(routine: Long, makeUpFor: Long? = null) = logAndFinish(journal.startRoutine(routine,makeUpFor))
    private fun state(date: Long) = journal.days(date,date).single().state
    private fun tap(path: String) = WorkoutWidget().onReceive(app,Intent("com.liftlog.app.LOG_SET").setData(Uri.parse("liftlog://$path")))

    @Test fun latestLoggedSetsFollowExerciseAcrossRoutinesAndWidgetTapsTargetOneSet() {
        assertTrue(journal.library().size>=700)
        val move=moves(1).first()
        val day=journal.saveRoutine(null,"Day A",listOf(PlanItem(move,listOf(10,10,10))))
        val first=journal.startRoutine(day)
        val initial=journal.rows(first)
        journal.update(initial[0].id,32.5,10,true)
        journal.update(initial[1].id,35.0,7,true)
        journal.finish(first)
        assertEquals(2,journal.rows(first).size)

        val second=journal.start("Day B",emptyList())
        journal.addMove(second,move)
        val recalled=journal.rows(second)
        assertEquals(listOf(10,7),recalled.map { it.reps })
        assertEquals(listOf(32.5,35.0),recalled.map { it.previousKg })
        assertTrue(recalled.none { it.done })
        journal.unit=UnitMode.LB
        fun press(action:String) = tap("set/"+second+"/"+recalled.first().id+"/"+action)
        press("heavier");press("more");press("log");press("log")
        assertEquals(1,journal.rows(second).count { it.done })
        assertEquals(32.5+5/UnitMode.LB.factor,journal.rows(second).first().kg,0.000001)
        assertEquals(11,journal.rows(second).first().reps)
        journal.close()
        assertEquals(second,journal.active()!!.id)
        journal.finish(second)
        val repeated=journal.start("Again",listOf(move))
        assertEquals(listOf(11),journal.rows(repeated).map { it.previousReps })
    }

    @Test fun defaultsPrefillFreestyleAndRoutineTargetsOverrideHistory() {
        val move=moves(1).first()
        val first=journal.start("Freestyle",listOf(move))
        assertEquals(listOf(10,10,10),journal.rows(first).map { it.reps })
        journal.discard(first)
        journal.defaultSets=4; journal.defaultReps=6
        val second=journal.start("Freestyle",listOf(move))
        assertEquals(listOf(6,6,6,6),journal.rows(second).map { it.reps })
        journal.update(journal.rows(second)[0].id,50.0,5,true)
        journal.finish(second)

        val routine=journal.saveRoutine(null,"Pyramid",listOf(PlanItem(move,listOf(12,10,8))))
        assertEquals(listOf(12,10,8),journal.plan(routine).single().reps)
        val third=journal.startRoutine(routine)
        val rows=journal.rows(third)
        assertEquals(listOf(12,10,8),rows.map { it.reps })
        assertEquals(listOf(50.0,50.0,50.0),rows.map { it.kg })
        assertEquals(listOf(5,null,null),rows.map { it.previousReps })
    }

    @Test fun weightCarriesDownAndLockedSetsDoNotChange() {
        val move=moves(1).first()
        val id=journal.start("Freestyle",listOf(move))
        fun sets()=journal.rows(id)
        val first=sets()[0].id
        journal.setWeight(first,40.0,journal.followers(first))
        assertEquals(listOf(40.0,40.0,40.0),sets().map { it.kg })
        journal.setDone(first,true)
        journal.setWeight(first,99.0); journal.setReps(first,1)
        assertEquals(40.0,sets()[0].kg,0.0); assertEquals(10,sets()[0].reps)
        val second=sets()[1].id
        journal.setWeight(second,45.0,journal.followers(second))
        assertEquals(listOf(40.0,45.0,45.0),sets().map { it.kg })
        journal.setDone(first,false); journal.setReps(first,8)
        assertEquals(8,sets()[0].reps)
    }

    @Test fun setsAndExercisesCanBeRemovedForOneWorkout() {
        val move=moves(1).first()
        val plan=routine("Day",move)
        journal.discard(journal.startRoutine(plan))
        val id=journal.start("Freestyle",listOf(move))
        journal.setDone(journal.rows(id)[2].id,true)
        assertTrue(journal.removeSet(id,move))
        assertEquals(listOf(1,2),journal.rows(id).map { it.number })
        assertTrue(journal.rows(id).last().done)
        assertTrue(journal.removeSet(id,move))
        assertFalse(journal.removeSet(id,move))
        journal.removeMove(id,move)
        assertTrue(journal.rows(id).isEmpty())
        assertEquals(listOf(move),journal.plan(plan).map { it.move })
    }

    @Test fun aCycleFollowsTheCalendarAndRecordsEachDay() {
        val (a,b)=moves(2)
        val push=routine("Push",a); val pull=routine("Pull",b)
        journal.saveCycle(null,"Split",now,listOf(listOf(push,pull),listOf(),listOf(pull)))
        val start=now
        assertEquals(DayState.PENDING,state(start))
        complete(push)
        assertEquals(DayState.PARTIAL,state(start))
        assertEquals(listOf(push),journal.days(start,start).single().done)
        complete(pull)
        assertEquals(DayState.DONE,state(start))
        now++
        assertEquals(DayState.REST,state(now))
        now++
        assertEquals(DayState.PENDING,state(now))
        now+=3
        // Day 3 passed untouched, and the days the app was closed are filled in.
        assertEquals(listOf(DayState.DONE,DayState.REST,DayState.MISSED,DayState.MISSED,DayState.REST,DayState.PENDING),
            journal.days(start,now).map { it.state })
    }

    @Test fun droppingAnExerciseHalvesTheDayButAddingOneDoesNot() {
        val (a,b,extra)=moves(3)
        val push=routine("Push",a,b)
        journal.saveCycle(null,"Daily",now,listOf(listOf(push)))
        val dropped=journal.startRoutine(push)
        journal.removeMove(dropped,b); journal.addMove(dropped,extra); logAndFinish(dropped)
        assertEquals(DayState.REDUCED,state(now))
        now++
        val added=journal.startRoutine(push)
        journal.addMove(added,extra); logAndFinish(added)
        assertEquals(DayState.DONE,state(now))
        now++
        // Leaving a planned exercise unlogged counts the same as removing it.
        val skipped=journal.startRoutine(push)
        journal.setDone(journal.rows(skipped).first().id,true); journal.finish(skipped)
        assertEquals(DayState.REDUCED,state(now))
    }

    @Test fun aRestDayCanMakeUpAMissedWorkout() {
        val push=routine("Push",moves(1).first())
        journal.saveCycle(null,"Alternate",now,listOf(listOf(push),listOf()))
        val missed=now
        journal.sync()
        assertTrue(journal.owed().isEmpty())
        now++
        assertEquals(listOf(Owed(missed,push)),journal.owed())
        complete(push,missed)
        assertEquals(DayState.RECOVERED,state(missed))
        assertEquals(DayState.MAKEUP,state(now))
        assertTrue(journal.owed().isEmpty())
    }

    @Test fun changingTheScheduleKeepsThePast() {
        val (a,b)=moves(2)
        val push=routine("Push",a); val pull=routine("Pull",b)
        val first=journal.saveCycle(null,"One",now,listOf(listOf(push)))
        val start=now
        now+=2
        val other=journal.saveCycle(null,"Two",now,listOf(listOf(pull),listOf()))
        journal.useCycle(other)
        assertEquals(listOf(listOf(push),listOf(push),listOf(pull)),journal.days(start,now).map { it.routines })
        journal.deleteCycle(other)
        assertEquals(first,journal.activeCycle()!!.id)
        assertEquals(listOf(push),journal.todayRecord().routines)
        journal.saveCycle(first,"One",now+5,listOf(listOf(push)))
        assertEquals(DayState.NONE,journal.todayRecord().state)
        now+=5
        assertEquals(DayState.PENDING,journal.todayRecord().state)
    }

    @Test fun oneRepMaxUsesTheTable() {
        listOf(Triple(75.0,10,100.00),Triple(100.0,5,112.36),Triple(60.0,8,74.07),Triple(40.0,20,66.67),
            Triple(40.0,30,80.00),Triple(40.0,40,80.00)).forEach { (kg,reps,expected) ->
            assertEquals(expected,oneRepMax(kg,reps)!!,0.005)
        }
        assertNull(oneRepMax(0.0,5)); assertNull(oneRepMax(40.0,0)); assertNull(oneRepMax(-1.0,5))
        val move=moves(1).first()
        val id=journal.start("Freestyle",listOf(move))
        journal.addSet(id,move)
        listOf(40.0 to 12,50.0 to 8,55.0 to 5,60.0 to 3).forEachIndexed { i,(kg,reps) -> journal.update(journal.rows(id)[i].id,kg,reps,true) }
        journal.finish(id)
        assertEquals(63.83,journal.samples(Kind.ORM,move).single().value,0.005)
    }

    @Test fun graphsCoverExercisesRoutinesCyclesAndBodyWeight() {
        val (a,b)=moves(2)
        val push=routine("Push",a)
        val cycle=journal.saveCycle(null,"Two days",now,listOf(listOf(push),listOf(push)))
        listOf(50.0,55.0,60.0).forEach { kg -> logAndFinish(journal.startRoutine(push),kg); now++ }
        // A freestyle workout counts for the exercise but not for the routine or cycle.
        logAndFinish(journal.start("Freestyle",listOf(a,b)),100.0)
        assertEquals(listOf(50.0,55.0,60.0,100.0),journal.samples(Kind.TOP,a).map { it.value })
        assertEquals(listOf(500.0,550.0,600.0),journal.samples(Kind.ROUTINE,push).map { it.value })
        assertEquals(listOf(1050.0,600.0),journal.samples(Kind.CYCLE,cycle).map { it.value })
        assertEquals(listOf(a),journal.routineMoves())
        journal.logBodyWeight(80.0,startOf(now-200)); journal.logBodyWeight(79.5,startOf(now))
        assertEquals(1,journal.plot(GraphSpec(Kind.BODY,range=Range.M3)).samples.size)
        assertEquals(2,journal.plot(GraphSpec(Kind.BODY,range=Range.ALL)).samples.size)
        assertEquals(listOf(80.0),journal.plot(GraphSpec(Kind.BODY,range=Range.CUSTOM,from=now-201,to=now-199)).samples.map { it.value })
        val spec=GraphSpec(Kind.ORM,a,Range.Y1,join=false,fit=true)
        assertEquals(spec,GraphSpec.decode(spec.encode()))
        journal.deleteBodyWeight(journal.bodyWeights().first().id)
        assertEquals(listOf(79.5),journal.bodyWeights().map { it.value() })
        assertThrows(IllegalArgumentException::class.java) { journal.logBodyWeight(0.0) }
    }
    private fun BodyWeight.value() = kg

    @Test fun bestFitIsALineThenACurve() {
        assertNull(bestFit(listOf(1.0),listOf(2.0)))
        val line=bestFit(listOf(0.0,1.0,2.0),listOf(1.0,3.0,5.0))!!
        assertEquals(7.0,line(3.0),1e-9)
        val xs=listOf(1.7e12,1.7001e12,1.7002e12,1.7003e12,1.7004e12)
        val ys=listOf(4.0,1.0,0.0,1.0,4.0)
        val curve=bestFit(xs,ys)!!
        xs.indices.forEach { assertEquals(ys[it],curve(xs[it]),1e-6) }
    }

    @Test fun everyThemeIsReadable() {
        assertTrue(Theme.entries.size>=10)
        Theme.entries.forEach { theme ->
            val a=Color.luminance(theme.ground)+0.05f; val b=Color.luminance(theme.accent)+0.05f
            assertTrue(theme.label,maxOf(a,b)/minOf(a,b)>=4.5f)
        }
    }

    private fun shown(): Map<String,String> {
        val view=WorkoutWidget.build(app).apply(app,FrameLayout(app))
        return listOf("exercise" to R.id.widget_exercise,"detail" to R.id.widget_previous,"primary" to R.id.widget_complete,
            "position" to R.id.widget_position,"option" to R.id.widget_option1,"remove" to R.id.widget_remove,
            "logged" to R.id.widget_logged).associate { (name,id) ->
            val text=view.findViewById<TextView>(id)
            name to if(text.visibility==View.VISIBLE) text.text.toString() else ""
        }
    }

    @Test fun theLoggingWidgetStartsMovesAndRemoves() {
        val (a,b)=moves(2)
        val push=journal.saveRoutine(null,"Push",listOf(PlanItem(a,listOf(10)),PlanItem(b,listOf(8,8))))
        journal.saveCycle(null,"Daily",now,listOf(listOf(push)))
        assertEquals("Start Push",shown()["option"])
        tap("do/start/$push")
        val id=journal.active()!!.id
        assertEquals("1/2",shown()["position"])
        tap("do/next/$id")
        assertEquals("2/2",shown()["position"])
        tap("do/prev/$id")
        // Logging the only set stays on the exercise and lists what was logged.
        assertEquals("Logged sets appear here",shown()["logged"])
        tap("set/$id/${journal.rows(id).first().id}/log")
        assertEquals("1/2",shown()["position"])
        assertEquals("✓ 1:  0 kg × 10",shown()["logged"])
        assertEquals("Next exercise ›",shown()["primary"])
        tap("do/next/$id")
        assertEquals("2/2",shown()["position"])
        assertEquals("Set 1 of 2",shown()["detail"])
        tap("do/remove/$id/$b")
        assertEquals("Confirm",shown()["remove"])
        assertEquals(3,journal.rows(id).size)
        tap("do/remove/$id/$b")
        assertEquals(1,journal.rows(id).size)
        tap("do/finish/$id")
        assertNotNull(journal.active())
        tap("do/finish/$id")
        assertNull(journal.active())
        assertEquals(DayState.REDUCED,state(now))
        assertEquals("Done for today",shown()["exercise"])
    }

    private fun createVersion1(db: SQLiteDatabase) {
        listOf("CREATE TABLE movement(id INTEGER PRIMARY KEY,name TEXT NOT NULL UNIQUE COLLATE NOCASE,muscle TEXT,gear TEXT)",
            "CREATE TABLE routine(id INTEGER PRIMARY KEY,name TEXT NOT NULL)",
            "CREATE TABLE plan(routine INTEGER REFERENCES routine ON DELETE CASCADE,move INTEGER REFERENCES movement,position INTEGER,PRIMARY KEY(routine,move))",
            "CREATE TABLE session(id INTEGER PRIMARY KEY,name TEXT,started INTEGER,finished INTEGER)",
            "CREATE UNIQUE INDEX one_live ON session((1)) WHERE finished IS NULL",
            "CREATE TABLE sets(id INTEGER PRIMARY KEY AUTOINCREMENT,session INTEGER REFERENCES session ON DELETE CASCADE,move INTEGER REFERENCES movement,number INTEGER,kg REAL,reps INTEGER,done INTEGER DEFAULT 0,prevKg REAL,prevReps INTEGER,UNIQUE(session,move,number))",
            "INSERT INTO movement VALUES(1,'Squat','quadriceps','barbell')",
            "INSERT INTO routine VALUES(1,'Legs')",
            "INSERT INTO plan VALUES(1,1,0)",
            "INSERT INTO session VALUES(1,'Legs',1,2)",
            "INSERT INTO sets(session,move,number,kg,reps,done) VALUES(1,1,1,100,5,1)").forEach(db::execSQL)
    }
    /** Replaces the journal with a database written by an earlier version. */
    private fun upgradeFrom(version: Int, extra: List<String> = emptyList()): Journal {
        reset()
        val path=app.getDatabasePath("journal.db").apply { parentFile!!.mkdirs(); delete() }
        SQLiteDatabase.openOrCreateDatabase(path,null).use { db -> createVersion1(db); extra.forEach(db::execSQL); db.version=version }
        return journal.also { it.today = { now } }
    }

    @Test fun upgradingTheFirstDatabaseKeepsItsData() {
        val upgraded=upgradeFrom(1)
        assertEquals(listOf("Legs"),upgraded.routines().map { it.name })
        assertEquals(listOf(10,10,10),upgraded.plan(1).single().reps)
        assertEquals(listOf(500.0),upgraded.samples(Kind.VOLUME,1).map { it.value })
        assertEquals(1,upgraded.samples(Kind.ROUTINE,1).size)
        upgraded.saveCycle(null,"Week",now,listOf(listOf(1L),listOf()))
        val id=upgraded.startRoutine(1)
        assertEquals(listOf(100.0,100.0,100.0),upgraded.rows(id).map { it.kg })
    }

    @Test fun upgradingCyclesKeepsTheDayThatWasNext() {
        val upgraded=upgradeFrom(2,listOf(
            "ALTER TABLE plan ADD COLUMN reps TEXT NOT NULL DEFAULT '10,10,10'",
            "ALTER TABLE session ADD COLUMN cycle INTEGER","ALTER TABLE session ADD COLUMN cycleDay INTEGER",
            "CREATE TABLE cycle(id INTEGER PRIMARY KEY,name TEXT NOT NULL,position INTEGER NOT NULL DEFAULT 0,active INTEGER NOT NULL DEFAULT 0)",
            "CREATE TABLE cycle_day(cycle INTEGER REFERENCES cycle ON DELETE CASCADE,day INTEGER,routine INTEGER REFERENCES routine ON DELETE SET NULL,PRIMARY KEY(cycle,day))",
            "CREATE TABLE body(id INTEGER PRIMARY KEY,at INTEGER NOT NULL,kg REAL NOT NULL)",
            "INSERT INTO cycle VALUES(1,'Split',2,1)",
            "INSERT INTO cycle_day VALUES(1,0,NULL)","INSERT INTO cycle_day VALUES(1,1,NULL)","INSERT INTO cycle_day VALUES(1,2,1)",
            "INSERT INTO session(id,name,started) VALUES(2,'Legs',3)"))
        val cycle=upgraded.activeCycle()!!
        assertEquals(listOf(listOf(),listOf(),listOf(1L)),cycle.days)
        assertEquals(2,cycle.dayIndex(now))
        assertEquals(DayState.PENDING,upgraded.todayRecord().state)
        assertEquals(1L,upgraded.active()!!.routine)
    }

    @Test fun punctualityShowsOnlyTheCurrentPassOfTheCycle() {
        assertTrue(journal.cyclePass().isEmpty())
        val a=routine("A",moves(1)[0])
        journal.saveCycle(null,"Split",now,listOf(listOf(a),emptyList(),listOf(a)))
        complete(a)
        assertEquals(listOf(now,now+1,now+2),journal.cyclePass().map { it.date })
        assertEquals(listOf(DayState.DONE,DayState.NONE,DayState.NONE),journal.cyclePass().map { it.state })
        // Days still to come carry what is planned.
        assertEquals(listOf(listOf(a),emptyList(),listOf(a)),journal.cyclePass().map { it.routines })
        now+=3
        assertEquals(listOf(now,now+1,now+2),journal.cyclePass().map { it.date })
        assertEquals(DayState.PENDING,journal.cyclePass().first().state)
    }

    @Test fun aGraphWidgetHoldsAStackAndTurnsThroughIt() {
        val first=GraphSpec(Kind.BODY)
        val second=GraphSpec(Kind.BODY,range=Range.ALL,fit=true)
        // A widget saved by the earlier version holds a single graph.
        app.getSharedPreferences("graph_widgets",0).edit().putString("7",first.encode()).apply()
        assertEquals(listOf(first),GraphWidget.load(app,7))
        GraphWidget.add(app,7,second)
        GraphWidget.add(app,7,second)
        assertEquals(listOf(first,second),GraphWidget.load(app,7))
        assertEquals(1,GraphWidget.page(app,7))
        fun turn(step: Int) = GraphWidget().onReceive(app,Intent(GraphWidget.TURN).setData(Uri.parse("liftlog://graph/7/$step")))
        turn(1)
        assertEquals(0,GraphWidget.page(app,7))
        turn(-1)
        assertEquals(1,GraphWidget.page(app,7))
        val view=GraphWidget.build(app,7).apply(app,FrameLayout(app))
        assertEquals("2/2",view.findViewById<TextView>(R.id.widget_position).text.toString())
    }

    @Test fun theWeightWidgetAdjustsLogsOnceAndUndoes() {
        now=java.time.LocalDate.now().toEpochDay()
        journal.logBodyWeight(80.0,System.currentTimeMillis()-86_400_000L*3)
        fun press(path: String) = WeightWidget().onReceive(app,Intent(WeightWidget.ACTION).setData(Uri.parse("liftlog://weight/$path")))
        press("step/-10"); press("step/1"); press("step/1")
        assertEquals(79.2,WeightWidget.value(app,journal),0.000001)
        assertEquals(1,journal.bodyWeights().size)
        press("log"); press("log")
        assertEquals(listOf(80.0,79.2),journal.bodyWeights().map { it.kg })
        val view=WeightWidget.build(app).apply(app,FrameLayout(app))
        assertEquals("79.2 kg",view.findViewById<TextView>(R.id.widget_weight).text.toString())
        assertEquals(View.VISIBLE,view.findViewById<View>(R.id.widget_undo).visibility)
        press("undo/"+journal.bodyWeights().last().id)
        assertEquals(listOf(80.0),journal.bodyWeights().map { it.kg })
        // A reading entered in the app replaces an unlogged adjustment.
        press("step/10")
        journal.logBodyWeight(78.0)
        assertEquals(78.0,WeightWidget.value(app,journal),0.000001)
        // In pounds the step is a tenth of a pound.
        journal.unit=UnitMode.LB
        press("step/1")
        assertEquals(172.1,WeightWidget.value(app,journal)*UnitMode.LB.factor,0.000001)
    }

    @Test fun tickingAGraphOptionRefreshesTheScreenInPlace() {
        journal.logBodyWeight(80.0)
        val open=Intent(app,MainActivity::class.java).setAction(MainActivity.OPEN_GRAPH)
            .putExtra(MainActivity.SPEC,GraphSpec(Kind.BODY).encode())
        val activity=org.robolectric.Robolectric.buildActivity(MainActivity::class.java,open).setup().get()
        fun all(view: View): List<View> = listOf(view) +
            if(view is android.view.ViewGroup) (0 until view.childCount).flatMap { all(view.getChildAt(it)) } else emptyList()
        fun content() = all(activity.findViewById(android.R.id.content))
        fun scroll() = content().filterIsInstance<android.widget.ScrollView>().single()
        fun box() = content().filterIsInstance<android.widget.CheckBox>().first { it.text=="Best fit curve" }
        val before=scroll()
        box().performClick()
        assertTrue(box().isChecked)
        // The same window stays up, so nothing flashes or scrolls back to the top.
        assertSame(before,scroll())
        box().performClick()
        assertFalse(box().isChecked)
        assertSame(before,scroll())
    }

    @Test fun loggedSetsStayReadableWhenThereAreMany() {
        val sets=(1..7).map { SetRow(it.toLong(),1,"Squat",it,60.0,8,true,null,null) }
        fun list(count: Int, lines: Int) = WorkoutWidget.loggedList(sets.take(count),UnitMode.KG,lines).split("\n")
        assertEquals(3,list(3,3).size)
        assertEquals(2,list(4,3).size)
        val crowded=list(7,3)
        // The last two lines hold sets 5 to 7.
        assertEquals("+4 earlier",crowded.first())
        assertTrue(crowded.last().startsWith("✓ 7:"))
    }

    @Test fun eachUnitKeepsItsOwnWeightStep() {
        assertEquals(2.5,journal.weightStep(UnitMode.KG),0.0)
        assertEquals(5.0,journal.weightStep(UnitMode.LB),0.0)
        journal.setWeightStep(UnitMode.KG,1.25)
        journal.setWeightStep(UnitMode.LB,2.5)
        val id=journal.start("Freestyle",moves(1))
        val set=journal.rows(id).first().id
        journal.widgetAction(id,set,"heavier")
        assertEquals(1.25,journal.row(set)!!.kg,0.000001)
        journal.unit=UnitMode.LB
        journal.widgetAction(id,set,"heavier")
        assertEquals(1.25+2.5/UnitMode.LB.factor,journal.row(set)!!.kg,0.000001)
    }

    @Test fun changingTheUnitRefreshesSettingsInPlace() {
        val activity=org.robolectric.Robolectric.buildActivity(MainActivity::class.java).setup().get()
        fun all(view: View): List<View> = listOf(view) +
            if(view is android.view.ViewGroup) (0 until view.childCount).flatMap { all(view.getChildAt(it)) } else emptyList()
        fun content() = all(activity.findViewById(android.R.id.content))
        fun press(title: String) = content().filterIsInstance<android.widget.Button>().first { it.text.toString()==title }.performClick()
        press("Settings")
        val before=content().filterIsInstance<android.widget.ScrollView>().single()
        press("lb")
        assertEquals(UnitMode.LB,journal.unit)
        assertSame(before,content().filterIsInstance<android.widget.ScrollView>().single())
    }

    private fun viewTree(view: View): List<View> = listOf(view) + if(view is android.view.ViewGroup)
        (0 until view.childCount).flatMap { viewTree(view.getChildAt(it)) } else emptyList()

    private fun screenViews(activity: MainActivity) = viewTree(activity.findViewById(android.R.id.content))

    @Test fun routineDraftsSurviveRestartAndSaveFromTrain() {
        val move = moves(1).single()
        val existing = routine("Existing",move)
        val changed = journal.cacheRoutineDraft(null,existing,"Renamed",listOf(PlanItem(move,listOf(7),true)))
        val added = journal.cacheRoutineDraft(null,null,"New",listOf(PlanItem(move,listOf(5,3),true)))
        journal.cacheRoutineDraft(null,null,"Incomplete",emptyList())
        reset()
        clock()
        assertEquals(listOf("Existing"),journal.routines().map { it.name })
        assertEquals(listOf("Incomplete","New","Renamed"),journal.routineDrafts().map { it.name })
        assertEquals(PlanItem(move,listOf(5,3),true),journal.routineDraft(added)!!.items.single())
        journal.discardRoutineDraft(changed)
        assertEquals("Existing",journal.routines().single().name)

        val activity = org.robolectric.Robolectric.buildActivity(MainActivity::class.java).setup().get()
        assertEquals(2,screenViews(activity).filterIsInstance<TextView>().count { it.text=="not saved yet" })
        fun draftCard() = screenViews(activity).first { it.contentDescription=="Continue New, not saved yet" }
        fun actions() = viewTree(draftCard()).filterIsInstance<android.widget.Button>()
        assertEquals(listOf("Discard","Save"),actions().map { it.text.toString() })
        assertTrue(draftCard().performClick())
        assertEquals("Routine",activity.screen)
        assertEquals(added,activity.routineDraftId)
        assertEquals(listOf(5,3),activity.draft.single().reps)
        activity.go("Train")
        actions().single { it.text=="Save" }.performClick()
        assertEquals(listOf("New","Existing"),journal.routines().map { it.name })
        assertEquals(listOf("Incomplete"),journal.routineDrafts().map { it.name })
    }

    @Test fun mixedUnitsAndBodyWeightAreSharedByAppAndWidgetAndKeepHistoricalTotals() {
        val move = journal.library().first { it.name=="Pushups" }.id
        val routine = journal.saveRoutine(null,"Weighted pushups",listOf(PlanItem(move,listOf(5,8),true)))
        journal.logBodyWeight(80.0,startOf(now))
        val session = journal.startRoutine(routine)
        val sets = journal.rows(session)
        val activity = org.robolectric.Robolectric.buildActivity(MainActivity::class.java).setup().get()
        screenViews(activity).filterIsInstance<android.widget.Button>().first { it.text=="KG" }.performClick()
        assertEquals(UnitMode.LB,journal.exerciseUnit(move))
        val weight = screenViews(activity).filterIsInstance<android.widget.EditText>().first { it.contentDescription=="weight for set 1" }
        assertTrue(weight.requestFocus())
        weight.setText("22")
        val extra = 22/UnitMode.LB.factor
        val first = sets.first().id
        val second = sets.last().id
        tap("set/$session/$first/log")
        assertEquals(80.0+extra,journal.row(first)!!.kg,0.000001)
        assertEquals(extra,journal.row(second)!!.inputKg,0.000001)
        journal.logBodyWeight(82.0,startOf(now+1))
        tap("set/$session/$second/kg")
        tap("set/$session/$second/heavier")
        tap("set/$session/$second/log")
        assertEquals(82.0+extra+2.5,journal.row(second)!!.kg,0.000001)
        journal.finish(session)
        journal.logBodyWeight(90.0,startOf(now+2))
        val volume = (80.0+extra)*5+(82.0+extra+2.5)*8
        assertEquals(volume,journal.samples(Kind.VOLUME,move).single().value,0.000001)
        assertEquals(volume,journal.totals().getValue(session).volume,0.000001)
        journal.unit = UnitMode.LB
        val next = journal.startRoutine(routine)
        assertEquals(UnitMode.KG,journal.exerciseUnit(move))
        assertEquals(extra,journal.rows(next).first().inputKg,0.000001)
    }

    @Test fun removingHistoryUpdatesRecallVolumeAndAttendanceAndProtectsTheLiveWorkout() {
        val (first,second) = moves(2)
        val routine = routine("Two exercises",first,second)
        val cycle = journal.saveCycle(null,"Cycle",now,listOf(listOf(routine)))
        val completed = journal.startRoutine(routine)
        logAndFinish(completed)
        assertEquals(DayState.DONE,journal.todayRecord().state)
        val live = journal.startRoutine(routine)
        journal.deleteWorkout(live)
        journal.deleteLoggedExercise(live,first)
        assertEquals(2,journal.rows(live).size)

        journal.deleteLoggedExercise(completed,first)
        assertEquals(DayState.REDUCED,journal.todayRecord().state)
        assertTrue(journal.samples(Kind.VOLUME,first).isEmpty())
        assertEquals(500.0,journal.samples(Kind.CYCLE,cycle).single().value,0.0)
        journal.deleteLoggedExercise(completed,second)
        assertTrue(journal.history().isEmpty())
        assertTrue(journal.samples(Kind.CYCLE,cycle).isEmpty())
        assertEquals(DayState.PENDING,journal.todayRecord().state)
        journal.discard(live)
        val newWorkout = journal.startRoutine(routine)
        assertTrue(newWorkout>live)
        assertEquals(0.0,journal.rows(newWorkout).first().inputKg,0.0)
    }

    @Test fun sharedCycleAttachmentPreservesThePlanAndLeavesTheActiveCycleSelected() {
        val id = journal.custom("My ring exercise")
        val a = journal.saveRoutine(null,"Rings",listOf(PlanItem(id,listOf(8,5),true)))
        val b = routine("Other",moves(1).single())
        val cycle = journal.saveCycle(null,"My split",now,listOf(listOf(a,b),emptyList(),listOf(a)))
        val content = journal.sharedPlan(listOf(a,b),journal.activeCycle())
        val file = PlanFileProvider.publish(app,"My split",content.encode().toByteArray())
        val loaded = app.contentResolver.openInputStream(file)!!.bufferedReader().use { SharedPlan.decode(it.readText()) }
        assertEquals(content,loaded)
        assertThrows(Exception::class.java) { SharedPlan.decode(content.encode().replace("[0,1]","[0,9]")) }
        val activity = org.robolectric.Robolectric.buildActivity(MainActivity::class.java).setup().get()
        activity.sharePlan(content)
        val chooser = org.robolectric.Shadows.shadowOf(activity).nextStartedActivity
        assertEquals(Intent.ACTION_CHOOSER,chooser.action)
        val send = chooser.getParcelableExtra(Intent.EXTRA_INTENT,Intent::class.java)!!
        assertEquals(Intent.ACTION_SEND,send.action)
        assertEquals(PlanFileProvider.MIME_TYPE,send.type)
        assertTrue((send.flags and Intent.FLAG_GRANT_READ_URI_PERMISSION)!=0)
        assertEquals("content",send.clipData!!.getItemAt(0).uri.scheme)
        activity.planPreview = loaded
        activity.go("Import")
        assertTrue(screenViews(activity).filterIsInstance<TextView>().any { it.text=="Day 2  Rest" })
        val add = screenViews(activity).filterIsInstance<android.widget.Button>().first { it.text=="Add cycle and routines" }
        fun warningViews(): List<View> {
            val dialog = org.robolectric.shadows.ShadowDialog.getLatestDialog()
            assertTrue(dialog.isShowing)
            return viewTree(dialog.findViewById(android.R.id.content))
        }
        add.performClick()
        val text = warningViews().filterIsInstance<TextView>()
        assertTrue(text.any { it.text=="Routines already saved" && it.currentTextColor==Palette.ink })
        assertTrue(text.any { it.text=="Rings" } && text.any { it.text=="Other" })
        text.filterIsInstance<android.widget.Button>().first { it.text=="Cancel" }.performClick()
        assertEquals(2,journal.routines().size)
        assertEquals(1,journal.cycles().size)
        assertEquals("Import",activity.screen)

        add.performClick()
        val confirm = warningViews().filterIsInstance<android.widget.Button>().first { it.text=="Add anyway" }
        assertEquals(Palette.ground,confirm.currentTextColor)
        confirm.performClick()
        val importedCycle = journal.cycles().first { it.id!=cycle }
        val imported = importedCycle.days.first()
        assertEquals(cycle,journal.activeCycle()!!.id)
        assertEquals(listOf(imported,listOf(),listOf(imported.first())),importedCycle.days)
        assertEquals(journal.plan(a),journal.plan(imported.first()))
        val added = journal.importSharedPlan(content.copy(cycle=null),cycleDay=cycle to 1)
        assertEquals(added,journal.activeCycle()!!.days[1])
    }

    @Test fun sharedRoutineMatchesRequireTheSameNameExerciseOrderRepsAndBodyWeightSetting() {
        val (first,second) = moves(2)
        val id = journal.saveRoutine(null,"My plan",listOf(PlanItem(first,listOf(8,5),true),PlanItem(second,listOf(10))))
        val routine = journal.sharedPlan(listOf(id)).routines.single()
        fun duplicates(candidate: SharedRoutine) = journal.duplicateRoutineNames(SharedPlan(listOf(candidate)))
        val (a,b) = routine.exercises

        assertEquals(listOf("My plan"),duplicates(routine))
        assertTrue(duplicates(routine.copy(name="Different plan")).isEmpty())
        assertTrue(duplicates(routine.copy(exercises=listOf(b,a))).isEmpty())
        assertTrue(duplicates(routine.copy(exercises=listOf(a.copy(reps=listOf(8,6)),b))).isEmpty())
        assertTrue(duplicates(routine.copy(exercises=listOf(a.copy(reps=listOf(8)),b))).isEmpty())
        assertTrue(duplicates(routine.copy(exercises=listOf(a.copy(includeBody=false),b))).isEmpty())
        assertEquals(listOf(id),journal.routines().map { it.id })
    }

    @Test fun migratingVersionThreePreservesHistoryCyclesLiveSetsAndSettings() {
        val v3 = journal
        v3.unit = UnitMode.LB
        val path = app.getDatabasePath("journal.db").apply { parentFile!!.mkdirs() }
        SQLiteDatabase.openOrCreateDatabase(path,null).use { db ->
            createVersion1(db)
            v3.onUpgrade(db,1,3)
            db.execSQL("INSERT INTO cycle(id,name,active,length,start) VALUES(7,'Split',1,1,$now)")
            db.execSQL("INSERT INTO cycle_item(cycle,day,slot,routine) VALUES(7,0,0,1)")
            db.execSQL("INSERT INTO plan_day(date,cycle,round,routines) VALUES($now,7,$now,'1')")
            db.execSQL("INSERT INTO body(id,at,kg) VALUES(1,10,78)")
            db.execSQL("INSERT INTO session(id,name,started,routine,planned,day) VALUES(2,'Legs',3,1,'1',$now)")
            db.execSQL("INSERT INTO sets(session,move,number,kg,reps,done) VALUES(2,1,1,110,5,1)")
            db.version = 3
        }
        assertEquals(UnitMode.LB,v3.exerciseUnit(1))
        assertEquals(7L,v3.activeCycle()!!.id)
        assertEquals(78.0,v3.latestBodyWeight()!!,0.0)
        assertEquals(100.0,v3.rows(v3.history().single().id).single().kg,0.0)
        val live = v3.rows(v3.active()!!.id).single()
        assertTrue(live.done)
        assertFalse(live.includeBody)
        assertEquals(110.0,live.kg,0.0)
        assertTrue(v3.routineDrafts().isEmpty())
    }

    @Test fun deletingSavedRoutineRemovesItFromCyclesAndDraftsAndKeepsWorkouts() {
        val move = moves(1).single()
        val kept = routine("Keep",move)
        val removed = routine("Delete me",move)
        val scheduled = now
        val activeCycle = journal.saveCycle(null,"Active",now,listOf(listOf(kept,removed),listOf(removed)))
        val otherCycle = journal.saveCycle(null,"Other",now,listOf(listOf(removed,kept)))
        val workout = journal.startRoutine(removed)
        logAndFinish(workout)
        now++
        val running = journal.startRoutine(removed)
        val draft = journal.cacheRoutineDraft(null,removed,"Unsaved edit",journal.plan(removed))

        val activity = org.robolectric.Robolectric.buildActivity(MainActivity::class.java).setup().get()
        activity.go("Train")
        screenViews(activity).first { it.contentDescription?.toString()?.startsWith("Edit Delete me")==true }.performClick()
        val delete = activity.body.getChildAt(activity.body.childCount-1) as android.widget.Button
        assertEquals("Delete routine",delete.text.toString())
        fun confirmDelete(button: Int) {
            delete.performClick()
            org.robolectric.shadows.ShadowAlertDialog.getLatestAlertDialog().getButton(button).performClick()
            org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle()
        }
        confirmDelete(android.app.AlertDialog.BUTTON_NEGATIVE)
        assertTrue(journal.routines().any { it.id==removed })
        confirmDelete(android.app.AlertDialog.BUTTON_POSITIVE)

        assertEquals(listOf(kept),journal.routines().map { it.id })
        assertTrue(journal.plan(removed).isEmpty())
        assertNull(journal.routineDraft(draft))
        assertEquals(activeCycle,journal.activeCycle()!!.id)
        assertEquals(listOf(listOf(kept),emptyList<Long>()),journal.activeCycle()!!.days)
        assertEquals(listOf(listOf(kept)),journal.cycles().first { it.id==otherCycle }.days)
        assertEquals(DayState.REST,state(now))
        assertEquals(listOf(kept,removed),journal.days(scheduled,scheduled).single().routines)
        assertEquals(listOf(removed),journal.days(scheduled,scheduled).single().done)
        assertEquals(workout,journal.history().single().id)
        assertEquals(running,journal.active()!!.id)
        assertEquals(500.0,journal.samples(Kind.ROUTINE,removed).single().value,0.0)
        val replacement = routine("Replacement",move)
        assertTrue(replacement>removed)
        assertTrue(journal.samples(Kind.ROUTINE,replacement).isEmpty())
    }

    @Test fun tappingARoutineOpensItsEditorAndDiscardWaitsForAChange() {
        routine("Sample",moves(1).single())
        val activity = org.robolectric.Robolectric.buildActivity(MainActivity::class.java).setup().get()
        fun buttons() = screenViews(activity).filterIsInstance<android.widget.Button>()
        fun edit() = screenViews(activity).first { it.contentDescription=="Edit Sample" }.performClick()
        fun discard() = buttons().single { it.text=="Discard" }

        assertTrue(buttons().none { it.text=="Edit" || it.text=="Delete" || it.text=="Delete routine" })
        assertTrue(edit())
        assertEquals("Routine",activity.screen)
        assertFalse(discard().isEnabled)
        assertEquals(Palette.muted,discard().currentTextColor)
        screenViews(activity).filterIsInstance<android.widget.EditText>().first { it.hint=="Routine name" }.setText("Sample")
        assertFalse(discard().isEnabled)
        val bodyWeight = screenViews(activity).filterIsInstance<android.widget.CheckBox>().single()
        assertEquals("include Body weight",bodyWeight.text.toString())
        bodyWeight.performClick()
        assertTrue(discard().isEnabled)
        assertEquals(Palette.accent,discard().currentTextColor)
        assertTrue(journal.routineDrafts().single().items.single().includeBody)

        activity.go("Train")
        assertTrue(edit())
        assertTrue(discard().isEnabled)
        discard().performClick()
        org.robolectric.shadows.ShadowAlertDialog.getLatestAlertDialog().getButton(android.app.AlertDialog.BUTTON_POSITIVE).performClick()
        org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle()
        assertTrue(journal.routineDrafts().isEmpty())
        assertTrue(edit())
        assertFalse(discard().isEnabled)
    }

    @Test fun upgradingVersionFourKeepsRoutineIdsFromBeingReusedAfterDeletion() {
        val v4 = journal
        val path = app.getDatabasePath("journal.db").apply { parentFile!!.mkdirs() }
        SQLiteDatabase.openOrCreateDatabase(path,null).use { db ->
            createVersion1(db)
            v4.onUpgrade(db,1,4)
            db.execSQL("INSERT INTO routine(id,name) VALUES(12,'Existing routine')")
            db.version = 4
        }
        assertEquals(listOf(12L,1L),v4.routines().map { it.id })
        v4.deleteRoutine(12)
        val replacement = routine("New routine",1)
        assertEquals(13L,replacement)
        assertEquals(1L,v4.history().single().routine)
    }
}
