package com.reoxlab.linuxtlan

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import androidx.core.content.FileProvider
import androidx.core.content.pm.PackageInfoCompat
import org.json.JSONObject
import java.io.File
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL

/**
 * Información de una release de GitHub tal como la devuelve
 * `https://api.github.com/repos/reoxlab/linuxtlan-app/releases/latest`.
 * [etiqueta] es el tag (p. ej. «v1.1.0»), [nombreVersion] es el versionName
 * (p. ej. «1.1.0»), [codigoVersion] es el versionCode leído del cuerpo de la
 * release o null si la release no trae la línea `versionCode: N`, [notas] es
 * el cuerpo de la release (changelog), [urlRelease] es la página de la
 * release y [urlApk] es la descarga del primer asset `.apk` o null si la
 * release no trae APK.
 */
internal data class InfoRelease(
    val etiqueta: String,
    val nombreVersion: String,
    val codigoVersion: Int?,
    val notas: String,
    val urlRelease: String,
    val urlApk: String?
)

/**
 * Actualización instalador-consciente de Linuxtlan.
 *
 * Convención de las releases (documentada en el README): cada release en
 * GitHub lleva en su cuerpo una línea `versionCode: N` con el versionCode
 * del APK que publica. La API de GitHub no devuelve el versionCode, así que
 * la app lo lee de ahí; si la línea falta, compara por versionName/tag como
 * respaldo. La comprobación automática corre como mucho una vez al día; la
 * manual («Buscar actualizaciones») no tiene ese límite.
 *
 * El comportamiento depende de quién instaló la app: si el instalador es
 * F-Droid (`org.fdroid.fdroid`), la app SOLO avisa de la nueva versión y
 * abre su página en F-Droid, sin descargar ningún APK (F-Droid rechaza el
 * auto-descargador). En cualquier otro caso (APK de GitHub) ofrece
 * descargar el APK de la release y lanzar la instalación.
 */
internal object Actualizaciones {
    /** Dirección de la última release en la API pública de GitHub. */
    internal const val URL_ULTIMA_RELEASE = "https://api.github.com/repos/reoxlab/linuxtlan-app/releases/latest"

    /** Página de la app en F-Droid. */
    internal const val URL_FDROID = "https://f-droid.org/packages/com.reoxlab.linuxtlan"

    /** Nombre de paquete del cliente de F-Droid, tal como lo reporta el instalador. */
    internal const val INSTALADOR_FDROID = "org.fdroid.fdroid"

    private const val PREFS = "actualizaciones"
    private const val CLAVE_ULTIMA_COMPROBACION = "ultima_comprobacion"
    private const val INTERVALO_AUTOMATICO_MS = 24 * 60 * 60 * 1000L
    private const val LIMITE_JSON_BYTES = 1_048_576
    private const val LIMITE_APK_BYTES = 32 * 1_048_576
    private const val ARCHIVO_APK = "linuxtlan-actualizacion.apk"

    /** Resultado de una comprobación de actualización. */
    internal sealed interface Resultado {
        /** Hay una versión mayor; trae su información. */
        data class NuevaVersion(val info: InfoRelease) : Resultado

        /** La versión instalada es la última conocida. */
        data object AlDia : Resultado

        /** No se pudo comprobar (sin red, respuesta inválida o error). */
        data object SinComprobar : Resultado
    }

    /**
     * Devuelve el versionCode instalado (de `BuildConfig` vía PackageManager).
     * Devuelve 0 si no se puede leer.
     */
    fun codigoInstalado(contexto: Context): Int = runCatching {
        val info = contexto.packageManager.getPackageInfo(contexto.packageName, 0)
        PackageInfoCompat.getLongVersionCode(info).toInt()
    }.getOrDefault(0)

    /**
     * Devuelve el versionName instalado (p. ej. «1.1.0»).
     * Devuelve «?» si no se puede leer.
     */
    fun nombreInstalado(contexto: Context): String = runCatching {
        contexto.packageManager.getPackageInfo(contexto.packageName, 0).versionName
    }.getOrNull() ?: "?"

    /**
     * Devuelve el nombre de paquete de la app que instaló esta app, o null
     * si el sistema no lo sabe (p. ej. instalada por `adb install`).
     */
    fun instalador(contexto: Context): String? = runCatching {
        if (Build.VERSION.SDK_INT >= 30) {
            contexto.packageManager.getInstallSourceInfo(contexto.packageName).installingPackageName
        } else {
            @Suppress("DEPRECATION")
            contexto.packageManager.getInstallerPackageName(contexto.packageName)
        }
    }.getOrNull()

    /**
     * Indica si la app se instaló desde F-Droid. Recibe el instalador para
     * poder probarse sin contexto; [esInstalacionFDroid] es el acceso habitual.
     */
    fun esFDroid(instalador: String?): Boolean = instalador == INSTALADOR_FDROID

    /** Indica si la app instalada en el contexto vino de F-Droid. */
    fun esInstalacionFDroid(contexto: Context): Boolean = esFDroid(instalador(contexto))

    /**
     * Convierte el texto JSON de la API de GitHub en [InfoRelease]. Lee el
     * versionCode de una línea `versionCode: N` en el cuerpo de la release;
     * si falta, [InfoRelease.codigoVersion] queda null y la comparación usa
     * el versionName. El versionName se saca del tag sin la «v» inicial. La
     * línea `versionCode: N` es metadato para la app y se quita de las notas
     * que se muestran al usuario. Lanza JSONException si el texto no trae tag.
     */
    fun parsear(texto: String): InfoRelease {
        val raiz = JSONObject(texto)
        val etiqueta = raiz.getString("tag_name")
        val cuerpo = raiz.optString("body", "")
        val codigo = Regex("(?m)^versionCode:\\s*(\\d+)\\s*$").find(cuerpo)
            ?.groupValues?.getOrNull(1)?.toIntOrNull()
        val notas = cuerpo.replace(Regex("(?m)^versionCode:\\s*\\d+\\s*\\r?\\n?"), "").trim()
        val nombre = etiqueta.removePrefix("v")
        var urlApk: String? = null
        val assets = raiz.optJSONArray("assets")
        if (assets != null) {
            for (indice in 0 until assets.length()) {
                val asset = assets.optJSONObject(indice) ?: continue
                if (asset.optString("name").endsWith(".apk")) {
                    urlApk = asset.optString("browser_download_url").ifBlank { null }
                    break
                }
            }
        }
        return InfoRelease(
            etiqueta = etiqueta,
            nombreVersion = nombre,
            codigoVersion = codigo,
            notas = notas,
            urlRelease = raiz.optString("html_url", ""),
            urlApk = urlApk
        )
    }

    /**
     * Compara dos versionName («1.2.0» contra «1.10.0») por componentes
     * numéricos. Devuelve negativo si [a] es menor, cero si son iguales y
     * positivo si [a] es mayor.
     */
    fun compararNombres(a: String, b: String): Int {
        val partesA = a.split(".", "-").map { it.toIntOrNull() ?: 0 }
        val partesB = b.split(".", "-").map { it.toIntOrNull() ?: 0 }
        val largo = maxOf(partesA.size, partesB.size)
        for (indice in 0 until largo) {
            val diferencia = (partesA.getOrElse(indice) { 0 }) - (partesB.getOrElse(indice) { 0 })
            if (diferencia != 0) return diferencia
        }
        return 0
    }

    /**
     * Indica si [info] es más nueva que la versión instalada. Si la release
     * trae versionCode, manda el versionCode; si no, compara por versionName.
     */
    fun hayNuevaVersion(info: InfoRelease, codigoInstalado: Int, nombreInstalado: String): Boolean {
        val codigo = info.codigoVersion
        if (codigo != null) return codigo > codigoInstalado
        return compararNombres(info.nombreVersion, nombreInstalado) > 0
    }

    /**
     * Comprueba si hay una versión mayor. Con [manual] en false (arranque)
     * no comprueba más de una vez al día; con true (botón «Buscar
     * actualizaciones») comprueba siempre. El [alTerminar] corre en el hilo
     * principal con el resultado; en la comprobación automática omitida por
     * intervalo no se llama.
     */
    fun comprobar(contexto: Context, manual: Boolean, alTerminar: (Resultado) -> Unit) {
        val prefs = contexto.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val ahora = System.currentTimeMillis()
        if (!manual && ahora - prefs.getLong(CLAVE_ULTIMA_COMPROBACION, 0L) < INTERVALO_AUTOMATICO_MS) {
            return
        }
        prefs.edit().putLong(CLAVE_ULTIMA_COMPROBACION, ahora).apply()
        val contextoApp = contexto.applicationContext
        Thread {
            val resultado = runCatching {
                val info = parsear(descargarTexto(URL_ULTIMA_RELEASE))
                if (hayNuevaVersion(info, codigoInstalado(contextoApp), nombreInstalado(contextoApp))) {
                    Resultado.NuevaVersion(info)
                } else {
                    Resultado.AlDia
                }
            }.getOrElse { Resultado.SinComprobar }
            Handler(Looper.getMainLooper()).post { alTerminar(resultado) }
        }.start()
    }

    /**
     * Descarga el APK de [info] y lanza la instalación del sistema. Solo se
     * llama para instalaciones que NO son de F-Droid. Si el sistema no
     * permite instalar desde esta app, abre los ajustes de «orígenes
     * desconocidos» de la app. El [alTerminar] corre en el hilo principal
     * con true si se lanzó el instalador y false si la descarga falló.
     */
    fun descargarEInstalar(contexto: Context, info: InfoRelease, alTerminar: (Boolean) -> Unit) {
        val urlApk = info.urlApk
        if (urlApk.isNullOrBlank()) {
            alTerminar(false)
            return
        }
        val contextoApp = contexto.applicationContext
        Thread {
            val lanzado = runCatching {
                val archivo = File(contextoApp.cacheDir, ARCHIVO_APK)
                if (archivo.exists()) archivo.delete()
                descargarArchivo(urlApk, archivo)
                Handler(Looper.getMainLooper()).post { lanzarInstalador(contextoApp, archivo) }
                true
            }.getOrElse { false }
            if (!lanzado) Handler(Looper.getMainLooper()).post { alTerminar(false) }
            else Handler(Looper.getMainLooper()).post { alTerminar(true) }
        }.start()
    }

    /**
     * Lanza el instalador del sistema para el APK ya descargado en [archivo].
     * Si no se permite instalar desde esta app, abre sus ajustes de orígenes
     * desconocidos. No devuelve nada útil; los fallos se tragan para no
     * cerrar la app.
     */
    private fun lanzarInstalador(contexto: Context, archivo: File) {
        try {
            if (!contexto.packageManager.canRequestPackageInstalls()) {
                val ajustes = Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES)
                    .setData(Uri.parse("package:${contexto.packageName}"))
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                contexto.startActivity(ajustes)
                return
            }
            val uri = FileProvider.getUriForFile(
                contexto, "${contexto.packageName}.fileprovider", archivo
            )
            val instalar = Intent(Intent.ACTION_VIEW)
                .setDataAndType(uri, "application/vnd.android.package-archive")
                .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            contexto.startActivity(instalar)
        } catch (_: Exception) {
            // Sin instalador disponible: la app sigue abierta y el usuario
            // puede instalar el APK desde el gestor de archivos.
        }
    }

    /**
     * Descarga el texto de la URL indicada con los mismos límites que las
     * descargas de JSON de la app (10 s, 1 MB, sin seguir redirecciones).
     * Lanza IOException ante un código distinto de 200 o un texto mayor.
     */
    private fun descargarTexto(url: String): String {
        val conexion = URL(url).openConnection() as HttpURLConnection
        conexion.connectTimeout = 10_000
        conexion.readTimeout = 10_000
        conexion.instanceFollowRedirects = false
        try {
            if (conexion.responseCode != 200) throw IOException("HTTP ${conexion.responseCode}")
            return conexion.inputStream.use { entrada ->
                val salida = java.io.ByteArrayOutputStream()
                val buffer = ByteArray(8192)
                while (true) {
                    val leidos = entrada.read(buffer)
                    if (leidos == -1) break
                    if (salida.size() + leidos > LIMITE_JSON_BYTES) throw IOException("JSON mayor de 1 MB")
                    salida.write(buffer, 0, leidos)
                }
                salida.toByteArray().decodeToString()
            }
        } finally {
            conexion.disconnect()
        }
    }

    /**
     * Descarga el archivo de la URL indicada en [destino]. Sigue las
     * redirecciones (los assets de GitHub redirigen al almacenamiento) y
     * rechaza archivos mayores de 32 MB. Lanza IOException ante un código
     * distinto de 200 o un archivo mayor.
     */
    private fun descargarArchivo(url: String, destino: File) {
        val conexion = URL(url).openConnection() as HttpURLConnection
        conexion.connectTimeout = 10_000
        conexion.readTimeout = 30_000
        conexion.instanceFollowRedirects = true
        try {
            if (conexion.responseCode != 200) throw IOException("HTTP ${conexion.responseCode}")
            conexion.inputStream.use { entrada ->
                destino.outputStream().use { salida ->
                    val buffer = ByteArray(8192)
                    var total = 0L
                    while (true) {
                        val leidos = entrada.read(buffer)
                        if (leidos == -1) break
                        total += leidos
                        if (total > LIMITE_APK_BYTES) throw IOException("APK mayor de 32 MB")
                        salida.write(buffer, 0, leidos)
                    }
                }
            }
        } finally {
            conexion.disconnect()
        }
    }
}
