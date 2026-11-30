package com.example.pulsemusic.feature.explore.ui

import com.example.pulsemusic.core.data.CoreRepository
import com.example.pulsemusic.core.data.model.CategoryListResponse
import com.example.pulsemusic.core.data.model.SongRankingItem
import com.example.pulsemusic.feature.explore.data.ExploreRepository
import io.mockk.MockKAnnotations
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.impl.annotations.MockK
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class ExploreViewModelTest {

    private val testDispatcher = StandardTestDispatcher()

    @MockK
    private lateinit var exploreRepository: ExploreRepository

    @MockK
    private lateinit var coreRepository: CoreRepository

    private val categoriesFlow = MutableStateFlow<List<CategoryListResponse>>(emptyList())

    private fun sampleSongs(prefix: String, count: Int): List<SongRankingItem> {
        return (1..count).map { index ->
            SongRankingItem(
                id = "${prefix}_$index",
                title = "Track $prefix $index",
                cover = null,
                authorId = "author_1",
                authorLogin = "artist",
                originalAuthor = null
            )
        }
    }

    @Before
    fun setUp() {
        MockKAnnotations.init(this, relaxUnitFun = true)
        Dispatchers.setMain(testDispatcher)

        every { coreRepository.observeCategories() } returns categoriesFlow
        coEvery { coreRepository.refreshCategories() } returns Result.success(Unit)
        coEvery { exploreRepository.getCountByNewest(any(), any(), any()) } returns Result.success(25)
        coEvery { exploreRepository.getCountByLikes(any(), any(), any()) } returns Result.success(20)
        coEvery { exploreRepository.getCountByViews(any(), any(), any()) } returns Result.success(15)
        coEvery {
            exploreRepository.getTrendingByNewestDirectly(any(), any(), any(), any(), any())
        } returns Result.success(sampleSongs("new", 10))
        coEvery {
            exploreRepository.getTrendingByLikesDirectly(any(), any(), any(), any(), any())
        } returns Result.success(sampleSongs("likes", 10))
        coEvery {
            exploreRepository.getTrendingByViewsDirectly(any(), any(), any(), any(), any())
        } returns Result.success(sampleSongs("views", 10))
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    @Test
    fun `init loads categories and first page of newest tracks`() = runTest {
        val categories = listOf(CategoryListResponse(id = "cat1", title = "Rock"))
        categoriesFlow.value = categories

        val viewModel = ExploreViewModel(exploreRepository, coreRepository)
        advanceUntilIdle()

        val state = viewModel.uiState.value
        assertEquals(categories, state.categories)
        assertEquals(25, state.totalCount)
        assertEquals(3, state.totalPages)
        assertEquals(1, state.loadedStartPage)
        assertEquals(1, state.loadedEndPage)
        assertEquals(10, state.songs.size)
        assertFalse(state.isLoading)
        assertNull(state.error)
    }

    @Test
    fun `loadNextPage appends items and updates loadedEndPage`() = runTest {
        val viewModel = ExploreViewModel(exploreRepository, coreRepository)
        advanceUntilIdle()

        coEvery {
            exploreRepository.getTrendingByNewestDirectly(10, 20, null, null, null)
        } returns Result.success(sampleSongs("page2", 10))

        viewModel.loadNextPage()
        advanceUntilIdle()

        val state = viewModel.uiState.value
        assertEquals(1, state.loadedStartPage)
        assertEquals(2, state.loadedEndPage)
        assertEquals(20, state.songs.size)
        coVerify { exploreRepository.getTrendingByNewestDirectly(10, 20, null, null, null) }
    }

    @Test
    fun `jumpToPage replaces current list and updates page bounds`() = runTest {
        val viewModel = ExploreViewModel(exploreRepository, coreRepository)
        advanceUntilIdle()

        val pageThreeSongs = sampleSongs("page3", 5)
        coEvery {
            exploreRepository.getTrendingByNewestDirectly(20, 30, null, null, null)
        } returns Result.success(pageThreeSongs)

        viewModel.jumpToPage(3)
        advanceUntilIdle()

        val state = viewModel.uiState.value
        assertEquals(pageThreeSongs, state.songs)
        assertEquals(3, state.loadedStartPage)
        assertEquals(3, state.loadedEndPage)
    }

    @Test
    fun `onSortOptionChanged switches repository calls to likes and views`() = runTest {
        val viewModel = ExploreViewModel(exploreRepository, coreRepository)
        advanceUntilIdle()

        viewModel.onSortOptionChanged(ExploreSortOption.BY_LIKES)
        advanceUntilIdle()

        assertEquals(ExploreSortOption.BY_LIKES, viewModel.uiState.value.sortOption)
        coVerify { exploreRepository.getCountByLikes(null, null, null) }
        coVerify { exploreRepository.getTrendingByLikesDirectly(0, 10, null, null, null) }

        viewModel.onSortOptionChanged(ExploreSortOption.BY_VIEWS)
        advanceUntilIdle()

        assertEquals(ExploreSortOption.BY_VIEWS, viewModel.uiState.value.sortOption)
        coVerify { exploreRepository.getCountByViews(null, null, null) }
        coVerify { exploreRepository.getTrendingByViewsDirectly(0, 10, null, null, null) }
    }

    @Test
    fun `onCategoryChanged toggles selected category and reloads data`() = runTest {
        val viewModel = ExploreViewModel(exploreRepository, coreRepository)
        advanceUntilIdle()

        viewModel.onCategoryChanged("cat_rock")
        advanceUntilIdle()

        assertEquals("cat_rock", viewModel.uiState.value.selectedCategoryId)
        coVerify { exploreRepository.getTrendingByNewestDirectly(0, 10, "cat_rock", null, null) }

        viewModel.onCategoryChanged("cat_rock")
        advanceUntilIdle()

        assertNull(viewModel.uiState.value.selectedCategoryId)
    }

    @Test
    fun `onSearchQueryChanged trims whitespace and converts blank query to null`() = runTest {
        val viewModel = ExploreViewModel(exploreRepository, coreRepository)
        advanceUntilIdle()

        viewModel.onSearchQueryChanged("  synthwave  ")
        advanceUntilIdle()

        assertEquals("synthwave", viewModel.uiState.value.searchQuery)
        coVerify { exploreRepository.getTrendingByNewestDirectly(0, 10, null, null, "synthwave") }

        viewModel.onSearchQueryChanged("   ")
        advanceUntilIdle()

        assertNull(viewModel.uiState.value.searchQuery)
    }

    @Test
    fun `onContainerHeightChanged recalculates pageSize and reloads page`() = runTest {
        val viewModel = ExploreViewModel(exploreRepository, coreRepository)
        advanceUntilIdle()

        viewModel.onContainerHeightChanged(360f)
        advanceUntilIdle()

        assertEquals(5, viewModel.uiState.value.pageSize)
        assertEquals(5, viewModel.uiState.value.totalPages)
        coVerify { exploreRepository.getTrendingByNewestDirectly(0, 5, null, null, null) }
    }

    @Test
    fun `repository failure exposes error message and clears loading state`() = runTest {
        coEvery {
            exploreRepository.getTrendingByNewestDirectly(any(), any(), any(), any(), any())
        } returns Result.failure(IllegalStateException("Network unavailable"))

        val viewModel = ExploreViewModel(exploreRepository, coreRepository)
        advanceUntilIdle()

        val state = viewModel.uiState.value
        assertFalse(state.isLoading)
        assertEquals("Network unavailable", state.error)
    }
}
