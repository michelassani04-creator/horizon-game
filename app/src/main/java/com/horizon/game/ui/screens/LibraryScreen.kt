package com.horizon.game.ui.screens

import android.content.Intent
import android.provider.OpenableColumns
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.TextButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import com.horizon.game.data.LocalGame
import com.horizon.game.data.LocalGames
import com.horizon.game.data.Platform
import com.horizon.game.ui.theme.HorizonOnSurfaceMuted
import androidx.compose.ui.unit.dp
import com.horizon.game.ui.AppState
import com.horizon.game.ui.components.EmptyState
import com.horizon.game.ui.components.GameTile
import com.horizon.game.ui.components.SectionTitle

/**
 * Bibliothèque : les jeux du HORIZON Store installés sur l'appareil, puis les favoris
 * pas encore installés. Aucune autre application n'est listée.
 */
@Composable
fun LibraryScreen(
    appState: AppState,
    onOpenGame: (String) -> Unit,
    onOpenStore: () -> Unit,
    onRedeem: () -> Unit,
    modifier: Modifier = Modifier
) {
    var query by rememberSaveable { mutableStateOf("") }
    val context = LocalContext.current
    var pickedUri by remember { mutableStateOf<android.net.Uri?>(null) }
    var removing by remember { mutableStateOf<LocalGame?>(null) }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) pickedUri = uri
    }
    val local = appState.localGames.filter { it.title.contains(query, ignoreCase = true) }

    val installed = appState.installedGames.filter { it.title.contains(query, ignoreCase = true) }
    val toDownload = appState.ownedGames.filter {
        !appState.isInstalled(it) && it.title.contains(query, ignoreCase = true)
    }
    val wishlist = appState.catalog.filter {
        appState.isFavorite(it.id) && !appState.isInstalled(it) && it.title.contains(query, ignoreCase = true)
    }

    Column(modifier.fillMaxSize().padding(horizontal = 16.dp)) {
        Row(Modifier.padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            OutlinedTextField(
                value = query,
                onValueChange = { query = it },
                modifier = Modifier.width(260.dp),
                singleLine = true,
                placeholder = { Text("Rechercher dans mes jeux") },
                leadingIcon = { Icon(Icons.Filled.Search, contentDescription = "Recherche") }
            )
            OutlinedButton(onClick = onRedeem, modifier = Modifier.padding(start = 12.dp)) { Text("Saisir un code") }
            OutlinedButton(onClick = { picker.launch(arrayOf("*/*")) }, modifier = Modifier.padding(start = 8.dp)) { Text("Ajouter mon jeu") }
        }
        if (installed.isEmpty() && wishlist.isEmpty() && toDownload.isEmpty() && local.isEmpty()) {
            EmptyState(
                title = "Bibliothèque vide",
                message = "Les jeux installés depuis le HORIZON Store apparaissent ici, avec le bouton Jouer. " +
                    "Tes favoris du Store sont aussi regroupés ici."
            )
            Button(onClick = onOpenStore, modifier = Modifier.padding(horizontal = 24.dp)) { Text("Ouvrir le Store") }
        } else {
            LazyVerticalGrid(
                columns = GridCells.Adaptive(118.dp),
                contentPadding = PaddingValues(vertical = 12.dp),
                horizontalArrangement = Arrangement.spacedBy(14.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                if (installed.isNotEmpty()) {
                    item(span = { GridItemSpan(maxLineSpan) }) { SectionTitle("Installés") }
                    items(installed, key = { "in:" + it.id }) { game ->
                        GameTile(
                            title = game.title,
                            seed = game.id,
                            badge = "INSTALLÉ",
                            favorite = appState.isFavorite(game.id),
                            reduce = appState.lightEffects,
                            onClick = { onOpenGame(game.id) }
                        )
                    }
                }
                if (local.isNotEmpty()) {
                    item(span = { GridItemSpan(maxLineSpan) }) {
                        Column {
                            SectionTitle("Mes jeux (émulateur)")
                            Text(
                                "Tes propres jeux, ouverts avec un émulateur déjà installé. Touche un jeu pour le lancer, ou « Retirer » pour l'enlever de la liste. HORIZON ne fournit, ne vend ni n'héberge aucun jeu ni émulateur de ces consoles.",
                                style = MaterialTheme.typography.bodyMedium,
                                color = HorizonOnSurfaceMuted
                            )
                        }
                    }
                    items(local, key = { "loc:" + it.uri }) { g ->
                        Column {
                            GameTile(
                                title = g.title,
                                seed = g.uri,
                                badge = g.platform.label.uppercase(),
                                reduce = appState.lightEffects,
                                onClick = {
                                    LocalGames.launch(context, g)?.let { Toast.makeText(context, it, Toast.LENGTH_LONG).show() }
                                }
                            )
                            TextButton(onClick = { removing = g }) { Text("Retirer") }
                        }
                    }
                }
                if (toDownload.isNotEmpty()) {
                    item(span = { GridItemSpan(maxLineSpan) }) { SectionTitle("À télécharger") }
                    items(toDownload, key = { "dl:" + it.id }) { game ->
                        GameTile(
                            title = game.title,
                            seed = game.id,
                            badge = "POSSÉDÉ",
                            favorite = appState.isFavorite(game.id),
                            reduce = appState.lightEffects,
                            onClick = { onOpenGame(game.id) }
                        )
                    }
                }
                if (wishlist.isNotEmpty()) {
                    item(span = { GridItemSpan(maxLineSpan) }) { SectionTitle("Favoris du Store") }
                    items(wishlist, key = { "fav:" + it.id }) { game ->
                        GameTile(
                            title = game.title,
                            seed = game.id,
                            favorite = true,
                            reduce = appState.lightEffects,
                            onClick = { onOpenGame(game.id) }
                        )
                    }
                }
            }
        }
    }

    pickedUri?.let { uri ->
        AlertDialog(
            onDismissRequest = { pickedUri = null },
            title = { Text("Pour quelle console ?") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text("Ajoute seulement des jeux que tu possèdes légalement. Choisis la console du fichier :")
                    Platform.values().forEach { platform ->
                        TextButton(onClick = {
                            try {
                                context.contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
                            } catch (e: Exception) {
                                // Certains sélecteurs n'offrent pas d'accès durable : le jeu devra être ajouté de nouveau.
                            }
                            val name = try {
                                context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use {
                                    if (it.moveToFirst()) it.getString(0) else null
                                }
                            } catch (e: Exception) {
                                null
                            } ?: "Jeu"
                            appState.addLocalGame(LocalGame(uri.toString(), name.substringBeforeLast('.'), platform))
                            pickedUri = null
                        }) { Text(platform.label) }
                    }
                }
            },
            confirmButton = {},
            dismissButton = { TextButton(onClick = { pickedUri = null }) { Text("Annuler") } }
        )
    }
    removing?.let { g ->
        AlertDialog(
            onDismissRequest = { removing = null },
            title = { Text("Retirer « ${g.title} » ?") },
            text = { Text("Le fichier du jeu n'est pas supprimé : il est seulement retiré de HORIZON GAME.") },
            confirmButton = { TextButton(onClick = { appState.removeLocalGame(g.uri); removing = null }) { Text("Retirer") } },
            dismissButton = { TextButton(onClick = { removing = null }) { Text("Annuler") } }
        )
    }
}
