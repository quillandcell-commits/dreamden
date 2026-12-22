package com.quillandcell.den128.data.db

import androidx.room.ColumnInfo
import androidx.room.Embedded
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey
import androidx.room.Relation

/** A SAF tree the user granted (OpenDocumentTree). We hold a persistable URI permission for it. */
@Entity(tableName = "library_folders", indices = [Index(value = ["tree_uri"], unique = true)])
data class LibraryFolderEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    @ColumnInfo(name = "tree_uri") val treeUri: String,
    @ColumnInfo(name = "display_name") val displayName: String,
    @ColumnInfo(name = "added_at") val addedAt: Long,
    @ColumnInfo(name = "last_scan_at") val lastScanAt: Long? = null,
)

/** One library tile. Multi-disc sets are ONE game with several [DiscEntity] rows. */
@Entity(
    tableName = "games",
    foreignKeys = [ForeignKey(entity = LibraryFolderEntity::class, parentColumns = ["id"],
        childColumns = ["folder_id"], onDelete = ForeignKey.CASCADE)],
    indices = [Index(value = ["folder_id", "group_key"], unique = true), Index("last_played_at")],
)
data class GameEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    @ColumnInfo(name = "folder_id") val folderId: Long,
    @ColumnInfo(name = "group_key") val groupKey: String,       // DiscGrouping.groupKey
    val title: String,
    val serial: String? = null,                                  // product code, if known
    val region: String? = null,                                  // USA / Europe / Japan
    @ColumnInfo(name = "disc_count") val discCount: Int,
    @ColumnInfo(name = "playlist_uri") val playlistUri: String? = null,   // user's own .m3u, if any (SAF URI)
    @ColumnInfo(name = "playlist_path") val playlistPath: String? = null, // ...and its path inside the folder
    @ColumnInfo(name = "cover_path") val coverPath: String? = null,       // file name prefix says where it came from: domain/CoverRank
    @ColumnInfo(name = "last_played_at") val lastPlayedAt: Long? = null,
    @ColumnInfo(name = "play_time_sec") val playTimeSec: Long = 0,
    val favorite: Boolean = false,
    @ColumnInfo(name = "added_at") val addedAt: Long,
)

@Entity(
    tableName = "discs",
    foreignKeys = [ForeignKey(entity = GameEntity::class, parentColumns = ["id"],
        childColumns = ["game_id"], onDelete = ForeignKey.CASCADE)],
    indices = [Index(value = ["game_id", "disc_number"], unique = true), Index(value = ["document_uri"], unique = true)],
)
data class DiscEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    @ColumnInfo(name = "game_id") val gameId: Long,
    @ColumnInfo(name = "disc_number") val discNumber: Int,      // 1-based
    @ColumnInfo(name = "document_uri") val documentUri: String, // SAF document URI of the .chd/.gdi/.cdi/...
    @ColumnInfo(name = "file_name") val fileName: String,
    @ColumnInfo(name = "relative_path", defaultValue = "") val relativePath: String = "", // inside the folder
    val format: String,                                          // GameFormat.name
    @ColumnInfo(name = "size_bytes") val sizeBytes: Long,
    @ColumnInfo(name = "last_modified") val lastModified: Long,
)

/** slot >= 1: manual slots; slot 0 = auto-save on exit. */
@Entity(
    tableName = "save_states",
    foreignKeys = [ForeignKey(entity = GameEntity::class, parentColumns = ["id"],
        childColumns = ["game_id"], onDelete = ForeignKey.CASCADE)],
    indices = [Index(value = ["game_id", "slot"], unique = true)],
)
data class SaveStateEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    @ColumnInfo(name = "game_id") val gameId: Long,
    val slot: Int,
    @ColumnInfo(name = "state_path") val statePath: String,         // app-private file
    @ColumnInfo(name = "thumbnail_path") val thumbnailPath: String?, // PNG screenshot
    @ColumnInfo(name = "disc_number") val discNumber: Int,
    @ColumnInfo(name = "core_version") val coreVersion: String,     // states are core-version sensitive
    @ColumnInfo(name = "created_at") val createdAt: Long,
)

/** Per-game overrides; null column = use the global default. */
@Entity(
    tableName = "game_settings",
    foreignKeys = [ForeignKey(entity = GameEntity::class, parentColumns = ["id"],
        childColumns = ["game_id"], onDelete = ForeignKey.CASCADE)],
)
data class GameSettingsEntity(
    @PrimaryKey @ColumnInfo(name = "game_id") val gameId: Long,
    @ColumnInfo(name = "controller_type") val controllerType: String? = null,  // PadType.name
    val shader: String? = null,                                                // ShaderPreset.name
    val options: String? = null,                                               // GameOptions.encode: this game's own picks
)

/**
 * A GameShark / Action Replay code . Keyed by the game's group key rather than its row id,
 * so cheats survive a folder being removed and re-added (game rows are recreated then).
 */
@Entity(tableName = "cheats", indices = [Index(value = ["group_key"])])
data class CheatEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    @ColumnInfo(name = "group_key") val groupKey: String,
    val description: String,
    val code: String,                     // normalized: "AAAAAAAA VVVVVVVV+..."
    val enabled: Boolean = false,
    @ColumnInfo(name = "sort_order") val sortOrder: Int = 0,
)

/** A BIOS the user imported (copied into the core's system dir after MD5 check). */
@Entity(tableName = "bios_files")
data class BiosEntity(
    @PrimaryKey val md5: String,
    @ColumnInfo(name = "file_name") val fileName: String,   // canonical name the core looks for
    val model: String?,
    val region: String?,
    val recognized: Boolean,
    @ColumnInfo(name = "imported_at") val importedAt: Long,
)

data class GameWithDiscs(
    @Embedded val game: GameEntity,
    @Relation(parentColumn = "id", entityColumn = "game_id") val discs: List<DiscEntity>,
) {
    val orderedDiscs get() = discs.sortedBy { it.discNumber }
}
