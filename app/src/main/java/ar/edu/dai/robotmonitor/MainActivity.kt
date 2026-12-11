package ar.edu.dai.robotmonitor

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.viewModels
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.getValue
import androidx.compose.ui.graphics.Color
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import ar.edu.dai.robotmonitor.data.RobotRepository
import ar.edu.dai.robotmonitor.local.RobotDatabase
import ar.edu.dai.robotmonitor.mock.MockSettings
import ar.edu.dai.robotmonitor.remote.ApiClient
import ar.edu.dai.robotmonitor.ui.RobotScreen
import ar.edu.dai.robotmonitor.ui.RobotViewModel

class MainActivity : ComponentActivity() {
    private val viewModel: RobotViewModel by viewModels {
        viewModelFactory {
            initializer {
                val context = applicationContext
                val repository = RobotRepository(
                    RobotDatabase.get(context),
                    ApiClient(MockSettings(context))
                )
                RobotViewModel(repository)
            }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            val estado by viewModel.estado.collectAsStateWithLifecycle(lifecycleOwner = this@MainActivity)
            MaterialTheme(colorScheme = lightColorScheme(primary = Color(0xFF174C72))) {
                RobotScreen(
                    estado = estado,
                    actualizar = viewModel::actualizar,
                    consultarOperador = viewModel::consultarOperador,
                    cambiarFiltro = viewModel::cambiarFiltro,
                    buscar = viewModel::buscar,
                    solicitarOperacion = viewModel::solicitarOperacion
                )
            }
        }
    }
}
