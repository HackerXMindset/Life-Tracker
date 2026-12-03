package com.lifetracker.app.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.lifetracker.app.data.KIND_EXPENSE
import com.lifetracker.app.data.KIND_INCOME
import com.lifetracker.app.data.MoneyCategoryEntity
import com.lifetracker.app.data.MoneyEntryEntity
import com.lifetracker.app.data.MoneyStats
import com.lifetracker.app.data.MoneyViews
import com.lifetracker.app.data.Period
import com.lifetracker.app.ui.theme.LocalPaper
import com.lifetracker.app.ui.theme.PaperButton
import com.lifetracker.app.ui.theme.PaperButtonStyle
import com.lifetracker.app.ui.theme.PaperCard
import com.lifetracker.app.ui.theme.PaperPill
import com.lifetracker.app.ui.theme.PaperSegmented
import java.time.LocalDate
import java.time.YearMonth

/**
 * What the Money screen is asked to show after a tap in Stats → Money: the entries of one category or one place
 * ([categoryId] or [placeKey]; null means any) in the stretch of time that was being looked at ([from] to [toExclusive]).
 */
data class MoneyJump(
    val categoryId: String?,
    val placeKey: String?,
    val from: String,
    val toExclusive: String,
    val label: String,
    /** More categories that count as [categoryId]: the sub-categories of a main one. */
    val alsoCategories: List<String> = emptyList(),
) {
    fun matches(entry: MoneyEntryEntity): Boolean =
        entry.date >= from && entry.date < toExclusive &&
            (categoryId == null || entry.categoryId == categoryId || entry.categoryId in alsoCategories) &&
            (placeKey == null || MoneyViews.placeKey(entry.name) == placeKey)
}

/** A one-time hand-off from Stats → Money to the Money screen. */
object MoneyJumps {
    @Volatile private var pending: MoneyJump? = null

    fun send(jump: MoneyJump) {
        pending = jump
    }

    /** The waiting request, once; null when there is none. */
    fun take(): MoneyJump? = pending.also { pending = null }
}

/** Stats → Money. The screen itself is [BcStatsScreen]; this is the entry point the rest of the app calls. */
@Composable
fun MoneyStatsScreen(
    onBack: () -> Unit,
    onShowEntries: () -> Unit,
    bottomPadding: androidx.compose.ui.unit.Dp = 24.dp,
    onManageCategories: () -> Unit = {},
    insetsHandled: Boolean = false,
    vm: MoneyViewModel = viewModel(),
) {
    BackHandler(onBack = onBack)
    BcStatsScreen(
        onShowEntries = onShowEntries, onManageCategories = onManageCategories,
        bottomPadding = bottomPadding, insetsHandled = insetsHandled, vm = vm,
    )
}
