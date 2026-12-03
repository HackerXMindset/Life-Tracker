package com.lifetracker.app.ui

import androidx.annotation.DrawableRes
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.lifetracker.app.R
import com.lifetracker.app.data.MoneyAccountEntity
import com.lifetracker.app.data.MoneyAccountTypes
import com.lifetracker.app.data.MoneyCategoryEntity
import com.lifetracker.app.data.MoneyStats
import com.lifetracker.app.ui.theme.LocalPaper
import com.lifetracker.app.ui.theme.PaperButton
import com.lifetracker.app.ui.theme.PaperButtonStyle
import com.lifetracker.app.ui.theme.PaperDialog
import com.lifetracker.app.ui.theme.PaperField
import com.lifetracker.app.ui.theme.PaperPill
import com.lifetracker.app.ui.theme.PaperSheet
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.ui.text.input.KeyboardType

/*
 * The small pieces of the BeeCount-style Add screen: category tiles, keypad keys and the sheets that open from it.
 * Colours are the paper theme's: primary is the highlighter (paper.sun), soft fill is worn paper (paper.surface2).
 */

internal val BcCardShape = RoundedCornerShape(22.dp)
internal val BcSmallCardShape = RoundedCornerShape(18.dp)

/** One category in the grid: a rounded icon box and a small label. A parent with children shows a tiny chevron. */
@Composable
internal fun BcCatTile(
    name: String,
    icon: String,
    selected: Boolean,
    chevron: Int?,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    @DrawableRes glyph: Int? = null,
) {
    val p = LocalPaper.current
    Column(
        modifier = modifier
            .heightIn(min = 64.dp)
            .clip(RoundedCornerShape(12.dp))
            .clickable(role = Role.Button, onClick = onClick)
            .padding(vertical = 6.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Box(
            modifier = Modifier
                .size(34.dp)
                .clip(RoundedCornerShape(12.dp))
                .background(if (selected) p.sun else p.surface2),
            contentAlignment = Alignment.Center,
        ) {
            if (glyph != null) PaperIcon(glyph, size = 18.dp, tint = p.ink) else IconGlyph(icon, p.ink, 18.dp, fallback = name)
            if (chevron != null) {
                PaperIcon(
                    chevron, size = 13.dp, tint = p.ink2,
                    modifier = Modifier.align(Alignment.BottomEnd).offset(x = (-1).dp, y = (-1).dp),
                )
            }
        }
        Spacer(Modifier.height(4.dp))
        Text(
            name, fontSize = 11.sp, color = p.ink, maxLines = 1, overflow = TextOverflow.Ellipsis,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal, textAlign = TextAlign.Center,
            modifier = Modifier.padding(horizontal = 2.dp),
        )
    }
}

/** A sub-category chip inside the strip under an opened parent. */
@Composable
internal fun BcSubChip(category: MoneyCategoryEntity, selected: Boolean, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val p = LocalPaper.current
    Row(
        modifier = modifier
            .heightIn(min = 44.dp)
            .clip(RoundedCornerShape(12.dp))
            .background(if (selected) p.surface else Color.Transparent)
            .clickable(role = Role.Button, onClick = onClick)
            .padding(horizontal = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp, Alignment.CenterHorizontally),
    ) {
        IconGlyph(category.icon, p.ink, 16.dp, fallback = category.name)
        Text(
            category.name, fontSize = 11.sp, color = p.ink, maxLines = 1, overflow = TextOverflow.Ellipsis,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
        )
    }
}

/** A keypad key. Digits sit on the card colour; operators are tinted with the highlighter. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun BcKey(
    label: String?,
    @DrawableRes icon: Int?,
    operator: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    onLongClick: (() -> Unit)? = null,
) {
    val p = LocalPaper.current
    val fill = if (operator) p.sun.copy(alpha = 0.32f) else p.surface
    Box(
        modifier = modifier
            .height(46.dp)
            .clip(RoundedCornerShape(12.dp))
            .background(fill)
            .combinedClickable(role = Role.Button, onClick = onClick, onLongClick = onLongClick),
        contentAlignment = Alignment.Center,
    ) {
        if (icon != null) PaperIcon(icon, size = 20.dp, tint = p.ink)
        else Text(label.orEmpty(), fontSize = if (operator) 25.sp else 24.sp, fontWeight = FontWeight.Medium, color = p.ink)
    }
}

/** A chip in the details row: icon, text, optional chevron. */
@Composable
internal fun BcChip(
    @DrawableRes icon: Int,
    text: String,
    active: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    chevron: Boolean = false,
    iconSize: Dp = 16.dp,
) {
    val p = LocalPaper.current
    Row(
        modifier = modifier
            .heightIn(min = 32.dp)
            .clip(RoundedCornerShape(10.dp))
            .clickable(role = Role.Button, onClick = onClick)
            .padding(horizontal = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        PaperIcon(icon, size = iconSize, tint = if (active) p.ink else p.ink2)
        Text(
            text, fontSize = 12.sp, color = if (active) p.ink else p.ink2, maxLines = 1, overflow = TextOverflow.Ellipsis,
            modifier = Modifier.widthIn(max = 120.dp),
        )
        if (chevron) PaperIcon(R.drawable.lc_chevron_down, size = 12.dp, tint = p.ink2)
    }
}

/** The bordered chip that holds the currency on the amount card. */
@Composable
internal fun BcCurrencyChip(code: String, onClick: () -> Unit) {
    val p = LocalPaper.current
    Row(
        modifier = Modifier
            .heightIn(min = 30.dp)
            .clip(RoundedCornerShape(10.dp))
            .border(1.dp, p.line.copy(alpha = 0.6f), RoundedCornerShape(10.dp))
            .clickable(role = Role.Button, onClick = onClick)
            .padding(horizontal = 8.dp, vertical = 3.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(5.dp),
    ) {
        Text(code, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = p.ink)
        PaperIcon(R.drawable.lc_chevron_down, size = 12.dp, tint = p.ink2)
    }
}

/** A "From account" / "To account" line on the Transfer tab. */
@Composable
internal fun BcMenuRow(@DrawableRes icon: Int, title: String, subtitle: String, onClick: () -> Unit) {
    val p = LocalPaper.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 53.dp)
            .clickable(role = Role.Button, onClick = onClick)
            .padding(horizontal = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(28.dp), contentAlignment = Alignment.CenterStart) { PaperIcon(icon, size = 24.dp, tint = p.ink) }
        Column(Modifier.weight(1f).padding(start = 4.dp)) {
            Text(title, fontSize = 14.sp, color = p.ink)
            Text(subtitle, fontSize = 11.sp, color = p.ink2, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        PaperIcon(R.drawable.lc_chevron_right, size = 16.dp, tint = p.ink2)
    }
}

/** The "More categories" sheet: one searchable list of parents and their children; Confirm picks the highlighted one. */
@Composable
internal fun BcMoreCategoriesSheet(
    categories: List<MoneyCategoryEntity>,
    selectedId: String?,
    onConfirm: (String) -> Unit,
    onManage: () -> Unit,
    onDismiss: () -> Unit,
) {
    val p = LocalPaper.current
    var query by remember { mutableStateOf("") }
    var pending by remember { mutableStateOf(selectedId) }
    val mains = categories.filter { it.parentId.isEmpty() }
    val rows = buildList {
        mains.forEach { main ->
            val kids = categories.filter { it.parentId == main.id }
            val mainHit = query.isBlank() || main.name.contains(query, ignoreCase = true)
            val shown = if (mainHit) kids else kids.filter { it.name.contains(query, ignoreCase = true) }
            if (mainHit || shown.isNotEmpty()) {
                add(main to false)
                shown.forEach { add(it to true) }
            }
        }
    }
    PaperSheet(onDismiss = onDismiss) {
        Column(modifier = Modifier.fillMaxWidth().fillMaxHeight(0.65f).navigationBarsPadding().padding(horizontal = 16.dp)) {
            PaperField(query, { query = it }, "Search categories", singleLine = true)
            LazyColumn(modifier = Modifier.weight(1f).padding(top = 8.dp)) {
                items(rows, key = { it.first.id }) { (cat, child) ->
                    val on = cat.id == pending
                    val leaf = child || categories.none { it.parentId == cat.id }
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(start = if (child) 28.dp else 0.dp, top = 2.dp, bottom = 2.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .background(if (on) p.sun.copy(alpha = 0.45f) else Color.Transparent)
                            .clickable(enabled = leaf) { pending = cat.id }
                            .padding(horizontal = 10.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        IconGlyph(cat.icon, if (leaf) p.ink else p.ink2, 18.dp, fallback = cat.name)
                        Text(
                            cat.name, fontSize = 14.sp, color = if (leaf) p.ink else p.ink2,
                            fontWeight = if (child) FontWeight.Normal else FontWeight.SemiBold,
                        )
                    }
                }
                if (rows.isEmpty()) item { Text("No categories match.", fontSize = 13.sp, color = p.ink2, modifier = Modifier.padding(12.dp)) }
            }
            Row(modifier = Modifier.fillMaxWidth().padding(vertical = 10.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                PaperButton("Category management", onManage, style = PaperButtonStyle.Ghost, small = true, modifier = Modifier.weight(1f))
                PaperButton("Cancel", onDismiss, style = PaperButtonStyle.Ghost, small = true)
                PaperButton("Confirm", { pending?.let(onConfirm) }, small = true)
            }
        }
    }
}

/** Where the money sits: pick an account, or make one. [noneLabel] adds a "No Account" line. */
@Composable
internal fun BcAccountSheet(
    title: String,
    accounts: List<MoneyAccountEntity>,
    selectedId: String,
    noneLabel: String?,
    onPick: (String) -> Unit,
    onCreate: (MoneyAccountEntity) -> Unit,
    onDismiss: () -> Unit,
) {
    val p = LocalPaper.current
    var making by remember { mutableStateOf(false) }
    PaperSheet(onDismiss = onDismiss) {
        Column(
            modifier = Modifier.fillMaxWidth().navigationBarsPadding().padding(start = 16.dp, end = 16.dp, bottom = 16.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            Text(title, fontSize = 16.sp, fontWeight = FontWeight.Bold, color = p.ink, modifier = Modifier.padding(bottom = 8.dp))
            if (noneLabel != null) AccountLine(null, noneLabel, selectedId.isEmpty()) { onPick("") }
            accounts.filter { !it.archived || it.id == selectedId }.forEach { a ->
                AccountLine(MoneyAccountTypes.icon(a.type), a.name, a.id == selectedId) { onPick(a.id) }
            }
            if (accounts.isEmpty()) {
                Text("No accounts yet. Make one for cash, a bank or a card.", fontSize = 12.sp, color = p.ink2, modifier = Modifier.padding(vertical = 6.dp))
            }
            PaperButton("+ New account", { making = true }, style = PaperButtonStyle.Ghost, small = true, modifier = Modifier.padding(top = 8.dp))
        }
    }
    if (making) BcNewAccountDialog(count = accounts.size, onCreate = { onCreate(it); making = false }, onDismiss = { making = false })
}

/** Name, kind and starting money for a new account. [count] picks the colour. */
@Composable
internal fun BcNewAccountDialog(count: Int, onCreate: (MoneyAccountEntity) -> Unit, onDismiss: () -> Unit) {
    var name by remember { mutableStateOf("") }
    var type by remember { mutableStateOf(MoneyAccountTypes.all.first()) }
    var start by remember { mutableStateOf("") }
    PaperDialog(
        title = "New account",
        onDismiss = onDismiss,
        confirmText = "Add",
        confirmEnabled = name.isNotBlank(),
        onConfirm = {
            onCreate(
                MoneyAccountEntity(
                    id = MoneyStats.newId(), name = name.trim(), type = type,
                    color = ACTIVITY_PALETTE[count % ACTIVITY_PALETTE.size],
                    sortOrder = -1, archived = false, startBalance = MoneyStats.parseAmount(start) ?: 0.0,
                ),
            )
        },
    ) {
        PaperField(name, { name = it }, "Name", singleLine = true)
        ChipFlow { MoneyAccountTypes.all.forEach { t -> PaperPill(MoneyAccountTypes.label(t), type == t, { type = t }) } }
        PaperField(
            start, { start = it }, "Money in it now (optional)", singleLine = true,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
        )
    }
}

@Composable
private fun AccountLine(icon: String?, name: String, selected: Boolean, onClick: () -> Unit) {
    val p = LocalPaper.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(if (selected) p.sun.copy(alpha = 0.45f) else Color.Transparent)
            .clickable(onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        if (icon != null) IconGlyph(icon, p.ink, 18.dp, fallback = name) else Spacer(Modifier.size(18.dp))
        Text(name, fontSize = 14.sp, color = p.ink, modifier = Modifier.weight(1f))
        if (selected) PaperIcon(R.drawable.lc_check, size = 16.dp, tint = p.ink)
    }
}

/** Tags: tap to switch them on or off, or type a new one. */
@Composable
internal fun BcTagSheet(
    known: List<String>,
    chosen: List<String>,
    onChange: (List<String>) -> Unit,
    onDismiss: () -> Unit,
) {
    val p = LocalPaper.current
    var text by remember { mutableStateOf("") }
    val options = (known + chosen).distinctBy { it.lowercase() }
    fun add() {
        val t = text.replace(",", " ").trim()
        if (t.isNotEmpty() && chosen.none { it.equals(t, true) }) onChange(chosen + t)
        text = ""
    }
    PaperSheet(onDismiss = onDismiss) {
        Column(
            modifier = Modifier.fillMaxWidth().navigationBarsPadding().padding(start = 16.dp, end = 16.dp, bottom = 16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Text("Tags", fontSize = 16.sp, fontWeight = FontWeight.Bold, color = p.ink)
            if (options.isNotEmpty()) {
                ChipFlow(maxLines = 6) {
                    options.forEach { t ->
                        val on = chosen.any { it.equals(t, true) }
                        PaperPill(t, on, { onChange(if (on) chosen.filterNot { it.equals(t, true) } else chosen + t) })
                    }
                }
            }
            PaperField(text, { text = it }, "New tag", singleLine = true)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                PaperButton("Add tag", { add() }, style = PaperButtonStyle.Ghost, small = true)
                PaperButton("Done", { add(); onDismiss() }, small = true)
            }
        }
    }
}

/** Who this money came from, or whose money it was spent out of. */
@Composable
internal fun BcPersonSheet(
    expense: Boolean,
    person: String,
    people: List<String>,
    onChange: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    val p = LocalPaper.current
    PaperSheet(onDismiss = onDismiss) {
        Column(
            modifier = Modifier.fillMaxWidth().navigationBarsPadding().padding(start = 16.dp, end = 16.dp, bottom = 16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Text(if (expense) "Spent from whose money?" else "Received from", fontSize = 16.sp, fontWeight = FontWeight.Bold, color = p.ink)
            PaperField(person, onChange, "Name (optional)", singleLine = true)
            if (people.isNotEmpty()) {
                ChipFlow(maxLines = 5) {
                    people.forEach { n -> PaperPill(n, MoneyStats.samePerson(n, person), { onChange(n) }) }
                }
            }
            if (expense) Text("Pick someone to take it out of what they gave you.", fontSize = 12.sp, color = p.ink2)
            PaperButton("Done", onDismiss, small = true)
        }
    }
}
