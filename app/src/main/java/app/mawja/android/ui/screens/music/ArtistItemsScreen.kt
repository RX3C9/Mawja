package app.mawja.android.ui.screens.music

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import app.mawja.android.R
import app.mawja.android.innertube.models.AlbumItem
import app.mawja.android.innertube.models.ArtistItem
import app.mawja.android.innertube.models.PlaylistItem
import app.mawja.android.innertube.models.SongItem
import app.mawja.android.innertube.models.YTItem
import app.mawja.android.ui.components.layout.mawjaBottomContentPadding
import app.mawja.android.ui.components.layout.topbar.MawjaTopBar
import app.mawja.android.ui.components.music.item.MusicCardOverflowButton
import app.mawja.android.ui.components.music.item.MusicCollectionCard
import app.mawja.android.ui.components.music.item.MusicTrackItem
import app.mawja.android.ui.components.music.sheet.LocalMusicMenus
import app.mawja.android.ui.components.music.sheet.toCollectionActionItem
import app.mawja.android.ui.components.shared.MawjaFeedProgress
import app.mawja.android.ui.components.shared.MawjaLoadingIndicator
import app.mawja.android.ui.components.shared.mawjaArtistShape

private val GridCellMinWidth = 150.dp
private const val LOAD_MORE_THRESHOLD = 5

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ArtistItemsScreen(
    browseId: String,
    params: String?,
    onBackClick: () -> Unit,
    onTrackClick: (SongItem) -> Unit,
    onAlbumClick: (String) -> Unit,
    onArtistClick: (String) -> Unit,
    onPlaylistClick: (String) -> Unit,
    viewModel: MusicViewModel = sharedMusicViewModel(),
) {
    val uiState by viewModel.uiState.collectAsState()
    val artistItemsPage = uiState.artistItemsPage
    val isLoading = uiState.isArtistItemsLoading
    val isMoreLoading = uiState.isMoreLoading
    val musicMenus = LocalMusicMenus.current

    LaunchedEffect(browseId, params) {
        viewModel.loadArtistItems(browseId, params)
    }

    val lazyListState = rememberLazyListState()
    val lazyGridState = rememberLazyGridState()

    fun loadMoreIfNearEnd(lastVisibleIndex: Int?) {
        if (lastVisibleIndex != null && artistItemsPage != null && artistItemsPage.continuation != null && !isMoreLoading &&
            lastVisibleIndex >= artistItemsPage.items.size - LOAD_MORE_THRESHOLD
        ) {
            viewModel.loadMoreArtistItems()
        }
    }

    LaunchedEffect(lazyListState) {
        snapshotFlow {
            lazyListState.layoutInfo.visibleItemsInfo
                .lastOrNull()
                ?.index
        }.collect { index -> loadMoreIfNearEnd(index) }
    }

    LaunchedEffect(lazyGridState) {
        snapshotFlow {
            lazyGridState.layoutInfo.visibleItemsInfo
                .lastOrNull()
                ?.index
        }.collect { index -> loadMoreIfNearEnd(index) }
    }

    Scaffold(
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        topBar = {
            MawjaTopBar(
                title = artistItemsPage?.title ?: "",
                onBack = onBackClick,
            )
        },
    ) { padding ->
        Box(
            modifier =
                Modifier
                    .padding(padding)
                    .fillMaxSize(),
        ) {
            if (isLoading) {
                MawjaLoadingIndicator()
            } else if (artistItemsPage != null) {
                if (artistItemsPage.items.firstOrNull() is SongItem) {
                    LazyColumn(
                        state = lazyListState,
                        contentPadding = PaddingValues(bottom = mawjaBottomContentPadding()),
                    ) {
                        items(artistItemsPage.items, key = { it.id }) { item ->
                            if (item is SongItem) {
                                val track = convertSongToMusicTrack(item)
                                MusicTrackItem(
                                    track = track,
                                    isDownloaded = uiState.downloadedTrackIds.contains(track.videoId),
                                    onClick = { onTrackClick(item) },
                                    onLongClick = { musicMenus.openSong(track) },
                                    onMenuClick = { musicMenus.openSong(track) },
                                )
                            }
                        }
                        if (isMoreLoading) {
                            item(key = "more_loading") { MawjaFeedProgress() }
                        }
                    }
                } else {
                    val artistShape = mawjaArtistShape()
                    LazyVerticalGrid(
                        columns = GridCells.Adaptive(GridCellMinWidth),
                        state = lazyGridState,
                        contentPadding = PaddingValues(start = 16.dp, top = 16.dp, end = 16.dp, bottom = mawjaBottomContentPadding()),
                        verticalArrangement = Arrangement.spacedBy(16.dp),
                        horizontalArrangement = Arrangement.spacedBy(16.dp),
                    ) {
                        items(artistItemsPage.items, key = { it.id }) { item ->
                            val onAction: (() -> Unit)? =
                                when (item) {
                                    is AlbumItem, is PlaylistItem -> ({ item.toCollectionActionItem()?.let(musicMenus::openCollection) })
                                    else -> null
                                }
                            MusicCollectionCard(
                                title = item.title,
                                subtitle = item.cardSubtitle(),
                                thumbnailUrl = item.thumbnail,
                                fillMaxWidth = true,
                                shape = if (item is ArtistItem) artistShape else MaterialTheme.shapes.large,
                                horizontalAlignment = if (item is ArtistItem) Alignment.CenterHorizontally else Alignment.Start,
                                onLongClick = onAction,
                                trailingContent = onAction?.let { action -> { MusicCardOverflowButton(onClick = action) } },
                                onClick = {
                                    when (item) {
                                        is AlbumItem -> onAlbumClick(item.id)
                                        is ArtistItem -> onArtistClick(item.id)
                                        is PlaylistItem -> onPlaylistClick(item.id)
                                        is SongItem -> onTrackClick(item)
                                    }
                                },
                            )
                        }
                        if (isMoreLoading) {
                            item(key = "more_loading") { MawjaFeedProgress() }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun YTItem.cardSubtitle(): String =
    when (this) {
        is AlbumItem -> {
            val artistOrAlbum = artists?.firstOrNull()?.name ?: stringResource(R.string.album_label)
            stringResource(R.string.year_artist_template, year ?: "", artistOrAlbum)
        }

        is ArtistItem -> {
            stringResource(R.string.subtitle_artist)
        }

        is PlaylistItem -> {
            stringResource(R.string.subtitle_playlist_template, author?.name ?: "")
        }

        is SongItem -> {
            artists.joinToString { it.name }
        }
    }
