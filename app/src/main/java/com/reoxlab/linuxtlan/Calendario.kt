package com.reoxlab.linuxtlan

import android.content.Context
import android.net.Uri
import android.util.AtomicFile
import androidx.work.*
import org.json.JSONObject
import java.io.File
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.time.LocalDate
import java.util.concurrent.TimeUnit

internal const val SITIO = "https://linuxtlan.reoxlab.com"

internal data class Lanzamiento(
    val id: String,
    val distro: String,
    val version: String,
    val ventana: String,
    val fecha: LocalDate?,
    val inicioVentana: LocalDate?,
    val fuente: String,
    val ficha: String
) {
    /** Genera la clave de esta versión de la distro. Devuelve texto para identificar avisos. */
    fun clave(): String = Uri.encode(id) + "/" + Uri.encode(version)
}

internal object Calendario {
    /** Lee el JSON con el contexto indicado. Devuelve la copia validada o los datos de ejemplo. */
    fun leer(contexto: Context): List<Lanzamiento> =
        runCatching { parsear(archivo(contexto).readFully().decodeToString()) }
            .getOrElse { contexto.assets.open("proximos.json").bufferedReader().use { parsear(it.readText()) } }

    /** Convierte el texto JSON en lanzamientos y rechaza fechas, tipos o enlaces inválidos. */
    fun parsear(texto: String): List<Lanzamiento> {
        val filas = JSONObject(texto).getJSONArray("lanzamientos")
        val lanzamientos = (0 until filas.length()).map { indice ->
            val fila = filas.getJSONObject(indice)
            val tipo = fila.getString("tipo")
            require(tipo == "confirmada" || tipo == "aproximada")
            val id = fila.getString("id")
            require(id.matches(Regex("[a-z0-9]+(?:-[a-z0-9]+)*")))
            val fuente = fila.getString("fuente")
            val ficha = if (fila.isNull("ficha")) "$SITIO/distro/$id.html" else fila.getString("ficha")
            require(Uri.parse(fuente).scheme == "https" && Uri.parse(fuente).host != null)
            require(Uri.parse(ficha).scheme == "https" && Uri.parse(ficha).host == "linuxtlan.reoxlab.com")
            Lanzamiento(
                id, fila.getString("distro"), fila.getString("version"), fila.getString("ventana"),
                if (tipo == "confirmada") LocalDate.parse(fila.getString("fecha")) else null,
                if (fila.isNull("inicio_ventana")) null else LocalDate.parse(fila.getString("inicio_ventana")),
                fuente, ficha
            )
        }
        require(lanzamientos.distinctBy { it.clave() }.size == lanzamientos.size)
        return lanzamientos
    }

    /** Obtiene el archivo atómico del contexto, en almacenamiento privado. */
    private fun archivo(contexto: Context) = AtomicFile(File(contexto.filesDir, "proximos.json"))

    /** Valida y guarda el texto descargado para el contexto. Devuelve Unit y conserva la copia previa ante un fallo. */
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

    /** Consulta en el contexto si se sigue la distro del lanzamiento. Devuelve la preferencia o si tiene fecha confirmada. */
    fun seguida(contexto: Context, lanzamiento: Lanzamiento): Boolean =
        contexto.getSharedPreferences("distros", Context.MODE_PRIVATE)
            .getBoolean(lanzamiento.id, lanzamiento.fecha != null)

    /** Guarda la selección para la distro del lanzamiento en el contexto. Devuelve Unit. */
    fun seguir(contexto: Context, lanzamiento: Lanzamiento, marcada: Boolean) {
        contexto.getSharedPreferences("distros", Context.MODE_PRIVATE)
            .edit().putBoolean(lanzamiento.id, marcada).apply()
    }
}

class ActualizarCalendario(contexto: Context, parametros: WorkerParameters) : Worker(contexto, parametros) {
    /** Descarga, valida y guarda el calendario. Devuelve éxito o solicita otro intento ante un fallo. */
    override fun doWork(): Result {
        return try {
            val conexion = URL("$SITIO/proximos.json").openConnection() as HttpURLConnection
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
                synchronized(Avisos) {
                    Calendario.guardar(applicationContext, datos)
                    Avisos.programar(applicationContext)
                }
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
        } catch (_: java.time.DateTimeException) {
            Result.retry()
        }
    }

    companion object {
        /** Encola para el contexto una sola actualización periódica cada seis horas. Devuelve Unit. */
        fun iniciar(contexto: Context) {
            val restriccion = Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build()
            val tarea = PeriodicWorkRequest.Builder(ActualizarCalendario::class.java, 6, TimeUnit.HOURS)
                .setConstraints(restriccion).build()
            WorkManager.getInstance(contexto)
                .enqueueUniquePeriodicWork("calendario", ExistingPeriodicWorkPolicy.KEEP, tarea)
        }
    }
}
