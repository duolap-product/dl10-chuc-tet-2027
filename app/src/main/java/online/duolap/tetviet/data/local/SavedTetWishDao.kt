package online.duolap.tetviet.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Dao
interface SavedTetWishDao {

    @Query("SELECT * FROM saved_tet_wishes ORDER BY createdAt DESC, id DESC")
    fun observeAll(): Flow<List<SavedTetWishEntity>>

    @Query("SELECT content FROM saved_tet_wishes")
    fun observeSavedContents(): Flow<List<String>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    fun insert(entity: SavedTetWishEntity): Long

    @Query("DELETE FROM saved_tet_wishes WHERE id = :id")
    fun deleteById(id: Long): Int

    @Query("DELETE FROM saved_tet_wishes WHERE content = :content")
    fun deleteByContent(content: String): Int

    @Query("SELECT COUNT(*) FROM saved_tet_wishes WHERE content = :content")
    fun countByContent(content: String): Int
}
