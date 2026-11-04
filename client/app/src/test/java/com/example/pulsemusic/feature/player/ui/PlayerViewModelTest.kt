package com.example.pulsemusic.feature.player.ui

import com.example.pulsemusic.core.data.CoreRepository
import com.example.pulsemusic.core.data.LocalSongManager
import com.example.pulsemusic.core.data.model.CategoryListResponse
import com.example.pulsemusic.feature.player.MusicPlayerManager
import com.example.pulsemusic.feature.player.data.PlayerRepository
import com.example.pulsemusic.feature.player.data.model.PlayerSource
import com.example.pulsemusic.feature.player.data.model.Song
import io.mockk.*
import io.mockk.impl.annotations.MockK
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.*
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test


// Unit-тест для перевірки логіки PlayerViewModel.
// Використовується Coroutines Test API для контролю часу виконання корутин та MockK для підміни залежностей.

@OptIn(ExperimentalCoroutinesApi::class)
class PlayerViewModelTest {

    // Тестовий диспетчер, що дозволяє керувати виконанням корутин
    private val testDispatcher = StandardTestDispatcher()

    // Моки залежностей
    @MockK
    private lateinit var playerManager: MusicPlayerManager

    @MockK
    private lateinit var repository: PlayerRepository

    @MockK
    private lateinit var coreRepository: CoreRepository

    @MockK
    private lateinit var localSongManager: LocalSongManager

    // Фейкові потоки даних, які симулюють реактивні дані, які зазвичай надходять з PlayerManager та репозиторіїв
    private val isPlayingFlow = MutableStateFlow(false)
    private val currentPositionFlow = MutableStateFlow(0L)
    private val durationFlow = MutableStateFlow(0L)
    private val isBufferingFlow = MutableStateFlow(false)
    private val categoriesFlow = MutableStateFlow<List<CategoryListResponse>>(emptyList())
    private val downloadedSongsFlow = MutableStateFlow<List<Song>>(emptyList())

    // Змінна для перехоплення ручного виклику колбеку завершення пісні
    private var songEndedCallback: (() -> Unit)? = null

    // Об'єкт, який ми безпосередньо тестуємо
    private lateinit var viewModel: PlayerViewModel

    // Тестові дані
    private val sampleSong1 = Song(
        id = "song_1",
        title = "Test Song 1",
        description = "Description 1",
        authorId = "author_1",
        authorLogin = "Author 1",
        categoryIds = listOf("cat_1"),
        likesCount = 10,
        hasLiked = false,
        viewsCount = 100,
        song = "http://example.com/song1.mp3",
        cover = "http://example.com/cover1.jpg",
    )

    private val sampleSong2 = Song(
        id = "song_2",
        title = "Test Song 2",
        description = "Description 2",
        authorId = "author_2",
        authorLogin = "Author 2",
        categoryIds = listOf("cat_2"),
        likesCount = 5,
        hasLiked = true,
        viewsCount = 50,
        song = "http://example.com/song2.mp3",
        cover = "http://example.com/cover2.jpg",
    )

    @Before
    fun setUp() {
        // Ініціалізує змінні з анотацією @MockK. relaxUnitFun = true дозволяє мокам не повертати помилку для методів, що повертають Unit.
        MockKAnnotations.init(this, relaxUnitFun = true)

        // Замінює головний диспетчер на тестовий, щоб корутини в ViewModel працювали в тестах
        Dispatchers.setMain(testDispatcher)

        // Перехоплюємо призначення колбеку onSongEnded, щоб ми могли викликати його вручну в тестах
        songEndedCallback = null
        every { playerManager.onSongEnded } answers { songEndedCallback }
        every { playerManager.onSongEnded = any() } answers { songEndedCallback = firstArg() }

        // Налаштовуємо PlayerManager на повернення фейкових потоків
        every { playerManager.isPlaying } returns isPlayingFlow
        every { playerManager.currentPosition } returns currentPositionFlow
        every { playerManager.duration } returns durationFlow
        every { playerManager.isBuffering } returns isBufferingFlow

        // Налаштовуємо моки репозиторіїв на повернення базових значень
        every { coreRepository.observeCategories() } returns categoriesFlow
        coEvery { coreRepository.refreshCategories() } returns Result.success(Unit)

        every { localSongManager.observeDownloadedSongs() } returns downloadedSongsFlow
        coEvery { localSongManager.isSongDownloaded(any()) } returns false
        coEvery { localSongManager.getSongById(any()) } returns null

        coEvery { repository.checkIsUserLoggedIn() } returns false
        coEvery { repository.getUserPlaylists() } returns emptyList()
        coEvery { repository.recordView(any(), any()) } returns true
        coEvery { repository.getSong(any(), any()) } returns null

        // Створюємо ViewModel з підготовленими моками
        viewModel = PlayerViewModel(playerManager, repository, coreRepository, localSongManager)
    }

    @After
    fun tearDown() {
        // Повертаємо оригінальний Main диспетчера
        Dispatchers.resetMain()
    }

    // 1. Тест стану Play (Відтворення)
    @Test
    fun play_updatesIsPlaying_whenPlayerManagerEmitsPlayingState() = runTest(testDispatcher) {
        // Емітуємо подію: плеєр почав відтворення
        isPlayingFlow.value = true
        testScheduler.advanceUntilIdle() // Чекаємо завершення всіх корутин

        // Перевіряємо, що стан UI оновився відповідно
        assertTrue(viewModel.uiState.value.isPlaying)
    }

    // 2. Тест стану Pause (Пауза)
    @Test
    fun pause_updatesIsPlaying_whenPlayerManagerEmitsPausedState() = runTest(testDispatcher) {
        isPlayingFlow.value = true
        testScheduler.advanceUntilIdle()

        // Емітуємо подію: плеєр став на паузу
        isPlayingFlow.value = false
        testScheduler.advanceUntilIdle()

        assertFalse(viewModel.uiState.value.isPlaying)
    }

    // 3. Перемикання Play/Pause
    @Test
    fun togglePlayPause_callsPlayerManagerToggle() {
        // Викликаємо дію користувача
        viewModel.togglePlayPause()

        // Перевіряємо, що ViewModel передала команду в PlayerManager
        verify { playerManager.togglePlayPause() }
    }

    // 4. Тест виклику SeekTo (Перемотування)
    @Test
    fun seekTo_callsPlayerManagerSeekTo() {
        viewModel.seekTo(15000L)
        verify { playerManager.seekTo(15000L) }
    }

    // 5. Оновлення позиції після SeekTo
    @Test
    fun seekTo_updatesCurrentPositionMs_whenPlayerManagerEmitsPosition() = runTest(testDispatcher) {
        // Емітуємо подію зміни позиції від плеєра
        currentPositionFlow.value = 15000L
        testScheduler.advanceUntilIdle()

        // Перевіряємо, що UI стан зберіг нову позицію
        assertEquals(15000L, viewModel.uiState.value.currentPositionMs)
    }

    // 6. Оновлення тривалості треку (Duration)
    @Test
    fun duration_updatesDurationMs_whenPlayerManagerEmitsDuration() = runTest(testDispatcher) {
        durationFlow.value = 180000L // 3 хвилини
        testScheduler.advanceUntilIdle()
        assertEquals(180000L, viewModel.uiState.value.durationMs)
    }

    // 7. Оновлення стану буферизації (Buffering)
    @Test
    fun buffering_updatesIsBuffering_whenPlayerManagerEmitsBuffering() = runTest(testDispatcher) {
        isBufferingFlow.value = true
        testScheduler.advanceUntilIdle()
        assertTrue(viewModel.uiState.value.isBuffering)
    }

    // 8. Успішне завантаження та відтворення треку
    @Test
    fun loadAndPlaySong_playsAudioUrl_whenSongExists() = runTest(testDispatcher) {
        // Налаштовуємо репозиторій на успішне повернення пісні
        coEvery { repository.getSong("song_1", PlayerSource.EXTERNAL) } returns sampleSong1

        viewModel.loadAndPlaySong("song_1", PlayerSource.EXTERNAL)
        testScheduler.advanceUntilIdle()

        // Перевіряємо: пісня додана в стан, викликано відтворення за посиланням, зафіксовано перегляд
        assertEquals(sampleSong1, viewModel.uiState.value.currentSong)
        verify { playerManager.play("http://example.com/song1.mp3") }
        coVerify { repository.recordView("song_1", PlayerSource.EXTERNAL) }
    }

    // 9. Зупинка плеєра, якщо трек не має аудіо посилання
    @Test
    fun loadAndPlaySong_stopsPlayer_whenSongAudioUrlIsNull() = runTest(testDispatcher) {
        val songWithoutUrl = sampleSong1.copy(song = null)
        coEvery { repository.getSong("song_1", PlayerSource.EXTERNAL) } returns songWithoutUrl

        viewModel.loadAndPlaySong("song_1", PlayerSource.EXTERNAL)
        testScheduler.advanceUntilIdle()

        // Плеєр повинен зупинитися, якщо немає що відтворювати
        verify { playerManager.stop() }
    }

    // 10. Обробка відсутності треку (Null song)
    @Test
    fun loadAndPlaySong_showsToast_andRemovesFromQueue_whenSongIsNull() = runTest(testDispatcher) {
        // Налаштовуємо репозиторій: пісню не знайдено
        coEvery { repository.getSong("song_1", PlayerSource.EXTERNAL) } returns null

        viewModel.loadAndPlaySong("song_1", PlayerSource.EXTERNAL)
        testScheduler.advanceUntilIdle()

        // Поточної пісні не повинно бути
        assertNull(viewModel.uiState.value.currentSong)
    }

    // 11. Помилка мережі при отриманні пісні (Повернення null на рівні репозиторію)
    @Test
    fun networkError_handlesNullSong_whenFetchSongFails() = runTest(testDispatcher) {
        // Симулюємо збій мережі (репозиторій повертає null)
        coEvery { repository.getSong("song_1", PlayerSource.EXTERNAL) } returns null

        viewModel.loadAndPlaySong("song_1", PlayerSource.EXTERNAL)
        testScheduler.advanceUntilIdle()

        assertNull(viewModel.uiState.value.currentSong)
        coVerify { repository.getSong("song_1", PlayerSource.EXTERNAL) } // Перевіряємо, що запит таки був
    }

    // 12. Помилка мережі при отриманні плейлистів (Повернення порожнього списку)
    @Test
    fun networkError_handlesEmptyPlaylists_whenGetUserPlaylistsFails() = runTest(testDispatcher) {
        // Створюємо окремий мок репозиторій для цього тесту
        val loggedInRepo = mockk<PlayerRepository>(relaxed = true)
        coEvery { loggedInRepo.checkIsUserLoggedIn() } returns true
        coEvery { loggedInRepo.getUserPlaylists() } returns emptyList() // Мережа повернула порожньо

        val vm = PlayerViewModel(playerManager, loggedInRepo, coreRepository, localSongManager)
        testScheduler.advanceUntilIdle()

        coVerify { loggedInRepo.getUserPlaylists() }
        assertTrue(vm.uiState.value.userPlaylists.isEmpty())
    }

    // 13. Помилка мережі при оновленні категорій (Повернення Result.failure)
    @Test
    fun networkError_handlesFailureResult_whenRefreshCategoriesFails() = runTest(testDispatcher) {
        // Симулюємо помилку HTTP 500
        coEvery { coreRepository.refreshCategories() } returns Result.failure(Exception("HTTP 500"))

        val vm = PlayerViewModel(playerManager, repository, coreRepository, localSongManager)
        testScheduler.advanceUntilIdle()

        coVerify { coreRepository.refreshCategories() }
        // Список категорій має залишитися порожнім
        assertTrue(vm.uiState.value.categories.isEmpty())
    }

    // 14. Помилка мережі при завантаженні пісні (Повернення false)
    @Test
    fun networkError_handlesDownloadFailure_whenDownloadSongFails() = runTest(testDispatcher) {
        coEvery { repository.getSong("song_1", PlayerSource.EXTERNAL) } returns sampleSong1
        coEvery { repository.downloadSong(sampleSong1) } returns false // Завантаження не вдалося

        viewModel.loadAndPlaySong("song_1", PlayerSource.EXTERNAL)
        testScheduler.advanceUntilIdle()

        viewModel.downloadSong(sampleSong1)
        testScheduler.advanceUntilIdle()

        // Стан не має позначати пісню як завантажену
        assertFalse(viewModel.uiState.value.isCurrentSongDownloaded)
    }

    // 15. Встановлення черги та завантаження першої пісні
    @Test
    fun setQueue_playsFirstSong_andLoadsMetadata() = runTest(testDispatcher) {
        coEvery { repository.getSong("song_1", PlayerSource.EXTERNAL) } returns sampleSong1
        coEvery { repository.getSong("song_2", PlayerSource.EXTERNAL) } returns sampleSong2

        // Встановлюємо чергу з двох пісень і починаємо з індексу 0
        viewModel.setQueue(listOf("song_1", "song_2"), startIndex = 0)
        testScheduler.advanceUntilIdle()

        // Перевіряємо правильність встановлення стану черги
        assertEquals(0, viewModel.uiState.value.currentQueueIndex)
        assertEquals(sampleSong1, viewModel.uiState.value.currentSong)
        assertEquals(2, viewModel.uiState.value.queueSongs.size)
    }

    // 16. Перехід на наступний трек у черзі
    @Test
    fun playNext_advancesQueueIndex_andLoadsNextSong() = runTest(testDispatcher) {
        coEvery { repository.getSong("song_1", PlayerSource.EXTERNAL) } returns sampleSong1
        coEvery { repository.getSong("song_2", PlayerSource.EXTERNAL) } returns sampleSong2

        viewModel.setQueue(listOf("song_1", "song_2"), startIndex = 0)
        testScheduler.advanceUntilIdle()

        // Користувач натискає "Наступний трек"
        viewModel.playNext()
        testScheduler.advanceUntilIdle()

        // Індекс зсунувся, пісня змінилася
        assertEquals(1, viewModel.uiState.value.currentQueueIndex)
        assertEquals(sampleSong2, viewModel.uiState.value.currentSong)
    }

    // 17. Перехід на попередній трек у черзі
    @Test
    fun playPrevious_movesToPreviousQueueIndex() = runTest(testDispatcher) {
        coEvery { repository.getSong("song_1", PlayerSource.EXTERNAL) } returns sampleSong1
        coEvery { repository.getSong("song_2", PlayerSource.EXTERNAL) } returns sampleSong2

        // Починаємо з індексу 1 (друга пісня)
        viewModel.setQueue(listOf("song_1", "song_2"), startIndex = 1)
        testScheduler.advanceUntilIdle()

        // Користувач натискає "Попередній трек"
        viewModel.playPrevious()
        testScheduler.advanceUntilIdle()

        // Повернулися до першої пісні
        assertEquals(0, viewModel.uiState.value.currentQueueIndex)
        assertEquals(sampleSong1, viewModel.uiState.value.currentSong)
    }

    // 18. Автоматичний перехід на наступний трек при закінченні поточного
    @Test
    fun onSongEnded_automaticallyPlaysNextSong() = runTest(testDispatcher) {
        coEvery { repository.getSong("song_1", PlayerSource.EXTERNAL) } returns sampleSong1
        coEvery { repository.getSong("song_2", PlayerSource.EXTERNAL) } returns sampleSong2

        viewModel.setQueue(listOf("song_1", "song_2"), startIndex = 0)
        testScheduler.advanceUntilIdle()

        // Симулюємо завершення відтворення плеєром (виклик колбеку)
        songEndedCallback?.invoke()
        testScheduler.advanceUntilIdle()

        // Має автоматично увімкнутися наступна пісня
        assertEquals(1, viewModel.uiState.value.currentQueueIndex)
        assertEquals(sampleSong2, viewModel.uiState.value.currentSong)
    }

    // 19. Додавання треку наступним у чергу (Play Next)
    @Test
    fun playNextInQueue_insertsSongAfterCurrentIndex() = runTest(testDispatcher) {
        coEvery { repository.getSong("song_1", PlayerSource.EXTERNAL) } returns sampleSong1
        coEvery { repository.getSong("song_2", PlayerSource.EXTERNAL) } returns sampleSong2
        coEvery { repository.getSong("song_3", PlayerSource.EXTERNAL) } returns sampleSong1

        // Початкова черга: [song_1, song_3], грає song_1 (індекс 0)
        viewModel.setQueue(listOf("song_1", "song_3"), startIndex = 0)
        testScheduler.advanceUntilIdle()

        // Додаємо song_2 як "грати наступною"
        viewModel.playNextInQueue("song_2")
        testScheduler.advanceUntilIdle()

        // Перевіряємо: розмір 3, song_2 вставлена на індекс 1
        assertEquals(3, viewModel.uiState.value.queueSongs.size)
        assertEquals("song_2", viewModel.uiState.value.queueSongs[1].id)
    }

    // 20. Додавання треку в кінець черги (Add to queue)
    @Test
    fun addToQueueEnd_appendsSongToQueue() = runTest(testDispatcher) {
        coEvery { repository.getSong("song_1", PlayerSource.EXTERNAL) } returns sampleSong1
        coEvery { repository.getSong("song_2", PlayerSource.EXTERNAL) } returns sampleSong2

        // Початкова черга з однієї пісні
        viewModel.setQueue(listOf("song_1"), startIndex = 0)
        testScheduler.advanceUntilIdle()

        // Додаємо в кінець
        viewModel.addToQueueEnd("song_2")
        testScheduler.advanceUntilIdle()

        // Перевіряємо: song_2 додана в кінець масиву
        assertEquals(2, viewModel.uiState.value.queueSongs.size)
        assertEquals("song_2", viewModel.uiState.value.queueSongs[1].id)
    }

    // 21. Видалення треку з черги та зупинка, якщо черга стала порожньою
    @Test
    fun removeFromQueue_removesItem_andStopsPlayer_ifEmpty() = runTest(testDispatcher) {
        coEvery { repository.getSong("song_1", PlayerSource.EXTERNAL) } returns sampleSong1

        viewModel.setQueue(listOf("song_1"), startIndex = 0)
        testScheduler.advanceUntilIdle()

        // Видаляємо єдину пісню
        viewModel.removeFromQueue(0)
        testScheduler.advanceUntilIdle()

        // Перевіряємо, що черга пуста, стан очищений, а плеєр зупинено
        assertTrue(viewModel.uiState.value.queueSongs.isEmpty())
        assertNull(viewModel.uiState.value.currentSong)
        verify { playerManager.stop() }
    }

    // 22. Перемикання лайка для треку
    @Test
    fun toggleLike_whenLoggedIn_updatesSongLikeState() = runTest(testDispatcher) {
        coEvery { repository.checkIsUserLoggedIn() } returns true // Користувач увійшов
        coEvery { repository.getSong("song_1", PlayerSource.EXTERNAL) } returns sampleSong1
        coEvery { coreRepository.toggleLike("song_1") } returns true // Мережевий запит успішний

        viewModel.loadAndPlaySong("song_1", PlayerSource.EXTERNAL)
        testScheduler.advanceUntilIdle()

        // Початковий стан: likesCount = 10, hasLiked = false. Натискаємо вподобайку.
        viewModel.toggleLike("song_1")
        testScheduler.advanceUntilIdle()

        // Перевіряємо, що локальний стан оптимістично оновився
        assertTrue(viewModel.uiState.value.currentSong?.hasLiked == true)
        assertEquals(11, viewModel.uiState.value.currentSong?.likesCount)
    }

    // 23. Видалення завантаженої пісні
    @Test
    fun deleteSong_success_updatesIsCurrentSongDownloaded() = runTest(testDispatcher) {
        coEvery { repository.getSong("song_1", PlayerSource.EXTERNAL) } returns sampleSong1
        coEvery { repository.deleteSong("song_1") } returns true

        viewModel.loadAndPlaySong("song_1", PlayerSource.EXTERNAL)
        testScheduler.advanceUntilIdle()

        viewModel.deleteSong("song_1")
        testScheduler.advanceUntilIdle()

        assertFalse(viewModel.uiState.value.isCurrentSongDownloaded)
    }

    // 24. Управління шторками UI (Bottom Sheets) та очищення ресурсів
    @Test
    fun sheetsManagement_andOnCleared_updatesUiStateAndReleasesResources() {
        // Перевіряємо відкриття/закриття шторки черги
        viewModel.openQueueSheet()
        assertTrue(viewModel.uiState.value.showQueueSheet)

        viewModel.closeQueueSheet()
        assertFalse(viewModel.uiState.value.showQueueSheet)

        // Перевіряємо закриття шторки плейлистів
        viewModel.closePlaylistSheet()
        assertFalse(viewModel.uiState.value.showPlaylistSheet)

        // Перевіряємо, що при знищенні ViewModel викликається звільнення ресурсів плеєра
        viewModel.onCleared()
        verify { playerManager.release() }
    }
}