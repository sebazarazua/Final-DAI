package ar.edu.dai.robotmonitor.domain

private const val BATERIA_MINIMA = 20
private const val ANTIGUEDAD_MAXIMA_MS = 30_000L

data class Robot(
    val id: String,
    val name: String,
    val sector: String,
    val battery: Int,
    val status: String,
    val updatedAt: Long
) {
    val esCritico: Boolean
        get() = status == "ERROR" || battery < BATERIA_MINIMA

    fun antiguedadMs(ahora: Long): Long = (ahora - updatedAt).coerceAtLeast(0)

    fun motivoBloqueo(ahora: Long, enCurso: Boolean = false): String? = when {
        enCurso -> "Ya hay una solicitud en curso para este robot."
        status != "IDLE" -> "El robot está en $status y debe estar en IDLE."
        battery < BATERIA_MINIMA -> "La batería debe ser de al menos $BATERIA_MINIMA%."
        antiguedadMs(ahora) > ANTIGUEDAD_MAXIMA_MS -> "La telemetría superó los 30 s. Actualizá la flota."
        else -> null
    }
}
