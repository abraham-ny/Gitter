package io.github.abrahamny.gitter.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.github.abrahamny.gitter.core.git.Commit

/** [before] and [after] hold the commit id each lane is waiting for above and below this row. */
data class GraphLine(val commit: Commit, val lane: Int, val before: List<String?>, val after: List<String?>)

fun layout(commits: List<Commit>): List<GraphLine> {
    val lanes = mutableListOf<String?>()
    fun free() = lanes.indexOf(null).takeIf { it >= 0 } ?: lanes.size.also { lanes.add(null) }
    return commits.map { commit ->
        val before = lanes.toList()
        val lane = lanes.indexOf(commit.id).takeIf { it >= 0 } ?: free()
        lanes.indices.forEach { if (lanes[it] == commit.id) lanes[it] = null }
        commit.parents.forEachIndexed { i, parent ->
            if (i == 0) lanes[lane] = parent else if (parent !in lanes) lanes[free()] = parent
        }
        GraphLine(commit, lane, before, lanes.toList())
    }
}

private val palette = listOf(Color(0xFF3D8BD4), Color(0xFF9B6DD6), Color(0xFF34A37A), Color(0xFFD6853D), Color(0xFFD4577A))

@Composable
fun GraphRow(row: GraphLine, onClick: () -> Unit) {
    val width = maxOf(row.before.size, row.after.size, row.lane + 1).coerceAtMost(8)
    Row(Modifier.fillMaxWidth().height(88.dp).clickable(onClick = onClick), verticalAlignment = Alignment.CenterVertically) {
        Canvas(Modifier.width((width * 14).dp).fillMaxHeight().clipToBounds()) {
            fun x(i: Int) = (i * 14 + 7).dp.toPx()
            val mid = size.height / 2
            fun line(from: Int, y1: Float, to: Int, y2: Float, color: Int) =
                drawLine(palette[color % palette.size], Offset(x(from), y1), Offset(x(to), y2), 2.dp.toPx())
            row.before.forEachIndexed { i, id ->
                if (id != null) line(i, 0f, if (id == row.commit.id) row.lane else i, mid, i)
            }
            row.after.forEachIndexed { i, id ->
                if (id != null && id != row.commit.id && row.before.getOrNull(i) == id) line(i, mid, i, size.height, i)
            }
            row.commit.parents.forEach {
                val to = row.after.indexOf(it)
                if (to >= 0) line(row.lane, mid, to, size.height, to)
            }
            drawCircle(palette[row.lane % palette.size], 5.dp.toPx(), Offset(x(row.lane), mid))
        }
        Column(Modifier.padding(start = 8.dp)) {
            Text(row.commit.summary, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text("${row.commit.refs}${row.commit.id.take(7)} by ${row.commit.author}", maxLines = 1,
                overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodySmall)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                val small = MaterialTheme.typography.bodySmall
                Text(formatTime(row.commit.time), style = small)
                Text("+${row.commit.added}", color = Color(0xFF2DA44E), style = small)
                Text("−${row.commit.removed}", color = Color(0xFFD1242F), style = small)
            }
        }
    }
}

fun formatTime(seconds: Long): String = java.text.DateFormat
    .getDateTimeInstance(java.text.DateFormat.MEDIUM, java.text.DateFormat.SHORT)
    .format(java.util.Date(seconds * 1000))
