package io.github.lumiagg.gestureevo.db

import androidx.room.Database
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

@Database(
    version = 4,
    exportSchema = true,
    entities = [
        APPModel::class,
        ContactModel::class,
        ShortcutModel::class,
        SearchHistoryModel::class,
        SearchResultPinModel::class,
        HiddenSearchResultModel::class,
        ExternalActionPermissionModel::class,
        PinPoolModel::class,
    ],
)
abstract class DataBase : RoomDatabase() {
    val appDao: APPDao by lazy { createAPPDao() }
    val contactDao: ContactDao by lazy { createContactDao() }
    val shortcutDao: ShortcutDao by lazy { createShortcutDao() }
    val searchHistoryDao: SearchHistoryDao by lazy { createSearchHistoryDao() }
    val searchResultPinDao: SearchResultPinDao by lazy { createSearchResultPinDao() }
    val hiddenSearchResultDao: HiddenSearchResultDao by lazy { createHiddenSearchResultDao() }
    val externalActionPermissionDao: ExternalActionPermissionDao by lazy {
        createExternalActionPermissionDao()
    }
    val pinPoolDao: PinPoolDao by lazy { createPinPoolDao() }

    abstract fun createAPPDao(): APPDao
    abstract fun createContactDao(): ContactDao
    abstract fun createShortcutDao(): ShortcutDao
    abstract fun createSearchHistoryDao(): SearchHistoryDao
    abstract fun createSearchResultPinDao(): SearchResultPinDao
    abstract fun createHiddenSearchResultDao(): HiddenSearchResultDao
    abstract fun createExternalActionPermissionDao(): ExternalActionPermissionDao
    abstract fun createPinPoolDao(): PinPoolDao

    companion object {
        /** v1 databases predate the dynamic shortcut table. */
        val MIGRATION_1_3 = object : Migration(1, 3) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.dropLegacyDynamicShortcutTable()
            }
        }

        /** v2 databases contain the removed dynamic shortcut table. */
        val MIGRATION_2_3 = object : Migration(2, 3) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.dropLegacyDynamicShortcutTable()
            }
        }

        /** v3 tracked per-app launch counters; the feature is gone, so drop the columns. */
        val MIGRATION_3_4 = object : Migration(3, 4) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS `APPModel_new` (" +
                        "`pkgName` TEXT NOT NULL, " +
                        "`userId` INTEGER NOT NULL, " +
                        "`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, " +
                        "`state` INTEGER NOT NULL, " +
                        "`isRemove` INTEGER NOT NULL, " +
                        "`name` TEXT NOT NULL, " +
                        "`pinyinFK` TEXT NOT NULL, " +
                        "`initialsFK` TEXT NOT NULL, " +
                        "`pinyinDK` TEXT NOT NULL, " +
                        "`initialsDK` TEXT NOT NULL, " +
                        "`pinyinT9` TEXT NOT NULL, " +
                        "`initialsT9` TEXT NOT NULL)",
                )
                db.execSQL(
                    "INSERT INTO `APPModel_new` (`pkgName`, `userId`, `id`, `state`, " +
                        "`isRemove`, `name`, `pinyinFK`, `initialsFK`, `pinyinDK`, " +
                        "`initialsDK`, `pinyinT9`, `initialsT9`) SELECT `pkgName`, " +
                        "`userId`, `id`, `state`, `isRemove`, `name`, `pinyinFK`, " +
                        "`initialsFK`, `pinyinDK`, `initialsDK`, `pinyinT9`, " +
                        "`initialsT9` FROM `APPModel`",
                )
                db.execSQL("DROP TABLE `APPModel`")
                db.execSQL("ALTER TABLE `APPModel_new` RENAME TO `APPModel`")
            }
        }
    }
}


private fun SupportSQLiteDatabase.dropLegacyDynamicShortcutTable() {
    execSQL("DROP TABLE IF EXISTS `DynamicShortcutModel`")
}
