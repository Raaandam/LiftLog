package com.liftlog.app

import android.util.JsonReader
import android.util.JsonToken
import org.json.JSONArray
import org.json.JSONObject

internal data class SharedExercise(val name: String, val muscle: String, val gear: String,
                                   val reps: List<Int>, val includeBody: Boolean)
internal data class SharedRoutine(val name: String, val exercises: List<SharedExercise>)
internal data class SharedCycle(val name: String, val start: Long, val days: List<List<Int>>)

/** A cycle's days refer to indexes in this file, independent of the recipient's database IDs. */
internal data class SharedPlan(val routines: List<SharedRoutine>, val cycle: SharedCycle? = null) {
    fun encode(): String = JSONObject().apply {
        put("format","liftlog-plan")
        put("version",1)
        put("routines",JSONArray(routines.map { routine -> JSONObject().apply {
            put("name",routine.name)
            put("exercises",JSONArray(routine.exercises.map { exercise -> JSONObject().apply {
                put("name",exercise.name)
                put("muscle",exercise.muscle)
                put("gear",exercise.gear)
                put("reps",JSONArray(exercise.reps))
                put("includeBody",exercise.includeBody)
            } }))
        } }))
        cycle?.let { value -> put("cycle",JSONObject().apply {
            put("name",value.name)
            put("start",value.start)
            put("days",JSONArray(value.days.map { JSONArray(it) }))
        }) }
    }.toString()

    companion object {
        const val MAX_BYTES = 512 * 1024

        fun decode(text: String): SharedPlan {
            // Stream over the document first to bound nesting before the recursive JSON parser.
            JsonReader(text.reader()).use { reader ->
                var depth = 0
                do {
                    when(reader.peek()) {
                        JsonToken.BEGIN_OBJECT -> { reader.beginObject(); depth++ }
                        JsonToken.BEGIN_ARRAY -> { reader.beginArray(); depth++ }
                        JsonToken.END_OBJECT -> { reader.endObject(); depth-- }
                        JsonToken.END_ARRAY -> { reader.endArray(); depth-- }
                        JsonToken.NAME -> reader.nextName()
                        else -> reader.skipValue()
                    }
                    require(depth in 0..8)
                } while(depth>0)
                require(reader.peek()==JsonToken.END_DOCUMENT)
            }
            val document = JSONObject(text)
            require(document.getString("format")=="liftlog-plan" && document.getInt("version")==1)
            val routines = document.getJSONArray("routines").items { raw ->
                val routine = raw as JSONObject
                val exercises = routine.getJSONArray("exercises").items { entry ->
                    val exercise = entry as JSONObject
                    val reps = exercise.getJSONArray("reps").items { it.whole() }
                    require(reps.size in 1..MAX_SETS && reps.all { it in 1..MAX_REPS })
                    SharedExercise(exercise.name(),exercise.getString("muscle"),exercise.getString("gear"),
                        reps,exercise.getBoolean("includeBody"))
                }
                require(exercises.isNotEmpty())
                SharedRoutine(routine.name(),exercises)
            }
            require(routines.isNotEmpty())
            val cycle = if(document.has("cycle")) document.getJSONObject("cycle").let { value ->
                val start = value.getLong("start")
                require(start in -719_162L..2_932_896L)
                val days = value.getJSONArray("days").items { day ->
                    (day as JSONArray).items { it.whole() }.also { indices ->
                        require(indices.all { it in routines.indices } && indices.distinct()==indices)
                    }
                }
                require(days.any { it.isNotEmpty() })
                SharedCycle(value.name(),start,days)
            } else null
            return SharedPlan(routines,cycle)
        }

        private fun <T> JSONArray.items(read: (Any)->T) = List(length()) { read(get(it)) }
        private fun JSONObject.name() = (get("name") as String).trim().also { require(it.isNotEmpty()) }
        private fun Any.whole() = (this as Number).toInt().also { require(it.toDouble()==toDouble()) }
    }
}
