package com.camshooter.mvp.ui

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.camshooter.mvp.model.RoomSnapshot
import com.camshooter.mvp.model.ShirtColor
import com.camshooter.mvp.vision.QrGenerator

@Composable
fun LobbyScreen(
    isHost: Boolean,
    connected: Boolean,
    hostWsUrl: String,
    myPlayerId: String?,
    snapshot: RoomSnapshot,
    errorText: String?,
    onCreateHost: (String, ShirtColor) -> Unit,
    onJoinRoom: (String, String, ShirtColor) -> Unit,
    onStartMatch: () -> Unit,
    onToggleAntiCheat: (Boolean) -> Unit,
    onToggleHeadshotsOnly: (Boolean) -> Unit,
    onSetMatchRules: (Int, Int) -> Unit,
    onChangeShirtColor: (ShirtColor) -> Unit,
    onDisconnect: () -> Unit
) {
    var playerName by remember { mutableStateOf("Jugador") }
    var selectedColor by remember { mutableStateOf(ShirtColor.BLACK) }
    var joinUrl by remember { mutableStateOf("ws://192.168.43.1:8080/game") }
    var showScanner by remember { mutableStateOf(false) }

    val scroll = rememberScrollState()
    val killOptions = listOf(5, 10, 15)
    val timeOptions = listOf(0 to "OFF", 180 to "3m", 300 to "5m", 600 to "10m")

    if (showScanner) {
        QrScannerDialog(
            onQrScanned = { scanned ->
                joinUrl = scanned
                showScanner = false
                onJoinRoom(scanned, playerName, selectedColor)
            },
            onDismiss = { showScanner = false }
        )
    }

    val fieldColors = OutlinedTextFieldDefaults.colors(
        focusedBorderColor = Tac.Accent,
        unfocusedBorderColor = Tac.Border,
        focusedTextColor = Tac.Text,
        unfocusedTextColor = Tac.Text,
        cursorColor = Tac.Accent
    )

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(Tac.Bg)
            .verticalScroll(scroll)
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Text(
            text = "CAMSHOOTER // DETECCIÓN HUMANA",
            color = Tac.Accent,
            fontFamily = FontFamily.Monospace,
            fontWeight = FontWeight.Bold,
            fontSize = 18.sp
        )
        Text(
            text = "Cero QR de disparo, cero servidores. Apunta directamente a la persona real.",
            color = Tac.Muted,
            fontFamily = FontFamily.Monospace,
            fontSize = 12.sp
        )

        // Selector de color de polo/camiseta (útil en partidas de 3+ jugadores)
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .background(Tac.Panel)
                .border(1.dp, Tac.Border)
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text(
                text = "COLOR DE TU POLO / CASACA (${selectedColor.label.uppercase()})",
                color = Tac.Text,
                fontFamily = FontFamily.Monospace,
                fontWeight = FontWeight.Bold,
                fontSize = 11.sp
            )
            Text(
                text = "En 1 vs. 1 es automático; con 3+ jugadores distingue a quién disparaste.",
                color = Tac.Muted,
                fontFamily = FontFamily.Monospace,
                fontSize = 10.sp
            )
            val rows = ShirtColor.entries.chunked(4)
            rows.forEach { rowColors ->
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    rowColors.forEach { c ->
                        val isSel = c == selectedColor
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .background(Color(c.previewHex))
                                .border(
                                    width = if (isSel) 2.5.dp else 1.dp,
                                    color = if (isSel) Tac.Accent else Tac.Border
                                )
                                .clickable {
                                    selectedColor = c
                                    if (connected) onChangeShirtColor(c)
                                }
                                .padding(vertical = 8.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            val textCol = if (c == ShirtColor.WHITE || c == ShirtColor.YELLOW) Color.Black else Color.White
                            Text(
                                text = c.label.take(4).uppercase(),
                                color = textCol,
                                fontFamily = FontFamily.Monospace,
                                fontWeight = FontWeight.Bold,
                                fontSize = 10.sp
                            )
                        }
                    }
                }
            }
        }

        if (!connected) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(Tac.Panel)
                    .border(1.dp, Tac.Border)
                    .padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text(
                    "NOMBRE DEL JUGADOR",
                    color = Tac.Text,
                    fontFamily = FontFamily.Monospace,
                    fontSize = 12.sp
                )
                OutlinedTextField(
                    value = playerName,
                    onValueChange = { playerName = it.take(14) },
                    singleLine = true,
                    textStyle = TextStyle(fontFamily = FontFamily.Monospace, color = Tac.Text),
                    colors = fieldColors,
                    modifier = Modifier.fillMaxWidth()
                )

                Button(
                    onClick = { onCreateHost(playerName, selectedColor) },
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(2.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = Tac.Accent)
                ) {
                    Text(
                        "CREAR SALA (SER HOST)",
                        color = Color.Black,
                        fontFamily = FontFamily.Monospace,
                        fontWeight = FontWeight.Bold
                    )
                }
            }

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(Tac.Panel)
                    .border(1.dp, Tac.Border)
                    .padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text(
                    "UNIRSE A UNA SALA EN TU WI-FI / HOTSPOT",
                    color = Tac.Text,
                    fontFamily = FontFamily.Monospace,
                    fontSize = 12.sp
                )
                OutlinedTextField(
                    value = joinUrl,
                    onValueChange = { joinUrl = it },
                    singleLine = true,
                    textStyle = TextStyle(fontFamily = FontFamily.Monospace, color = Tac.Text),
                    colors = fieldColors,
                    modifier = Modifier.fillMaxWidth()
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Button(
                        onClick = { onJoinRoom(joinUrl.trim(), playerName, selectedColor) },
                        shape = RoundedCornerShape(2.dp),
                        modifier = Modifier.weight(1f)
                    ) {
                        Text("CONECTAR IP", fontFamily = FontFamily.Monospace, fontSize = 12.sp)
                    }
                    OutlinedButton(
                        onClick = { showScanner = true },
                        shape = RoundedCornerShape(2.dp),
                        modifier = Modifier.weight(1f)
                    ) {
                        Text("ESCANEAR SALA", color = Tac.Text, fontFamily = FontFamily.Monospace, fontSize = 11.sp)
                    }
                }
            }
        } else {
            if (isHost) {
                val roomQr = remember(hostWsUrl) { QrGenerator.generateBitmap(hostWsUrl, 400) }
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(Tac.Panel)
                        .border(1.dp, Tac.Accent)
                        .padding(14.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        "SALA ACTIVA (HOST)",
                        color = Tac.Accent,
                        fontFamily = FontFamily.Monospace,
                        fontWeight = FontWeight.Bold
                    )
                    Text(hostWsUrl, color = Tac.Text, fontFamily = FontFamily.Monospace, fontSize = 12.sp)
                    Text(
                        text = "Solo para unirse rápido al Wi-Fi (no se usa al disparar)",
                        color = Tac.Muted,
                        fontFamily = FontFamily.Monospace,
                        fontSize = 10.sp
                    )
                    Image(
                        bitmap = roomQr.asImageBitmap(),
                        contentDescription = "QR conexión Wi-Fi",
                        modifier = Modifier
                            .size(165.dp)
                            .background(Color.White)
                            .padding(6.dp)
                    )

                    // Límite de bajas
                    Column(
                        modifier = Modifier.fillMaxWidth(),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Text(
                            "LÍMITE DE BAJAS",
                            color = Tac.Muted,
                            fontFamily = FontFamily.Monospace,
                            fontSize = 11.sp
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            killOptions.forEach { limit ->
                                val selected = snapshot.killLimit == limit
                                Box(
                                    modifier = Modifier
                                        .weight(1f)
                                        .background(if (selected) Tac.Accent.copy(alpha = 0.20f) else Tac.Bg)
                                        .border(1.dp, if (selected) Tac.Accent else Tac.Border)
                                        .clickable { onSetMatchRules(limit, snapshot.timeLimitSec) }
                                        .padding(vertical = 8.dp),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text(
                                        text = "$limit",
                                        color = if (selected) Tac.Accent else Tac.Text,
                                        fontFamily = FontFamily.Monospace,
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 12.sp
                                    )
                                }
                            }
                        }
                    }

                    // Temporizador opcional
                    Column(
                        modifier = Modifier.fillMaxWidth(),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Text(
                            "TIEMPO LÍMITE",
                            color = Tac.Muted,
                            fontFamily = FontFamily.Monospace,
                            fontSize = 11.sp
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            timeOptions.forEach { (sec, label) ->
                                val selected = snapshot.timeLimitSec == sec
                                Box(
                                    modifier = Modifier
                                        .weight(1f)
                                        .background(if (selected) Tac.Accent.copy(alpha = 0.20f) else Tac.Bg)
                                        .border(1.dp, if (selected) Tac.Accent else Tac.Border)
                                        .clickable { onSetMatchRules(snapshot.killLimit, sec) }
                                        .padding(vertical = 8.dp),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text(
                                        text = label,
                                        color = if (selected) Tac.Accent else Tac.Text,
                                        fontFamily = FontFamily.Monospace,
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 11.sp
                                    )
                                }
                            }
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            "Solo disparos a la cabeza",
                            color = Tac.Crit,
                            fontFamily = FontFamily.Monospace,
                            fontSize = 12.sp
                        )
                        Switch(
                            checked = snapshot.headshotsOnly,
                            onCheckedChange = onToggleHeadshotsOnly,
                            colors = SwitchDefaults.colors(
                                checkedThumbColor = Color.Black,
                                checkedTrackColor = Tac.Crit
                            )
                        )
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            "Anti-trampa estricto (Sensores)",
                            color = Tac.Text,
                            fontFamily = FontFamily.Monospace,
                            fontSize = 12.sp
                        )
                        Switch(
                            checked = snapshot.strictAntiCheat,
                            onCheckedChange = onToggleAntiCheat,
                            colors = SwitchDefaults.colors(
                                checkedThumbColor = Color.Black,
                                checkedTrackColor = Tac.Accent
                            )
                        )
                    }
                    Button(
                        onClick = onStartMatch,
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(2.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = Tac.Accent)
                    ) {
                        Text(
                            "INICIAR PARTIDA",
                            color = Color.Black,
                            fontFamily = FontFamily.Monospace,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
            }

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(Tac.Panel)
                    .border(1.dp, Tac.Border)
                    .padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Text(
                    "JUGADORES EN SALA (${snapshot.players.size})",
                    color = Tac.Text,
                    fontFamily = FontFamily.Monospace,
                    fontWeight = FontWeight.Bold,
                    fontSize = 12.sp
                )
                snapshot.players.forEach { p ->
                    val shirt = ShirtColor.fromId(p.shirtColorId)
                    Text(
                        text = "[${p.id}] ${p.name} (${shirt.label}) | K:${p.kills} D:${p.deaths} HS:${p.headshots}",
                        color = if (p.id == myPlayerId) Tac.Accent else Tac.Text,
                        fontFamily = FontFamily.Monospace,
                        fontSize = 12.sp
                    )
                }
                if (snapshot.winnerName != null) {
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = "ÚLTIMO GANADOR: ${snapshot.winnerName}",
                        color = Tac.Crit,
                        fontFamily = FontFamily.Monospace,
                        fontWeight = FontWeight.Bold,
                        fontSize = 13.sp
                    )
                }
                Text(
                    text = "> ${snapshot.lastEvent}",
                    color = Tac.Muted,
                    fontFamily = FontFamily.Monospace,
                    fontSize = 11.sp
                )
            }

            OutlinedButton(
                onClick = onDisconnect,
                shape = RoundedCornerShape(2.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Text("SALIR DE LA SALA", color = Tac.Danger, fontFamily = FontFamily.Monospace)
            }
        }

        if (!errorText.isNullOrBlank()) {
            Text(
                text = errorText,
                color = Tac.Danger,
                fontFamily = FontFamily.Monospace,
                fontSize = 12.sp
            )
        }
    }
}
