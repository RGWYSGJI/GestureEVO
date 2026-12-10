package io.github.lumiagg.gestureevo.db

import androidx.room.Database
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * JVM guard for the v3 -> v4 schema change.
 *
 * The exported Room schemas (3.json/4.json) are produced by a full build; until they are
 * committed this test keeps the entity/migration pair from drifting apart.
 */
class AppModelSchemaGuardTest {

    private val expectedAppColumns = setOf(
        "pkgName", "userId", "id", "state", "isRemove", "name",
        "pinyinFK", "initialsFK", "pinyinDK", "initialsDK", "pinyinT9", "initialsT9",
    )

    private val expectedEntities = setOf(
        "APPModel", "ContactModel", "ShortcutModel", "SearchHistoryModel",
        "SearchResultPinModel", "HiddenSearchResultModel",
        "ExternalActionPermissionModel", "PinPoolModel",
    )

    @Test
    fun databaseDeclarationMatchesTheMigrationPlan() {
        val database = DataBase::class.java.getAnnotation(Database::class.java)
        assertEquals(4, database.version)
        assertTrue(database.exportSchema)
        assertEquals(expectedEntities, database.entities.map { it.simpleName }.toSet())
    }

    @Test
    fun appModelNoLongerCarriesLaunchCounters() {
        val declared = APPModel::class.java.declaredFields
            .map { it.name }
            .filterNot { it.startsWith("$") || it == "Companion" }
        assertFalse("openCount" in declared)
        assertFalse("lastUsageTime" in declared)
    }

    @Test
    fun appModelColumnsMatchTheV4Migration() {
        val declared = APPModel::class.java.declaredFields.map { it.name }
            .filterNot { it.startsWith("$") || it == "Companion" }
        val inherited = BaseModel::class.java.declaredFields.map { it.name }
            .filterNot { it.startsWith("$") || it == "Companion" }
        assertEquals(expectedAppColumns, (declared + inherited).toSet())
    }

    @Test
    fun v3ToV4MigrationTargetsTheAppModelTable() {
        assertEquals(3, DataBase.MIGRATION_3_4.startVersion)
        assertEquals(4, DataBase.MIGRATION_3_4.endVersion)
    }
}
