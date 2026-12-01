package app.vibo.data

import android.content.Context
import org.json.JSONObject

object Places {
    private var cache: Map<String, List<String>>? = null

    fun load(context: Context): Map<String, List<String>> {
        cache?.let { return it }
        val text = context.assets.open("places.json").bufferedReader().use { it.readText() }
        val obj = JSONObject(text)
        val map = buildMap {
            val keys = obj.keys()
            while (keys.hasNext()) {
                val code = keys.next()
                val arr = obj.getJSONArray(code)
                put(code, List(arr.length()) { arr.getString(it) })
            }
        }
        cache = map
        return map
    }
}
