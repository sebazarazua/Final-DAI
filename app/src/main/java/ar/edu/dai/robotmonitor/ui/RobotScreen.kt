package ar.edu.dai.robotmonitor.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.FilterChip
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp

@Composable
fun RobotScreen(
    estado: EstadoPantalla,
    actualizar: () -> Unit,
    consultarOperador: () -> Unit,
    cambiarFiltro: (Boolean) -> Unit,
    buscar: (String) -> Unit,
    solicitarOperacion: (String) -> Unit
) {
    Scaffold { innerPadding ->
        LazyColumn(
            modifier = Modifier.fillMaxSize().padding(innerPadding),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            item {
                Text("Robot Operations Monitor", style = MaterialTheme.typography.headlineSmall)
            }
            item { TarjetaOperador(estado.operador, consultarOperador) }
            item {
                Button(
                    onClick = actualizar,
                    enabled = estado.consulta != ConsultaFlota.Cargando,
                    modifier = Modifier.fillMaxWidth()
                ) { Text("Actualizar") }
                EstadoFlota(estado.consulta, estado.totalRobots)
            }
            item {
                OutlinedTextField(
                    value = estado.busqueda,
                    onValueChange = buscar,
                    label = { Text("Buscar por nombre o ID") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(
                        selected = !estado.soloCriticos,
                        onClick = { cambiarFiltro(false) },
                        label = { Text("Todos") }
                    )
                    FilterChip(
                        selected = estado.soloCriticos,
                        onClick = { cambiarFiltro(true) },
                        label = { Text("Críticos") }
                    )
                }
                Text(
                    "Robots: ${estado.robots.size} de ${estado.totalRobots}",
                    style = MaterialTheme.typography.titleMedium
                )
                if (estado.totalRobots > 0 && estado.robots.isEmpty()) {
                    Text("Ningún robot coincide con la búsqueda o el filtro.")
                }
            }
            val idsVisibles = estado.robots.map { it.robot.id }.toSet()
            estado.operaciones.forEach { (id, operacion) ->
                if (id !in idsVisibles) {
                    item { Text("$id · ${textoOperacion(operacion)}") }
                }
            }
            items(estado.robots, key = { it.robot.id }) { fila ->
                val id = fila.robot.id
                RobotCard(fila, estado.operaciones[id]) { solicitarOperacion(id) }
            }
        }
    }
}

@Composable
private fun EstadoFlota(consulta: ConsultaFlota, total: Int) {
    when (consulta) {
        ConsultaFlota.Cargando -> {
            LinearProgressIndicator(Modifier.fillMaxWidth())
            Text(if (total == 0) "Cargando flota…" else "Actualizando flota…")
        }
        ConsultaFlota.Actualizada -> Text(
            if (total == 0) "Flota vacía confirmada." else "Flota actualizada."
        )
        is ConsultaFlota.Error -> {
            val resumen = if (total == 0) {
                "Error de consulta. No hay robots almacenados."
            } else {
                "Error de consulta. Se muestra la última flota almacenada."
            }
            Text("$resumen ${consulta.detalle}", color = MaterialTheme.colorScheme.error)
        }
    }
}

@Composable
private fun TarjetaOperador(operador: ConsultaOperador, consultar: () -> Unit) {
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) {
            Text("Operador", style = MaterialTheme.typography.titleSmall)
            OutlinedButton(onClick = consultar, enabled = operador != ConsultaOperador.Cargando) {
                Text("Consultar operador")
            }
            if (operador == ConsultaOperador.Cargando) {
                LinearProgressIndicator(Modifier.fillMaxWidth())
            }
            val mensaje = when (operador) {
                ConsultaOperador.SinConsulta -> "Sin consulta"
                ConsultaOperador.Cargando -> "Consultando operador…"
                is ConsultaOperador.Resultado -> operador.mensaje
            }
            Text(mensaje, style = MaterialTheme.typography.bodySmall)
        }
    }
}

@Composable
private fun RobotCard(fila: RobotVisible, operacion: EstadoOperacion?, onOperation: () -> Unit) {
    val robot = fila.robot
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) {
            Text("${robot.id} · ${robot.name}", style = MaterialTheme.typography.titleMedium)
            Text("Sector: ${robot.sector}")
            Text("Batería: ${robot.battery}% · Estado: ${robot.status}")
            LinearProgressIndicator(
                progress = { (robot.battery / 100f).coerceIn(0f, 1f) },
                modifier = Modifier.fillMaxWidth()
            )
            val segundos = fila.antiguedadMs / 1000
            Text("Antigüedad de telemetría: ${segundos}s", style = MaterialTheme.typography.bodySmall)
            if (operacion != null) Text(textoOperacion(operacion))
            if (fila.motivoBloqueo != null && operacion != EstadoOperacion.EnCurso) {
                Text(fila.motivoBloqueo, style = MaterialTheme.typography.bodySmall)
            }
            Button(
                onClick = onOperation,
                enabled = fila.motivoBloqueo == null,
                modifier = Modifier.fillMaxWidth()
            ) { Text("Solicitar operación") }
        }
    }
}

private fun textoOperacion(operacion: EstadoOperacion): String = when (operacion) {
    EstadoOperacion.EnCurso -> "Solicitud en curso."
    is EstadoOperacion.Aceptada -> "${operacion.detalle}. Ejecución física sin confirmar."
    is EstadoOperacion.Rechazada -> "${operacion.detalle}."
    EstadoOperacion.Desconocida -> "Resultado desconocido. No se recibió una respuesta concluyente."
    is EstadoOperacion.Bloqueada -> "Solicitud bloqueada. ${operacion.motivo}"
}
