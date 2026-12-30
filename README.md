# LiftLog

LiftLog is an offline workout journal for Android 8.0 and later. Build routines, organize them into repeating training cycles, and track sets, volume, and body weight from the app or its home-screen widgets. LiftLog uses native Android views and SQLite and requires no account or internet permission.

https://github.com/user-attachments/assets/70650a26-1457-4436-afa4-76db10eb204c





[Downloads and release history](https://github.com/Raaandam/LiftLog/releases)

## What's new in 1.2.4

| Feature | What you can do |
|---|---|
| Routine drafts | Resume an unfinished routine or edit after closing the app. Tap the **not saved yet** card to pick up where you left off, or use **Save** or **Discard** on the card. |
| Routine editing | Tap a saved routine card to edit it. **Discard** becomes available after a change. **Delete routine** is at the bottom of the editor and removes the routine from cycles while keeping logged workouts. |
| Sharing and import | Share one routine, several routines, or a full cycle through Android's share sheet. Recipients get a preview and a themed warning before importing identical copies of saved routines. |
| Body-weight exercises | Check **include Body weight** in a routine. When you tick a set, LiftLog adds your latest body-weight reading to the additional weight you entered. |
| Units per exercise | Tap **kg** or **lb** while logging in the app or widget. LiftLog converts the weight and remembers the input unit for that exercise. |
| History deletion | Delete an exercise's sets or an entire workout. The change is reflected in progress graphs and widgets. |

## Getting started

1. Go to **Train → Routines → + New**. Name the routine, add exercises, and set the target reps for each set.
2. Go to **Train → Cycles → + New** to arrange routines and rest days. Choose the date that falls on day 1.
3. Tap **Start** on a routine, enter your weights and reps, and tick each completed set. Tap **Finish workout** to save it.
4. Open **Progress** to see your graphs and how your training followed the cycle. Add home-screen widgets from **Settings**.

The **Library** contains more than 700 exercises. Search by exercise name, muscle, or equipment, filter by muscle, or add your own with **+ Custom exercise**. The same picker appears in routines and live workouts.

## Routines and cycles

A routine is an ordered list of exercises with targets for each set. New exercises start with three sets of ten reps by default. Change the defaults in **Settings** or set individual rep targets in the routine editor. Use **↑** to move an exercise up and **✕** to remove it.

Drafts survive closing and reopening the app. Edits to a saved routine stay in its draft until you save them. To remove a saved routine, open its editor and choose **Delete routine**. This also removes its unsaved edits and clears its slots from cycle schedules.

A cycle repeats over any number of calendar days. A day can hold multiple routines, such as Pull and Core. A day with no routines is a rest day. The cycle advances at midnight. Use **Use** to make a different cycle active. **In active cycle** marks its routines on **Train**. Schedule edits apply from today, and past days keep the plan recorded for them.

On rest days, **Train** and the logging widget can offer missed routines from the previous 14 days. Start a make-up from that list to count it toward the original day.

### Share or import a plan

1. Tap **Share** on a routine or cycle card. Use **Share multiple routines** to select more than one routine. A cycle attachment includes its day-by-day schedule and every routine it uses.
2. On the receiving phone, open the `.liftlog.json` attachment in LiftLog. You can also save the attachment and open it through **Train → Import shared plan**. The preview shows the exercises, rep targets, and any cycle schedule before anything is added.
3. Add the routines to your library or to a cycle. An imported cycle includes its routines and lets you choose the date of day 1. If you already have an active cycle, it stays active until you switch.

LiftLog checks incoming routines against saved routines by name, exercise order, sets, reps, and body-weight settings. The warning names the matching routines. **Cancel** returns to the preview. **Add anyway** imports copies.

LiftLog creates and reads attachments on the device. The sharing app delivers the file to the recipient. Shared plans include the training setup, and your workout history and body-weight readings stay in your journal.

## Logging workouts

Start a workout from a cycle, a saved routine, or **Start empty workout**. A routine supplies the sets and target reps. An exercise added from scratch uses the last logged sets and reps, or your defaults on the first use. LiftLog recalls the last logged weights in both cases.

- Tap **−** or **+** to adjust a value, or type it in the app. The weight step for each unit is configurable in **Settings**. A new weight carries down to unticked sets that previously had the same weight.
- Tap the weight unit above an exercise in the app or next to its weight in the workout widget to switch between **kg** and **lb**. History and graph weights use the unit selected in **Settings**.
- For a routine exercise with **include Body weight** checked, enter any additional load. Use zero for an unweighted set. LiftLog captures the latest body-weight reading when you tick the set. With an empty body-weight log, the set uses the entered weight.
- Tick a set to lock it. Long press a ticked set in the app to edit it again. Use **Sets** to add or remove sets during the workout.
- **Finish workout** saves the ticked sets. **Discard workout** clears the current session.

## Progress and history

**Progress** shows punctuality for the current pass through the active cycle. Tap a day to see what was planned and completed.

| Circle | Meaning |
|---|---|
| Filled green | All planned routines completed |
| Bottom half yellow | A planned exercise was skipped, or a rest day was used for a make-up |
| Yellow, filled clockwise | Some routines completed, with the filled share showing how many |
| Empty red | Missed |
| Red with a U-turn | Missed and later made up |
| Filled grey | Rest day |
| Outline in the theme colour | Today, still to do |
| Faint | Future day |

Progress graphs cover body weight, cycle and routine volume, exercise volume, max weight, and estimated one-rep max. Exercises logged exclusively at zero weight also offer a reps graph. Volume adds up weight multiplied by reps for every included set. The estimated one-rep max is the highest estimate from any individual set. The rep percentages are in [Metrics.kt](app/src/main/java/com/liftlog/app/Metrics.kt).

Choose a range from three months, six months, one year, all time, or custom dates. You can join the points, show a best-fit curve, and touch or drag to read individual values. Body-weight entries can be dated today or earlier. Long press a reading in the entries list to delete it.

Open a workout in **History** to see its sets or repeat it. Use **Delete exercise** to remove that exercise's sets from the workout, or **Delete workout** to remove the entire session. Deleting the last exercise also removes the workout after confirmation. The affected graphs and widgets refresh after a deletion.

## Home-screen widgets

Add widgets from **Settings** or the Android home-screen widget picker. All four can be resized and follow your LiftLog colour theme.

| Widget | What it does |
|---|---|
| **Log workout** | Start a scheduled workout or make-up, move between exercises, switch weight units, log or undo sets, and finish a workout. **+ Add** opens the app's exercise picker. Remove and Finish require a second tap. |
| **Punctuality** | See the current pass through the training cycle. |
| **Graph** | Use the arrow buttons to move through a stack. Each graph has its own date range and display options. Tap **Edit** to change the stack, or use **Add this graph to a widget** from an in-app graph. |
| **Body weight** | Adjust from the latest reading in steps of 1 or 0.1, log it, or undo the last widget entry. Tap the value to type it in the app. |

## Local data and updates

Workouts, routines, cycles, drafts, and body weights live in a private SQLite database. LiftLog migrates older databases automatically during an in-place update. The update APK must use the same application ID and signing key as the installed build.

**Uninstalling LiftLog or clearing its storage deletes its local journal.** An older app version may be unable to open a database after an upgrade.

## Build and test

- Android SDK 35 and a JDK from 17 through 27
- The included Gradle 9.9.3 wrapper, with Android Gradle Plugin 9.5.3 and Kotlin 2.4.21 pinned in the project

Open the project folder in Android Studio, sync Gradle, and run the `app` module. From a terminal, set `JAVA_HOME` and provide your SDK path through `ANDROID_HOME` or `local.properties`.

```powershell
# Windows
.\gradlew.bat assembleDebug testDebugUnitTest
```

```sh
# macOS or Linux
sh gradlew assembleDebug testDebugUnitTest
```

The debug APK is written to `app/build/outputs/apk/debug/app-debug.apk`. On a connected device, install it with `adb install -r app/build/outputs/apk/debug/app-debug.apk`. The Robolectric tests run on your computer.

`lintDebug` reports the existing `UnspecifiedRegisterReceiverFlag` error for the pre-Android 13 receiver registration in [MainActivity.kt](app/src/main/java/com/liftlog/app/MainActivity.kt).

### Sample data

A fresh install includes the exercise library. For a month of sample workouts, cycle activity, and body-weight readings, use the PowerShell fixture loader with a debug build.

```powershell
.\testdata\load.ps1 -Install
.\testdata\load.ps1 -Today rest
```

**The loader replaces the target app's journal.** Use it on a test installation. See the [sample data guide](testdata/README.md) for fixture contents and device options.

## Project layout

| Source | Responsibility |
|---|---|
| [Journal.kt](app/src/main/java/com/liftlog/app/Journal.kt) | SQLite migrations, routines, drafts, calendar snapshots, workouts, and graph queries |
| [MainActivity.kt](app/src/main/java/com/liftlog/app/MainActivity.kt) | Navigation, screen state, and incoming share intents |
| [PlanScreens.kt](app/src/main/java/com/liftlog/app/PlanScreens.kt) and [WorkoutScreen.kt](app/src/main/java/com/liftlog/app/WorkoutScreen.kt) | Routine and cycle editing, and live logging |
| [SharedPlan.kt](app/src/main/java/com/liftlog/app/SharedPlan.kt), [ShareScreens.kt](app/src/main/java/com/liftlog/app/ShareScreens.kt), and [PlanFileProvider.kt](app/src/main/java/com/liftlog/app/PlanFileProvider.kt) | Share format, import preview, duplicate warnings, and attachment access |
| [ProgressScreens.kt](app/src/main/java/com/liftlog/app/ProgressScreens.kt) and [RecordScreens.kt](app/src/main/java/com/liftlog/app/RecordScreens.kt) | Progress, body weight, history, and settings |
| [widget](app/src/main/java/com/liftlog/app/widget) | The four home-screen widgets |
| [app/src/test](app/src/test) | Behaviour tests and sample data generation |

## Credits

The exercise catalog comes from [free-exercise-db](https://github.com/yuhonas/free-exercise-db). The source revision and public-domain license are in [the exercise assets](app/src/main/assets).

## License

LiftLog is released under the [MIT License](LICENSE).
