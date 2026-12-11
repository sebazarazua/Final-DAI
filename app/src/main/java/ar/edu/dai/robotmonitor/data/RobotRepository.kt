package ar.edu.dai.robotmonitor.data

import androidx.room.withTransaction
import ar.edu.dai.robotmonitor.domain.Robot
import ar.edu.dai.robotmonitor.local.RobotDatabase
import ar.edu.dai.robotmonitor.local.RobotEntity
import ar.edu.dai.robotmonitor.mock.OperatorSource
import ar.edu.dai.robotmonitor.remote.ApiClient
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import retrofit2.HttpException
import java.io.IOException
import java.net.SocketTimeoutException

data class Operador(val nombre: String, val usuario: String, val origen: String)
data class RespuestaOperacion(val aceptada: Boolean, val detalle: String)

class ErrorTelemetria(mensaje: String, causa: Exception) : Exception(mensaje, causa)

class RobotRepository(private val db: RobotDatabase, private val client: ApiClient) {
    private val dao = db.robotDao()

    val flota: Flow<List<Robot>> = dao.observarTodos().map { rows -> rows.map { it.toRobot() } }

    suspend fun actualizarFlota(): List<Robot> {
        val respuesta = try {
            client.api.obtenerRobots()
        } catch (e: HttpException) {
            throw ErrorTelemetria("HTTP ${e.code()}.", e)
        } catch (e: SocketTimeoutException) {
            throw ErrorTelemetria("Tiempo de espera agotado.", e)
        } catch (e: IOException) {
            throw ErrorTelemetria("No se pudo obtener la telemetría.", e)
        }
        val nuevaFlota = respuesta.map {
            RobotEntity(it.id, it.name, it.sector, it.battery, it.status, it.updatedAt)
        }
        db.withTransaction {
            dao.eliminarTodos()
            dao.insertarTodos(nuevaFlota)
        }
        return nuevaFlota.map { it.toRobot() }
    }

    suspend fun buscarRobot(id: String): Robot? = dao.buscar(id)?.toRobot()

    suspend fun solicitarOperacion(id: String): RespuestaOperacion {
        val respuesta = client.api.solicitarOperacion(id)
        return RespuestaOperacion(respuesta.accepted, respuesta.detail)
    }

    suspend fun consultarOperador(): Operador {
        val (api, origen) = when (client.operatorSource()) {
            OperatorSource.PUBLIC -> client.publicOperator to "HTTPS público"
            OperatorSource.MOCK -> client.mockOperator to "Mock local"
        }
        val ficha = api.consultarOperador()
        return Operador(ficha.name, ficha.username, origen)
    }
}

private fun RobotEntity.toRobot() = Robot(id, name, sector, battery, status, updatedAt)
