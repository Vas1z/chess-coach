package studio.vas1z.chesscoach

import android.content.Context
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import androidx.room.Dao
import androidx.room.Database
import androidx.room.Entity
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.Upsert
import androidx.room.withTransaction
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import org.json.JSONArray
import org.json.JSONObject
import studio.vas1z.chesscoach.core.Color
import studio.vas1z.chesscoach.core.Ending
import studio.vas1z.chesscoach.core.Game
import studio.vas1z.chesscoach.core.Outcome
import studio.vas1z.chesscoach.core.Position

@Entity(tableName = "profile")
data class Profile(
    @PrimaryKey val id: Int = 0,
    val rating: Int = 1000,
    val peak: Int = 1000,
    val games: Int = 0,
    val calibration: Int = 0,
    val calibrationRating: Int = 1000,
    val confidence: Double = 0.0,
    val introduced: Boolean = false,
)

@Entity(tableName = "matches")
data class Match(
    @PrimaryKey val id: String,
    val created: Long,
    val calibration: Boolean,
    val player: String,
    val opponent: Int,
    val records: String = "",
    val ending: String? = null,
    val winner: String? = null,
    val rated: Boolean = false,
    val previousRating: Int? = null,
    val nextRating: Int? = null,
) {
    val playerColor get() = Color.valueOf(player)
    fun game() = Game(records = records.split(' ').filter(String::isNotBlank))
    fun outcome() = ending?.let { Outcome(winner?.let(Color::valueOf), Ending.valueOf(it)) }
}

@Entity(tableName = "analysis", primaryKeys = ["matchId", "ply", "move", "fen"])
data class AnalysisRow(
    val matchId: String,
    val ply: Int,
    val move: String,
    val fen: String,
    val title: String,
    val body: String,
    val motifs: String,
    val best: String,
    val reply: String,
    val score: String,
    val chance: Double?,
    val loss: Double,
    val complexity: Double,
    val preliminary: Boolean,
)

@Entity(tableName = "attempts", primaryKeys = ["matchId", "ply"])
data class Attempt(val matchId: String, val ply: Int, val fen: String, val move: String, val assisted: Boolean)

@Entity(tableName = "hints", primaryKeys = ["matchId", "ply"])
data class HintRow(val matchId: String, val ply: Int, val uses: Int, val highest: Int)

@Entity(tableName = "solved")
data class Solved(@PrimaryKey val task: String, val lesson: String, val timestamp: Long)

@Dao
interface ChessDao {
    @Query("SELECT * FROM profile WHERE id=0") fun profileFlow(): Flow<Profile?>
    @Query("SELECT * FROM profile WHERE id=0") suspend fun profile(): Profile?
    @Upsert suspend fun save(profile: Profile)

    @Query("SELECT * FROM matches ORDER BY created DESC") fun matchesFlow(): Flow<List<Match>>
    @Query("SELECT * FROM matches ORDER BY created DESC") suspend fun matches(): List<Match>
    @Query("SELECT * FROM matches WHERE id=:id") suspend fun match(id: String): Match?
    @Upsert suspend fun save(match: Match)

    @Query("SELECT * FROM analysis WHERE matchId=:id ORDER BY ply") suspend fun analysis(id: String): List<AnalysisRow>
    @Query("SELECT * FROM analysis") suspend fun analyses(): List<AnalysisRow>
    @Query("SELECT * FROM analysis") fun analysesFlow(): Flow<List<AnalysisRow>>
    @Upsert suspend fun save(row: AnalysisRow)

    @Query("SELECT * FROM attempts WHERE matchId=:id ORDER BY ply") suspend fun attempts(id: String): List<Attempt>
    @Query("SELECT * FROM attempts") suspend fun attempts(): List<Attempt>
    @Query("SELECT * FROM attempts") fun attemptsFlow(): Flow<List<Attempt>>
    @Insert(onConflict = OnConflictStrategy.IGNORE) suspend fun remember(attempt: Attempt)

    @Query("SELECT * FROM hints WHERE matchId=:id AND ply=:ply") suspend fun hint(id: String, ply: Int): HintRow?
    @Query("SELECT * FROM hints") suspend fun hints(): List<HintRow>
    @Query("SELECT * FROM hints") fun hintsFlow(): Flow<List<HintRow>>
    @Upsert suspend fun save(hint: HintRow)

    @Query("SELECT * FROM solved") fun solvedFlow(): Flow<List<Solved>>
    @Query("SELECT * FROM solved") suspend fun solved(): List<Solved>
    @Upsert suspend fun save(task: Solved)
}

@Database(entities = [Profile::class, Match::class, AnalysisRow::class, Attempt::class, HintRow::class, Solved::class], version = 1)
abstract class ChessDatabase : RoomDatabase() {
    abstract fun dao(): ChessDao
    companion object {
        fun create(context: Context): ChessDatabase = Room.databaseBuilder(context, ChessDatabase::class.java, "chesscoach.db").build()
    }
}

enum class Palette(val label: String) {
    GREEN("Шалфей"), BLUE("Синяя"), LAVENDER("Лавандовая"), SAND("Песочная"), MONO("Монохромная"), DYNAMIC("Цвета устройства")
}
enum class ThemeMode(val label: String) { SYSTEM("Системная"), LIGHT("Светлая"), DARK("Тёмная") }
enum class PieceSet(val label: String) { MATERIAL("Material"), MINIMAL("Минимализм"), CLASSIC("Классика") }
enum class AnalysisMode(val label: String) { ECO("Экономичный"), BALANCED("Сбалансированный"), DEEP("Глубокий") }
data class Settings(
    val palette: Palette = Palette.GREEN,
    val theme: ThemeMode = ThemeMode.SYSTEM,
    val pieces: PieceSet = PieceSet.MATERIAL,
    val mode: AnalysisMode = AnalysisMode.BALANCED,
    val animate: Boolean = true,
    val haptic: Boolean = true,
)
private val Context.settingsStore by preferencesDataStore("interface")
class SettingsStore(private val context: Context) {
    private val palette = stringPreferencesKey("palette")
    private val theme = stringPreferencesKey("theme")
    private val pieces = stringPreferencesKey("pieces")
    private val mode = stringPreferencesKey("analysis")
    private val animate = booleanPreferencesKey("animate")
    private val haptic = booleanPreferencesKey("haptic")
    val data = context.settingsStore.data.map { preferences ->
        Settings(
            decode(preferences[palette], Palette.GREEN), decode(preferences[theme], ThemeMode.SYSTEM),
            decode(preferences[pieces], PieceSet.MATERIAL), decode(preferences[mode], AnalysisMode.BALANCED),
            preferences[animate] ?: true, preferences[haptic] ?: true,
        )
    }

    suspend fun write(settings: Settings) = context.settingsStore.edit {
        it[palette] = settings.palette.name
        it[theme] = settings.theme.name
        it[pieces] = settings.pieces.name
        it[mode] = settings.mode.name
        it[animate] = settings.animate
        it[haptic] = settings.haptic
    }

    private inline fun <reified T : Enum<T>> decode(name: String?, fallback: T): T =
        enumValues<T>().firstOrNull { it.name == name } ?: fallback
}

class Backup(private val db: ChessDatabase) {
    private val dao = db.dao()

    suspend fun export(): String = db.withTransaction {
        val profile = dao.profile() ?: Profile()
        JSONObject().put("version", 1)
            .put("profile", JSONArray(listOf(profile.rating, profile.peak, profile.games, profile.calibration,
                profile.calibrationRating, profile.confidence, profile.introduced)))
            .put("matches", rows(dao.matches()) { m -> listOf(m.id, m.created, m.calibration, m.player, m.opponent, m.records,
                m.ending, m.winner, m.rated, m.previousRating, m.nextRating) })
            .put("analysis", rows(dao.analyses()) { a -> listOf(a.matchId, a.ply, a.move, a.fen, a.title, a.body,
                a.motifs, a.best, a.reply, a.score, a.chance, a.loss, a.complexity, a.preliminary) })
            .put("attempts", rows(dao.attempts()) { a -> listOf(a.matchId, a.ply, a.fen, a.move, a.assisted) })
            .put("hints", rows(dao.hints()) { h -> listOf(h.matchId, h.ply, h.uses, h.highest) })
            .put("solved", rows(dao.solved()) { s -> listOf(s.task, s.lesson, s.timestamp) }).toString()
    }

    suspend fun replace(payload: String) = db.withTransaction {
        val json = JSONObject(payload)
        require(json.getInt("version") == 1) { "Неподдерживаемая версия архива" }
        val p = json.getJSONArray("profile")
        val profile = Profile(rating = p.getInt(0), peak = p.getInt(1), games = p.getInt(2), calibration = p.getInt(3),
            calibrationRating = p.getInt(4), confidence = p.getDouble(5), introduced = p.getBoolean(6))
        require(profile.rating in 0..3000 && profile.peak in profile.rating..3000 && profile.calibration in 0..3 &&
            profile.calibrationRating in 0..3000 && profile.games >= 0 && profile.confidence in 0.0..1.0)
        val matches = json.getJSONArray("matches").decode { a ->
            Match(a.getString(0), a.getLong(1), a.getBoolean(2), a.getString(3), a.getInt(4), a.getString(5),
                a.nullString(6), a.nullString(7), a.getBoolean(8), a.nullInt(9), a.nullInt(10)).also {
                require(it.opponent in 0..3000 && it.game().size <= 1000)
                it.playerColor
                it.outcome()
            }
        }
        val ids = matches.map { it.id }.toSet()
        require(ids.size == matches.size && matches.count { it.ending == null } <= 1)
        val analysis = json.getJSONArray("analysis").decode { a ->
            AnalysisRow(a.getString(0), a.getInt(1), a.getString(2), a.getString(3), a.getString(4), a.getString(5),
                a.getString(6), a.getString(7), a.getString(8), a.getString(9), if (a.isNull(10)) null else a.getDouble(10),
                a.getDouble(11), a.getDouble(12), a.getBoolean(13)).also {
                require(it.matchId in ids && it.ply >= 0 && it.loss in 0.0..1.0 && it.complexity in 0.0..1.0)
                Position.fromFen(it.fen).move(it.move)
            }
        }
        val attempts = json.getJSONArray("attempts").decode { a ->
            Attempt(a.getString(0), a.getInt(1), a.getString(2), a.getString(3), a.getBoolean(4)).also {
                require(it.matchId in ids && it.ply >= 0)
                Position.fromFen(it.fen).move(it.move)
            }
        }
        val hints = json.getJSONArray("hints").decode { a ->
            HintRow(a.getString(0), a.getInt(1), a.getInt(2), a.getInt(3)).also {
                require(it.matchId in ids && it.ply >= 0 && it.uses > 0 && it.highest in 1..3)
            }
        }
        val solved = json.getJSONArray("solved").decode { a -> Solved(a.getString(0), a.getString(1), a.getLong(2)) }
        clearRows()
        dao.save(profile)
        matches.forEach { dao.save(it) }
        analysis.forEach { dao.save(it) }
        attempts.forEach { dao.remember(it) }
        hints.forEach { dao.save(it) }
        solved.forEach { dao.save(it) }
    }

    suspend fun clear() = db.withTransaction { clearRows() }

    private fun clearRows() {
        val connection = db.openHelper.writableDatabase
        for (table in listOf("profile", "matches", "analysis", "attempts", "hints", "solved")) connection.delete(table, null, null)
    }

    private fun <T> rows(items: List<T>, values: (T) -> List<Any?>) = JSONArray().apply {
        items.forEach { item -> put(JSONArray(values(item).map { it ?: JSONObject.NULL })) }
    }
    private fun <T> JSONArray.decode(read: (JSONArray) -> T): List<T> = List(length()) { read(getJSONArray(it)) }
    private fun JSONArray.nullString(index: Int) = if (isNull(index)) null else getString(index)
    private fun JSONArray.nullInt(index: Int) = if (isNull(index)) null else getInt(index)
}
