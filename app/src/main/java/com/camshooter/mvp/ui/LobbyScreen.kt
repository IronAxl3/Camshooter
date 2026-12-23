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
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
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
    onChangeShirtColor: (ShirtColor) -> Unit,
    onDisconnect: () -> Unit
) {
    var playerName by remember { mutableStateOf("Jugador") }
    var selectedColor by remember { mutableStateOf(ShirtColor.BLACK) }
    var joinUrl by remember { mutableStateOf("ws://192.168.43.1:8080/game") }
    var showScanner by remember { mutableStateOf(false) }

    val scroll = rememberScrollState()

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

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0xFF0A0D10))
            .verticalScroll(scroll)
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Text(
            text = "CAMSHOOTER // DETECCION HUMANA",
            color = Color(0xFF00FF88),
            fontFamily = FontFamily.Monospace,
            fontWeight = FontWeight.Bold,
            fontSize = 18.sp
        )
        Text(
            text = "Cero QR de disparo, cero servidores. Apunta directamente a la persona real.",
            color = Color(0xFF8B949E),
            fontFamily = FontFamily.Monospace,
            fontSize = 12.sp
        )

        // Selector de color de polo/camiseta (util en partidas de 3+ jugadores)
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .background(Color(0xFF11161C))
                .border(1.dp, Color(0xFF26303D))
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text(
                text = "COLOR DE TU POLO / CASACA (${selectedColor.label.uppercase()})",
                color = Color(0xFFC9D1D9),
                fontFamily = FontFamily.Monospace,
                fontSize = 11.sp
            )
            Text(
                text = "En 1 vs. 1 es automatico; con 3+ jugadores distingue a quien disparaste.",
                color = Color(0xFF8B949E),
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
                                    color = if (isSel) Color(0xFF00FF88) else Color(0xFF444C56)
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
                    .background(Color(0xFF11161C))
                    .border(1.dp, Color(0xFF26303D))
                    .padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text("NOMBRE DEL JUGADOR", color = Color(0xFFC9D1D9), fontFamily = FontFamily.Monospace, fontSize = 12.sp)
                OutlinedTextField(
                    value = playerName,
                    onValueChange = { playerName = it.take(14) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )

                Button(
                    onClick = { onCreateHost(playerName, selectedColor) },
                    modifier = Modifier.fillMaxWidth(),
                    colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF00C86F))
                ) {
                    Text("CREAR SALA (SER HOST)", color = Color.Black, fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Bold)
                }
            }

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(Color(0xFF11161C))
                    .border(1.dp, Color(0xFF26303D))
                    .padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text("UNIRSE A UNA SALA EN TU WI-FI / HOTSPOT", color = Color(0xFFC9D1D9), fontFamily = FontFamily.Monospace, fontSize = 12.sp)
                OutlinedTextField(
                    value = joinUrl,
                    onValueChange = { joinUrl = it },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Button(
                        onClick = { onJoinRoom(joinUrl.trim(), playerName, selectedColor) },
                        modifier = Modifier.weight(1f)
                    ) {
                        Text("CONECTAR IP", fontFamily = FontFamily.Monospace, fontSize = 12.sp)
                    }
                    OutlinedButton(
                        onClick = { showScanner = true },
                        modifier = Modifier.weight(1f)
                    ) {
                        Text("ESCANEAR SALA", fontFamily = FontFamily.Monospace, fontSize = 11.sp)
                    }
                }
            }
        } else {
            if (isHost) {
                val roomQr = remember(hostWsUrl) { QrGenerator.generateBitmap(hostWsUrl, 400) }
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(Color(0xFF11161C))
                        .border(1.dp, Color(0xFF00FF88))
                        .padding(14.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text("SALA ACTIVA (HOST)", color = Color(0xFF00FF88), fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Bold)
                    Text(hostWsUrl, color = Color(0xFFE6EDF3), fontFamily = FontFamily.Monospace, fontSize = 12.sp)
                    Text(
                        text = "Solo para unirse rapido al Wi-Fi (no se usa al disparar)",
                        color = Color(0xFF8B949E),
                        fontFamily = FontFamily.Monospace,
                        fontSize = 10.sp
                    )
                    Image(
                        bitmap = roomQr.asImageBitmap(),
                        contentDescription = "QR conexion Wi-Fi",
                        modifier = Modifier
                            .size(165.dp)
                            .background(Color.White)
                            .padding(6.dp)
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            "Solo disparos a la cabeza",
                            color = Color(0xFFFFD166),
                            fontFamily = FontFamily.Monospace,
                            fontSize = 12.sp
                        )
                        Switch(
                            checked = snapshot.headshotsOnly,
                            onCheckedChange = onToggleHeadshotsOnly
                        )
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            "Anti-trampa estricto (Sensores)",
                            color = Color(0xFFC9D1D9),
                            fontFamily = FontFamily.Monospace,
                            fontSize = 12.sp
                        )
                        Switch(
                            checked = snapshot.strictAntiCheat,
                            onCheckedChange = onToggleAntiCheat
                        )
                    }
                    Button(
                        onClick = onStartMatch,
                        modifier = Modifier.fillMaxWidth(),
                        colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF00C86F))
                    ) {
                        Text("INICIAR PARTIDA", color = Color.Black, fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Bold)
                    }
                }
            }

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(Color(0xFF11161C))
                    .border(1.dp, Color(0xFF26303D))
                    .padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Text(
                    "JUGADORES EN SALA (${snapshot.players.size})",
                    color = Color(0xFFC9D1D9),
                    fontFamily = FontFamily.Monospace,
                    fontWeight = FontWeight.Bold,
                    fontSize = 12.sp
                )
                snapshot.players.forEach { p ->
                    val shirt = ShirtColor.fromId(p.shirtColorId)
                    Text(
                        text = "[${p.id}] ${p.name} (${shirt.label}) | K:${p.kills} D:${p.deaths}",
                        color = if (p.id == myPlayerId) Color(0xFF00FF88) else Color(0xFFE6EDF3),
                        fontFamily = FontFamily.Monospace,
                        fontSize = 12.sp
                    )
                }
                if (snapshot.winnerName != null) {
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = "ULTIMO GANADOR: ${snapshot.winnerName}",
                        color = Color(0xFFFFD166),
                        fontFamily = FontFamily.Monospace,
                        fontWeight = FontWeight.Bold,
                        fontSize = 13.sp
                    )
                }
                Text(
                    text = "> ${snapshot.lastEvent}",
                    color = Color(0xFF8B949E),
                    fontFamily = FontFamily.Monospace,
                    fontSize = 11.sp
                )
            }

            OutlinedButton(
                onClick = onDisconnect,
                modifier = Modifier.fillMaxWidth()
            ) {
                Text("SALIR DE LA SALA", color = Color(0xFFFF6B6B), fontFamily = FontFamily.Monospace)
            }
        }

        if (!errorText.isNullOrBlank()) {
            Text(
                text = errorText,
                color = Color(0xFFFF6B6B),
                fontFamily = FontFamily.Monospace,
                fontSize = 12.sp
            )
        }
    }
}
