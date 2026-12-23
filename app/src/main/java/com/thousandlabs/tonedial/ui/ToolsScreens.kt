@file:OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)

package com.thousandlabs.tonedial.ui

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.thousandlabs.tonedial.data.*
import com.thousandlabs.tonedial.playback.AbLoop
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.abs
import kotlin.math.roundToInt

@Composable
private fun chipColors() = FilterChipDefaults.filterChipColors(selectedContainerColor = TdColors.AccentDim, selectedLabelColor = TdColors.Accent)

// ------------------------------------------------------------------
// Barre de défilement rapide
// ------------------------------------------------------------------

/** Poignée à droite d'une longue liste : on la fait glisser pour traverser la liste, avec un repère (lettre, mois…). */
@Composable
fun BoxScope.FastScrollBar(state: LazyListState, count: Int, label: (Int) -> String) {
    if (count < 40) return
    val scope = rememberCoroutineScope()
    val total by rememberUpdatedState(count)
    var dragging by remember { mutableStateOf(false) }
    var dragY by remember { mutableFloatStateOf(0f) }
    var shown by remember { mutableStateOf(false) }
    val scrolling = state.isScrollInProgress
    LaunchedEffect(scrolling, dragging) {
        if (scrolling || dragging) shown = true
        else { delay(1500); shown = false }
    }
    if (!shown) return
    val thumb = 52.dp
    val thumbPx = with(LocalDensity.current) { thumb.toPx() }
    BoxWithConstraints(Modifier.align(Alignment.CenterEnd).fillMaxHeight()) {
        val track by rememberUpdatedState((constraints.maxHeight - thumbPx).coerceAtLeast(1f))
        val listY by remember {
            derivedStateOf {
                val visible = state.layoutInfo.visibleItemsInfo.size
                val last = (total - visible).coerceAtLeast(1)
                (state.firstVisibleItemIndex.toFloat() / last).coerceIn(0f, 1f) * track
            }
        }
        val y = if (dragging) dragY else listY
        Row(
            Modifier.align(Alignment.TopEnd).offset { IntOffset(0, y.roundToInt()) }.height(thumb),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (dragging) {
                val index = ((dragY / track) * (total - 1)).roundToInt().coerceIn(0, total - 1)
                Text(
                    label(index),
                    style = MaterialTheme.typography.titleLarge,
                    color = TdColors.Background,
                    modifier = Modifier.clip(RoundedCornerShape(14.dp)).background(TdColors.Accent).padding(horizontal = 16.dp, vertical = 8.dp),
                )
                Spacer(Modifier.width(10.dp))
            }
            Box(
                Modifier
                    .width(28.dp)
                    .fillMaxHeight()
                    .pointerInput(Unit) {
                        detectVerticalDragGestures(
                            onDragStart = { dragY = listY; dragging = true },
                            onDragEnd = { dragging = false },
                            onDragCancel = { dragging = false },
                        ) { change, amount ->
                            change.consume()
                            dragY = (dragY + amount).coerceIn(0f, track)
                            val target = ((dragY / track) * (total - 1)).roundToInt()
                            scope.launch { state.scrollToItem(target) }
                        }
                    },
                contentAlignment = Alignment.CenterEnd,
            ) {
                Box(
                    Modifier
                        .padding(end = 4.dp)
                        .width(6.dp)
                        .fillMaxHeight()
                        .clip(RoundedCornerShape(3.dp))
                        .background(if (dragging) TdColors.Accent else TdColors.TextDim.copy(alpha = 0.7f))
                )
            }
        }
    }
}

/** Repère affiché pendant le défilement rapide, selon le tri de la liste. */
fun fastScrollLabel(song: Song, sort: SongSort): String {
    fun letter(t: String) = searchFold(t).trim().firstOrNull()?.let { if (it.isLetter()) it.uppercase() else "#" } ?: "#"
    return when (sort) {
        SongSort.TITLE -> letter(song.title)
        SongSort.ARTIST -> letter(song.artist)
        SongSort.ALBUM -> letter(song.album)
        SongSort.DATE_ADDED -> java.text.SimpleDateFormat("MMM yyyy", java.util.Locale.FRENCH).format(java.util.Date(song.dateAdded * 1000L))
        SongSort.DURATION -> formatDuration(song.duration)
    }
}

// ------------------------------------------------------------------
// Répéter un passage (A-B)
// ------------------------------------------------------------------

@Composable
fun AbButton(ui: PlayerUi) {
    val enabled by Features.abRepeat.state.collectAsStateWithLifecycle()
    val id = ui.currentId
    if (!enabled || id == null) return
    val state by AbLoop.state.collectAsStateWithLifecycle()
    val s = state?.takeIf { it.songId == id }
    val b = s?.b
    Text(
        when {
            s == null -> "A-B"
            b == null -> "A ${formatDuration(s.a)} : appuyez pour B"
            else -> "Boucle ${formatDuration(s.a)} à ${formatDuration(b)}"
        },
        style = MaterialTheme.typography.bodySmall,
        fontWeight = FontWeight.Medium,
        color = if (s != null) TdColors.Accent else TdColors.TextDim,
        modifier = Modifier
            .clip(RoundedCornerShape(10.dp))
            .background(if (s != null) TdColors.AccentDim else TdColors.SurfaceHigh.copy(alpha = 0.6f))
            .clickable(onClickLabel = "Répéter un passage") { AbLoop.press(id, ui.positionMs, ui.durationMs) }
            .padding(horizontal = 12.dp, vertical = 5.dp),
    )
}

// ------------------------------------------------------------------
// Début et fin d'un titre
// ------------------------------------------------------------------

@Composable
fun TrimDialog(vm: MainViewModel, song: Song, onDismiss: () -> Unit) {
    val player by vm.player.collectAsStateWithLifecycle()
    val saved = remember { TrackPrefs.trim(song.id) }
    val total = song.duration.coerceAtLeast(2000L)
    var start by remember { mutableLongStateOf((saved?.start ?: 0L).coerceIn(0L, total - 1000)) }
    var end by remember { mutableLongStateOf((saved?.end?.takeIf { it > 0 } ?: total).coerceIn(start + 1000, total)) }
    val current = player.currentId == song.id
    fun setStart(v: Long) { start = v.coerceIn(0L, end - 1000) }
    fun setEnd(v: Long) { end = v.coerceIn(start + 1000, total) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Début et fin de lecture") },
        text = {
            Column {
                Text(
                    "Pour sauter une intro ou couper une fin trop longue de « ${song.title} ». Le fichier n'est pas modifié et les paroles restent calées.",
                    style = MaterialTheme.typography.bodySmall, color = TdColors.TextDim,
                )
                Spacer(Modifier.height(8.dp))
                RangeSlider(
                    value = start.toFloat()..end.toFloat(),
                    onValueChange = { r ->
                        val s = r.start.toLong()
                        val e = r.endInclusive.toLong()
                        if (e - s >= 1000) { start = s.coerceAtLeast(0L); end = e.coerceAtMost(total) }
                    },
                    valueRange = 0f..total.toFloat(),
                    colors = SliderDefaults.colors(thumbColor = TdColors.Accent, activeTrackColor = TdColors.Accent, inactiveTrackColor = TdColors.Divider),
                )
                TrimRow("Début", start, current, { setStart(start + it) }, { setStart(player.positionMs) })
                TrimRow("Fin", end, current, { setEnd(end + it) }, { setEnd(player.positionMs) })
                if (!current) {
                    Text(
                        "Astuce : lancez le titre, puis rouvrez cette fenêtre pour utiliser le moment écouté.",
                        style = MaterialTheme.typography.bodySmall, color = TdColors.TextDim, modifier = Modifier.padding(top = 8.dp),
                    )
                }
                if (saved != null) {
                    TextButton(onClick = { vm.setTrim(song, 0L, 0L); onDismiss() }, contentPadding = PaddingValues(0.dp)) { Text("Relire le titre en entier") }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = { vm.setTrim(song, start, if (end >= total - 500) 0L else end); onDismiss() }) { Text("Enregistrer") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Annuler") } },
        containerColor = TdColors.Surface,
    )
}

@Composable
private fun TrimRow(label: String, value: Long, current: Boolean, onStep: (Long) -> Unit, onNow: () -> Unit) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text(label, style = MaterialTheme.typography.bodyMedium, color = TdColors.TextDim, modifier = Modifier.width(46.dp))
        IconButton(onClick = { onStep(-1000) }) { Icon(Icons.Outlined.Remove, "$label : une seconde plus tôt", modifier = Modifier.size(18.dp)) }
        Text(formatDuration(value), style = MaterialTheme.typography.titleMedium)
        IconButton(onClick = { onStep(1000) }) { Icon(Icons.Outlined.Add, "$label : une seconde plus tard", modifier = Modifier.size(18.dp)) }
        Spacer(Modifier.weight(1f))
        if (current) TextButton(onClick = onNow, contentPadding = PaddingValues(horizontal = 6.dp)) { Text("Maintenant") }
    }
}

// ------------------------------------------------------------------
// Autres versions d'une chanson
// ------------------------------------------------------------------

private sealed interface VersionsState {
    data object Idle : VersionsState
    data object Loading : VersionsState
    data object Offline : VersionsState
    data class Done(val list: List<SongVersion>) : VersionsState
}

@Composable
fun VersionsScreen(vm: MainViewModel, nav: Nav, songId: Long?, initial: String) {
    val context = LocalContext.current
    val focus = LocalFocusManager.current
    val songs by vm.songs.collectAsStateWithLifecycle()
    var text by remember { mutableStateOf(initial) }
    var state by remember { mutableStateOf<VersionsState>(VersionsState.Idle) }
    var request by remember { mutableStateOf<VersionSearch.Query?>(null) }
    var attempt by remember { mutableIntStateOf(0) }
    var kind by remember { mutableStateOf<VersionKind?>(null) }
    var picked by remember { mutableStateOf<SongVersion?>(null) }
    var owned by remember { mutableStateOf<Map<SongVersion, Song>>(emptyMap()) }

    fun submit() {
        focus.clearFocus()
        if (text.isBlank()) return
        // texte inchangé : on garde l'artiste connu, qui permet de reconnaître les reprises
        val same = request?.takeIf { it.text == text.trim() }
        request = same ?: VersionSearch.Query(text.trim())
        attempt++
    }

    LaunchedEffect(Unit) {
        val song = songId?.let { vm.songMap.value[it] }
        if (song != null) {
            state = VersionsState.Loading
            val q = VersionSearch.queryFor(song)
            text = q.text
            request = q
        } else if (initial.isNotBlank()) request = VersionSearch.Query(initial)
    }
    LaunchedEffect(request, attempt) {
        val q = request ?: return@LaunchedEffect
        state = VersionsState.Loading
        kind = null
        val found = VersionSearch.search(q)
        state = if (found == null) VersionsState.Offline else VersionsState.Done(found)
    }
    // versions déjà présentes sur le téléphone : même titre, durée à 4 secondes près
    val done = state as? VersionsState.Done
    LaunchedEffect(done, songs) {
        val list = done?.list ?: return@LaunchedEffect
        owned = withContext(Dispatchers.Default) {
            // un remix ou un instrumental ne doit pas passer pour l'original
            fun kindOf(t: String) = VersionSearch.classify(t, "", "", null)
            val library = songs.map { it to CoverSearch.norm(it.title + " " + it.artist + " " + it.path.substringAfterLast('/')).split(' ').toSet() }
            val m = HashMap<SongVersion, Song>()
            for (v in list) {
                val words = CoverSearch.norm(v.title + " " + v.artist).split(' ').filter { it.isNotBlank() }
                if (words.isEmpty()) continue
                library.firstOrNull { (s, w) -> abs(s.duration - v.durationMs) <= 4000 && w.containsAll(words) && (kindOf(s.title) == kindOf(v.title) || kindOf(s.path.substringAfterLast('/').substringBeforeLast('.')) == kindOf(v.title)) }?.let { m[v] = it.first }
            }
            m
        }
    }

    fun open(url: String) {
        runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
            .onFailure { vm.notify("Aucune appli pour ouvrir ce lien") }
    }

    Column(Modifier.fillMaxSize()) {
        BackTopBar("Versions en ligne", nav.back)
        OutlinedTextField(
            value = text,
            onValueChange = { text = it },
            singleLine = true,
            placeholder = { Text("Artiste et titre") },
            leadingIcon = { Icon(Icons.Outlined.TravelExplore, null) },
            trailingIcon = { IconButton(onClick = { submit() }) { Icon(Icons.Outlined.Search, "Chercher") } },
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
            keyboardActions = KeyboardActions(onSearch = { submit() }),
            shape = RoundedCornerShape(24.dp),
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
        )
        when (val s = state) {
            VersionsState.Idle -> EmptyState(Icons.Outlined.TravelExplore, "Toutes les versions d'une chanson", "Tapez un titre pour voir l'original, les lives, les remix et les reprises.")
            VersionsState.Loading -> Box(Modifier.fillMaxWidth().padding(48.dp), contentAlignment = Alignment.Center) { CircularProgressIndicator(color = TdColors.Accent) }
            VersionsState.Offline -> Column(horizontalAlignment = Alignment.CenterHorizontally) {
                EmptyState(Icons.Outlined.CloudOff, "Recherche impossible", "Vérifiez la connexion Internet, puis réessayez.")
                TextButton(onClick = { submit() }) { Text("Réessayer") }
            }
            is VersionsState.Done -> {
                if (s.list.isEmpty()) {
                    EmptyState(Icons.Outlined.SearchOff, "Aucune version trouvée", "Essayez avec seulement l'artiste et le titre.")
                    return@Column
                }
                val kinds = remember(s) { VersionKind.entries.filter { k -> s.list.any { it.kind == k } } }
                if (kinds.size > 1) {
                    FlowRow(Modifier.padding(horizontal = 16.dp, vertical = 6.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FilterChip(kind == null, { kind = null }, { Text("Tout (${s.list.size})") }, colors = chipColors())
                        kinds.forEach { k ->
                            FilterChip(kind == k, { kind = k }, { Text("${k.label} (${s.list.count { it.kind == k }})") }, colors = chipColors())
                        }
                    }
                }
                LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(vertical = 8.dp)) {
                    items(s.list.filter { kind == null || it.kind == kind }) { v ->
                        Row(
                            Modifier.fillMaxWidth().clickable { picked = v }.padding(horizontal = 16.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Artwork(v.cover, size = 52.dp)
                            Spacer(Modifier.width(14.dp))
                            Column(Modifier.weight(1f)) {
                                Text(v.title, maxLines = 2, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Medium)
                                Text("${v.artist} · ${formatDuration(v.durationMs)}", maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodySmall, color = TdColors.TextDim)
                                Text(
                                    v.kind.label + if (owned.containsKey(v)) " · Sur votre téléphone" else "",
                                    style = MaterialTheme.typography.bodySmall, color = TdColors.Accent,
                                )
                            }
                            if (owned.containsKey(v)) Icon(Icons.Outlined.CheckCircle, "Sur votre téléphone", tint = TdColors.Accent, modifier = Modifier.size(20.dp))
                        }
                    }
                    item {
                        Text(
                            "Catalogue Deezer. Tone Dial ne télécharge rien : la version choisie s'ouvre dans l'appli d'écoute.",
                            style = MaterialTheme.typography.bodySmall, color = TdColors.TextDim, modifier = Modifier.padding(horizontal = 20.dp, vertical = 12.dp),
                        )
                    }
                }
            }
        }
    }

    picked?.let { v ->
        val q = Uri.encode("${v.artist} ${v.title}")
        AlertDialog(
            onDismissRequest = { picked = null },
            title = { Text(v.title, maxLines = 2, overflow = TextOverflow.Ellipsis) },
            text = {
                Column {
                    Text(listOf(v.artist, v.album, formatDuration(v.durationMs)).filter { it.isNotBlank() }.joinToString(" · "), style = MaterialTheme.typography.bodySmall, color = TdColors.TextDim)
                    owned[v]?.let { s ->
                        ListItemRow(Icons.Outlined.PlayArrow, "Lire sur le téléphone", subtitle = s.title, tint = TdColors.Accent, onClick = { vm.playFromList(listOf(s), 0); picked = null })
                    }
                    ListItemRow(Icons.Outlined.SmartDisplay, "Écouter sur YouTube", onClick = { open("https://www.youtube.com/results?search_query=$q"); picked = null })
                    ListItemRow(Icons.Outlined.GraphicEq, "Écouter sur Spotify", onClick = { open("https://open.spotify.com/search/$q"); picked = null })
                    v.link?.let { l -> ListItemRow(Icons.Outlined.Equalizer, "Ouvrir dans Deezer", onClick = { open(l); picked = null }) }
                }
            },
            confirmButton = { TextButton(onClick = { picked = null }) { Text("Fermer") } },
            containerColor = TdColors.Surface,
        )
    }
}

// ------------------------------------------------------------------
// Playlists intelligentes
// ------------------------------------------------------------------

@Composable
fun SmartDetailScreen(vm: MainViewModel, nav: Nav, id: Long) {
    val list by SmartPlaylists.list.collectAsStateWithLifecycle()
    val songsAll by vm.songs.collectAsStateWithLifecycle()
    val favorites by vm.favorites.collectAsStateWithLifecycle()
    val p = list.firstOrNull { it.id == id } ?: return
    // recalculée à l'ouverture et quand la bibliothèque, les favoris ou les critères changent, pas à chaque écoute
    val songs = remember(p, songsAll, favorites) { vm.smartSongs(p) }
    var menu by remember { mutableStateOf(false) }
    var confirm by remember { mutableStateOf(false) }
    if (confirm) {
        AlertDialog(
            onDismissRequest = { confirm = false },
            title = { Text("Supprimer la playlist ?") },
            text = { Text("« ${p.name} » sera supprimée. Vos fichiers de musique ne sont pas touchés.") },
            confirmButton = { TextButton(onClick = { confirm = false; nav.back(); SmartPlaylists.delete(id) }) { Text("Supprimer") } },
            dismissButton = { TextButton(onClick = { confirm = false }) { Text("Annuler") } },
            containerColor = TdColors.Surface,
        )
    }
    SongCollectionScreen(
        vm, nav, p.name, "${pluralTitles(songs.size)} · ${totalDuration(songs)}\n${p.describe()}",
        songs.firstOrNull()?.art(), Icons.Outlined.AutoAwesome, songs,
        emptyText = "Aucun titre ne correspond aux critères pour l'instant.",
        actions = {
            IconButton(onClick = { nav.go(Screen.SmartEdit(id)) }) { Icon(Icons.Outlined.Tune, "Modifier les critères") }
            Box {
                IconButton(onClick = { menu = true }) { Icon(Icons.Outlined.MoreVert, "Options") }
                DropdownMenu(expanded = menu, onDismissRequest = { menu = false }, containerColor = TdColors.SurfaceHigh) {
                    DropdownMenuItem(
                        text = { Text("Copier en playlist normale") }, leadingIcon = { Icon(Icons.Outlined.PlaylistAdd, null) },
                        enabled = songs.isNotEmpty(), onClick = { menu = false; vm.createPlaylist(p.name, songs) },
                    )
                    DropdownMenuItem(
                        text = { Text("Supprimer") }, leadingIcon = { Icon(Icons.Outlined.Delete, null) },
                        onClick = { menu = false; confirm = true },
                    )
                }
            }
        },
    )
}

@Composable
private fun NumberChips(title: String, options: List<Pair<Int, String>>, value: Int, onPick: (Int) -> Unit) {
    Text(title, style = MaterialTheme.typography.bodyMedium, color = TdColors.TextDim, modifier = Modifier.padding(top = 14.dp))
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        options.forEach { (v, label) -> FilterChip(value == v, { onPick(v) }, { Text(label) }, colors = chipColors()) }
    }
}

@Composable
fun SmartEditScreen(vm: MainViewModel, nav: Nav, id: Long) {
    val existing = remember { SmartPlaylists.list.value.firstOrNull { it.id == id } }
    var p by remember { mutableStateOf(existing ?: SmartPlaylist(System.currentTimeMillis(), "")) }
    val library by vm.songs.collectAsStateWithLifecycle()
    val folders by vm.folders.collectAsStateWithLifecycle()
    var folderMenu by remember { mutableStateOf(false) }
    val matching = remember(p, library) { vm.smartSongs(p).size }

    Column(Modifier.fillMaxSize().imePadding()) {
        BackTopBar(if (existing == null) "Playlist intelligente" else "Modifier les critères", nav.back) {
            TextButton(onClick = {
                SmartPlaylists.save(p.copy(name = p.name.trim().ifBlank { p.describe().take(40) }))
                nav.back()
            }) { Text("Enregistrer") }
        }
        Text(
            "${pluralTitles(matching)} correspondent actuellement",
            color = TdColors.Accent, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(horizontal = 20.dp, vertical = 4.dp),
        )
        LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(start = 20.dp, end = 20.dp, bottom = 32.dp)) {
            item {
                OutlinedTextField(
                    p.name, { p = p.copy(name = it) }, singleLine = true, label = { Text("Nom de la playlist") },
                    modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
                )
                OutlinedTextField(
                    p.text, { p = p.copy(text = it) }, singleLine = true, label = { Text("Titre, artiste ou album contient") },
                    supportingText = { Text("Plusieurs choix : séparez-les par des virgules (Eminem, NF, AJR)") },
                    modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
                )
                Row(Modifier.fillMaxWidth().clickable { p = p.copy(favoritesOnly = !p.favoritesOnly) }.padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text("Seulement mes favoris", modifier = Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge)
                    Switch(
                        p.favoritesOnly, { p = p.copy(favoritesOnly = it) },
                        colors = SwitchDefaults.colors(checkedTrackColor = TdColors.Accent, checkedThumbColor = TdColors.Background),
                    )
                }
                Text("Dossier", style = MaterialTheme.typography.bodyMedium, color = TdColors.TextDim, modifier = Modifier.padding(top = 14.dp))
                Box {
                    OutlinedButton(onClick = { folderMenu = true }) {
                        Icon(Icons.Outlined.Folder, null, modifier = Modifier.size(18.dp), tint = TdColors.Text)
                        Spacer(Modifier.width(8.dp))
                        Text(p.folder.substringAfterLast('/').ifBlank { "Tous les dossiers" }, color = TdColors.Text)
                    }
                    DropdownMenu(folderMenu, { folderMenu = false }, containerColor = TdColors.SurfaceHigh) {
                        DropdownMenuItem(text = { Text("Tous les dossiers") }, onClick = { p = p.copy(folder = ""); folderMenu = false })
                        folders.forEach { f -> DropdownMenuItem(text = { Text(f.name) }, onClick = { p = p.copy(folder = f.path); folderMenu = false }) }
                    }
                }
                NumberChips("Ajoutés au téléphone", listOf(0 to "Peu importe", 7 to "7 jours", 30 to "30 jours", 90 to "3 mois", 365 to "1 an"), p.addedDays) { p = p.copy(addedDays = it) }
                // -1 représente « jamais écoutés »
                NumberChips("Nombre d'écoutes", listOf(0 to "Peu importe", -1 to "Jamais écoutés", 1 to "1 ou plus", 5 to "5 ou plus", 20 to "20 ou plus"), if (p.neverPlayed) -1 else p.minPlays) {
                    p = p.copy(neverPlayed = it == -1, minPlays = it.coerceAtLeast(0))
                }
                NumberChips("Pas écoutés depuis", listOf(0 to "Peu importe", 7 to "7 jours", 30 to "30 jours", 90 to "3 mois"), p.notPlayedDays) { p = p.copy(notPlayedDays = it) }
                NumberChips("Durée minimale", listOf(0 to "Aucune", 2 to "2 min", 4 to "4 min", 10 to "10 min", 30 to "30 min"), p.minMinutes) { p = p.copy(minMinutes = it) }
                NumberChips("Durée maximale", listOf(0 to "Aucune", 2 to "2 min", 4 to "4 min", 6 to "6 min", 10 to "10 min"), p.maxMinutes) { p = p.copy(maxMinutes = it) }
                NumberChips("Ordre", SmartSort.entries.map { it.ordinal to it.label }, p.sort.ordinal) { p = p.copy(sort = SmartSort.entries[it]) }
                NumberChips("Nombre maximum de titres", listOf(0 to "Sans limite", 25 to "25", 50 to "50", 100 to "100"), p.limit) { p = p.copy(limit = it) }
            }
        }
    }
}
