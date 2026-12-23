@file:OptIn(ExperimentalMaterial3Api::class)

package com.thousandlabs.tonedial.ui

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.thousandlabs.tonedial.data.Playlist
import com.thousandlabs.tonedial.data.Song
import com.thousandlabs.tonedial.data.art
import com.thousandlabs.tonedial.data.formatDuration
import kotlinx.coroutines.launch

sealed interface Screen {
    data object Home : Screen
    data class AlbumDetail(val id: Long) : Screen
    data class ArtistDetail(val name: String) : Screen
    data class FolderDetail(val path: String) : Screen
    data class PlaylistDetail(val id: Long) : Screen
    data class AddToPlaylist(val id: Long) : Screen
    data class Queue(val fromPlayer: Boolean) : Screen
    data object FolderFilter : Screen
    data object Stats : Screen
    data object MissingCovers : Screen
    data object OpeningsStatus : Screen
    data class ArtStatus(val tab: Int) : Screen
    data object HiddenSongs : Screen
    data object Duplicates : Screen
    data class AutoDetail(val kind: AutoList) : Screen
    data object Search : Screen
    data object Equalizer : Screen
    data object Settings : Screen
    data object Guide : Screen
    data object About : Screen
    data class AnimeDetail(val name: String) : Screen
    data object Recap : Screen
    data class Versions(val songId: Long?, val query: String) : Screen
    data class SmartDetail(val id: Long) : Screen
    /** id 0 : nouvelle playlist intelligente. */
    data class SmartEdit(val id: Long) : Screen
}

/** Actions et états communs transmis aux écrans. */
class Nav(
    val go: (Screen) -> Unit,
    val back: () -> Unit,
    val openMenu: (Song, Playlist?) -> Unit,
    val openPlayer: () -> Unit,
    val selection: Selection,
    val flags: UiFlags,
    /** Demande à Android la suppression des fichiers (avec confirmation). */
    val deleteSongs: (List<Song>) -> Unit = {},
    /** Ouvre la galerie pour choisir la pochette d'un titre. */
    val pickCover: (Song) -> Unit = {},
)

@Composable
fun AppRoot(vm: MainViewModel) {
    var stack by remember { mutableStateOf(listOf<Screen>(Screen.Home)) }
    val flags = remember { UiFlags() }
    val selection = remember { Selection() }
    var menuFor by remember { mutableStateOf<Pair<Song, Playlist?>?>(null) }
    var lastBackPress by remember { mutableLongStateOf(0L) }
    val snackbar = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    val activity = LocalContext.current as? android.app.Activity

    val player by vm.player.collectAsStateWithLifecycle()
    val songMap by vm.songMap.collectAsStateWithLifecycle()
    val current = player.currentId?.let { songMap[it] }

    LaunchedEffect(Unit) {
        vm.messages.collect {
            snackbar.currentSnackbarData?.dismiss()
            snackbar.showSnackbar(it)
        }
    }
    LaunchedEffect(Unit) {
        vm.undo.collect { msg ->
            snackbar.currentSnackbarData?.dismiss()
            launch {
                val r = snackbar.showSnackbar(msg, actionLabel = "Annuler", duration = SnackbarDuration.Short)
                if (r == SnackbarResult.ActionPerformed) vm.undoRemove()
            }
        }
    }

    // Revenir en arrière ; la file ouverte depuis le lecteur ramène au lecteur
    // Mémorise l'état de chaque écran (onglet ouvert, position de défilement) pendant qu'on navigue
    val screenStates = androidx.compose.runtime.saveable.rememberSaveableStateHolder()

    fun pop() {
        if (stack.size <= 1) return
        val top = stack.last()
        stack = stack.dropLast(1)
        // l'écran quitté est oublié, sauf s'il est encore plus bas dans la pile
        if (top !in stack) screenStates.removeState(top.toString())
        if (top is Screen.Queue && top.fromPlayer) flags.playerOpen = true
    }

    // Suppression de fichiers : la confirmation d'Android revient ici
    var pendingDelete by remember { mutableStateOf<List<Song>>(emptyList()) }
    var confirmDelete by remember { mutableStateOf<List<Song>>(emptyList()) }
    val deleteLauncher = androidx.activity.compose.rememberLauncherForActivityResult(
        androidx.activity.result.contract.ActivityResultContracts.StartIntentSenderForResult()
    ) { result ->
        if (result.resultCode == android.app.Activity.RESULT_OK && pendingDelete.isNotEmpty()) vm.onDeleted(pendingDelete)
        pendingDelete = emptyList()
    }
    // Pochette choisie dans la galerie
    var coverFor by remember { mutableStateOf<Song?>(null) }
    val coverLauncher = androidx.activity.compose.rememberLauncherForActivityResult(
        androidx.activity.result.contract.ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        val song = coverFor
        if (uri != null && song != null) vm.setCustomCover(song, uri)
        coverFor = null
    }

    val nav = remember {
        Nav(
            go = { s -> selection.clear(); stack = stack + s; flags.playerOpen = false },
            back = { selection.clear(); pop() },
            openMenu = { song, pl -> menuFor = song to pl },
            openPlayer = { flags.playerOpen = true },
            selection = selection,
            flags = flags,
            deleteSongs = { songs -> if (songs.isNotEmpty()) confirmDelete = songs },
            pickCover = { song ->
                coverFor = song
                coverLauncher.launch(
                    androidx.activity.result.PickVisualMediaRequest(
                        androidx.activity.result.contract.ActivityResultContracts.PickVisualMedia.ImageOnly
                    )
                )
            },
        )
    }

    if (confirmDelete.isNotEmpty()) {
        val list = confirmDelete
        AlertDialog(
            onDismissRequest = { confirmDelete = emptyList() },
            title = { Text(if (list.size == 1) "Supprimer le fichier ?" else "Supprimer ${list.size} fichiers ?") },
            text = {
                Text(
                    (if (list.size == 1) "« ${list.first().title} » (${list.first().path.substringAfterLast('/')}) sera supprimé définitivement du téléphone."
                    else "Ces ${list.size} titres seront supprimés définitivement du téléphone.") +
                        " Android peut vous demander une dernière confirmation."
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    confirmDelete = emptyList()
                    val sender = runCatching { vm.deleteRequest(list) }.getOrNull()
                    if (sender != null) {
                        pendingDelete = list
                        deleteLauncher.launch(androidx.activity.result.IntentSenderRequest.Builder(sender).build())
                    }
                }) { Text("Supprimer", color = TdColors.Accent) }
            },
            dismissButton = { TextButton(onClick = { confirmDelete = emptyList() }) { Text("Annuler") } },
            containerColor = TdColors.Surface,
        )
    }

    // Raccourcis de l'icône (Lecture aléatoire, Reprendre, Rechercher)
    val shortcut by vm.shortcut.collectAsStateWithLifecycle()
    val libSongs by vm.songs.collectAsStateWithLifecycle()
    LaunchedEffect(shortcut, libSongs.size, player.currentId) {
        val done = vm.consumeShortcut() ?: return@LaunchedEffect
        if (done.endsWith(".SEARCH")) nav.go(Screen.Search)
        else if (done.endsWith(".SHUFFLE")) flags.playerOpen = true
    }

    // Retour : ferme le lecteur, annule la sélection, ou revient à l'écran précédent
    BackHandler(enabled = flags.playerOpen || selection.active || stack.size > 1) {
        when {
            flags.playerOpen -> flags.playerOpen = false
            selection.active -> selection.clear()
            else -> pop()
        }
    }
    // Sur l'accueil : deux appuis rapprochés pour quitter
    BackHandler(enabled = !flags.playerOpen && !selection.active && stack.size == 1) {
        val now = System.currentTimeMillis()
        if (now - lastBackPress < 2000) {
            activity?.finish()
        } else {
            lastBackPress = now
            scope.launch {
                snackbar.currentSnackbarData?.dismiss()
                snackbar.showSnackbar("Appuyez encore une fois pour quitter", duration = SnackbarDuration.Short)
            }
        }
    }

    Scaffold(
        containerColor = TdColors.Background,
        snackbarHost = { SnackbarHost(snackbar, modifier = Modifier.padding(bottom = if (current != null) 72.dp else 0.dp)) },
        contentWindowInsets = WindowInsets.safeDrawing,
    ) { padding ->
        Box(
            Modifier
                .fillMaxSize()
                .padding(padding)
        ) {
            Column(Modifier.fillMaxSize()) {
                Box(Modifier.weight(1f)) {
                    val shown = stack.last()
                    screenStates.SaveableStateProvider(shown.toString()) {
                    when (val s = shown) {
                        Screen.Home -> HomeScreen(vm, nav)
                        is Screen.AlbumDetail -> AlbumDetailScreen(vm, nav, s.id)
                        is Screen.ArtistDetail -> ArtistDetailScreen(vm, nav, s.name)
                        is Screen.FolderDetail -> FolderDetailScreen(vm, nav, s.path)
                        is Screen.PlaylistDetail -> PlaylistDetailScreen(vm, nav, s.id)
                        is Screen.AddToPlaylist -> PlaylistPickerScreen(vm, nav, s.id)
                        is Screen.Queue -> QueueScreen(vm, nav)
                        Screen.FolderFilter -> FolderFilterScreen(vm, nav)
                        Screen.Stats -> StatsScreen(vm, nav)
                        Screen.MissingCovers -> MissingCoversScreen(vm, nav)
                        Screen.OpeningsStatus -> OpeningsStatusScreen(vm, nav)
                        is Screen.ArtStatus -> ArtStatusScreen(vm, nav, s.tab)
                        Screen.HiddenSongs -> HiddenSongsScreen(vm, nav)
                        Screen.Duplicates -> DuplicatesScreen(vm, nav)
                        is Screen.AutoDetail -> AutoDetailScreen(vm, nav, s.kind)
                        Screen.Search -> SearchScreen(vm, nav)
                        Screen.Equalizer -> EqualizerScreen(nav)
                        Screen.Settings -> SettingsScreen(vm, nav)
                        Screen.Guide -> GuideScreen(nav)
                        Screen.About -> AboutScreen(nav)
                        is Screen.AnimeDetail -> AnimeDetailScreen(vm, nav, s.name)
                        Screen.Recap -> RecapScreen(vm, nav)
                        is Screen.Versions -> VersionsScreen(vm, nav, s.songId, s.query)
                        is Screen.SmartDetail -> SmartDetailScreen(vm, nav, s.id)
                        is Screen.SmartEdit -> SmartEditScreen(vm, nav, s.id)
                    }
                    }
                    if (selection.active) {
                        SelectionBar(vm, selection, onDelete = nav.deleteSongs)
                    }
                }
                if (current != null) {
                    MiniPlayer(song = current, ui = player, vm = vm, onOpen = { flags.playerOpen = true })
                }
            }

            AnimatedVisibility(
                visible = flags.playerOpen && current != null,
                enter = slideInVertically { it },
                exit = slideOutVertically { it },
            ) {
                if (current != null) {
                    PlayerScreen(vm = vm, nav = nav, song = current, ui = player, onClose = { flags.playerOpen = false })
                }
            }
        }
    }

    val identifyState by vm.identify.collectAsStateWithLifecycle()
    identifyState?.let { st -> IdentifyDialog(vm, st) }

    menuFor?.let { (song, pl) ->
        SongMenuSheet(vm = vm, nav = nav, song = song, playlist = pl, onDismiss = { menuFor = null }, closePlayer = { flags.playerOpen = false })
    }
}

/** Barre affichée en haut pendant une sélection multiple. */
@Composable
private fun SelectionBar(vm: MainViewModel, selection: Selection, onDelete: (List<Song>) -> Unit) {
    val playlists by vm.playlists.collectAsStateWithLifecycle()
    val favorites by vm.favorites.collectAsStateWithLifecycle()
    var menu by remember { mutableStateOf(false) }
    var pickPlaylist by remember { mutableStateOf(false) }

    if (pickPlaylist) {
        AddToPlaylistDialog(
            playlists = playlists,
            onDismiss = { pickPlaylist = false },
            onPick = { vm.addToPlaylist(it, selection.songs()); pickPlaylist = false; selection.clear() },
            onCreate = { vm.createPlaylist(it, selection.songs()); pickPlaylist = false; selection.clear() },
        )
    }

    Surface(color = TdColors.SurfaceHigh, shadowElevation = 6.dp, modifier = Modifier.fillMaxWidth()) {
        Row(
            Modifier
                .fillMaxWidth()
                .height(64.dp)
                .padding(horizontal = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconButton(onClick = { selection.clear() }) { Icon(Icons.Outlined.Close, "Annuler la sélection") }
            Text(
                if (selection.count == 1) "1 sélectionné" else "${selection.count} sélectionnés",
                style = MaterialTheme.typography.titleMedium,
                modifier = Modifier.weight(1f),
            )
            IconButton(onClick = { selection.selectAll() }) {
                Icon(
                    Icons.Outlined.SelectAll,
                    if (selection.allSelected) "Tout désélectionner" else "Tout sélectionner",
                    tint = if (selection.allSelected) TdColors.Accent else TdColors.Text,
                )
            }
            IconButton(onClick = { pickPlaylist = true }) { Icon(Icons.Outlined.PlaylistAdd, "Ajouter à une playlist", tint = TdColors.Accent) }
            Box {
                IconButton(onClick = { menu = true }) { Icon(Icons.Outlined.MoreVert, "Plus d'actions") }
                DropdownMenu(expanded = menu, onDismissRequest = { menu = false }, containerColor = TdColors.SurfaceHigh) {
                    DropdownMenuItem(
                        text = { Text("Lire maintenant") },
                        leadingIcon = { Icon(Icons.Outlined.PlayArrow, null) },
                        onClick = { menu = false; vm.play(selection.songs()); selection.clear() },
                    )
                    DropdownMenuItem(
                        text = { Text("Lire ensuite") },
                        leadingIcon = { Icon(Icons.Outlined.PlaylistPlay, null) },
                        onClick = { menu = false; vm.playNext(selection.songs()); selection.clear() },
                    )
                    DropdownMenuItem(
                        text = { Text("Ajouter à la file d'attente") },
                        leadingIcon = { Icon(Icons.Outlined.AddToQueue, null) },
                        onClick = { menu = false; vm.addToQueue(selection.songs()); selection.clear() },
                    )
                    val allFav = selection.songs().all { it.id in favorites }
                    DropdownMenuItem(
                        text = { Text(if (allFav) "Retirer des favoris" else "Ajouter aux favoris") },
                        leadingIcon = { Icon(if (allFav) Icons.Outlined.Favorite else Icons.Outlined.FavoriteBorder, null) },
                        onClick = { menu = false; vm.setFavorites(selection.songs(), !allFav); selection.clear() },
                    )
                    DropdownMenuItem(
                        text = { Text("Masquer de la bibliothèque") },
                        leadingIcon = { Icon(Icons.Outlined.VisibilityOff, null) },
                        onClick = { menu = false; vm.hideSongs(selection.songs()); selection.clear() },
                    )
                    DropdownMenuItem(
                        text = { Text("Supprimer du téléphone") },
                        leadingIcon = { Icon(Icons.Outlined.DeleteForever, null) },
                        onClick = { menu = false; onDelete(selection.songs()); selection.clear() },
                    )
                    selection.playlist?.let { p ->
                        DropdownMenuItem(
                            text = { Text("Retirer de « ${p.name} »") },
                            leadingIcon = { Icon(Icons.Outlined.RemoveCircleOutline, null) },
                            onClick = { menu = false; vm.removeFromPlaylist(p, selection.songs()); selection.clear() },
                        )
                    }
                }
            }
        }
    }
}

@Composable
fun SongMenuSheet(
    vm: MainViewModel,
    nav: Nav,
    song: Song,
    playlist: Playlist?,
    onDismiss: () -> Unit,
    closePlayer: () -> Unit,
) {
    val context = LocalContext.current
    val favorites by vm.favorites.collectAsStateWithLifecycle()
    val playlists by vm.playlists.collectAsStateWithLifecycle()
    val albums by vm.albums.collectAsStateWithLifecycle()
    var dialog by remember { mutableStateOf<String?>(null) }
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

    when (dialog) {
        "playlist" -> AddToPlaylistDialog(
            playlists = playlists,
            onDismiss = { dialog = null; onDismiss() },
            onPick = { vm.addToPlaylist(it, listOf(song)); dialog = null; onDismiss() },
            onCreate = { vm.createPlaylist(it, listOf(song)); dialog = null; onDismiss() },
        )
        "trim" -> TrimDialog(vm, song) { dialog = null; onDismiss() }
        "info" -> SongInfoDialog(song, vm.playCount(song.id)) { dialog = null; onDismiss() }
        "edit" -> EditInfoDialog(
            song = song,
            original = vm.originalSong(song),
            hasOverride = vm.hasOverride(song),
            onDismiss = { dialog = null; onDismiss() },
            onSave = { t, a, al -> vm.setOverride(song, t, a, al); dialog = null; onDismiss() },
            onReset = { vm.resetOverride(song); dialog = null; onDismiss() },
        )
        "cover" -> AlertDialog(
            onDismissRequest = { dialog = null; onDismiss() },
            title = { Text("Pochette") },
            text = {
                Column {
                    ListItemRow(Icons.Outlined.Image, "Choisir une image", subtitle = "Depuis la galerie du téléphone", onClick = {
                        nav.pickCover(song); dialog = null; onDismiss()
                    })
                    ListItemRow(Icons.Outlined.Search, "Chercher la pochette en ligne", subtitle = "Pochette officielle du titre", onClick = {
                        vm.searchCover(song); dialog = null; onDismiss()
                    })
                    if (vm.hasCustomCover(song)) {
                        ListItemRow(Icons.Outlined.Delete, "Retirer l'image ajoutée", onClick = {
                            vm.removeCustomCover(song); dialog = null; onDismiss()
                        })
                    }
                }
            },
            confirmButton = { TextButton(onClick = { dialog = null; onDismiss() }) { Text("Fermer") } },
            containerColor = TdColors.Surface,
        )
        "lyrics" -> TextInputDialog(
            title = "Paroles de « ${song.title} »",
            initial = com.thousandlabs.tonedial.data.UserStore.customLyrics(song.id) ?: "",
            placeholder = "Collez les paroles ici (le format .lrc synchronisé est accepté)",
            confirmLabel = "Enregistrer",
            singleLine = false,
            onDismiss = { dialog = null; onDismiss() },
            onConfirm = { vm.saveLyrics(song, it); dialog = null; onDismiss() },
        )
        "ringtone" -> AlertDialog(
            onDismissRequest = { dialog = null; onDismiss() },
            title = { Text("Autorisation nécessaire") },
            text = { Text("Pour changer la sonnerie, Android demande d'autoriser Tone Dial à modifier les paramètres système. Activez l'option sur l'écran suivant, puis revenez et recommencez.") },
            confirmButton = {
                TextButton(onClick = {
                    runCatching { context.startActivity(vm.writeSettingsIntent()) }
                    dialog = null; onDismiss()
                }) { Text("Ouvrir les paramètres") }
            },
            dismissButton = { TextButton(onClick = { dialog = null; onDismiss() }) { Text("Annuler") } },
            containerColor = TdColors.Surface,
        )
    }
    if (dialog != null) return

    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = sheetState, containerColor = TdColors.Surface) {
        Column(Modifier.navigationBarsPadding()) {
            Row(Modifier.padding(horizontal = 20.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                Artwork(song.art(), size = 52.dp)
                Spacer(Modifier.width(14.dp))
                Column(Modifier.weight(1f)) {
                    Text(song.title, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(song.artist, style = MaterialTheme.typography.bodySmall, color = TdColors.TextDim, maxLines = 1)
                }
            }
            HorizontalDivider(color = TdColors.Divider, modifier = Modifier.padding(vertical = 6.dp))
            LazyColumn {
                item {
                    ListItemRow(Icons.Outlined.PlaylistPlay, "Lire ensuite", onClick = { vm.playNext(listOf(song)); onDismiss() })
                    ListItemRow(Icons.Outlined.AddToQueue, "Ajouter à la file d'attente", onClick = { vm.addToQueue(listOf(song)); onDismiss() })
                    ListItemRow(Icons.Outlined.PlaylistAdd, "Ajouter à une playlist", onClick = { dialog = "playlist" })
                    val fav = song.id in favorites
                    ListItemRow(
                        if (fav) Icons.Outlined.Favorite else Icons.Outlined.FavoriteBorder,
                        if (fav) "Retirer des favoris" else "Ajouter aux favoris",
                        onClick = { vm.toggleFavorite(song.id); onDismiss() },
                    )
                    if (playlist != null) {
                        ListItemRow(Icons.Outlined.RemoveCircleOutline, "Retirer de « ${playlist.name} »", onClick = {
                            vm.removeFromPlaylist(playlist, listOf(song)); onDismiss()
                        })
                    }
                    ListItemRow(Icons.Outlined.Album, "Voir l'album", subtitle = song.album, onClick = {
                        if (albums.any { it.id == song.albumId }) {
                            closePlayer(); nav.go(Screen.AlbumDetail(song.albumId))
                        }
                        onDismiss()
                    })
                    song.artists.take(4).forEach { name ->
                        ListItemRow(Icons.Outlined.Person, if (song.artists.size > 1) "Voir $name" else "Voir l'artiste", subtitle = name, onClick = {
                            closePlayer(); nav.go(Screen.ArtistDetail(name)); onDismiss()
                        })
                    }
                    if (com.thousandlabs.tonedial.data.Features.versions.on) {
                        ListItemRow(Icons.Outlined.LibraryAdd, "Autres versions en ligne", subtitle = "Original, live, remix, acoustique, reprises", onClick = {
                            closePlayer(); nav.go(Screen.Versions(song.id, "")); onDismiss()
                        })
                    }
                    ListItemRow(
                        Icons.Outlined.ContentCut, "Début et fin de lecture",
                        subtitle = com.thousandlabs.tonedial.data.TrackPrefs.trim(song.id)?.let { t ->
                            "De ${formatDuration(t.start)} à ${formatDuration(if (t.end > 0) t.end else song.duration)}"
                        } ?: "Sauter l'intro ou couper la fin",
                        onClick = { dialog = "trim" },
                    )
                    ListItemRow(Icons.Outlined.Subject, "Ajouter ou modifier les paroles", onClick = { dialog = "lyrics" })
                    ListItemRow(Icons.Outlined.RingVolume, "Définir comme sonnerie", onClick = {
                        if (vm.setRingtone(song)) onDismiss() else dialog = "ringtone"
                    })
                    ListItemRow(Icons.Outlined.Share, "Partager le fichier", onClick = {
                        runCatching { context.startActivity(vm.shareIntent(song)) }
                        onDismiss()
                    })
                    ListItemRow(Icons.Outlined.Edit, "Modifier titre, artiste, album", subtitle = "Sans toucher au fichier", onClick = { dialog = "edit" })
                    ListItemRow(Icons.Outlined.Image, "Pochette", subtitle = "Image de la galerie ou recherche en ligne", onClick = { dialog = "cover" })
                    val anime = com.thousandlabs.tonedial.data.Covers.looksAnime(song)
                    ListItemRow(
                        Icons.Outlined.TravelExplore,
                        if (anime) "Identifier l'opening" else "Chercher l'artiste en ligne",
                        subtitle = if (anime) "Trouve la chanson, son interprète et sa pochette" else "Trouve l'artiste et la pochette officielle",
                        onClick = { vm.identifySong(song); onDismiss() },
                    )
                    ListItemRow(Icons.Outlined.Info, "Informations", onClick = { dialog = "info" })
                    ListItemRow(Icons.Outlined.VisibilityOff, "Masquer ce titre", subtitle = "Il n'apparaît plus dans la bibliothèque ; le fichier reste sur le téléphone", onClick = {
                        vm.hideSongs(listOf(song)); onDismiss()
                    })
                    ListItemRow(Icons.Outlined.DeleteForever, "Supprimer du téléphone", tint = androidx.compose.ui.graphics.Color(0xFFE57373), onClick = {
                        nav.deleteSongs(listOf(song)); onDismiss()
                    })
                    Spacer(Modifier.height(12.dp))
                }
            }
        }
    }
}

@Composable
fun SongInfoDialog(song: Song, plays: Int, onDismiss: () -> Unit) {
    val rows = listOf(
        "Titre" to song.title,
        "Artiste" to song.artist,
        "Album" to song.album,
        "Année" to (if (song.year > 0) song.year.toString() else "—"),
        "Durée" to formatDuration(song.duration),
        "Taille" to "%.1f Mo".format(song.size / 1_048_576.0),
        "Format" to song.path.substringAfterLast('.', "—").uppercase(),
        "Qualité" to (if (song.kbps > 0) "environ ${song.kbps} kbps" else "—"),
        "Écoutes" to plays.toString(),
        "Emplacement" to song.path,
    )
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Informations") },
        text = {
            Column {
                rows.forEach { (k, v) ->
                    Row(Modifier.padding(vertical = 4.dp)) {
                        Text(k, color = TdColors.TextDim, modifier = Modifier.width(96.dp), style = MaterialTheme.typography.bodyMedium)
                        Text(v, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Fermer") } },
        containerColor = TdColors.Surface,
    )
}


/** Résultat de « Chercher l'artiste » / « Identifier l'opening ». */
@Composable
private fun IdentifyDialog(vm: MainViewModel, st: MainViewModel.IdentifyState) {
    val r = st.result
    AlertDialog(
        onDismissRequest = { vm.dismissIdentify() },
        title = { Text(if (com.thousandlabs.tonedial.data.Covers.looksAnime(st.song)) "Identifier l'opening" else "Chercher l'artiste") },
        text = {
            Column {
                Text(st.song.title, style = MaterialTheme.typography.bodySmall, color = TdColors.TextDim, maxLines = 2)
                Spacer(Modifier.height(12.dp))
                when {
                    st.loading -> Row(verticalAlignment = Alignment.CenterVertically) {
                        CircularProgressIndicator(color = TdColors.Accent, modifier = Modifier.size(22.dp), strokeWidth = 2.dp)
                        Spacer(Modifier.width(12.dp))
                        Text("Recherche en ligne…")
                    }
                    r == null || (r.artist.isBlank() && r.image == null) -> Text(
                        "Rien trouvé. Vérifiez le nom du fichier (par exemple « One Piece Opening 25 - The Peak »), ou corrigez l'artiste à la main avec « Modifier titre, artiste, album ».",
                        style = MaterialTheme.typography.bodyMedium,
                    )
                    else -> Row(verticalAlignment = Alignment.CenterVertically) {
                        if (r.image != null) {
                            coil.compose.AsyncImage(
                                model = r.image,
                                contentDescription = null,
                                contentScale = androidx.compose.ui.layout.ContentScale.Crop,
                                modifier = Modifier.size(72.dp).clip(androidx.compose.foundation.shape.RoundedCornerShape(10.dp)),
                            )
                            Spacer(Modifier.width(14.dp))
                        }
                        Column {
                            if (r.title.isNotBlank()) Text(r.title, style = MaterialTheme.typography.titleMedium)
                            if (r.artist.isNotBlank()) Text(r.artist, color = TdColors.Accent)
                            Text("Source : ${r.source}", style = MaterialTheme.typography.bodySmall, color = TdColors.TextDim)
                        }
                    }
                }
                if (r != null && !st.loading && (r.artist.isNotBlank() || r.image != null)) {
                    Spacer(Modifier.height(10.dp))
                    Text(
                        "« Appliquer » renseigne l'artiste (le titre reste tel quel), ajoute la pochette et cherche les paroles.",
                        style = MaterialTheme.typography.bodySmall, color = TdColors.TextDim,
                    )
                }
            }
        },
        confirmButton = {
            if (r != null && !st.loading && (r.artist.isNotBlank() || r.image != null)) {
                TextButton(onClick = { vm.applyIdentity(st.song, r) }) { Text("Appliquer") }
            }
        },
        dismissButton = { TextButton(onClick = { vm.dismissIdentify() }) { Text(if (st.loading) "Annuler" else "Fermer") } },
        containerColor = TdColors.Surface,
    )
}
