package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.NorthWest
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import com.example.data.api.VideoItem
import com.example.data.local.SearchHistoryEntity
import com.example.ui.SearchUiState
import com.example.ui.components.CategoryFilterChipsRow
import com.example.ui.components.YouTubeVideoCard
import com.example.ui.theme.YouTubeRed

private val SEARCH_FILTERS = listOf("All", "Videos", "Music")

@Composable
fun SearchScreen(
  state: SearchUiState,
  recentSearches: List<SearchHistoryEntity>,
  onQueryChange: (String) -> Unit,
  onSearchSubmit: (String) -> Unit,
  onSelectFilter: (String) -> Unit,
  onRemoveHistory: (String) -> Unit,
  onVideoClick: (VideoItem) -> Unit,
  onMoreOptionsClick: (VideoItem) -> Unit,
  onBack: () -> Unit,
  modifier: Modifier = Modifier,
) {
  BackHandler(onBack = onBack)
  val keyboardController = LocalSoftwareKeyboardController.current

  Surface(color = MaterialTheme.colorScheme.background, modifier = modifier.fillMaxSize()) {
    Column(modifier = Modifier.fillMaxSize()) {
      Row(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
      ) {
        IconButton(onClick = onBack, modifier = Modifier.testTag("search_back_button")) {
          Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
        }

        TextField(
          value = state.query,
          onValueChange = onQueryChange,
          placeholder = { Text("Search VeloTube") },
          singleLine = true,
          shape = RoundedCornerShape(24.dp),
          colors =
            TextFieldDefaults.colors(
              focusedIndicatorColor = Color.Transparent,
              unfocusedIndicatorColor = Color.Transparent,
              focusedContainerColor = MaterialTheme.colorScheme.surfaceVariant,
              unfocusedContainerColor = MaterialTheme.colorScheme.surfaceVariant,
            ),
          keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
          keyboardActions =
            KeyboardActions(
              onSearch = {
                keyboardController?.hide()
                onSearchSubmit(state.query)
              }
            ),
          trailingIcon = {
            Row {
              if (state.query.isNotEmpty()) {
                IconButton(onClick = { onQueryChange("") }) {
                  Icon(Icons.Filled.Close, contentDescription = "Clear search")
                }
              }
              IconButton(
                onClick = {
                  keyboardController?.hide()
                  onSearchSubmit(state.query)
                },
                modifier = Modifier.testTag("search_submit_button"),
              ) {
                Icon(Icons.Filled.Search, contentDescription = "Search")
              }
            }
          },
          modifier = Modifier.weight(1f).testTag("search_input"),
        )
      }

      CategoryFilterChipsRow(
        categories = SEARCH_FILTERS,
        selectedCategory = state.filter,
        onSelectCategory = onSelectFilter,
      )

      when {
        state.isSearching -> {
          Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            CircularProgressIndicator(color = YouTubeRed)
          }
        }
        state.configMessage != null -> {
          Box(modifier = Modifier.fillMaxSize().padding(24.dp), contentAlignment = Alignment.Center) {
            Text(
              text = state.configMessage,
              style = MaterialTheme.typography.bodyMedium,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
          }
        }
        state.errorMessage != null -> {
          Box(modifier = Modifier.fillMaxSize().padding(24.dp), contentAlignment = Alignment.Center) {
            Text(
              text = state.errorMessage,
              style = MaterialTheme.typography.bodyMedium,
              color = MaterialTheme.colorScheme.error,
            )
          }
        }
        state.results.isNotEmpty() -> {
          LazyColumn(
            contentPadding = PaddingValues(bottom = 96.dp),
            modifier = Modifier.fillMaxSize().testTag("search_results_list"),
          ) {
            items(
              items = state.results,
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
              )
            }
          }
        }
        else -> {
          LazyColumn(modifier = Modifier.fillMaxSize()) {
            items(
              items = recentSearches,
              key = { it.query },
              contentType = { "search_history_row" },
            ) { item ->
              Row(
                modifier =
                  Modifier.fillMaxWidth()
                    .clickable {
                      keyboardController?.hide()
                      onSearchSubmit(item.query)
                    }
                    .padding(horizontal = 16.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
              ) {
                Row(
                  verticalAlignment = Alignment.CenterVertically,
                  modifier = Modifier.weight(1f),
                ) {
                  Icon(
                    imageVector = Icons.Filled.History,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                  )
                  Spacer(modifier = Modifier.width(14.dp))
                  Text(text = item.query, style = MaterialTheme.typography.bodyLarge)
                }
                Row {
                  IconButton(onClick = { onQueryChange(item.query) }) {
                    Icon(Icons.Filled.NorthWest, contentDescription = "Fill query")
                  }
                  IconButton(onClick = { onRemoveHistory(item.query) }) {
                    Icon(Icons.Filled.Close, contentDescription = "Remove history")
                  }
                }
              }
            }
          }
        }
      }
    }
  }
}
