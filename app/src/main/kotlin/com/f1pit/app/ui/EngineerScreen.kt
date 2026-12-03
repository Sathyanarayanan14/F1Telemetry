package com.f1pit.app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.f1pit.core.Radio

private val QUICK = listOf(
    "Should I push?", "Can I undercut?", "Can I stay out?", "Should I defend?", "How do I overtake?",
    "Save my tyres?", "How's the fuel?", "ERS plan?", "Which tyre next?", "How many stops?", "Sector times?",
    "Where am I slow?", "Rain coming?", "Gap ahead?", "Track tips", "What is DRS?",
)

@Composable
fun EngineerScreen(
    radio: List<Radio>, aiStatus: String, aiLast: String, busy: Boolean, micState: String,
    ask: (String) -> Unit, talk: () -> Unit, pickModel: () -> Unit,
) {
    var text by remember { mutableStateOf("") }
    val state = rememberLazyListState()
    LaunchedEffect(radio.size) { if (radio.isNotEmpty()) state.animateScrollToItem(radio.size - 1) }
    Row(Modifier.fillMaxSize().padding(8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Panel(Modifier.weight(1f).fillMaxWidth()) {
                LazyColumn(Modifier.fillMaxSize(), state = state, verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    items(radio) { r ->
                        val mine = r.topic == "you"
                        val c = when { mine -> Cyan; r.cat == "warn" -> Color(0xFFEF4444); r.cat == "praise" -> Green; r.cat == "coach" -> Yellow; else -> TextHi }
                        Row(
                            Modifier.fillMaxWidth().background(if (mine) Color(0xFF0D1B22) else Color(0xFF0D1117), RoundedCornerShape(6.dp)).padding(6.dp),
                            horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.Top,
                        ) {
                            if (r.topic == "answer" || r.topic == "debrief" || r.cat == "ai") Pill(if (r.cat == "ai") "AI" else "RULES", if (r.cat == "ai") Cyan else Muted, filled = r.cat == "ai")
                            Text(r.text, color = c, fontSize = 12.sp, modifier = Modifier.weight(1f))
                        }
                    }
                }
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                Button(onClick = talk, modifier = Modifier.height(52.dp)) { Text(if (micState.startsWith("Listening")) "● LISTENING" else "🎙 TALK", fontSize = 13.sp) }
                OutlinedTextField(text, { text = it }, Modifier.weight(1f), singleLine = true, placeholder = { Text("…or type a question") })
                Button(onClick = { ask(text); text = "" }, enabled = !busy && text.isNotBlank()) { Text(if (busy) "…" else "Send") }
            }
            Label(micState, Cyan, 10.sp)
        }
        Column(Modifier.weight(0.55f).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Panel(Modifier.fillMaxWidth(), "Engineer brain") {
                SelectionContainer { Text(aiStatus, color = Cyan, fontSize = 11.sp) }
                if (aiLast.isNotEmpty()) Label("Last AI call: $aiLast", Muted, 10.sp, Modifier.padding(top = 4.dp))
                TextButton(onClick = pickModel) { Text("Load language model", fontSize = 11.sp) }
            }
            Panel(Modifier.fillMaxWidth(), "Quick questions") {
                QUICK.chunked(2).forEach { pair ->
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        pair.forEach { q -> TextButton(onClick = { ask(q) }, modifier = Modifier.weight(1f)) { Text(q, fontSize = 11.sp, maxLines = 1) } }
                    }
                }
            }
        }
    }
}
