package com.kampplus.hava.data

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.kampplus.hava.core.result.AeroResult
import com.kampplus.hava.data.local.ALL_MIGRATIONS
import com.kampplus.hava.data.local.AeroDatabase
import com.kampplus.hava.data.repository.FavoritesRepositoryImpl
import com.kampplus.hava.testutil.ANKARA
import com.kampplus.hava.testutil.FakeClock
import com.kampplus.hava.testutil.ISTANBUL
import com.kampplus.hava.testutil.KADIKOY
import com.kampplus.hava.testutil.USKUDAR
import com.kampplus.hava.testutil.testSnapshot
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

/**
 * Favori sistemi gerçek Room veritabanı üzerinde test edilir (Robolectric ile JVM'de).
 */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [34])
class FavoritesPersistenceTest {

    private val context: Context = ApplicationProvider.getApplicationContext()
    private val clock = FakeClock()
    private lateinit var db: AeroDatabase
    private lateinit var repository: FavoritesRepositoryImpl

    private fun openFileDb() = Room.databaseBuilder(context, AeroDatabase::class.java, DB_NAME)
        .addMigrations(*ALL_MIGRATIONS)
        .allowMainThreadQueries()
        .build()

    @Before
    fun setUp() {
        context.deleteDatabase(DB_NAME)
        db = openFileDb()
        repository = FavoritesRepositoryImpl(db.favoriteCityDao(), clock)
    }

    @After
    fun tearDown() {
        db.close()
        context.deleteDatabase(DB_NAME)
    }

    @Test
    fun toggleAddsThenRemoves() = runTest {
        assertEquals(AeroResult.Success(true), repository.toggleFavorite(testSnapshot(ISTANBUL)))
        assertTrue(repository.observeIsFavorite(ISTANBUL.id).first())
        assertEquals(AeroResult.Success(false), repository.toggleFavorite(testSnapshot(ISTANBUL)))
        assertFalse(repository.observeIsFavorite(ISTANBUL.id).first())
        assertTrue(repository.observeFavorites().first().isEmpty())
    }

    @Test
    fun favoritesSurviveDatabaseReopen() = runTest {
        repository.toggleFavorite(testSnapshot(ISTANBUL, tempC = 17.0))
        clock.now += 1_000 // favoriler eklenme sırasına göre listelenir
        repository.toggleFavorite(testSnapshot(ANKARA, tempC = 9.0))
        db.close()

        db = openFileDb() // uygulama kapatılıp açıldı
        val reopened = FavoritesRepositoryImpl(db.favoriteCityDao(), clock)
        val stored = reopened.observeFavorites().first()
        assertEquals(listOf(ISTANBUL.id, ANKARA.id), stored.map { it.city.id })
        assertEquals(17.0, stored.first().lastTempC, 0.0)
    }

    @Test
    fun sameCityCannotBeStoredTwice() = runTest {
        val favorite = run {
            repository.toggleFavorite(testSnapshot(ISTANBUL))
            repository.observeFavorites().first().single()
        }
        repository.restoreFavorite(favorite)
        repository.restoreFavorite(favorite)
        assertEquals(1, repository.observeFavorites().first().size)
    }

    @Test
    fun concurrentTogglesStayConsistent() = runTest {
        // 10 eşzamanlı dokunuş: çift sayıda toggle sonrası şehir favoride olmamalı, mükerrer kayıt oluşmamalı.
        (1..10).map { async { repository.toggleFavorite(testSnapshot(ISTANBUL)) } }.awaitAll()
        assertTrue(repository.observeFavorites().first().isEmpty())
        (1..3).map { async { repository.toggleFavorite(testSnapshot(ISTANBUL)) } }.awaitAll()
        assertEquals(1, repository.observeFavorites().first().size)
    }

    @Test
    fun nearbyDistrictsAreIndependentFavorites() = runTest {
        repository.toggleFavorite(testSnapshot(USKUDAR))
        repository.toggleFavorite(testSnapshot(KADIKOY))
        assertEquals(setOf(USKUDAR.id, KADIKOY.id), repository.observeFavorites().first().map { it.city.id }.toSet())

        repository.toggleFavorite(testSnapshot(KADIKOY))
        assertEquals(listOf(USKUDAR.id), repository.observeFavorites().first().map { it.city.id })
    }

    @Test
    fun weatherUpdateNeverResurrectsDeletedFavorite() = runTest {
        repository.toggleFavorite(testSnapshot(ISTANBUL))
        repository.removeFavorite(ISTANBUL.id)
        repository.updateFavoriteWeather(testSnapshot(ISTANBUL, tempC = 30.0))
        assertTrue(repository.observeFavorites().first().isEmpty())
    }

    @Test
    fun weatherUpdateRefreshesStoredValuesButOfflineDataDoesNot() = runTest {
        repository.toggleFavorite(testSnapshot(ISTANBUL, tempC = 10.0, fetchedAt = 100L))
        repository.updateFavoriteWeather(testSnapshot(ISTANBUL, tempC = 14.0, fetchedAt = 200L))
        var stored = repository.observeFavorites().first().single()
        assertEquals(14.0, stored.lastTempC, 0.0)
        assertEquals(200L, stored.updatedAtEpochMs)

        repository.updateFavoriteWeather(testSnapshot(ISTANBUL, tempC = 1.0, fetchedAt = 300L, isOffline = true))
        stored = repository.observeFavorites().first().single()
        assertEquals(14.0, stored.lastTempC, 0.0)
    }

    @Test
    fun removeReturnsRemovedItemForUndo() = runTest {
        repository.toggleFavorite(testSnapshot(ISTANBUL))
        val removed = (repository.removeFavorite(ISTANBUL.id) as AeroResult.Success).data
        assertEquals(ISTANBUL.id, removed?.city?.id)
        assertNull((repository.removeFavorite(ISTANBUL.id) as AeroResult.Success).data)
        repository.restoreFavorite(removed!!)
        assertTrue(repository.observeIsFavorite(ISTANBUL.id).first())
    }

    private companion object {
        const val DB_NAME = "favorites-test.db"
    }
}
