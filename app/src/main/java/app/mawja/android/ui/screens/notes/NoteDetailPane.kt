package app.mawja.android.ui.screens.notes

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.EditNote
import androidx.compose.material.icons.rounded.AccountCircle
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.PlayCircle
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.mawja.android.R
import app.mawja.android.data.notes.Note
import app.mawja.android.data.notes.NoteKind
import app.mawja.android.data.notes.NoteMoments
import app.mawja.android.data.ratings.RatingKind
import app.mawja.android.data.ratings.RatingSubject
import app.mawja.android.ui.components.layout.mawjaBottomContentPadding
import app.mawja.android.ui.components.shared.ChannelAvatarImage
import app.mawja.android.ui.components.shared.DurationBadge
import app.mawja.android.ui.components.shared.MawjaActionButtonPair
import app.mawja.android.ui.components.shared.MawjaNavRow
import app.mawja.android.ui.components.shared.MawjaPairAction
import app.mawja.android.ui.components.shared.MawjaRowGroup
import app.mawja.android.ui.components.shared.MawjaSectionHeader
import app.mawja.android.ui.components.shared.VideoThumbnailImage
import app.mawja.android.ui.components.shared.mawjaRowGroupShape
import app.mawja.android.ui.components.shared.rememberNoteText
import app.mawja.android.ui.components.shared.rating.RatingBar
import app.mawja.android.ui.components.shared.rating.sharedRatingsViewModel
import app.mawja.android.utils.formatDurationMillis

private val TwoColumnMinWidth = 720.dp
private val ChannelAvatarLarge = 96.dp
private val ChannelAvatarSmall = 36.dp

/** [MawjaRowGroup] insets its rows by this much, so everything else in the pane does too. */
private val ContentInset = 12.dp

/**
 * One note, read in full: what it is about, a row per time it mentions, and the text with every
 * time a link. Wide enough, the picture and the text sit side by side. Its menu is in the top bar.
 */
@Composable
internal fun NoteDetailPane(
    note: Note,
    onPlay: (startPositionMs: Long?) -> Unit,
    onOpenChannel: (String) -> Unit,
    onEdit: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val isVideo = note.kind == NoteKind.Video
    val durationMs = (note.subject?.durationSeconds ?: 0) * 1000L
    val moments = remember(note.text, durationMs) { if (isVideo) NoteMoments.timeline(note.text, durationMs) else emptyList() }
    BoxWithConstraints(modifier = modifier.fillMaxSize()) {
        val twoColumns = maxWidth >= TwoColumnMinWidth
        val scroll = rememberScrollState()
        val padded =
            Modifier
                .verticalScroll(scroll)
                .padding(start = 4.dp, end = 4.dp, top = 8.dp, bottom = mawjaBottomContentPadding())
        if (twoColumns) {
            Row(modifier = padded, horizontalArrangement = Arrangement.spacedBy(24.dp)) {
                Column(modifier = Modifier.weight(1f)) {
                    NoteSubjectHeader(note, onPlay, onOpenChannel, onEdit)
                }
                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    NoteBody(note, moments, durationMs, onPlay)
                }
            }
        } else {
            Column(modifier = padded.widthIn(max = TwoColumnMinWidth), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                NoteSubjectHeader(note, onPlay, onOpenChannel, onEdit)
                NoteBody(note, moments, durationMs, onPlay)
            }
        }
    }
}

@Composable
private fun NoteSubjectHeader(
    note: Note,
    onPlay: (Long?) -> Unit,
    onOpenChannel: (String) -> Unit,
    onEdit: () -> Unit,
) {
    val isVideo = note.kind == NoteKind.Video
    val channelId = if (isVideo) note.subject?.channelId?.takeIf { it.isNotBlank() } else note.targetId
    Column(modifier = Modifier.padding(horizontal = ContentInset), verticalArrangement = Arrangement.spacedBy(16.dp)) {
        if (isVideo) VideoHero(note, onPlay, onOpenChannel) else ChannelHero(note)
        val edit = MawjaPairAction(Icons.Outlined.EditNote, stringResource(R.string.note_edit), onEdit)
        when {
            isVideo -> {
                MawjaActionButtonPair(MawjaPairAction(Icons.Rounded.PlayArrow, stringResource(R.string.resume)) { onPlay(null) }, edit)
            }

            channelId != null -> {
                MawjaActionButtonPair(
                    MawjaPairAction(Icons.Rounded.AccountCircle, stringResource(R.string.note_open_channel)) { onOpenChannel(channelId) },
                    edit,
                )
            }
        }
        if (isVideo) NoteRating(note)
    }
}

/** The viewer's own rating of the noted video (#152), under its actions. */
@Composable
private fun NoteRating(note: Note) {
    val viewModel = sharedRatingsViewModel()
    val ratings by viewModel.ratings.collectAsStateWithLifecycle()
    val stars = ratings[RatingKind.Video.idFor(note.targetId)]?.stars ?: 0
    val subject =
        note.subject?.let {
            RatingSubject(title = it.title, subtitle = it.channelName, thumbnailUrl = it.thumbnailUrl, durationSeconds = it.durationSeconds)
        }
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(
            text = stringResource(R.string.rating_my_rating),
            style = MaterialTheme.typography.titleSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        RatingBar(stars = stars, onRate = { viewModel.setRating(RatingKind.Video, note.targetId, it, subject) })
    }
}

@Composable
private fun VideoHero(
    note: Note,
    onPlay: (Long?) -> Unit,
    onOpenChannel: (String) -> Unit,
) {
    val subject = note.subject
    Box(
        modifier =
            Modifier
                .fillMaxWidth()
                .aspectRatio(16f / 9f)
                .clip(MaterialTheme.shapes.large)
                .background(MaterialTheme.colorScheme.surfaceContainerHighest)
                .clickable { onPlay(null) },
    ) {
        VideoThumbnailImage(
            videoId = note.targetId,
            model = subject?.thumbnailUrl,
            contentDescription = null,
            modifier = Modifier.fillMaxSize(),
            contentScale = ContentScale.Crop,
        )
        subject?.durationSeconds?.takeIf { it > 0 }?.let { seconds ->
            DurationBadge(seconds = seconds, modifier = Modifier.align(Alignment.BottomEnd).padding(8.dp))
        }
    }
    Text(
        text = subject?.title ?: stringResource(R.string.note_unknown_video),
        style = MaterialTheme.typography.titleLarge,
    )
    if (!subject?.channelName.isNullOrBlank()) {
        val channelId = subject.channelId.takeIf { it.isNotBlank() }
        Row(
            modifier =
                Modifier
                    .clip(MaterialTheme.shapes.small)
                    .clickable(enabled = channelId != null) { channelId?.let(onOpenChannel) }
                    .padding(vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            ChannelAvatarImage(
                url = subject.channelAvatarUrl.takeIf { it.isNotBlank() },
                contentDescription = null,
                modifier = Modifier.size(ChannelAvatarSmall).clip(CircleShape),
            )
            Text(text = subject.channelName, style = MaterialTheme.typography.titleMedium)
        }
    }
}

/** The avatar with the channel's name, handle and subscribers beside it. */
@Composable
private fun ChannelHero(note: Note) {
    val subject = note.subject
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(20.dp)) {
        ChannelAvatarImage(
            url = subject?.thumbnailUrl,
            contentDescription = null,
            modifier = Modifier.size(ChannelAvatarLarge).clip(CircleShape),
        )
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(
                text = subject?.title ?: stringResource(R.string.note_channel_note),
                style = MaterialTheme.typography.titleLarge,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = subject?.channelHandle?.takeIf { it.isNotBlank() } ?: note.targetId,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            subject?.subscriberCountText?.takeIf { it.isNotBlank() }?.let { subscribers ->
                Text(text = subscribers, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}

/** The open note's actions, for the top bar's trailing edge. */
@Composable
internal fun NoteMenuButton(
    note: Note,
    onCopy: () -> Unit,
    onOpenChannel: (String) -> Unit,
    onDelete: () -> Unit,
) {
    var open by remember { mutableStateOf(false) }
    val channelId = if (note.kind == NoteKind.Video) note.subject?.channelId?.takeIf { it.isNotBlank() } else null
    Box {
        IconButton(onClick = { open = true }) {
            Icon(Icons.Rounded.MoreVert, contentDescription = stringResource(R.string.more_options))
        }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            DropdownMenuItem(
                text = { Text(stringResource(R.string.note_copy_text)) },
                leadingIcon = { Icon(Icons.Outlined.ContentCopy, contentDescription = null) },
                onClick = {
                    open = false
                    onCopy()
                },
            )
            if (channelId != null) {
                DropdownMenuItem(
                    text = { Text(stringResource(R.string.go_to_channel)) },
                    leadingIcon = { Icon(Icons.Rounded.AccountCircle, contentDescription = null) },
                    onClick = {
                        open = false
                        onOpenChannel(channelId)
                    },
                )
            }
            DropdownMenuItem(
                text = { Text(stringResource(R.string.delete)) },
                leadingIcon = { Icon(Icons.Outlined.Delete, contentDescription = null) },
                onClick = {
                    open = false
                    onDelete()
                },
            )
        }
    }
}

@Composable
private fun ColumnScope.NoteBody(
    note: Note,
    moments: List<app.mawja.android.data.notes.NoteMoment>,
    durationMs: Long,
    onPlay: (Long?) -> Unit,
) {
    if (moments.isNotEmpty()) {
        MawjaSectionHeader(stringResource(R.string.note_timestamps))
        MawjaRowGroup {
            moments.forEachIndexed { index, moment ->
                val time = formatDurationMillis(moment.positionMs)
                MawjaNavRow(
                    title = moment.label.ifBlank { time },
                    onClick = { onPlay(moment.positionMs) },
                    shape = mawjaRowGroupShape(index, moments.size),
                    leadingContent = { MomentTime(time) },
                    trailingContent = {
                        Icon(
                            imageVector = Icons.Rounded.PlayCircle,
                            contentDescription = stringResource(R.string.note_play_from, time),
                        )
                    },
                )
            }
        }
    }
    MawjaSectionHeader(stringResource(R.string.note_title))
    Surface(
        shape = MaterialTheme.shapes.large,
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        modifier =
            Modifier
                .fillMaxWidth()
                .padding(horizontal = ContentInset),
    ) {
        SelectionContainer(modifier = Modifier.padding(16.dp)) {
            Text(
                text =
                    rememberNoteText(
                        text = note.text,
                        linkColor = MaterialTheme.colorScheme.primary,
                        durationMs = durationMs,
                        onTimestampClick = if (note.kind == NoteKind.Video) onPlay else null,
                    ),
                style = MaterialTheme.typography.bodyLarge,
            )
        }
    }
    Text(
        text = editedLabel(note.updatedAt),
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(horizontal = ContentInset + 4.dp),
    )
}

@Composable
private fun MomentTime(time: String) {
    Surface(shape = CircleShape, color = MaterialTheme.colorScheme.primary, contentColor = MaterialTheme.colorScheme.onPrimary) {
        Text(
            text = time,
            style = MaterialTheme.typography.labelLarge,
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
        )
    }
}
