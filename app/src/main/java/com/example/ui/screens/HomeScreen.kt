package com.example.ui.screens

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.example.data.api.VideoItem
import com.example.ui.FeedUiState
import com.example.ui.components.ApiConfigurationEmptyState
import com.example.ui.components.CategoryFilterChipsRow
import com.example.ui.components.YouTubeVideoCard
import com.example.ui.theme.YouTubeRed

private val HOME_CATEGORIES =
  listOf("All", "New to you", "Music", "Gaming", "Tech", "Sports", "News")

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HomeScreen(
  state: FeedUiState,
  onSelectCategory: (String) -> Unit,
  onRefresh: () -> Unit,
  onVideoClick: (VideoItem) -> Unit,
  onMoreOptionsClick: (VideoItem) -> Unit,
  listState: LazyListState = rememberLazyListState(),
  modifier: Modifier = Modifier,
) {
  Column(modifier = modifier.fillMaxSize()) {
    CategoryFilterChipsRow(
      categories = HOME_CATEGORIES,
      selectedCategory = state.selectedCategory,
      onSelectCategory = onSelectCategory,
    )

    PullToRefreshBox(
      isRefreshing = state.isLoading && state.videos.isNotEmpty(),
      onRefresh = onRefresh,
      modifier = Modifier.fillMaxSize(),
    ) {
      when {
        state.isLoading && state.videos.isEmpty() -> {
          Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            CircularProgressIndicator(color = YouTubeRed)
          }
        }
        (state.errorMessage != null || state.configMessage != null) && state.videos.isEmpty() -> {
          Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            ApiConfigurationEmptyState(
              title = "Recommendations Unavailable",
              message = state.errorMessage ?: state.configMessage ?: "Check your internet connection and retry.",
              onRetryClick = onRefresh,
              onSignInClick = null,
            )
          }
        }
        state.videos.isEmpty() -> {
          Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Text(
              text = "No recommendations found for ${state.selectedCategory}. Pull to refresh.",
              style = MaterialTheme.typography.bodyMedium,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
              modifier = Modifier.padding(24.dp),
            )
          }
        }
        else -> {
          LazyColumn(
            state = listState,
            contentPadding = PaddingValues(bottom = 96.dp),
            modifier = Modifier.fillMaxSize().testTag("home_feed_list"),
          ) {
            items(
              items = state.videos,
              key = { it.id },
              contentType = { "video_card" },
            ) { video ->
              val clickVideo = remember(video.id, onVideoClick) { { onVideoClick(video) } }
              val clickMore =
                remember(video.id, onMoreOptionsClick) { { onMoreOptionsClick(video) } }
              YouTubeVideoCard(
                video = video,
                onClick = clickVideo,
                onMoreOptionsClick = clickMore,
                modifier = Modifier.fillMaxWidth(),
              )
            }
          }
        }
      }
    }
  }
}
