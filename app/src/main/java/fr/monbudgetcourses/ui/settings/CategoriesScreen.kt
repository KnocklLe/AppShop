package fr.monbudgetcourses.ui.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.KeyboardArrowUp
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import fr.monbudgetcourses.data.db.CategoryEntity
import fr.monbudgetcourses.ui.LocalAppContainer
import fr.monbudgetcourses.ui.LocalMessenger
import fr.monbudgetcourses.ui.components.AppCard
import fr.monbudgetcourses.ui.components.BackTopBar
import fr.monbudgetcourses.ui.components.CategoryBadge
import fr.monbudgetcourses.ui.components.CategoryVisuals
import fr.monbudgetcourses.ui.components.ConfirmDialog
import kotlinx.coroutines.launch

@Composable
fun CategoriesScreen(onBack: () -> Unit) {
    val c = LocalAppContainer.current
    val messenger = LocalMessenger.current
    val categories by c.categories.observeAll().collectAsState(initial = emptyList())
    var editing by remember { mutableStateOf<CategoryEntity?>(null) }
    var creating by remember { mutableStateOf(false) }
    var deleting by remember { mutableStateOf<CategoryEntity?>(null) }

    fun move(index: Int, delta: Int) {
        val list = categories.toMutableList()
        val target = index + delta
        if (target !in list.indices) return
        val item = list.removeAt(index)
        list.add(target, item)
        c.appScope.launch { c.categories.move(list) }
    }

    Scaffold(
        topBar = { BackTopBar("Catégories", onBack) },
        floatingActionButton = { ExtendedFloatingActionButton(onClick = { creating = true }, icon = { Icon(Icons.Rounded.Add, null) }, text = { Text("Nouvelle catégorie") }) },
    ) { padding ->
        LazyColumn(Modifier.fillMaxSize().padding(padding), contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 96.dp)) {
            item {
                Text(
                    "Touchez une catégorie pour la modifier. L'ordre choisi est utilisé dans les listes de courses.",
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(bottom = 12.dp),
                )
            }
            item {
                AppCard(contentPadding = PaddingValues(vertical = 4.dp)) {
                    categories.forEachIndexed { i, cat ->
                        Row(
                            Modifier.fillMaxWidth().clickable { editing = cat }.padding(start = 16.dp, end = 4.dp, top = 6.dp, bottom = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            CategoryBadge(cat, size = 36.dp)
                            Spacer(Modifier.width(12.dp))
                            Text(cat.name, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
                            IconButton(onClick = { move(i, -1) }, enabled = i > 0) { Icon(Icons.Rounded.KeyboardArrowUp, "Monter") }
                            IconButton(onClick = { move(i, 1) }, enabled = i < categories.lastIndex) { Icon(Icons.Rounded.KeyboardArrowDown, "Descendre") }
                        }
                    }
                }
            }
        }
    }

    if (creating || editing != null) {
        CategoryEditor(
            initial = editing,
            onDismiss = { creating = false; editing = null },
            onSave = { name, icon, color ->
                val e = editing
                c.appScope.launch {
                    if (e == null) c.categories.add(name, icon, color) else c.categories.update(e.copy(name = name, iconKey = icon, colorArgb = color))
                }
            },
            onDelete = editing?.let { e -> { deleting = e } },
            canDelete = categories.size > 1,
        )
    }
    deleting?.let { cat ->
        ConfirmDialog(
            title = "Supprimer « ${cat.name} » ?",
            text = "Les produits et dépenses de cette catégorie deviendront « Non classé ». Les montants restent comptabilisés.",
            confirmLabel = "Supprimer", destructive = true,
            onConfirm = { c.appScope.launch { c.categories.delete(cat) }; messenger.show("Catégorie supprimée") },
            onDismiss = { deleting = null },
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun CategoryEditor(
    initial: CategoryEntity?,
    onDismiss: () -> Unit,
    onSave: (String, String, Long) -> Unit,
    onDelete: (() -> Unit)?,
    canDelete: Boolean,
) {
    var name by remember { mutableStateOf(initial?.name ?: "") }
    var icon by remember { mutableStateOf(initial?.iconKey ?: "other") }
    var color by remember { mutableStateOf(initial?.colorArgb ?: CategoryVisuals.palette.first()) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (initial == null) "Nouvelle catégorie" else "Modifier la catégorie") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                OutlinedTextField(value = name, onValueChange = { name = it.take(30) }, label = { Text("Nom") }, singleLine = true)
                Text("Icône", style = MaterialTheme.typography.labelLarge)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    CategoryVisuals.icons.forEach { (key, vector) ->
                        Box(
                            Modifier.size(40.dp)
                                .background(if (icon == key) Color(color).copy(alpha = 0.2f) else MaterialTheme.colorScheme.surfaceContainerHigh, CircleShape)
                                .clickable { icon = key },
                            contentAlignment = Alignment.Center,
                        ) { Icon(vector, contentDescription = key, tint = if (icon == key) Color(color) else MaterialTheme.colorScheme.onSurfaceVariant) }
                    }
                }
                Text("Couleur", style = MaterialTheme.typography.labelLarge)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    CategoryVisuals.palette.forEach { argb ->
                        Box(
                            Modifier.size(32.dp).background(Color(argb), CircleShape)
                                .then(if (argb == color) Modifier.border(3.dp, MaterialTheme.colorScheme.onSurface, CircleShape) else Modifier)
                                .clickable { color = argb }
                        )
                    }
                }
                Spacer(Modifier.height(4.dp))
            }
        },
        confirmButton = {
            TextButton(enabled = name.isNotBlank(), onClick = { onSave(name.trim(), icon, color); onDismiss() }) { Text("Enregistrer") }
        },
        dismissButton = {
            Row {
                if (onDelete != null && canDelete) {
                    TextButton(onClick = { onDelete(); onDismiss() }) {
                        Icon(Icons.Rounded.Delete, null, tint = MaterialTheme.colorScheme.error)
                        Text("Supprimer", color = MaterialTheme.colorScheme.error)
                    }
                }
                TextButton(onClick = onDismiss) { Text("Annuler") }
            }
        },
    )
}

