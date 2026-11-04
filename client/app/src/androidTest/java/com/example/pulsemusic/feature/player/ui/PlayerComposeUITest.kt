package com.example.pulsemusic.feature.player.ui

import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.example.pulsemusic.feature.player.data.model.Song
import com.example.pulsemusic.feature.player.ui.components.QueueSheet
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith


// Інструментальні UI-тести Compose для перевірки відображення списків (LazyColumn),
// клікабельності кнопок керування та відкриття додаткових форм (меню завантаження).

@RunWith(AndroidJUnit4::class)
class PlayerComposeUITest {

    // Правило для запуску середовища Jetpack Compose у тестах
    @get:Rule
    val composeTestRule = createComposeRule()

    // Тестові дані, які будуть використовуватись для відображення UI
    private val sampleSong = Song(
        id = "test_song_1",
        title = "Awesome Test Track",
        description = "Test Description",
        authorId = "author1",
        authorLogin = "Pulse Author",
        categoryIds = emptyList(),
        likesCount = 42,
        hasLiked = false,
        viewsCount = 100,
        song = "http://example.com/song.mp3",
        cover = "http://example.com/cover.jpg"
    )

    // 1. Перевірка клікабельності кнопок керування
    @Test
    fun fullPlayer_controlButtons_areClickable_andTriggerCallbacks() {
        var playPauseClicked = false
        var nextClicked = false
        var previousClicked = false

        // Встановлюємо контент, який тестуємо (FullPlayer)
        composeTestRule.setContent {
            FullPlayer(
                song = sampleSong,
                isPlaying = false,
                currentPositionMs = 0L,
                durationMs = 180000L,
                isFavorite = false,
                isLocalSource = false,
                onTogglePlayPause = { playPauseClicked = true },
                onSeekTo = {},
                onNext = { nextClicked = true },
                onPrevious = { previousClicked = true },
                onToggleFavorite = {},
                onCollapse = {},
                onAddToPlaylist = {},
                onOpenQueue = {},
                onDownloadSong = {}
            )
        }

        // Знаходимо кнопку Play/Pause за ContentDescription і натискаємо
        composeTestRule.onNodeWithContentDescription("Play/Pause").assertIsDisplayed().performClick()
        assertTrue("Callback Play/Pause не спрацював", playPauseClicked)

        // Перевіряємо кнопку Next
        composeTestRule.onNodeWithContentDescription("Next").assertIsDisplayed().performClick()
        assertTrue("Callback Next не спрацював", nextClicked)

        // Перевіряємо кнопку Previous
        composeTestRule.onNodeWithContentDescription("Previous").assertIsDisplayed().performClick()
        assertTrue("Callback Previous не спрацював", previousClicked)
    }

    // 2. Перевірка відображення списків LazyColumn (Черга)
    @Test
    fun queueSheet_lazyColumn_displaysItemsCorrectly() {
        val queue = listOf(
            sampleSong,
            sampleSong.copy(id = "test_song_2", title = "Second Track")
        )

        var selectedItemIndex = -1

        // Встановлюємо контент шторки черги
        composeTestRule.setContent {
            QueueSheet(
                queueSongs = queue,
                currentQueueIndex = 0,
                onDismissRequest = {},
                onPlayQueueSongAt = { index -> selectedItemIndex = index },
                onRemoveFromQueue = {}
            )
        }

        // Перевіряємо, що обидва елементи списку (LazyColumn) успішно відобразились на екрані
        composeTestRule.onNodeWithText("Awesome Test Track").assertIsDisplayed()
        composeTestRule.onNodeWithText("Second Track").assertIsDisplayed()

        // Натискаємо на другий елемент у списку та перевіряємо, чи правильний індекс передається в колбек
        composeTestRule.onNodeWithText("Second Track").performClick()
        assertTrue("Неправильний індекс вибраної пісні з черги", selectedItemIndex == 1)
    }

    // 3. Перевірка відкриття форми меню
    @Test
    fun fullPlayer_opensMenuSheet_withDownloadOption() {
        composeTestRule.setContent {
            FullPlayer(
                song = sampleSong,
                isPlaying = true,
                currentPositionMs = 0L,
                durationMs = 180000L,
                isFavorite = false,
                isDownloaded = false,
                isDownloading = false,
                isLocalSource = false,
                onTogglePlayPause = {},
                onSeekTo = {},
                onNext = {},
                onPrevious = {},
                onToggleFavorite = {},
                onCollapse = {},
                onAddToPlaylist = {},
            )
        }

        // Знаходимо і натискаємо на кнопку "More options" (три крапки)
        composeTestRule.onNodeWithContentDescription("More options").performClick()
        composeTestRule.onAllNodes(isDialog()).onFirst().assertIsDisplayed()
    }
}