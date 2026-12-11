package ar.edu.dai.robotmonitor.ui

import androidx.annotation.MainThread
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import ar.edu.dai.robotmonitor.data.ErrorTelemetria
import ar.edu.dai.robotmonitor.data.RobotRepository
import ar.edu.dai.robotmonitor.domain.Robot
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

sealed interface ConsultaFlota {
    data object Cargando : ConsultaFlota
    data object Actualizada : ConsultaFlota
    data class Error(val detalle: String) : ConsultaFlota
}

sealed interface ConsultaOperador {
    data object SinConsulta : ConsultaOperador
    data object Cargando : ConsultaOperador
    data class Resultado(val mensaje: String) : ConsultaOperador
}

sealed interface EstadoOperacion {
    data object EnCurso : EstadoOperacion
    data class Aceptada(val detalle: String) : EstadoOperacion
    data class Rechazada(val detalle: String) : EstadoOperacion
    data object Desconocida : EstadoOperacion
    data class Bloqueada(val motivo: String) : EstadoOperacion
}

data class RobotVisible(val robot: Robot, val antiguedadMs: Long, val motivoBloqueo: String?)

data class EstadoPantalla(
    val robots: List<RobotVisible> = emptyList(),
    val totalRobots: Int = 0,
    val soloCriticos: Boolean = false,
    val busqueda: String = "",
    val consulta: ConsultaFlota = ConsultaFlota.Cargando,
    val operador: ConsultaOperador = ConsultaOperador.SinConsulta,
    val operaciones: Map<String, EstadoOperacion> = emptyMap()
)

private data class Controles(
    val soloCriticos: Boolean = false,
    val busqueda: String = "",
    val consulta: ConsultaFlota = ConsultaFlota.Cargando,
    val operador: ConsultaOperador = ConsultaOperador.SinConsulta,
    val operaciones: Map<String, EstadoOperacion> = emptyMap()
)

class RobotViewModel(private val repository: RobotRepository) : ViewModel() {
    // null representa una lectura de Room todavía pendiente.
    private val flota = repository.flota.stateIn(viewModelScope, SharingStarted.Eagerly, null)
    private val controles = MutableStateFlow(Controles())
    private val reloj = flow {
        while (true) {
            emit(System.currentTimeMillis())
            delay(500)
        }
    }

    val estado: StateFlow<EstadoPantalla> =
        combine(flota, controles, reloj) { flotaLeida, controles, ahora ->
            val todos = flotaLeida.orEmpty()
            val texto = controles.busqueda.trim()
            val visibles = todos.filter { robot ->
                (!controles.soloCriticos || robot.esCritico) &&
                    (robot.name.contains(texto, ignoreCase = true) ||
                        robot.id.contains(texto, ignoreCase = true))
            }.map { robot ->
                val enCurso = controles.operaciones[robot.id] == EstadoOperacion.EnCurso
                RobotVisible(robot, robot.antiguedadMs(ahora), robot.motivoBloqueo(ahora, enCurso))
            }
            EstadoPantalla(
                robots = visibles,
                totalRobots = todos.size,
                soloCriticos = controles.soloCriticos,
                busqueda = controles.busqueda,
                consulta = controles.consulta,
                operador = controles.operador,
                operaciones = controles.operaciones
            )
        }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(), EstadoPantalla())

    init {
        cargarFlota()
    }

    @MainThread
    fun actualizar() {
        if (controles.value.consulta != ConsultaFlota.Cargando) cargarFlota()
    }

    private fun cargarFlota() {
        controles.update { it.copy(consulta = ConsultaFlota.Cargando) }
        viewModelScope.launch {
            val resultado = try {
                val guardados = repository.actualizarFlota().toSet()
                // Esperar a que Room publique el reemplazo antes de mostrar el resultado.
                flota.first { it?.toSet() == guardados }
                ConsultaFlota.Actualizada
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                flota.first { it != null }
                ConsultaFlota.Error(
                    (e as? ErrorTelemetria)?.message ?: "No se pudo actualizar la flota."
                )
            }
            controles.update { it.copy(consulta = resultado) }
        }
    }

    fun cambiarFiltro(soloCriticos: Boolean) {
        controles.update { it.copy(soloCriticos = soloCriticos) }
    }

    fun buscar(texto: String) {
        controles.update { it.copy(busqueda = texto) }
    }

    @MainThread
    fun consultarOperador() {
        if (controles.value.operador == ConsultaOperador.Cargando) return
        controles.update { it.copy(operador = ConsultaOperador.Cargando) }
        viewModelScope.launch {
            val mensaje = try {
                val ficha = repository.consultarOperador()
                "${ficha.origen}: ${ficha.nombre} (${ficha.usuario})"
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                "No se pudo consultar el operador."
            }
            controles.update { it.copy(operador = ConsultaOperador.Resultado(mensaje)) }
        }
    }

    @MainThread
    fun solicitarOperacion(id: String) {
        if (controles.value.operaciones[id] == EstadoOperacion.EnCurso) return

        // Reservar el ID en el hilo principal antes de cualquier punto de suspensión.
        guardarOperacion(id, EstadoOperacion.EnCurso)
        viewModelScope.launch {
            val resultado = try {
                val robot = repository.buscarRobot(id)
                val bloqueo = if (robot == null) {
                    "El robot ya no figura en la flota."
                } else {
                    robot.motivoBloqueo(System.currentTimeMillis())
                }
                if (bloqueo != null) {
                    EstadoOperacion.Bloqueada(bloqueo)
                } else {
                    enviarSolicitud(id)
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                EstadoOperacion.Bloqueada("No se pudo comprobar la telemetría local.")
            }
            guardarOperacion(id, resultado)
        }
    }

    private suspend fun enviarSolicitud(id: String): EstadoOperacion = try {
        val respuesta = repository.solicitarOperacion(id)
        if (respuesta.aceptada) {
            EstadoOperacion.Aceptada(respuesta.detalle)
        } else {
            EstadoOperacion.Rechazada(respuesta.detalle)
        }
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        EstadoOperacion.Desconocida
    }

    private fun guardarOperacion(id: String, resultado: EstadoOperacion) {
        controles.update { it.copy(operaciones = it.operaciones + (id to resultado)) }
    }
}
