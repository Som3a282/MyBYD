package com.bydmate.app.data.local.database

import androidx.room.testing.MigrationTestHelper
import androidx.test.platform.app.InstrumentationRegistry
import com.bydmate.app.di.AppModule
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [29])
class Migration29To30Test {

    @get:Rule
    val helper = MigrationTestHelper(InstrumentationRegistry.getInstrumentation(), AppDatabase::class.java)

    @Test
    fun `29 to 30 keeps charges and prices and adds an empty public AC price`() {
        assertEquals(30, AppDatabase.SCHEMA_VERSION)
        helper.createDatabase(DB, 29).use { old ->
            old.execSQL(
                "INSERT INTO charges (id, start_ts, kwh_charged, type, cost, status, merged_count, cost_manual) " +
                    "VALUES (20, 3000, 35.0, 'AC', 7.5, 'COMPLETED', 0, 1)",
            )
            old.execSQL(
                "INSERT INTO tariff_periods (id, start_ts, home_rate, dc_rate, ac_loss_pct, dc_loss_pct, trip_rule) " +
                    "VALUES (1, 0, 0.2, 0.73, 10.0, 5.0, 'home')",
            )
        }
        helper.runMigrationsAndValidate(DB, 30, true, AppModule.MIGRATION_29_30).use { db ->
            db.query("SELECT kwh_charged, cost, cost_manual, ac_public FROM charges WHERE id = 20").use { c ->
                assertTrue(c.moveToFirst())
                assertEquals(35.0, c.getDouble(0), 1e-9)
                assertEquals(7.5, c.getDouble(1), 1e-9)
                assertEquals(1, c.getInt(2))
                assertEquals(0, c.getInt(3))
            }
            db.query("SELECT home_rate, dc_rate, public_ac_rate FROM tariff_periods").use { c ->
                assertTrue(c.moveToFirst())
                assertEquals(0.2, c.getDouble(0), 1e-9)
                assertEquals(0.73, c.getDouble(1), 1e-9)
                assertTrue(c.isNull(2))
            }
        }
    }

    private companion object {
        const val DB = "migration-test-29-30.db"
    }
}
