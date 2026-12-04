package com.lifetracker.app.ui

import android.widget.Toast
import androidx.annotation.DrawableRes
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.DropdownMenu
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.material3.Text
import com.lifetracker.app.R
import com.lifetracker.app.data.KIND_EXPENSE
import com.lifetracker.app.data.KIND_INCOME
import com.lifetracker.app.data.MoneyCategories
import com.lifetracker.app.data.MoneyCategoryEntity
import com.lifetracker.app.data.MoneyEntryEntity
import com.lifetracker.app.data.MoneyTagEntity
import com.lifetracker.app.data.MoneyTags
import com.lifetracker.app.ui.theme.LocalPaper
import com.lifetracker.app.ui.theme.PaperButton
import com.lifetracker.app.ui.theme.PaperButtonStyle
import com.lifetracker.app.ui.theme.PaperDialog
import com.lifetracker.app.ui.theme.PaperField
import com.lifetracker.app.ui.theme.PaperPill

/** A BeeCount page header: a back arrow, the title, and any action buttons on the right. */
@Composable
internal fun BcPageHeader(title: String, onBack: () -> Unit, actions: @Composable RowScope.() -> Unit = {}) {
    val p = LocalPaper.current
    Row(
        modifier = Modifier.fillMaxWidth().height(56.dp).padding(horizontal = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        BcIconButton(R.drawable.lc_chevron_left, onBack)
        Text(
            title, fontSize = 18.sp, fontWeight = FontWeight.SemiBold, color = p.ink, maxLines = 1,
            overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f).padding(horizontal = 4.dp),
        )
        actions()
    }
}

@Composable
internal fun BcIconButton(@DrawableRes icon: Int, onClick: () -> Unit, size: Int = 44) {
    val p = LocalPaper.current
    Box(
        modifier = Modifier.size(size.dp).clip(CircleShape).clickable(role = Role.Button, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) { PaperIcon(icon, size = 22.dp, tint = p.ink) }
}

/** Two or three words in a soft track; the chosen one gets the highlighter fill. */
@Composable
internal fun BcSegments(labels: List<String>, selected: Int, onSelect: (Int) -> Unit, modifier: Modifier = Modifier) {
    val p = LocalPaper.current
    Row(
        modifier = modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(p.surface2).padding(3.dp),
        horizontalArrangement = Arrangement.spacedBy(3.dp),
    ) {
        labels.forEachIndexed { i, label ->
            val on = i == selected
            Box(
                modifier = Modifier
                    .weight(1f)
                    .heightIn(min = 34.dp)
                    .clip(RoundedCornerShape(11.dp))
                    .background(if (on) p.sun.copy(alpha = 0.45f) else Color.Transparent)
                    .clickable(role = Role.Tab) { onSelect(i) },
                contentAlignment = Alignment.Center,
            ) {
                Text(label, fontSize = 13.sp, fontWeight = if (on) FontWeight.SemiBold else FontWeight.Normal, color = if (on) p.ink else p.ink2)
            }
        }
    }
}

@Composable
internal fun BcHairline(start: Int = 0) {
    Box(Modifier.fillMaxWidth().padding(start = start.dp).height(1.dp).background(Color.Black.copy(alpha = 0.06f)))
}

private enum class CatMenu { None, Menu, Move, Clear, Settings }

/**
 * BeeCount's Category Management page: Expense / Income tabs and one card of main categories. A main category with
 * sub-categories opens to show them; the grip box opens a menu to move it, add a sub-category or move its records.
 */
@Composable
internal fun BcCategoriesScreen(
    categories: List<MoneyCategoryEntity>,
    entries: List<MoneyEntryEntity>,
    usedIds: Set<String>,
    columns: Int,
    onBack: () -> Unit,
    onNew: (kind: Int, parentId: String) -> Unit,
    onEdit: (MoneyCategoryEntity) -> Unit,
    onReorder: (List<MoneyCategoryEntity>) -> Unit,
    onMigrate: (from: MoneyCategoryEntity, to: MoneyCategoryEntity) -> Unit,
    onClearUnused: (kind: Int, onDone: (Int) -> Unit) -> Unit,
    onColumns: (Int) -> Unit,
) {
    val p = LocalPaper.current
    val context = LocalContext.current
    var kind by rememberSaveable { mutableStateOf(KIND_EXPENSE) }
    var open by remember { mutableStateOf(setOf<String>()) }
    var menuFor by remember { mutableStateOf<MoneyCategoryEntity?>(null) }
    var moveFrom by remember { mutableStateOf<MoneyCategoryEntity?>(null) }
    var moveTo by remember { mutableStateOf<MoneyCategoryEntity?>(null) }
    var dialog by remember { mutableStateOf(CatMenu.None) }
    val inset = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()

    val counts = remember(entries) { entries.groupingBy { it.categoryId }.eachCount() }
    val ofKind = categories.filter { it.kind == kind }
    val top = ofKind.filter { it.parentId.isEmpty() }.sortedWith(compareBy({ it.sortOrder }, { it.name }))
    fun childrenOf(c: MoneyCategoryEntity) = ofKind.filter { it.parentId == c.id }.sortedWith(compareBy({ it.sortOrder }, { it.name }))
    fun records(c: MoneyCategoryEntity) = (counts[c.id] ?: 0) + childrenOf(c).sumOf { counts[it.id] ?: 0 }
    val clearable = MoneyCategories.unused(ofKind, usedIds)

    Column(modifier = Modifier.fillMaxSize().statusBarsPadding()) {
        BcPageHeader("Category Management", onBack) {
            BcIconButton(R.drawable.lc_plus, { onNew(kind, "") })
            BcIconButton(R.drawable.lc_sliders_horizontal, { dialog = CatMenu.Settings })
        }
        BcSegments(listOf("Expense", "Income"), if (kind == KIND_EXPENSE) 0 else 1, { kind = if (it == 0) KIND_EXPENSE else KIND_INCOME }, Modifier.padding(horizontal = 17.dp))
        Spacer(Modifier.height(10.dp))
        LazyColumn(
            modifier = Modifier.weight(1f).fillMaxWidth(),
            contentPadding = PaddingValues(start = 17.dp, end = 17.dp, bottom = inset + 24.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            if (top.isEmpty()) {
                item {
                    Column(
                        modifier = Modifier.fillMaxWidth().clip(BcCardShape).background(p.surface).padding(24.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        PaperIcon(R.drawable.lc_grid_2x2, size = 36.dp, tint = p.ink2)
                        Spacer(Modifier.height(12.dp))
                        Text("No categories", fontSize = 16.sp, color = p.ink)
                        Spacer(Modifier.height(12.dp))
                        PaperButton("New Category", { onNew(kind, "") }, style = PaperButtonStyle.Ghost, small = true)
                    }
                }
            } else {
                item {
                    Column(modifier = Modifier.fillMaxWidth().clip(BcCardShape).background(p.surface)) {
                        top.forEachIndexed { index, c ->
                            if (index > 0) BcHairline(start = 58)
                            val kids = childrenOf(c)
                            val expanded = c.id in open
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(min = 60.dp)
                                    .clickable(role = Role.Button) { if (kids.isEmpty()) onEdit(c) else open = if (expanded) open - c.id else open + c.id }
                                    .padding(start = 12.dp, end = 8.dp, top = 9.dp, bottom = 9.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                BcCategoryBox(c, 36)
                                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                        Text(
                                            c.name, fontSize = 14.sp, fontWeight = FontWeight.Medium, color = if (c.archived) p.ink2 else p.ink,
                                            maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false),
                                        )
                                        if (kids.isNotEmpty()) PaperIcon(if (expanded) R.drawable.lc_chevron_up else R.drawable.lc_chevron_down, size = 14.dp, tint = p.ink2)
                                    }
                                    val detail = (if (kids.isEmpty()) "" else "${kids.size} Subcategory · ") + "Records: ${records(c)}" + (if (c.archived) " · Hidden" else "")
                                    Text(detail, fontSize = 11.sp, color = p.ink2, maxLines = 1)
                                }
                                Box(
                                    Modifier.size(32.dp).clip(CircleShape).clickable(role = Role.Button) { onEdit(c) },
                                    contentAlignment = Alignment.Center,
                                ) { PaperIcon(R.drawable.lc_chevron_right, size = 16.dp, tint = p.ink2) }
                                Box {
                                    Box(
                                        Modifier.size(width = 32.dp, height = 38.dp).clip(RoundedCornerShape(10.dp)).background(p.surface2)
                                            .clickable(role = Role.Button) { menuFor = c; dialog = CatMenu.Menu },
                                        contentAlignment = Alignment.Center,
                                    ) { PaperIcon(R.drawable.lc_grip_vertical, size = 18.dp, tint = p.ink2) }
                                    DropdownMenu(
                                        expanded = dialog == CatMenu.Menu && menuFor?.id == c.id,
                                        onDismissRequest = { dialog = CatMenu.None },
                                        modifier = Modifier.background(p.surface),
                                    ) {
                                        BcMenuItem(R.drawable.lc_plus, "Add subcategory") { dialog = CatMenu.None; onNew(kind, c.id) }
                                        if (index > 0) BcMenuItem(R.drawable.lc_arrow_up_to_line, "Move to top") { dialog = CatMenu.None; onReorder(MoneyCategories.move(top, index, 0)) }
                                        if (index > 0) BcMenuItem(R.drawable.lc_chevron_up, "Move up") { dialog = CatMenu.None; onReorder(MoneyCategories.move(top, index, index - 1)) }
                                        if (index < top.size - 1) BcMenuItem(R.drawable.lc_chevron_down, "Move down") { dialog = CatMenu.None; onReorder(MoneyCategories.move(top, index, index + 1)) }
                                        BcMenuItem(R.drawable.lc_arrow_left_right, "Move records to another category") { dialog = CatMenu.None; moveFrom = c; moveTo = null; dialog = CatMenu.Move }
                                    }
                                }
                            }
                            if (expanded) {
                                Column(Modifier.fillMaxWidth().padding(start = 58.dp, end = 12.dp, bottom = 12.dp)) {
                                    ChipFlow(maxLines = 12) {
                                        kids.forEach { k -> BcSubCategoryChip(k, onClick = { onEdit(k) }) }
                                        BcSubCategoryChip(null, label = "+ New", onClick = { onNew(kind, c.id) })
                                    }
                                }
                            }
                        }
                    }
                }
            }
            item {
                Column(modifier = Modifier.fillMaxWidth().clip(BcCardShape).background(p.surface)) {
                    BcMenuRow(R.drawable.lc_trash, "Clear unused categories", if (clearable.isEmpty()) "Nothing to clear" else "${clearable.size} not used by any record") {
                        if (clearable.isEmpty()) Toast.makeText(context, "No unused categories", Toast.LENGTH_SHORT).show() else dialog = CatMenu.Clear
                    }
                }
            }
            item {
                Text("Tap the grip on the right to move a category, add a subcategory or move its records.", fontSize = 11.sp, color = p.ink2, modifier = Modifier.padding(horizontal = 4.dp))
            }
        }
    }

    if (dialog == CatMenu.Clear) {
        PaperDialog(
            title = "Clear unused categories?",
            onDismiss = { dialog = CatMenu.None },
            confirmText = "Clear",
            confirmStyle = PaperButtonStyle.Danger,
            dismissText = "Keep",
            onConfirm = {
                dialog = CatMenu.None
                onClearUnused(kind) { n -> Toast.makeText(context, if (n == 1) "1 category cleared" else "$n categories cleared", Toast.LENGTH_SHORT).show() }
            },
        ) {
            Text("These have no records and will be deleted:", fontSize = 12.sp, color = p.ink2)
            Column(Modifier.heightIn(max = 220.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                clearable.forEach { Text("• " + it.name, fontSize = 13.sp, color = p.ink) }
            }
        }
    }

    if (dialog == CatMenu.Settings) {
        PaperDialog(title = "Add screen", onDismiss = { dialog = CatMenu.None }, confirmText = "Done", dismissText = "Close", onConfirm = { dialog = CatMenu.None }) {
            Text("Categories in each row on the Add screen", fontSize = 12.sp, color = p.ink2)
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                PaperPill("4", columns == 4, { onColumns(4) })
                PaperPill("5", columns == 5, { onColumns(5) })
            }
        }
    }

    val from = moveFrom
    if (dialog == CatMenu.Move && from != null) {
        val target = moveTo
        val options = categories.filter { it.kind == from.kind && it.id != from.id && !it.archived }
        PaperDialog(
            title = if (target == null) "Move records of \"${from.name}\" to…" else "Move ${counts[from.id] ?: 0} records?",
            onDismiss = { dialog = CatMenu.None; moveFrom = null; moveTo = null },
            confirmText = if (target == null) "Next" else "Move",
            confirmEnabled = target != null,
            dismissText = "Cancel",
            onConfirm = {
                onMigrate(from, target!!)
                dialog = CatMenu.None; moveFrom = null; moveTo = null
            },
        ) {
            if (target == null) {
                Column(Modifier.heightIn(max = 320.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    options.forEach { o ->
                        val parent = categories.firstOrNull { it.id == o.parentId }
                        Row(
                            modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).clickable { moveTo = o }.padding(horizontal = 8.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            BcCategoryBox(o, 30)
                            Text((parent?.let { it.name + " / " } ?: "") + o.name, fontSize = 14.sp, color = p.ink, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                    }
                }
            } else {
                Text(
                    "Every record and saved item under \"${from.name}\" moves to \"${target.name}\". The category \"${from.name}\" stays, empty.",
                    fontSize = 13.sp, color = p.ink,
                )
            }
        }
    }
}

/** A category's coloured square with its icon (or its first letter). */
@Composable
internal fun BcCategoryBox(c: MoneyCategoryEntity, size: Int) {
    val p = LocalPaper.current
    val tint = argbColor(c.color)
    Box(
        Modifier.size(size.dp).clip(RoundedCornerShape((size / 3).dp)).background(tint.copy(alpha = 0.2f)),
        contentAlignment = Alignment.Center,
    ) { IconGlyph(c.icon, p.ink, (size * 0.55f).dp, fallback = c.name) }
}

@Composable
private fun BcSubCategoryChip(c: MoneyCategoryEntity?, onClick: () -> Unit, label: String = "") {
    val p = LocalPaper.current
    Row(
        modifier = Modifier
            .heightIn(min = 44.dp)
            .clip(RoundedCornerShape(11.dp))
            .background(p.surface2)
            .clickable(role = Role.Button, onClick = onClick)
            .padding(horizontal = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        if (c != null) IconGlyph(c.icon, p.ink, 15.dp, fallback = c.name)
        Text(c?.name ?: label, fontSize = 12.sp, color = if (c?.archived == true) p.ink2 else p.ink, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.widthIn(max = 120.dp))
    }
}

/** BeeCount's Tags page: a two-column grid of tags with their colour and how many records carry them. */
@Composable
internal fun BcTagsScreen(
    tags: List<MoneyTagEntity>,
    counts: Map<String, Int>,
    onBack: () -> Unit,
    onOpen: (String) -> Unit,
    onSave: (MoneyTagEntity, oldName: String?) -> Unit,
    onDelete: (String) -> Unit,
    onClearUnused: ((Int) -> Unit) -> Unit,
) {
    val p = LocalPaper.current
    val context = LocalContext.current
    var editing by remember { mutableStateOf<MoneyTagEntity?>(null) }
    var making by remember { mutableStateOf(false) }
    var deleting by remember { mutableStateOf<MoneyTagEntity?>(null) }
    var menu by remember { mutableStateOf(false) }
    val inset = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
    fun countOf(t: MoneyTagEntity) = counts.entries.filter { it.key.equals(t.name, ignoreCase = true) }.sumOf { it.value }

    Column(modifier = Modifier.fillMaxSize().statusBarsPadding()) {
        BcPageHeader("Tags", onBack) {
            BcIconButton(R.drawable.lc_plus, { making = true })
            Box {
                BcIconButton(R.drawable.lc_ellipsis_vertical, { menu = true })
                DropdownMenu(expanded = menu, onDismissRequest = { menu = false }, modifier = Modifier.background(p.surface)) {
                    BcMenuItem(R.drawable.lc_plus, "Add Tag") { menu = false; making = true }
                    BcMenuItem(R.drawable.lc_trash, "Clear Unused Tags") {
                        menu = false
                        onClearUnused { n -> Toast.makeText(context, if (n == 0) "No unused tags" else if (n == 1) "1 tag cleared" else "$n tags cleared", Toast.LENGTH_SHORT).show() }
                    }
                }
            }
        }
        if (tags.isEmpty()) {
            Column(
                modifier = Modifier.fillMaxSize().padding(24.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center,
            ) {
                PaperIcon(R.drawable.lc_tag, size = 36.dp, tint = p.ink2)
                Spacer(Modifier.height(12.dp))
                Text("No tags yet", fontSize = 16.sp, color = p.ink)
                Spacer(Modifier.height(6.dp))
                Text("Tap + to add a tag", fontSize = 12.sp, color = p.ink2)
            }
        } else {
            LazyColumn(
                modifier = Modifier.weight(1f).fillMaxWidth(),
                contentPadding = PaddingValues(start = 17.dp, end = 17.dp, top = 4.dp, bottom = inset + 24.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                tags.chunked(2).forEach { pair ->
                    item(key = pair.joinToString("|") { it.name }) {
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            pair.forEach { t ->
                                Row(
                                    modifier = Modifier
                                        .weight(1f)
                                        .clip(RoundedCornerShape(16.dp))
                                        .background(p.surface)
                                        .clickable(role = Role.Button) { onOpen(t.name) }
                                        .padding(start = 12.dp, end = 4.dp, top = 8.dp, bottom = 8.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                ) {
                                    Box(Modifier.size(10.dp).clip(CircleShape).background(argbColor(t.color)))
                                    Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                        Text(t.name, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = p.ink, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                        Text("${countOf(t)} transactions", fontSize = 11.sp, color = p.ink2, maxLines = 1)
                                    }
                                    Box(Modifier.size(34.dp).clip(CircleShape).clickable(role = Role.Button) { editing = t }, contentAlignment = Alignment.Center) {
                                        PaperIcon(R.drawable.lc_pencil_line, size = 16.dp, tint = p.ink2)
                                    }
                                    Box(Modifier.size(34.dp).clip(CircleShape).clickable(role = Role.Button) { deleting = t }, contentAlignment = Alignment.Center) {
                                        PaperIcon(R.drawable.lc_trash, size = 16.dp, tint = p.ink2)
                                    }
                                }
                            }
                            if (pair.size == 1) Spacer(Modifier.weight(1f))
                        }
                    }
                }
            }
        }
    }

    if (making) {
        BcTagEditor(initial = null, others = tags.map { it.name }, defaultColor = MoneyTags.colorAt(tags.size), onSave = { t -> onSave(t, null); making = false }, onDismiss = { making = false })
    }
    editing?.let { t ->
        BcTagEditor(initial = t, others = tags.map { it.name }.filterNot { it == t.name }, defaultColor = t.color, onSave = { n -> onSave(n, t.name); editing = null }, onDismiss = { editing = null })
    }
    deleting?.let { t ->
        PaperDialog(
            title = "Delete tag",
            onDismiss = { deleting = null },
            confirmText = "Delete",
            confirmStyle = PaperButtonStyle.Danger,
            dismissText = "Keep",
            onConfirm = { onDelete(t.name); deleting = null },
        ) {
            Text("Delete tag \"${t.name}\"? This will not affect associated transactions.", fontSize = 13.sp, color = p.ink)
        }
    }
}

/** Tag name and one of the twenty colours, with a preview of how the tag looks. */
@Composable
private fun BcTagEditor(
    initial: MoneyTagEntity?,
    others: List<String>,
    defaultColor: Long,
    onSave: (MoneyTagEntity) -> Unit,
    onDismiss: () -> Unit,
) {
    val p = LocalPaper.current
    var name by remember { mutableStateOf(initial?.name.orEmpty()) }
    var color by remember { mutableStateOf(defaultColor) }
    var tried by remember { mutableStateOf(false) }
    val problem = MoneyTags.problem(name, others)
    PaperDialog(
        title = if (initial == null) "New tag" else "Edit tag",
        onDismiss = onDismiss,
        confirmText = "Save",
        onConfirm = {
            if (problem != null) tried = true
            else onSave(MoneyTagEntity(name.trim(), color, initial?.sortOrder ?: -1))
        },
    ) {
        Text(
            name.trim().ifEmpty { "Tag" }, fontSize = 13.sp, color = p.ink, maxLines = 1, overflow = TextOverflow.Ellipsis,
            modifier = Modifier.clip(RoundedCornerShape(10.dp)).background(argbColor(color).copy(alpha = 0.25f)).padding(horizontal = 12.dp, vertical = 6.dp),
        )
        PaperField(name, { if (it.length <= MoneyTags.MAX_NAME) name = it }, "Tag Name", singleLine = true)
        if (tried && problem != null) Text(problem, fontSize = 12.sp, color = p.bad)
        Text("Tag Color", fontSize = 12.sp, color = p.ink2)
        ChipFlow(maxLines = 6, spacing = 10.dp) {
            MoneyTags.PALETTE.forEach { c ->
                val on = c == color
                Box(
                    modifier = Modifier
                        .size(30.dp)
                        .clip(CircleShape)
                        .background(argbColor(c))
                        .then(if (on) Modifier.border(2.dp, p.ink, CircleShape) else Modifier)
                        .clickable { color = c },
                    contentAlignment = Alignment.Center,
                ) { if (on) PaperIcon(R.drawable.lc_check, size = 16.dp, tint = Color.White) }
            }
        }
    }
}
