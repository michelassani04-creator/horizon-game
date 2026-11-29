package com.horizon.game.data

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri

/** Consoles dont le joueur peut ajouter ses propres jeux, lancés par un émulateur déjà installé. */
enum class Platform(
    val label: String,
    val emulators: List<String>,
    val emulatorName: String,
    /** Identifiant du cœur intégré (libretro). Null = pas de lecteur intégré, on passe par un émulateur externe. */
    val coreId: String? = null
) {
    PSP("PSP", listOf("org.ppsspp.ppsspp", "org.ppsspp.ppssppgold"), "PPSSPP", "ppsspp"),
    PS1("PlayStation", listOf("com.github.stenzek.duckstation"), "DuckStation", "swanstation"),
    NES("NES", emptyList(), "un émulateur NES", "fceumm"),
    SNES("Super Nintendo", emptyList(), "un émulateur SNES", "snes9x"),
    MEGADRIVE("Mega Drive", emptyList(), "un émulateur Mega Drive", "genesis_plus_gx"),
    GBA("Game Boy / GBA", emptyList(), "un émulateur Game Boy", "mgba"),
    NDS("Nintendo DS", emptyList(), "un émulateur DS", "melonds"),
    PS2("PlayStation 2", emptyList(), "un émulateur PS2"),
    OTHER("Autre console", emptyList(), "un émulateur");

    /** Nom du fichier du cœur dans le dossier des bibliothèques de l'application. */
    val coreLib: String? get() = coreId?.let { "lib${it}_libretro_android.so" }
}

/** Un jeu que le joueur possède lui-même. HORIZON n'en fournit, n'en vend et n'en héberge aucun. */
data class LocalGame(val uri: String, val title: String, val platform: Platform)

object LocalGames {
    private const val KEY = "local_games"

    /** Noms de paquet vérifiés (uniquement ceux-là, jamais les autres applications). */
    val knownEmulatorPackages: List<String> = Platform.values().flatMap { it.emulators }

    fun load(prefs: Prefs): List<LocalGame> =
        prefs.string(KEY, "").split("\n").mapNotNull { line ->
            val p = line.split("\t")
            if (p.size < 3) return@mapNotNull null
            val platform = runCatching { Platform.valueOf(p[0]) }.getOrNull() ?: return@mapNotNull null
            LocalGame(uri = p[1], title = p[2], platform = platform)
        }

    fun save(prefs: Prefs, games: List<LocalGame>) {
        prefs.saveString(KEY, games.joinToString("\n") { "${it.platform.name}\t${it.uri}\t${it.title.replace(Regex("[\\t\\n\\r]"), " ")}" })
    }

    private fun installedEmulator(context: Context, platform: Platform): String? =
        platform.emulators.firstOrNull {
            try {
                context.packageManager.getPackageInfo(it, 0)
                true
            } catch (e: Exception) {
                false
            }
        }

    /**
     * Ouvre le jeu avec l'émulateur de la console. Renvoie null si la demande est partie,
     * sinon un message à montrer au joueur. L'émulateur décide s'il accepte d'ouvrir le fichier directement.
     */
    fun launch(context: Context, game: LocalGame): String? {
        val lib = game.platform.coreLib
        if (lib != null && java.io.File(context.applicationInfo.nativeLibraryDir, lib).exists()) {
            context.startActivity(
                Intent(context, com.horizon.game.PlayerActivity::class.java)
                    .putExtra("uri", game.uri).putExtra("title", game.title).putExtra("platform", game.platform.name)
            )
            return null
        }
        val uri = Uri.parse(game.uri)
        val intent = Intent(Intent.ACTION_VIEW)
            .setDataAndType(uri, "application/octet-stream")
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
        val pkg = installedEmulator(context, game.platform)
        if (game.platform.emulators.isNotEmpty() && pkg == null) {
            return "Aucun émulateur ${game.platform.label} trouvé. Installe ${game.platform.emulatorName} sur ton téléphone, puis réessaie."
        }
        return try {
            if (pkg != null) {
                intent.setPackage(pkg)
                context.startActivity(intent)
            } else {
                context.startActivity(Intent.createChooser(intent, "Ouvrir avec…").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            }
            null
        } catch (e: ActivityNotFoundException) {
            "L'émulateur ne peut pas ouvrir ce fichier directement. Ouvre-le depuis l'émulateur."
        } catch (e: SecurityException) {
            "Android refuse l'accès à ce fichier. Retire le jeu puis ajoute-le de nouveau."
        } catch (e: Exception) {
            "Impossible de lancer ce jeu."
        }
    }
}
