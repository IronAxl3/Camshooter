package com.camshooter.mvp.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.camshooter.mvp.model.RoomSnapshot
import java.util.Locale

@Composable
fun MatchSummaryScreen(
    isHost: Boolean,
    myPlayerId: String,
    snapshot: RoomSnapshot,
    onRematch: () -> Unit,
    onBackToLobby: () -> Unit,
    onLeave: () -> Unit
) {
    val ranked = snapshot.players.sortedWith(
        compareByDescending<com.camshooter.mvp.model.PlayerState> { it.kills }
            .thenBy { it.deaths }
    )

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(Tac.Bg)
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Spacer(modifier = Modifier.height(12.dp))

        Text(
            text = "PARTIDA TERMINADA",
            color = Tac.Muted,
            fontFamily = FontFamily.Monospace,
            fontSize = 12.sp,
            fontWeight = FontWeight.Bold
        )

        val headline = if (snapshot.winnerName != null) {
            "GANADOR: ${snapshot.winnerName.uppercase()}"
        } else {
            "EMPATE"
        }
        Text(
            text = headline,
            color = Tac.Crit,
            fontFamily = FontFamily.Monospace,
            fontSize = 22.sp,
            fontWeight = FontWeight.Bold,
            textAlign = TextAlign.Center
        )

        snapshot.endReason?.let { reason ->
            Text(
                text = reason,
                color = Tac.Accent,
                fontFamily = FontFamily.Monospace,
                fontSize = 11.sp,
                modifier = Modifier
                    .border(1.dp, Tac.Accent)
                    .padding(horizontal = 8.dp, vertical = 4.dp)
            )
        }

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .background(Tac.Panel)
                .border(1.dp, Tac.Border)
                .padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("#", color = Tac.Muted, fontFamily = FontFamily.Monospace, fontSize = 10.sp, modifier = Modifier.weight(0.5f))
                Text("NOMBRE", color = Tac.Muted, fontFamily = FontFamily.Monospace, fontSize = 10.sp, modifier = Modifier.weight(2.2f))
                Text("K", color = Tac.Muted, fontFamily = FontFamily.Monospace, fontSize = 10.sp, textAlign = TextAlign.End, modifier = Modifier.weight(0.6f))
                Text("D", color = Tac.Muted, fontFamily = FontFamily.Monospace, fontSize = 10.sp, textAlign = TextAlign.End, modifier = Modifier.weight(0.6f))
                Text("K/D", color = Tac.Muted, fontFamily = FontFamily.Monospace, fontSize = 10.sp, textAlign = TextAlign.End, modifier = Modifier.weight(1.0f))
                Text("HS", color = Tac.Muted, fontFamily = FontFamily.Monospace, fontSize = 10.sp, textAlign = TextAlign.End, modifier = Modifier.weight(0.7f))
                Text("PREC", color = Tac.Muted, fontFamily = FontFamily.Monospace, fontSize = 10.sp, textAlign = TextAlign.End, modifier = Modifier.weight(1.0f))
            }

            HorizontalDivider(color = Tac.Border, thickness = 1.dp)

            ranked.forEachIndexed { idx, p ->
                val isMe = p.id == myPlayerId
                val kdVal = if (p.deaths == 0) p.kills.toDouble() else p.kills.toDouble() / p.deaths.toDouble()
                val kdText = String.format(Locale.US, "%.2f", kdVal)
                val accPct = if (p.shotsFired > 0) (p.shotsHit * 100) / p.shotsFired else 0
                val rowColor = if (isMe) Tac.Accent else Tac.Text

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(if (isMe) Tac.Accent.copy(alpha = 0.08f) else Color.Transparent)
                        .padding(vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("${idx + 1}", color = rowColor, fontFamily = FontFamily.Monospace, fontSize = 11.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(0.5f))
                    Text(p.name, color = rowColor, fontFamily = FontFamily.Monospace, fontSize = 11.sp, fontWeight = if (isMe) FontWeight.Bold else FontWeight.Normal, maxLines = 1, modifier = Modifier.weight(2.2f))
                    Text("${p.kills}", color = rowColor, fontFamily = FontFamily.Monospace, fontSize = 11.sp, textAlign = TextAlign.End, modifier = Modifier.weight(0.6f))
                    Text("${p.deaths}", color = rowColor, fontFamily = FontFamily.Monospace, fontSize = 11.sp, textAlign = TextAlign.End, modifier = Modifier.weight(0.6f))
                    Text(kdText, color = rowColor, fontFamily = FontFamily.Monospace, fontSize = 11.sp, textAlign = TextAlign.End, modifier = Modifier.weight(1.0f))
                    Text("${p.headshots}", color = if (p.headshots > 0) Tac.Crit else rowColor, fontFamily = FontFamily.Monospace, fontSize = 11.sp, textAlign = TextAlign.End, modifier = Modifier.weight(0.7f))
                    Text("$accPct%", color = rowColor, fontFamily = FontFamily.Monospace, fontSize = 11.sp, textAlign = TextAlign.End, modifier = Modifier.weight(1.0f))
                }
            }
        }

        if (isHost) {
            Button(
                onClick = onRematch,
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(2.dp),
                colors = ButtonDefaults.buttonColors(containerColor = Tac.Accent)
            ) {
                Text(
                    "REVANCHA RÁPIDA",
                    color = Color.Black,
                    fontFamily = FontFamily.Monospace,
                    fontWeight = FontWeight.Bold
                )
            }
            OutlinedButton(
                onClick = onBackToLobby,
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(2.dp)
            ) {
                Text(
                    "VOLVER AL LOBBY",
                    color = Tac.Text,
                    fontFamily = FontFamily.Monospace
                )
            }
        } else {
            Text(
                text = "Esperando al Host...",
                color = Tac.Muted,
                fontFamily = FontFamily.Monospace,
                fontSize = 13.sp,
                modifier = Modifier.padding(vertical = 8.dp)
            )
        }

        OutlinedButton(
            onClick = onLeave,
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(2.dp)
        ) {
            Text(
                "SALIR DE LA SALA",
                color = Tac.Danger,
                fontFamily = FontFamily.Monospace
            )
        }
    }
}
