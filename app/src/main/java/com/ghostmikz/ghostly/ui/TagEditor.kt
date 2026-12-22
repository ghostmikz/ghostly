// The form is modelled on ReChord's LocalTagEditorDialog
// (https://github.com/dabestakoh/ReChord, GPLv3).
package com.ghostmikz.ghostly.ui

import android.app.Activity
import android.os.Build
import android.provider.MediaStore
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.ghostmikz.ghostly.data.Song
import com.ghostmikz.ghostly.data.TagWriter
import com.ghostmikz.ghostly.data.TagWriter.Field
import kotlinx.coroutines.DelicateCoroutinesApi
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.GlobalScope
import kotlinx.coroutines.launch

/**
 * The open tag form, from any song menu. Kept here rather than in the composition:
 * a dark-mode switch while Android's "Allow?" prompt is up rebuilds the screen, and
 * the edits must still be there when the answer comes back.
 */
object TagEditing {
    var song by mutableStateOf<Song?>(null)
        private set

    /** The file's tags as read, or null while they are being read. */
    var original by mutableStateOf<Map<Field, String>?>(null)
    val values = mutableStateMapOf<Field, String>()
    var saving by mutableStateOf(false)

    fun open(newSong: Song) {
        values.clear()
        original = null
        saving = false
        song = newSong
    }

    fun close() {
        song = null
    }
}

private val LABELS = listOf(
    Field.TITLE to "Title",
    Field.ARTIST to "Artist",
    Field.ALBUM to "Album",
    Field.ALBUM_ARTIST to "Album artist",
    Field.TRACK to "Track",
    Field.DISC to "Disc",
    Field.GENRE to "Genre",
    Field.YEAR to "Year",
)

private val NUMBERS = setOf(Field.TRACK, Field.DISC, Field.YEAR)

/** The tag form, drawn once at the top of the app; opens when [TagEditing.song] is set. */
@Composable
fun TagEditorHost() {
    val song = TagEditing.song ?: return
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) return
    val context = LocalContext.current
    val values = TagEditing.values
    val original = TagEditing.original
    val saving = TagEditing.saving
    LaunchedEffect(song.id) {
        if (TagEditing.original != null) return@LaunchedEffect
        val read = TagWriter.read(context, song)
        if (TagEditing.song?.id != song.id) return@LaunchedEffect
        values.putAll(read)
        TagEditing.original = read
    }

    fun close() = TagEditing.close()

    fun changes(): Map<Field, String> {
        val before = original ?: return emptyMap()
        return LABELS.map { it.first }.filter { (values[it] ?: "").trim() != (before[it] ?: "").trim() }
            .associateWith { (values[it] ?: "").trim() }
    }
    val grant = rememberLauncherForActivityResult(ActivityResultContracts.StartIntentSenderForResult()) { result ->
        if (result.resultCode !=
            Activity.RESULT_OK
        ) {
            TagEditing.saving = false
            return@rememberLauncherForActivityResult
        }
        val edits = changes()
        if (edits.isEmpty()) {
            TagEditing.saving = false
            return@rememberLauncherForActivityResult
        }
        // Not the screen's scope: a write started must finish even if the screen is rebuilt.
        @OptIn(DelicateCoroutinesApi::class)
        GlobalScope.launch(Dispatchers.Main) {
            val ok = TagWriter.save(context.applicationContext, song, edits)
            QueueNotice.show(if (ok) "Tags saved" else "Could not change this file")
            TagEditing.saving = false
            if (ok && TagEditing.song?.id == song.id) close()
        }
    }

    AlertDialog(
        onDismissRequest = { if (!saving) close() },
        containerColor = GhostlyColors.Card,
        title = { Text("Edit tags", color = GhostlyColors.Text) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (original == null) {
                    Text("Reading the file...", color = GhostlyColors.TextSecondary)
                } else {
                    @Composable
                    fun field(target: Field, label: String, modifier: Modifier = Modifier.fillMaxWidth()) =
                        OutlinedTextField(
                            value = values[target] ?: "",
                            onValueChange = { v ->
                                values[target] = if (target in NUMBERS) v.filter(Char::isDigit).take(4) else v
                            },
                            label = { Text(label) },
                            singleLine = true,
                            modifier = modifier,
                            enabled = !saving,
                            keyboardOptions = if (target in
                                NUMBERS
                            ) {
                                KeyboardOptions(keyboardType = KeyboardType.Number)
                            } else {
                                KeyboardOptions.Default
                            },
                            colors = OutlinedTextFieldDefaults.colors(
                                focusedBorderColor = GhostlyColors.Text,
                                cursorColor = GhostlyColors.Text,
                                focusedLabelColor = GhostlyColors.Text,
                                unfocusedLabelColor = GhostlyColors.TextSecondary,
                                focusedTextColor = GhostlyColors.Text,
                                unfocusedTextColor = GhostlyColors.Text,
                            ),
                        )
                    LABELS.filter { it.first !in NUMBERS && it.first != Field.GENRE }.forEach { (f, label) ->
                        field(f, label)
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        field(Field.TRACK, "Track", Modifier.weight(1f))
                        field(Field.DISC, "Disc", Modifier.weight(1f))
                        field(Field.YEAR, "Year", Modifier.weight(1f))
                    }
                    field(Field.GENRE, "Genre")
                    Text(
                        "Ghostly changes the file itself, so other apps see the new tags too.",
                        color = GhostlyColors.TextSecondary,
                    )
                }
            }
        },
        confirmButton = {
            TextButton(
                enabled = original != null && !saving && (values[Field.TITLE] ?: "").isNotBlank(),
                onClick = {
                    if (changes().isEmpty()) {
                        close()
                        return@TextButton
                    }
                    TagEditing.saving = true
                    // Android asks the user before an app may change a file it didn't make.
                    val request = MediaStore.createWriteRequest(context.contentResolver, listOf(song.uri))
                    grant.launch(IntentSenderRequest.Builder(request.intentSender).build())
                },
            ) { Text(if (saving) "Saving..." else "Save", color = GhostlyColors.Text) }
        },
        dismissButton = {
            TextButton(enabled = !saving, onClick = { close() }) { Text("Cancel", color = GhostlyColors.TextSecondary) }
        },
    )
}
