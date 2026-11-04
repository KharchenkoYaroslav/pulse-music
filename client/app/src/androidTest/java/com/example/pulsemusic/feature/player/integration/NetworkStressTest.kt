package com.example.pulsemusic.feature.player.integration

import androidx.test.ext.junit.runners.AndroidJUnit4
import com.example.pulsemusic.core.data.AuthPreferences
import com.example.pulsemusic.core.data.CoreApiService
import com.example.pulsemusic.core.data.LocalSongManager
import com.example.pulsemusic.core.network.BackendHostManager
import com.example.pulsemusic.feature.player.data.PlayerApiService
import com.example.pulsemusic.feature.player.data.PlayerRepository
import com.example.pulsemusic.feature.player.data.PlayerRepositoryImpl
import com.example.pulsemusic.feature.player.data.model.PlayerSource
import com.example.pulsemusic.feature.player.data.model.Song
import io.mockk.coEvery
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.runTest
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.SocketPolicy
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import retrofit2.Retrofit
import retrofit2.converter.gson.GsonConverterFactory
import java.util.concurrent.TimeUnit

// Інтеграційний тест для перевірки стійкості мережевого шару (PlayerRepository)
// до поганих умов зв'язку: повільного інтернету (throttling) та обривів з'єднання.

@RunWith(AndroidJUnit4::class)
class NetworkStressTest {

    private lateinit var mockWebServer: MockWebServer
    private lateinit var repository: PlayerRepository
    private lateinit var localSongManager: LocalSongManager
    private lateinit var authPreferences: AuthPreferences
    private lateinit var backendHostManager: BackendHostManager

    @Before
    fun setup() {
        // Запускаємо локальний тестовий сервер для перехоплення мережевих запитів
        mockWebServer = MockWebServer()
        mockWebServer.start()

        // Мокаємо стан авторизації (ніби користувач ввійшов і має валідний токен)
        authPreferences = mockk(relaxed = true) {
            every { accessToken } returns MutableStateFlow("test_token")
            every { isLoggedIn() } returns true
        }

        // Налаштовуємо менеджер хостів так, щоб він вказував на наш MockWebServer
        backendHostManager = mockk(relaxed = true) {
            every { activeBackendHost } returns mockWebServer.hostName
            every { buildFullUrl(any()) } answers { firstArg() }
        }

        // Базове налаштування локальної БД (кешу). За замовчуванням БД порожня.
        localSongManager = mockk(relaxed = true) {
            coEvery { getSongById(any()) } returns null
            coEvery { isSongDownloaded(any()) } returns false
            coEvery { updateSong(any()) } returns true
            coEvery { deleteSong(any()) } returns true
        }

        // Налаштовуємо HTTP-клієнт з тайм-аутами по 5 секунд.
        // Це важливо для тесту, оскільки ми будемо імітувати затримку у 3 секунди.
        val okHttpClient = OkHttpClient.Builder()
            .connectTimeout(5, TimeUnit.SECONDS)
            .readTimeout(5, TimeUnit.SECONDS)
            .build()

        // Створюємо Retrofit-клієнт, який підключається до нашого MockWebServer
        val retrofit = Retrofit.Builder()
            .baseUrl(mockWebServer.url("/"))
            .client(okHttpClient)
            .addConverterFactory(GsonConverterFactory.create())
            .build()

        val playerApiService = retrofit.create(PlayerApiService::class.java)
        val coreApiService = retrofit.create(CoreApiService::class.java)

        // Ініціалізуємо реальний репозиторій з реальними API та замоканими локальними залежностями
        repository = PlayerRepositoryImpl(
            playerApiService = playerApiService,
            coreApiService = coreApiService,
            localSongManager = localSongManager,
            authPreferences = authPreferences,
            backendHostManager = backendHostManager
        )
    }

    @After
    fun teardown() {
        // Обов'язково зупиняємо сервер після тесту, щоб звільнити ресурси
        mockWebServer.shutdown()
    }

    @Test
    fun networkStressTest_simulate3GThrottling_andDisconnect() = runTest {
        // JSON-відповідь, яку сервер поверне на запит пісні
        val songJson = """
            {
                "id": "stress_test_track",
                "title": "Stress Test Track",
                "description": "Test description",
                "authorId": "author_1",
                "authorLogin": "Author 1",
                "categoryIds": ["cat_1"],
                "likesCount": 100,
                "hasLiked": false,
                "viewsCount": 1000,
                "song": "http://localhost/song.mp3",
                "cover": "http://localhost/cover.jpg"
            }
        """.trimIndent()

        // Частина 1: Імітація повільного 3G (Throttling)
        // Налаштовуємо затримку віддачі тіла відповіді у 3 секунди.
        // Оскільки тайм-аут в OkHttp встановлено на 5 секунд, запит має успішно пройти, попри затримку.
        val throttledResponse = MockResponse()
            .setResponseCode(200)
            .setHeader("Content-Type", "application/json")
            .setBody(songJson)
            .setBodyDelay(3000, TimeUnit.MILLISECONDS)

        mockWebServer.enqueue(throttledResponse)

        // Виконуємо запит до репозиторію. Чекаємо дані з сервера.
        val result = repository.getSong("stress_test_track", PlayerSource.EXTERNAL)

        // Перевіряємо, що дані успішно завантажились, попри повільну мережу
        assertNotNull(result)
        assertEquals("stress_test_track", result?.id)

        // Частина 2: Імітація раптового обриву зв'язку (Offline Fallback)
        // Налаштовуємо сервер так, щоб він миттєво розірвав з'єднання під час спроби під'єднатися.
        val disconnectResponse = MockResponse()
            .setSocketPolicy(SocketPolicy.DISCONNECT_AT_START)

        mockWebServer.enqueue(disconnectResponse)

        // Імітуємо ситуацію, коли пісня вже була раніше збережена в локальній БД (кеші)
        val cachedSong = Song(
            id = "stress_test_track_chunk2",
            title = "Cached Track",
            description = "Cached description",
            authorId = "author_1",
            categoryIds = emptyList(),
            likesCount = 0,
            hasLiked = false,
            viewsCount = 0,
            song = null,
            cover = null
        )
        // Вказуємо моку повернути закешовану пісню замість null
        coEvery { localSongManager.getSongById("stress_test_track_chunk2") } returns cachedSong

        // Виконуємо запит. Оскільки мережа "впаде", репозиторій має перехопити помилку
        // і повернути дані з локального кешу (fallback).
        val localFallback = repository.getSong("stress_test_track_chunk2", PlayerSource.EXTERNAL)

        // Перевіряємо, що репозиторій успішно дістав дані з локальної БД після мережевої помилки
        assertNotNull(localFallback)
        assertEquals("stress_test_track_chunk2", localFallback?.id)
    }
}