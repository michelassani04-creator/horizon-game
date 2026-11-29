package com.horizon.game.ui.screens

import android.widget.Toast
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Cloud
import androidx.compose.material.icons.filled.EmojiEvents
import androidx.compose.material.icons.filled.Groups
import androidx.compose.material.icons.filled.SmartToy
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.StarBorder
import androidx.compose.material.icons.filled.WorkspacePremium
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.horizon.game.data.UiSounds
import com.horizon.game.data.LocalGames
import com.horizon.game.domain.model.Game
import com.horizon.game.domain.model.priceLabel
import com.horizon.game.ui.AppState
import com.horizon.game.ui.components.GameTile
import com.horizon.game.ui.components.StatusPill
import com.horizon.game.ui.components.tileColors
import com.horizon.game.ui.theme.HorizonBackground
import com.horizon.game.ui.theme.HorizonBlue
import com.horizon.game.ui.theme.HorizonOnSurface
import com.horizon.game.ui.theme.HorizonOnSurfaceMuted
import com.horizon.game.ui.theme.HorizonRed

private enum class Kind { INSTALLED, STORE, LOCAL, SOON }

private data class Tile(
    val key: String,
    val kind: Kind,
    val title: String,
    val subtitle: String,
    val symbol: ImageVector? = null,
    val description: String = ""
)

private val soonTiles = listOf(
    Tile("soon-pass", Kind.SOON, "Game Pass", "Catalogue par abonnement", Icons.Filled.WorkspacePremium),
    Tile("soon-social", Kind.SOON, "Social Hub", "Amis, groupes et communautés", Icons.Filled.Groups),
    Tile("soon-center", Kind.SOON, "Game Center", "Statistiques et trophées", Icons.Filled.EmojiEvents),
    Tile("soon-ai", Kind.SOON, "HORIZON AI", "Assistant gaming", Icons.Filled.SmartToy),
    Tile("soon-cloud", Kind.SOON, "HORIZON CLOUD", "Jeux en streaming", Icons.Filled.Cloud)
)

private fun Game.toTile(installed: Boolean) = Tile(
    key = id,
    kind = if (installed) Kind.INSTALLED else Kind.STORE,
    title = title,
    subtitle = "${category.label} · $publisher",
    description = description
)

/**
 * Accueil de console (paysage), dans l'esprit d'une PS5 : une grande scène aux couleurs du jeu
 * sélectionné, son titre et son bouton Jouer, et une seule rangée de jeux en bas.
 * Le D-pad déplace la sélection, OK ouvre ou lance.
 */
@Composable
fun HomeScreen(
    appState: AppState,
    onOpenGame: (String) -> Unit,
    onOpenStore: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val reduce = appState.lightEffects

    val recentTiles = appState.recent
        .mapNotNull { id -> appState.gameById(id) }
        .filter { appState.isInstalled(it) }
        .map { it.toTile(true) }
    val mineTiles = appState.installedGames.map { it.toTile(true) }
    val localTiles = appState.localGames.map {
        Tile("local:" + it.uri, Kind.LOCAL, it.title, it.platform.label + " · mon jeu", description = "Ouvert avec ${it.platform.emulatorName}.")
    }
    val storeTiles = appState.catalog.filter { !appState.isInstalled(it) }.map { it.toTile(false) }
    val allTiles = (recentTiles + mineTiles + localTiles + storeTiles + soonTiles).distinctBy { it.key }

    var selectedKey by rememberSaveable { mutableStateOf<String?>(null) }
    val selected = allTiles.firstOrNull { it.key == selectedKey } ?: allTiles.first()

    val accent = tileColors(selected.key)
    LaunchedEffect(selected.key) { appState.accent.value = accent.first }
    DisposableEffect(Unit) { onDispose { appState.accent.value = null } }

    fun activate(tile: Tile) {
        when (tile.kind) {
            Kind.INSTALLED -> appState.gameById(tile.key)?.let { appState.launchGame(context, it) }
            Kind.STORE -> onOpenGame(tile.key)
            Kind.LOCAL -> {
                val game = appState.localGames.firstOrNull { "local:" + it.uri == tile.key }
                if (game != null) LocalGames.launch(context, game)?.let { Toast.makeText(context, it, Toast.LENGTH_LONG).show() }
            }
            Kind.SOON -> Unit
        }
    }

    Box(modifier.fillMaxSize()) {
        HeroScene(seed = selected.key, title = selected.title, reduce = reduce)

        Column(Modifier.fillMaxSize()) {
            // Informations du jeu sélectionné
            Column(
                Modifier
                    .weight(1f)
                    .fillMaxWidth(0.58f)
                    .padding(start = 32.dp, end = 12.dp, top = 8.dp, bottom = 6.dp),
                verticalArrangement = Arrangement.Bottom
            ) {
                when (selected.kind) {
                    Kind.INSTALLED -> StatusPill("INSTALLÉ", HorizonBlue)
                    Kind.STORE -> StatusPill("SUR LE STORE", HorizonBlue)
                    Kind.LOCAL -> StatusPill("MON JEU", HorizonBlue)
                    Kind.SOON -> StatusPill("BIENTÔT DISPONIBLE", HorizonRed)
                }
                Spacer(Modifier.height(10.dp))
                Text(
                    selected.title,
                    fontSize = 38.sp,
                    lineHeight = 42.sp,
                    fontWeight = FontWeight.Black,
                    color = Color.White,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
                Spacer(Modifier.height(2.dp))
                Text(selected.subtitle, style = MaterialTheme.typography.titleSmall, color = HorizonOnSurfaceMuted)
                if (selected.description.isNotBlank()) {
                    Spacer(Modifier.height(8.dp))
                    Text(
                        selected.description,
                        style = MaterialTheme.typography.bodyMedium,
                        color = HorizonOnSurface.copy(alpha = 0.85f),
                        maxLines = 3,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Spacer(Modifier.height(16.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                    val store = if (selected.kind == Kind.STORE) appState.gameById(selected.key) else null
                    when (selected.kind) {
                        Kind.INSTALLED, Kind.LOCAL -> Button(onClick = { UiSounds.confirm(); activate(selected) }) { Text("Jouer") }
                        Kind.STORE -> Button(onClick = { UiSounds.confirm(); activate(selected) }) {
                            Text(store?.priceLabel()?.let { "Voir sur le Store · $it" } ?: "Voir sur le Store")
                        }
                        Kind.SOON -> Button(onClick = {}, enabled = false) { Text("Bientôt") }
                    }
                    if (selected.kind == Kind.INSTALLED || selected.kind == Kind.STORE) {
                        val fav = appState.isFavorite(selected.key)
                        OutlinedButton(onClick = { appState.toggleFavorite(selected.key) }) {
                            Icon(
                                if (fav) Icons.Filled.Star else Icons.Filled.StarBorder,
                                contentDescription = if (fav) "Retirer des favoris" else "Ajouter aux favoris"
                            )
                        }
                    }
                    if (selected.kind == Kind.INSTALLED && appState.installedGames.isEmpty()) {
                        OutlinedButton(onClick = onOpenStore) { Text("Ouvrir le Store") }
                    }
                }
            }

            // Une seule rangée, comme sur console : le jeu choisi grossit et s'illumine.
            LazyRow(
                contentPadding = PaddingValues(start = 32.dp, end = 32.dp, top = 18.dp, bottom = 18.dp),
                horizontalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                items(allTiles, key = { it.key }) { tile ->
                    GameTile(
                        title = tile.title,
                        seed = tile.key,
                        modifier = Modifier.width(116.dp),
                        symbol = tile.symbol,
                        badge = when (tile.kind) {
                            Kind.INSTALLED -> "INSTALLÉ"
                            Kind.LOCAL -> "MON JEU"
                            Kind.SOON -> "BIENTÔT"
                            Kind.STORE -> null
                        },
                        badgeColor = if (tile.kind == Kind.SOON) HorizonRed else HorizonBlue,
                        favorite = appState.isFavorite(tile.key),
                        highlighted = tile.key == selected.key,
                        reduce = reduce,
                        activeScale = 1.14f,
                        onFocus = { selectedKey = tile.key },
                        onClick = { if (tile.key == selected.key) activate(tile) else selectedKey = tile.key }
                    )
                }
            }
        }
    }
}

/** Grande scène derrière le texte : couleurs du jeu choisi, qui se fondent doucement quand la sélection change. */
@Composable
private fun HeroScene(seed: String, title: String, reduce: Boolean) {
    val colors = tileColors(seed)
    val duration = if (reduce) 0 else 550
    val a by animateColorAsState(colors.first, tween(duration), label = "heroA")
    val b by animateColorAsState(colors.second, tween(duration), label = "heroB")
    Box(Modifier.fillMaxSize()) {
        Box(
            Modifier
                .fillMaxSize()
                .background(Brush.horizontalGradient(listOf(Color.Transparent, a.copy(alpha = 0.40f), b.copy(alpha = 0.85f))))
        )
        Text(
            title.take(1).uppercase(),
            fontSize = 260.sp,
            fontWeight = FontWeight.Black,
            color = Color.White.copy(alpha = 0.07f),
            modifier = Modifier.align(Alignment.CenterEnd).padding(end = 48.dp, bottom = 90.dp)
        )
        Box(
            Modifier
                .fillMaxSize()
                .background(Brush.verticalGradient(0.45f to Color.Transparent, 1f to HorizonBackground.copy(alpha = 0.92f)))
        )
    }
}
