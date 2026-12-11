# Robot Operations Monitor — Final práctico de DAI

Proyecto adaptado de **Jornadas** (`android.zip`) con el mismo Gradle Wrapper, AGP, Kotlin, compilador Compose, SDK y conjunto de dependencias. Se reemplazó el caso de jornadas por supervisión de robots y se cambió el identificador de aplicación para no sobrescribir Jornadas en el dispositivo. Se configuró Release con minificación para mantener la concordancia con la defensa escrita.

## Abrir y ejecutar

1. Abrir la carpeta del proyecto en Android Studio.
2. Seleccionar JDK 17 para Gradle y tener instalado Android SDK 34.
3. Sincronizar Gradle y ejecutar `app` en el emulador o dispositivo.

Desde la terminal, `./gradlew :app:assembleDebug` genera el APK en
`app/build/outputs/apk/debug/app-debug.apk`. En Windows se usa `gradlew.bat`.


| Componente | Versión conservada de Jornadas |
|---|---|
| Gradle | 8.7 |
| AGP | 8.5.2 |
| Kotlin y kapt | 1.9.24 |
| Compose Compiler | 1.5.14 |
| Compose BOM | 2024.06.00 |
| Lifecycle | 2.8.3 |
| Room | 2.6.1 |
| Retrofit y converter-gson | 2.11.0 |
| compileSdk / targetSdk | 34 / 34 |
| minSdk / JDK | 26 / 17 |

OkHttp y Gson se utilizan a través de las dependencias transitivas del proyecto base.

## Fuentes de datos

- **Flota y operaciones:** cliente Retrofit con interceptor OkHttp local. `GET /robots` y `POST /robots/{id}/operations` producen JSON y errores reproducibles. La URL `https://robot-exam.invalid/` es nominal; nunca se abre una conexión real. No hay servidor ni robot físico. El archivo `mock_config.json` selecciona los escenarios para las próximas llamadas.
- **Directorio ficticio de operadores:** `GET https://jsonplaceholder.typicode.com/users/1`, consulta pública por HTTPS (443), sin token. Muestra nombre y usuario. No se envían datos de flota ni credenciales. El cliente público es independiente del interceptor local y tiene un timeout total configurado de 8 segundos. No es autenticación ni autorización.
- **GET alternativo local:** mismo contrato `OperatorApi`, respuesta local controlada a `/users/1`. Permite probar el caso sin Internet. El origen se muestra explícitamente al obtener una respuesta; no hay fallback automático que oculte un error real. Los contadores GET/POST de flota no incluyen las consultas de directorio.

El GET público es complementario; las cuatro consignas se pueden resolver íntegramente sin conexión después del build. Si la red del aula falla, configurar `operatorSource` en `MOCK`. Las dependencias deben estar cacheadas por separado de la conectividad en ejecución.

## Flujo de datos

- `RobotScreen` muestra el estado que `MainActivity` recolecta con `collectAsStateWithLifecycle()` y comunica las acciones al ViewModel.
- `RobotViewModel` inicia la carga una vez por instancia, combina la flota de Room con la búsqueda y el filtro, y conserva el estado de las solicitudes durante las recreaciones de la actividad.
- `RobotRepository` consulta Retrofit. Ante un GET exitoso sustituye toda la flota en una transacción de Room. La pantalla observa esa tabla, de modo que un fallo de consulta deja disponibles los datos previos.
- Antes de cada POST, el ViewModel reserva el ID y valida las reglas contra la última telemetría almacenada. El reloj actualiza el bloqueo en pantalla aunque el usuario no pulse **Actualizar**.


## Configurar el mock sin interfaz de pruebas

El archivo por defecto es `app/src/main/assets/mock_config.json`. Para cambiarlo en el código, editarlo y volver a ejecutar la app. No se requiere cambiar Kotlin ni Gradle. El mock lee la configuración en cada consulta; la copia privada `files/mock_config.json`, si existe, tiene prioridad sobre el asset. Esto permite modificar un escenario sin recompilar, reiniciar, rotar ni borrar Room.

```json
{
  "fetchMode": "NORMAL",
  "operationMode": "ACCEPTED",
  "operatorSource": "PUBLIC"
}
```

`fetchMode`: NORMAL, LOW_BATTERY, RECOVERED, THRESHOLD, WORKING, EMPTY, HTTP_ERROR, TIMEOUT, STALE o CUSTOM. `operationMode`: ACCEPTED, REJECTED, TIMEOUT. `operatorSource`: PUBLIC o MOCK. Los valores son sensibles a mayúsculas. En CUSTOM, `robots` es una lista de objetos con `id`, `name`, `sector`, `battery`, `status`, `ageSeconds`; ver `escenarios/custom.json`. `ageSeconds` es relativo al momento de la consulta, no un timestamp absoluto. Los datos inválidos producen un error, nunca se reemplazan silenciosamente por el escenario normal. Los presets conservan las flotas de los exámenes.

### Demostración en Debug

Con la app instalada y abierta al menos una vez, cargá un escenario desde la raíz del proyecto y pulsá **Actualizar**. Para macOS o Linux, con `adb` en el PATH:

```sh
adb shell -T "run-as ar.edu.dai.robotmonitor sh -c 'mkdir -p files && cat > files/mock_config.json.tmp && mv files/mock_config.json.tmp files/mock_config.json'" < escenarios/normal.json
```

En PowerShell, el comando equivalente es `./cambiar-mock.ps1 -Archivo escenarios/normal.json`. Para observar las llamadas, usá `adb logcat -s RobotMock:I`.

| Escenario | Qué comprobar |
| --- | --- |
| `normal`, `low_battery`, `recovered`, `threshold` | En **Críticos** aparecen respectivamente R02 y R03, los tres robots, R01 y R02, y solo R03. El filtro sigue seleccionado tras rotar. En `threshold`, R02 está al 20% y puede operar con telemetría vigente. |
| `working`, `stale` | R01 queda bloqueado por estado WORKING o por telemetría vencida. En `normal`, dejá pasar 30 s desde la muestra para ver el bloqueo sin volver a consultar. |
| `http_error`, `timeout` | Después de cargar `normal`, ambos errores conservan la flota. Cerrá el proceso con `adb shell am force-stop ar.edu.dai.robotmonitor` y abrí la app con el escenario de error instalado para comprobar la persistencia. |
| `empty` | El GET exitoso confirma la flota vacía y elimina las filas anteriores de Room. Una consulta posterior con error debe indicar que no hay robots almacenados. |
| `normal`, `operation_rejected`, `operation_timeout` | Tras actualizar, solicitá una operación para R01. Comprobá en curso y luego aceptación, rechazo o resultado desconocido. Pulsá dos veces seguidas y verificá un solo POST. Enviá la app a segundo plano y volvé para ver el resultado. |
| `operator_mock` | Pulsá **Consultar operador** y verificá que la ficha diga **Mock local**. |

