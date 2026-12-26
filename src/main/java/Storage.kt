package dev.suhaim.splitmate

import android.app.Application
import androidx.compose.runtime.*
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import androidx.room.*
import kotlinx.coroutines.*
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import org.json.JSONArray
import org.json.JSONObject
import java.time.LocalDate
import java.util.Base64
import java.util.zip.GZIPInputStream
import java.util.zip.GZIPOutputStream
import java.io.ByteArrayOutputStream

private fun JSONArray.strings() = List(length()) { getString(it) }

object Exchange {
    fun encode(g: Group): String {
        val entries = JSONArray()
        g.entries.forEach { e ->
            entries.put(JSONArray().put(e.key).put(e.title).put(e.amount).put(e.payer)
                .put(JSONArray(e.people)).put(e.category).put(e.date.toString()))
        }
        return JSONObject().put("id", g.key).put("name", g.name)
            .put("members", JSONArray(g.members)).put("entries", entries)
            .put("removed", JSONArray(g.removed)).toString()
    }

    fun decode(raw: String): Group {
        val obj = JSONObject(raw)
        val arr = obj.getJSONArray("entries")
        require(arr.length() <= 10000)
        val entries = List(arr.length()) {
            val e = arr.getJSONArray(it)
            Entry(e.getString(1),e.getLong(2),e.getString(3),e.getJSONArray(4).strings(),
                e.getString(5), LocalDate.parse(e.getString(6)),e.getString(0))
        }
        return Group(obj.getString("name"),obj.getJSONArray("members").strings(),
            entries, obj.getJSONArray("removed").strings().toSet(),obj.getString("id"))
    }

    fun invite(g: Group): String {
        val bytes = ByteArrayOutputStream()
        GZIPOutputStream(bytes).use { it.write(encode(g).toByteArray()) }
        return "SM1:" + Base64.getUrlEncoder().withoutPadding().encodeToString(bytes.toByteArray())
    }

    fun read(payload: String): Group {
        require(payload.startsWith("SM1:") && payload.length <= 2500)
        val bytes = Base64.getUrlDecoder().decode(payload.drop(4))
        val out = ByteArrayOutputStream()
        GZIPInputStream(bytes.inputStream()).use { stream ->
            val buf = ByteArray(4096)
            while (true) {
                val size = stream.read(buf)
                if (size < 0) break
                require(out.size() + size <= 65536)
                out.write(buf,0,size)
            }
        }
        return decode(out.toString("UTF-8"))
    }
}

@Entity
data class SavedGroup(@PrimaryKey val uid: String, val body: String)

@Dao
interface LedgerDao {
    @Query("SELECT * FROM SavedGroup ORDER BY rowid DESC") suspend fun all(): List<SavedGroup>
    @Upsert suspend fun save(item: SavedGroup)
    @Delete suspend fun delete(item: SavedGroup)
}

@Database(entities = [SavedGroup::class], version = 1, exportSchema = false)
abstract class DatabaseFile: RoomDatabase() {
    abstract fun ledger(): LedgerDao
}

class LedgerModel(app: Application): AndroidViewModel(app) {
    private val prefs = app.getSharedPreferences("options",0)
    private val db = Room.databaseBuilder(app,DatabaseFile::class.java,"splitmate.db").build()
    private val dao = db.ledger()
    private val mutex = Mutex()
    var groups by mutableStateOf(emptyList<Group>())
        private set
    var selected by mutableStateOf(prefs.getString("selected",null))
        private set
    var dark by mutableStateOf(prefs.getBoolean("dark",false))
        private set
    var ready by mutableStateOf(false)
    var message by mutableStateOf("")
    var incoming by mutableStateOf<Group?>(null)
    val current get() = groups.find { it.key == selected } ?: groups.firstOrNull()

    init {
        viewModelScope.launch {
            runCatching {
                val saved = dao.all()
                groups = withContext(Dispatchers.Default) { saved.map { Exchange.decode(it.body) } }
                if (saved.isEmpty() && !prefs.contains("started")) {
                    val demo = example()
                    dao.save(SavedGroup(demo.key,Exchange.encode(demo)))
                    groups = listOf(demo)
                }
                prefs.edit().putBoolean("started",true).apply()
                ready = true
            }.onFailure { message = "Could not load the ledger. Restart the app." }
        }
    }

    fun switchTheme() {
        dark = !dark
        prefs.edit().putBoolean("dark",dark).apply()
    }

    fun select(g: Group) {
        selected = g.key
        prefs.edit().putString("selected",g.key).apply()
    }

    fun save(g: Group, remove: Boolean = false) {
        viewModelScope.launch {
            mutex.withLock {
                runCatching {
                    val updated = groups.find { it.key == g.key }?.merge(g) ?: g
                    val item = SavedGroup(g.key,Exchange.encode(updated))
                    if (remove) dao.delete(item) else dao.save(item)
                    groups = (if (remove) emptyList() else listOf(updated)) + groups.filterNot { it.key == g.key }
                    if (!remove) select(updated)
                    message = if (remove) "Group removed from this phone" else "Saved on this phone"
                }.onFailure { message = "Unable to save. Check storage and group details." }
            }
        }
    }

    fun scan(text: String) {
        runCatching { Exchange.read(text) }.onSuccess { incoming = it }
            .onFailure { message = "Invalid SplitMate QR code" }
    }

    override fun onCleared() { db.close() }
}

