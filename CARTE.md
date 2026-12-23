# Carte du code de Tone Dial

Pour modifier l'appli sans tout relire. Code : `app/src/main/java/com/thousandlabs/tonedial/`. Repères à chercher avec `grep -n`.

| Sujet | Fichier | Repère |
|---|---|---|
| Écrans et navigation | `ui/AppRoot.kt` | `sealed interface Screen`, `class Nav` |
| Menu d'un titre, informations | `ui/AppRoot.kt` | `fun SongMenuSheet`, `fun SongInfoDialog` |
| Accueil, onglets, playlists, recherche | `ui/LibraryScreens.kt` | `fun SongsTab`, `fun PlaylistsTab`, `fun SearchScreen` |
| Réglages | `ui/LibraryScreens.kt`, `ui/FeatureScreens.kt` | `fun SettingsScreen`, `fun PlaybackExtrasSettings`, `fun FeatureSettings` |
| Interrupteurs des fonctions | `data/Features.kt` | `Toggle`, `backupBoolKeys` |
| Lecteur, paroles, minuterie, vitesse | `ui/PlayerScreen.kt` | `fun PlayerScreen`, `fun SeekBar`, `fun LyricsPanel` |
| File d'attente | `ui/QueueScreen.kt` | `fun QueueScreen` |
| Versions en ligne | `data/VersionSearch.kt`, `ui/ToolsScreens.kt` | `fun classify`, `fun VersionsScreen` |
| Playlists intelligentes | `data/SmartPlaylists.kt`, `ui/ToolsScreens.kt` | `fun smartFilter`, `fun SmartEditScreen` |
| Début et fin, A-B, titres longs | `data/TrackPrefs.kt`, `playback/TrackWindow.kt`, `ui/ToolsScreens.kt` | `class TrackWindow`, `object AbLoop`, `fun TrimDialog` |
| Défilement rapide | `ui/ToolsScreens.kt` | `fun FastScrollBar` |
| Import et export .m3u | `data/M3u.kt`, `ui/MainViewModel.kt` | `fun importM3u` |
| Doublons, stats, openings, masqués | `ui/MoreScreens.kt` | `fun DuplicatesScreen`, `fun StatsScreen` |
| Animes, bilan du mois | `ui/FeatureScreens.kt` | `fun AnimesTab`, `fun RecapScreen` |
| Commandes de lecture, bibliothèque | `ui/MainViewModel.kt` | `fun play`, `fun loadLibrary` |
| Service, notification | `playback/PlaybackService.kt` | `Player.Listener`, `updateButtons` |
| Fondu enchaîné | `playback/Crossfade.kt` | `maybeStart` |
| Favoris, playlists, écoutes | `data/UserStore.kt`, `data/ListenStats.kt` | |
| Pochettes et identification | `data/CoverSearch.kt`, `data/Covers.kt` | `identify` |
| Sauvegarde | `data/Backup.kt` | `fun export`, `fun restore` |
| Licence et suivi | `licence/` | `Licence`, `Suivi` |
| Mises à jour | `update/Updater.kt` | |
| Guide, À propos, confidentialité | `ui/ExtraScreens.kt` | `private val guide`, `fun AboutScreen` |

## À mettre à jour à chaque changement visible

- Le guide intégré (`private val guide`) et, si Internet est utilisé autrement, la rubrique Confidentialité.
- `README.md` : « Fonctions » et « Nouveautés » (la version est 1.numéro de compilation).
- Une nouvelle fonction a son interrupteur dans `Features.kt`, avec sa clé dans `backupBoolKeys`.
- Une nouvelle donnée personnelle entre dans `Backup.kt` (export et restauration, identifiants convertis par `idMap`).

## Pièges connus

- Les titres affichés ne sont jamais corrigés automatiquement : l'utilisateur tient à ses noms de fichiers.
- `Song.dateAdded` est en secondes, tout le reste en millisecondes.
- Les paroles suivent la position réelle dans le fichier : ne pas découper un titre avec `ClippingConfiguration`.
- `Crossfade` et `SleepTimer` changent tous les deux `player.volume`.
- Un saut dans le titre annule le fondu ; `TrackWindow.isCustom` l'empêche de démarrer sur les titres au début ou à la fin réglés.
- Aucun emoji : icônes au trait `Icons.Outlined`. Aucune option de téléchargement de musique.

## Compilation et publication

- Pas de compilation Android dans l'environnement de travail habituel : pousser sur `test/...` compile sans publier.
- Un envoi sur `main` publie une nouvelle version, proposée à tous les utilisateurs. Le message sert de note de version.
- Documentation seule : ajouter `[skip ci]`.
