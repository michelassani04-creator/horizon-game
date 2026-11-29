package com.horizon.game.ui

import android.content.Context
import android.widget.Toast
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.SnapshotStateList
import com.horizon.game.data.GameScanner
import com.horizon.game.data.LocalGame
import com.horizon.game.data.LocalGames
import com.horizon.game.data.UiSounds
import com.horizon.game.data.PackStore
import com.horizon.game.data.Prefs
import com.horizon.game.domain.model.Game

/**
 * État d'application. Favoris, jeux récents et réglages sont conservés localement (Prefs) ;
 * la synchronisation avec le compte arrive au Lot 3. Favoris et récents contiennent des
 * identifiants de jeux du Store.
 */
class AppState(private val prefs: Prefs) {

    val favorites: SnapshotStateList<String> =
        mutableStateListOf<String>().apply { addAll(prefs.favorites()) }

    /** Jeux lancés récemment, du plus récent au plus ancien. */
    val recent: SnapshotStateList<String> =
        mutableStateListOf<String>().apply { addAll(prefs.recent()) }

    /** Paquets des jeux du Store trouvés sur l'appareil. */
    var installedPackages by mutableStateOf<Set<String>>(emptySet())
        private set

    /** Catalogue du Store reçu du serveur (ou gardé en cache hors-ligne). Vide tant qu'aucun serveur n'est joignable. */
    var catalog by mutableStateOf<List<Game>>(emptyList())
        private set

    fun updateCatalog(games: List<Game>) {
        catalog = games
    }

    fun gameById(id: String): Game? = catalog.firstOrNull { it.id == id }

    /** Jeux possédés par le joueur connecté (avec liens de téléchargement). */
    var ownedGames by mutableStateOf<List<Game>>(emptyList())
        private set

    fun updateOwned(games: List<Game>) {
        ownedGames = games
    }

    fun ownedGame(id: String): Game? = ownedGames.firstOrNull { it.id == id }

    /** Jeux dont le paquet est téléchargé sur cet appareil : identifiant -> version. */
    var installedPacks by mutableStateOf<Map<String, Int>>(emptyMap())
        private set

    val notificationsEnabled = mutableStateOf(prefs.bool("notifications", true))
    val reduceAnimations = mutableStateOf(prefs.bool("reduce_animations", false))

    /** Sons d'interface (déplacement et validation). */
    val soundsEnabled = mutableStateOf(prefs.bool("sounds", true))

    /** Mode graphique : quality, balanced ou performance. Réglage de l'interface ; les jeux le liront quand le moteur sera intégré. */
    val graphicsMode = mutableStateOf(prefs.string("graphics_mode", "balanced"))

    /** Animations réduites, par réglage du joueur ou par le mode Performance. */
    val lightEffects: Boolean
        get() = reduceAnimations.value || graphicsMode.value == "performance"

    /** Jeux que le joueur possède lui-même, lancés avec un émulateur déjà installé. */
    val localGames: SnapshotStateList<LocalGame> =
        mutableStateListOf<LocalGame>().apply { addAll(LocalGames.load(prefs)) }

    fun addLocalGame(game: LocalGame) {
        localGames.removeAll { it.uri == game.uri }
        localGames.add(game)
        LocalGames.save(prefs, localGames.toList())
    }

    fun removeLocalGame(uri: String) {
        localGames.removeAll { it.uri == uri }
        LocalGames.save(prefs, localGames.toList())
    }

    fun setSounds(value: Boolean) {
        soundsEnabled.value = value
        UiSounds.enabled = value
        prefs.saveBool("sounds", value)
    }

    fun setGraphicsMode(mode: String) {
        graphicsMode.value = mode
        prefs.saveString("graphics_mode", mode)
    }

    /** Couleur d'ambiance du fond animé (jeu sélectionné sur l'accueil), null = bleu HORIZON. */
    val accent = mutableStateOf<androidx.compose.ui.graphics.Color?>(null)

    fun isInstalled(game: Game): Boolean =
        game.id in installedPacks || game.packageName?.let { it in installedPackages } == true

    /** Jeux du Store installés sur cet appareil : le contenu de la bibliothèque. */
    val installedGames: List<Game>
        get() = catalog.filter { isInstalled(it) }

    fun isFavorite(id: String): Boolean = favorites.contains(id)

    fun toggleFavorite(id: String) {
        if (!favorites.remove(id)) favorites.add(id)
        prefs.saveFavorites(favorites.toList())
    }

    fun setNotifications(value: Boolean) {
        notificationsEnabled.value = value
        prefs.saveBool("notifications", value)
    }

    fun setReduceAnimations(value: Boolean) {
        reduceAnimations.value = value
        prefs.saveBool("reduce_animations", value)
    }

    suspend fun refreshInstalled(context: Context) {
        val storePackages = catalog.mapNotNull { it.packageName }.toSet()
        installedPackages = GameScanner.installedStorePackages(context, storePackages)
        val packs = PackStore(context, prefs)
        installedPacks = (catalog.map { it.id } + ownedGames.map { it.id }).distinct()
            .associateWith { packs.installedVersion(it) }
            .filterValues { it > 0 }
    }

    fun launchGame(context: Context, game: Game) {
        if (game.id in installedPacks) {
            // Le lecteur de paquets (moteur de jeu intégré) n'est pas encore branché : on le dit clairement.
            Toast.makeText(
                context,
                "Jeu téléchargé. Le moteur de jeu HORIZON n'est pas encore intégré : le lancement arrive bientôt.",
                Toast.LENGTH_LONG
            ).show()
            return
        }
        val pkg = game.packageName
        if (pkg != null && GameScanner.launch(context, pkg)) {
            recent.remove(game.id)
            recent.add(0, game.id)
            while (recent.size > 10) recent.removeAt(recent.size - 1)
            prefs.saveRecent(recent.toList())
        } else {
            Toast.makeText(context, "Impossible de lancer ce jeu.", Toast.LENGTH_SHORT).show()
        }
    }
}
