package com.reoxlab.linuxtlan

import android.content.Context
import android.util.AtomicFile
import androidx.work.*
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.util.concurrent.TimeUnit

/**
 * Una fila de la tabla de benchmark DistroRL.
 * [distro] es el nombre tal como viene en el JSON en vivo, [geomean] es la media
 * geométrica de sus puntajes, [pruebas] es en cuántas de las 15 pruebas aparece
 * (n) y [extra] marca las distros fuera de las 82 de la campaña.
 */
internal data class FilaBenchmark(
    val distro: String,
    val geomean: Double,
    val pruebas: Int,
    val extra: Boolean
)

/**
 * El benchmark completo: las distros de la campaña ordenadas por media
 * geométrica descendente en [principales] y, si el JSON en vivo las trae,
 * las extras en [extras] (también ordenadas por media geométrica).
 */
internal data class Benchmark(
    val principales: List<FilaBenchmark>,
    val extras: List<FilaBenchmark>
)

internal object DistroRL {
    /** Dirección del JSON en vivo con los valores graficados de DistroRL. */
    internal const val URL_BENCHMARK = "$SITIO/assets/distrorl/valores-graficados.json"
    private const val ARCHIVO = "distrorl.json"
    private const val LIMITE_BYTES = 1_048_576

    /**
     * Lee el benchmark con el contexto indicado. Devuelve la copia descargada
     * o, si no hay copia válida, el JSON integrado en la app.
     */
    fun leer(contexto: Context): Benchmark =
        runCatching { parsear(archivo(contexto).readFully().decodeToString()) }
            .getOrElse { contexto.assets.open(ARCHIVO).bufferedReader().use { parsear(it.readText()) } }

    /**
     * Convierte el texto JSON en el benchmark. Lee `media_geometrica` (nombre
     * de distro a media geométrica) y calcula n contando en cuántas pruebas de
     * `pruebas` aparece cada distro. Los extras se leen de `extras` si la clave
     * existe; su ausencia no es un error y devuelve la lista vacía. Rechaza el
     * JSON si no trae ninguna distro principal válida.
     */
    fun parsear(texto: String): Benchmark {
        val raiz = JSONObject(texto)
        val medias = raiz.getJSONObject("media_geometrica")
        val pruebas = raiz.optJSONObject("pruebas")
        // Cuenta en cuántas pruebas aparece cada distro (n). Una distro suma
        // una prueba cuando su nombre es clave en los `valores` de esa prueba.
        val conteo = mutableMapOf<String, Int>()
        if (pruebas != null) {
            val clavesPruebas = pruebas.keys()
            while (clavesPruebas.hasNext()) {
                val valores = pruebas.optJSONObject(clavesPruebas.next())?.optJSONObject("valores")
                    ?: continue
                val nombres = valores.keys()
                while (nombres.hasNext()) {
                    val nombre = nombres.next()
                    conteo[nombre] = (conteo[nombre] ?: 0) + 1
                }
            }
        }
        val principales = medias.keys().asSequence().map { nombre ->
            FilaBenchmark(nombre, medias.getDouble(nombre), conteo[nombre] ?: 0, false)
        }.filter { it.geomean.isFinite() && it.geomean > 0.0 }
            .sortedByDescending { it.geomean }.toList()
        require(principales.isNotEmpty()) { "sin distros en media_geometrica" }
        val conocidos = principales.map { it.distro }.toSet()
        return Benchmark(principales, parsearExtras(raiz.opt("extras"), conteo, conocidos))
    }

    /**
     * Extrae las distros extra del valor de `extras`. Acepta un objeto
     * (nombre a objeto con `geomean` y `n`, o a número con la media geométrica)
     * y un arreglo de objetos con `distro` o `nombre`, `geomean` y `n`. Si falta
     * `n` en un extra, se calcula desde `pruebas` como en las principales.
     * Devuelve la lista vacía cuando no hay extras o el valor no se entiende.
     * Las distros que ya están en las principales se ignoran.
     */
    private fun parsearExtras(
        valor: Any?,
        conteo: Map<String, Int>,
        conocidos: Set<String>
    ): List<FilaBenchmark> {
        if (valor == null || valor === JSONObject.NULL) return emptyList()
        val filas = mutableListOf<FilaBenchmark>()
        /**
         * Lee n de un valor que puede ser número o texto ("12/15" o "12").
         * Devuelve -1 si el valor no se entiende.
         */
        fun nDesde(valor: Any?): Int {
            return when (valor) {
                is Number -> valor.toInt()
                is String -> valor.substringBefore("/").trim().toIntOrNull() ?: -1
                else -> -1
            }
        }

        /**
         * Convierte un slug ("clear-linux-os") en nombre legible ("Clear Linux
         * OS") y le añade la versión si la trae ("Clear Linux OS 43800"). Un
         * nombre que ya trae espacios se deja tal cual.
         */
        fun nombreLegible(nombre: String, version: String): String {
            val base = if (' ' in nombre) nombre else nombre.split("-").joinToString(" ") { palabra ->
                if (palabra.length <= 2) palabra.uppercase() else palabra.replaceFirstChar { it.uppercaseChar() }
            }
            return if (version.isBlank() || version in base) base else "$base $version"
        }

        // Lee la media geométrica y n de un objeto extra. Devuelve null si no
        // trae una media geométrica válida; n cae a lo contado en `pruebas`.
        fun filaDeObjeto(nombre: String, objeto: JSONObject): FilaBenchmark? {
            if (nombre.isBlank() || nombre in conocidos) return null
            val legible = nombreLegible(nombre, objeto.optString("version"))
            if (legible in conocidos) return null
            var geomean = objeto.optDouble("geomean", Double.NaN)
            if (geomean.isNaN()) geomean = objeto.optDouble("media_geometrica", Double.NaN)
            if (!geomean.isFinite() || geomean <= 0.0) return null
            var n = nDesde(objeto.opt("n"))
            if (n < 0) n = nDesde(objeto.opt("n_pruebas"))
            if (n < 0) n = nDesde(objeto.opt("pruebas"))
            if (n < 0) n = conteo[nombre] ?: 0
            return FilaBenchmark(legible, geomean, n, true)
        }
        when (valor) {
            is JSONObject -> {
                val nombres = valor.keys()
                while (nombres.hasNext()) {
                    val nombre = nombres.next()
                    when (val extra = valor.opt(nombre)) {
                        is JSONObject -> filaDeObjeto(nombre, extra)?.let { filas.add(it) }
                        is Number -> {
                            val geomean = extra.toDouble()
                            val legible = nombreLegible(nombre, "")
                            if (nombre !in conocidos && legible !in conocidos && geomean.isFinite() && geomean > 0.0) {
                                filas.add(FilaBenchmark(legible, geomean, conteo[nombre] ?: 0, true))
                            }
                        }
                        else -> Unit
                    }
                }
            }
            is JSONArray -> {
                for (indice in 0 until valor.length()) {
                    val objeto = valor.optJSONObject(indice) ?: continue
                    val nombre = objeto.optString("distro").ifBlank { objeto.optString("nombre") }
                    filaDeObjeto(nombre, objeto)?.let { filas.add(it) }
                }
            }
            else -> Unit
        }
        return filas.sortedByDescending { it.geomean }
    }

    /** Obtiene el archivo atómico del contexto, en almacenamiento privado. */
    private fun archivo(contexto: Context) = AtomicFile(File(contexto.filesDir, ARCHIVO))

    /**
     * Valida y guarda el texto descargado para el contexto. Devuelve Unit y
     * conserva la copia previa ante un fallo.
     */
    fun guardar(contexto: Context, texto: String) {
        parsear(texto)
        val archivo = archivo(contexto)
        val salida = archivo.startWrite()
        try {
            salida.write(texto.encodeToByteArray())
            archivo.finishWrite(salida)
        } catch (error: IOException) {
            archivo.failWrite(salida)
            throw error
        }
    }
}

class ActualizarBenchmark(contexto: Context, parametros: WorkerParameters) : Worker(contexto, parametros) {
    /** Descarga, valida y guarda el benchmark. Devuelve éxito o solicita otro intento ante un fallo. */
    override fun doWork(): Result {
        return try {
            val conexion = URL(DistroRL.URL_BENCHMARK).openConnection() as HttpURLConnection
            conexion.connectTimeout = 10_000
            conexion.readTimeout = 10_000
            conexion.instanceFollowRedirects = false
            try {
                if (conexion.responseCode != 200) return Result.retry()
                val datos = conexion.inputStream.use { entrada ->
                    val salida = java.io.ByteArrayOutputStream()
                    val buffer = ByteArray(8192)
                    while (true) {
                        val leidos = entrada.read(buffer)
                        if (leidos == -1) break
                        if (salida.size() + leidos > 1_048_576) return Result.retry()
                        salida.write(buffer, 0, leidos)
                    }
                    salida.toByteArray().decodeToString()
                }
                DistroRL.guardar(applicationContext, datos)
                Result.success()
            } finally {
                conexion.disconnect()
            }
        } catch (_: IOException) {
            Result.retry()
        } catch (_: org.json.JSONException) {
            Result.retry()
        } catch (_: IllegalArgumentException) {
            Result.retry()
        }
    }

    companion object {
        /** Encola para el contexto una sola actualización periódica cada seis horas. Devuelve Unit. */
        fun iniciar(contexto: Context) {
            val restriccion = Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build()
            val tarea = PeriodicWorkRequest.Builder(ActualizarBenchmark::class.java, 6, TimeUnit.HOURS)
                .setConstraints(restriccion).build()
            WorkManager.getInstance(contexto)
                .enqueueUniquePeriodicWork("benchmark", ExistingPeriodicWorkPolicy.KEEP, tarea)
        }
    }
}
