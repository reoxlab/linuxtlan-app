package com.reoxlab.linuxtlan

import android.Manifest
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.enableEdgeToEdge
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import android.app.AlertDialog
import android.app.NotificationManager
import android.content.ActivityNotFoundException
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.view.Gravity
import android.view.View
import android.widget.*
import androidx.work.WorkInfo
import androidx.work.WorkManager
import java.time.LocalDate
import java.time.temporal.ChronoUnit

class MainActivity : ComponentActivity() {
    private val carbon = Color.rgb(19, 19, 21)
    private val vino = Color.rgb(128, 0, 30)
    private val dorado = Color.rgb(204, 167, 87)
    private val claro = Color.rgb(248, 242, 233)
    private val tenue = Color.rgb(196, 186, 178)
    private lateinit var cuerpo: LinearLayout
    private lateinit var controles: LinearLayout
    private lateinit var fuente: Typeface
    private lateinit var fuenteNegrita: Typeface
    private var catalogo: List<Lanzamiento>? = null
    private lateinit var benchmarkContenedor: LinearLayout
    private var benchmark: Benchmark? = null
    private var fechaMostrada: LocalDate? = null
    private val interruptores = mutableMapOf<String, MutableList<Switch>>()

    /** Construye la pantalla con el estado guardado del sistema. Devuelve Unit. */
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge(SystemBarStyle.dark(carbon), SystemBarStyle.dark(carbon))
        fuente = resources.getFont(R.font.montserrat)
        fuenteNegrita = resources.getFont(R.font.montserrat_negrita)
        Avisos.crearCanal(this)
        ActualizarCalendario.iniciar(this)
        ActualizarBenchmark.iniciar(this)
        Actualizaciones.comprobar(this, manual = false) { resultado ->
            if (resultado is Actualizaciones.Resultado.NuevaVersion) mostrarActualizacion(resultado.info)
        }
        val raiz = columna().apply { setBackgroundColor(carbon) }
        ViewCompat.setOnApplyWindowInsetsListener(raiz) { vista, insets ->
            val barras = insets.getInsets(
                WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.displayCutout()
            )
            vista.setPadding(barras.left, barras.top, barras.right, barras.bottom)
            insets
        }
        val desplazamiento = ScrollView(this).apply {
            id = android.R.id.list
            isFillViewport = true
        }
        val contenido = columna()
        desplazamiento.addView(contenido)
        raiz.addView(desplazamiento)
        val cabecera = columna().apply {
            setBackgroundColor(vino)
            setPadding(dp(22), dp(24), dp(22), dp(24))
            addView(texto("Linuxtlan", 36, claro, true))
            addView(texto("Calendario de lanzamientos", 15, claro))
        }
        contenido.addView(cabecera)
        controles = columna().apply { setPadding(dp(18), 0, dp(18), 0) }
        contenido.addView(controles)
        cuerpo = columna().apply { setPadding(dp(18), 0, dp(18), dp(24)) }
        contenido.addView(cuerpo)
        benchmarkContenedor = columna().apply { setPadding(dp(18), 0, dp(18), dp(24)) }
        contenido.addView(benchmarkContenedor)
        setContentView(raiz)
        raiz.requestApplyInsets()
        mostrarCalendario()
        mostrarBenchmark()
        WorkManager.getInstance(this).getWorkInfosForUniqueWorkLiveData("calendario").observe(this) {
            if (it.any { info -> info.state == WorkInfo.State.ENQUEUED }) mostrarCalendario()
        }
        WorkManager.getInstance(this).getWorkInfosForUniqueWorkLiveData("benchmark").observe(this) {
            if (it.any { info -> info.state == WorkInfo.State.ENQUEUED }) mostrarBenchmark()
        }
        val lanzamiento = Calendario.leer(this).firstOrNull {
            intent.data?.encodedPath == "/${it.clave()}"
        }
        lanzamiento?.let { detalle(it) }
    }

    /** Actualiza la pantalla y los avisos al volver de los ajustes del sistema. Devuelve Unit. */
    override fun onResume() {
        super.onResume()
        mostrarCalendario()
        mostrarBenchmark()
        controles.removeAllViews()
        val gestor = getSystemService(NotificationManager::class.java)
        val canalActivo = gestor.getNotificationChannel(Avisos.CANAL)?.importance != NotificationManager.IMPORTANCE_NONE
        if (!gestor.areNotificationsEnabled() || !canalActivo) {
            controles.addView(Button(this).apply {
                text = "Activar notificaciones"
                typeface = fuente
                setOnClickListener {
                    if (Build.VERSION.SDK_INT >= 33 &&
                        checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED &&
                        !getPreferences(MODE_PRIVATE).getBoolean("permiso_solicitado", false)
                    ) {
                        getPreferences(MODE_PRIVATE).edit().putBoolean("permiso_solicitado", true).apply()
                        requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), 1)
                    } else {
                        startActivity(Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
                            .putExtra(Settings.EXTRA_APP_PACKAGE, packageName))
                    }
                }
            })
        }
        if (Build.VERSION.SDK_INT >= 31 && !Avisos.permiteExactas(this)) {
            controles.addView(Button(this).apply {
                text = "Activar avisos a la hora exacta"
                typeface = fuente
                setOnClickListener {
                    abrir(Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM, Uri.parse("package:$packageName")))
                }
            })
        }
        controles.addView(Button(this).apply {
            text = "Buscar actualizaciones"
            typeface = fuente
            setOnClickListener {
                text = "Buscando actualizaciones…"
                isEnabled = false
                Actualizaciones.comprobar(this@MainActivity, manual = true) { resultado ->
                    text = "Buscar actualizaciones"
                    isEnabled = true
                    when (resultado) {
                        is Actualizaciones.Resultado.NuevaVersion -> mostrarActualizacion(resultado.info)
                        Actualizaciones.Resultado.AlDia -> Toast.makeText(
                            this@MainActivity,
                            "Ya tienes la última versión (${Actualizaciones.nombreInstalado(this@MainActivity)})",
                            Toast.LENGTH_SHORT
                        ).show()
                        Actualizaciones.Resultado.SinComprobar -> Toast.makeText(
                            this@MainActivity, "No se pudo comprobar la actualización", Toast.LENGTH_SHORT
                        ).show()
                    }
                }
            }
        })
        Avisos.programar(this)
    }

    /** Repinta ambas secciones si se modificó el calendario. Devuelve Unit y conserva la vista ante lecturas idénticas. */
    private fun mostrarCalendario() {
        val hoy = LocalDate.now()
        val lista = Calendario.leer(this).filter { it.fecha?.isBefore(hoy) != true }
        if (lista == catalogo && hoy == fechaMostrada) return
        catalogo = lista
        fechaMostrada = hoy
        interruptores.clear()
        cuerpo.removeAllViews()
        val confirmadas = lista.filter { it.fecha != null }.sortedBy { it.fecha }
        val estimadas = lista.filter { it.fecha == null }
        seccion("Fechas confirmadas", confirmadas, hoy)
        seccion("Fechas aproximadas", estimadas, hoy)
        if (lista.isEmpty()) cuerpo.addView(texto("Sin lanzamientos próximos", 17, claro))
    }

    /** Repinta la tabla del benchmark si los datos cambiaron. Devuelve Unit y conserva la vista ante lecturas idénticas. */
    private fun mostrarBenchmark() {
        val datos = runCatching { DistroRL.leer(this) }.getOrElse {
            benchmarkContenedor.removeAllViews()
            benchmarkContenedor.addView(texto("Benchmark DistroRL", 18, dorado, true).apply { setPadding(0, dp(24), 0, dp(12)) })
            benchmarkContenedor.addView(texto("Benchmark no disponible por ahora", 15, claro))
            return
        }
        if (datos == benchmark) return
        benchmark = datos
        benchmarkContenedor.removeAllViews()
        benchmarkContenedor.addView(texto("Benchmark DistroRL", 18, dorado, true).apply { setPadding(0, dp(24), 0, dp(4)) })
        benchmarkContenedor.addView(texto("Media geométrica de 15 pruebas · mayor es mejor · n = pruebas con resultado", 13, tenue).apply { setPadding(0, 0, 0, dp(12)) })
        tablaBenchmark(datos.principales, "82 distros de la campaña")
        if (datos.extras.isNotEmpty()) {
            benchmarkContenedor.addView(texto("Extras · extra, fuera de las 82", 16, dorado, true).apply { setPadding(0, dp(20), 0, dp(4)) })
            tablaBenchmark(datos.extras, null)
        }
        benchmarkContenedor.addView(texto("Fuente: linuxtlan.reoxlab.com · se actualiza cada 6 h", 12, tenue).apply { setPadding(0, dp(16), 0, 0) })
    }

    /** Añade al contenedor del benchmark el subtítulo y las filas de la lista. Devuelve Unit. */
    private fun tablaBenchmark(lista: List<FilaBenchmark>, subtitulo: String?) {
        if (subtitulo != null) {
            benchmarkContenedor.addView(texto(subtitulo, 14, claro, true).apply { setPadding(0, 0, 0, dp(8)) })
        }
        benchmarkContenedor.addView(filaBenchmark(null, "Distro", "Media geom.", "n", true))
        for ((indice, fila) in lista.withIndex()) {
            benchmarkContenedor.addView(filaBenchmark(indice + 1, fila.distro, String.format(java.util.Locale.US, "%.2f", fila.geomean), "${fila.pruebas}/15", false))
            if (fila.extra) {
                benchmarkContenedor.addView(texto("extra, fuera de las 82", 12, tenue).apply { setPadding(dp(30), 0, 0, dp(6)) })
            }
        }
    }

    /** Devuelve una fila de la tabla del benchmark: rango, distro, media geométrica y n. La cabecera usa dorado y negrita. */
    private fun filaBenchmark(rango: Int?, distro: String, geomean: String, pruebas: String, cabecera: Boolean): LinearLayout {
        val fila = LinearLayout(this).apply { gravity = Gravity.CENTER_VERTICAL }
        fila.addView(texto(if (rango == null) "#" else "$rango", 14, dorado, true).apply { gravity = Gravity.END }, LinearLayout.LayoutParams(dp(30), LinearLayout.LayoutParams.WRAP_CONTENT))
        fila.addView(texto(distro, 14, if (cabecera) dorado else claro, cabecera).apply { setPadding(dp(10), dp(3), dp(8), dp(3)) }, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        fila.addView(texto(geomean, 14, if (cabecera) dorado else claro, cabecera).apply { gravity = Gravity.END }, LinearLayout.LayoutParams(dp(78), LinearLayout.LayoutParams.WRAP_CONTENT))
        fila.addView(texto(pruebas, 14, if (cabecera) dorado else tenue, cabecera).apply { gravity = Gravity.END }, LinearLayout.LayoutParams(dp(52), LinearLayout.LayoutParams.WRAP_CONTENT))
        return fila
    }

    /** Añade al cuerpo el título y las filas de la lista. Usa hoy para calcular los días y devuelve Unit. */
    private fun seccion(titulo: String, lista: List<Lanzamiento>, hoy: LocalDate) {
        if (lista.isEmpty()) return
        cuerpo.addView(texto(titulo, 18, dorado, true).apply { setPadding(0, dp(24), 0, dp(12)) })
        for (lanzamiento in lista) {
            val tarjeta = columna().apply {
                background = GradientDrawable().apply {
                    setColor(Color.rgb(32, 29, 32))
                    cornerRadius = dp(16).toFloat()
                    setStroke(dp(1), Color.rgb(65, 55, 56))
                }
                setPadding(dp(14), dp(12), dp(14), dp(4))
            }
            val enlace = LinearLayout(this).apply {
                gravity = Gravity.CENTER_VERTICAL
                isFocusable = true
                setOnClickListener { detalle(lanzamiento) }
                val fondo = android.util.TypedValue()
                theme.resolveAttribute(android.R.attr.selectableItemBackground, fondo, true)
                setBackgroundResource(fondo.resourceId)
            }
            enlace.addView(ImageView(this).apply {
                setImageResource(icono(lanzamiento.id))
                importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
            }, LinearLayout.LayoutParams(dp(36), dp(36)).apply { marginEnd = dp(14) })
            enlace.addView(columna().apply {
                addView(texto(lanzamiento.distro, 18, claro, true))
                addView(texto(lanzamiento.version, 14, tenue))
                val dias = (lanzamiento.fecha ?: lanzamiento.inicioVentana)?.let {
                    ChronoUnit.DAYS.between(hoy, it)
                }
                val intervalo = when {
                    dias == 0L -> "hoy"
                    dias == 1L -> "en 1 día"
                    dias != null && dias > 1 -> "en $dias días"
                    else -> null
                }
                val fecha = if (lanzamiento.fecha != null) lanzamiento.ventana
                    else "Mes estimado · ${lanzamiento.ventana}"
                val cuenta = if (lanzamiento.fecha == null) intervalo?.let { "ventana empieza $it" } else intervalo
                addView(texto(listOfNotNull(fecha, cuenta).joinToString(" · "), 14, dorado)
                    .apply { setPadding(0, dp(5), 0, 0) })
            }, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
            tarjeta.addView(enlace)
            tarjeta.addView(Switch(this).apply {
                text = "Seguir"
                typeface = fuente
                contentDescription = "Seguir ${lanzamiento.distro}"
                setTextColor(claro)
                minHeight = dp(48)
                isChecked = Calendario.seguida(this@MainActivity, lanzamiento)
                val iguales = interruptores.getOrPut(lanzamiento.id) { mutableListOf() }
                iguales.add(this)
                setOnCheckedChangeListener { _, marcada ->
                    if (Calendario.seguida(this@MainActivity, lanzamiento) != marcada) {
                        Calendario.seguir(this@MainActivity, lanzamiento, marcada)
                        iguales.forEach { it.isChecked = marcada }
                        Avisos.programar(this@MainActivity)
                    }
                }
            })
            cuerpo.addView(tarjeta, LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(10) })
        }
    }

    /** Muestra el detalle del lanzamiento y sus enlaces. Devuelve Unit. */
    private fun detalle(lanzamiento: Lanzamiento) {
        val contenido = columna().apply {
            setPadding(dp(22), dp(16), dp(22), 0)
            addView(texto(lanzamiento.distro, 23, claro, true))
            addView(texto("Versión · ${lanzamiento.version}", 16, claro))
            val etiqueta = if (lanzamiento.fecha == null) "Mes estimado" else "Fecha confirmada"
            addView(texto("$etiqueta · ${lanzamiento.ventana}", 15, dorado).apply {
                setPadding(0, dp(8), 0, dp(12))
            })
            addView(Button(this@MainActivity).apply {
                text = "Fuente · ${Uri.parse(lanzamiento.fuente).host}"
                typeface = fuente
                setOnClickListener { abrir(Intent(Intent.ACTION_VIEW, Uri.parse(lanzamiento.fuente))) }
            })
            addView(Button(this@MainActivity).apply {
                text = "Ficha en Linuxtlan"
                typeface = fuente
                setOnClickListener { abrir(Intent(Intent.ACTION_VIEW, Uri.parse(lanzamiento.ficha))) }
            })
        }
        AlertDialog.Builder(this).setView(ScrollView(this).apply { addView(contenido) })
            .setPositiveButton("Cerrar", null).show()
    }

    /**
     * Muestra el diálogo de nueva versión con el changelog de la release.
     * Si la app vino de F-Droid, solo ofrece ver su página en F-Droid (sin
     * descargar APK); si no, ofrece descargar el APK de GitHub e instalarlo.
     * Devuelve Unit.
     */
    private fun mostrarActualizacion(info: InfoRelease) {
        val desdeFDroid = Actualizaciones.esInstalacionFDroid(this)
        val notas = info.notas.trim().take(1500)
        val mensaje = buildString {
            append("Versión ${info.nombreVersion} disponible (instalada: ${Actualizaciones.nombreInstalado(this@MainActivity)}).")
            if (notas.isNotEmpty()) append("\n\n$notas")
            if (desdeFDroid) {
                append("\n\nInstalada desde F-Droid: la actualización llega por F-Droid; esta app no descarga APK.")
            } else {
                append("\n\nSe descargará el APK desde GitHub y se pedirá permiso para instalarlo.")
            }
        }
        val dialogo = AlertDialog.Builder(this)
            .setTitle("Nueva versión ${info.nombreVersion}")
            .setMessage(mensaje)
            .setNegativeButton("Cerrar", null)
        if (desdeFDroid) {
            dialogo.setPositiveButton("Ver en F-Droid") { _, _ ->
                abrir(Intent(Intent.ACTION_VIEW, Uri.parse(Actualizaciones.URL_FDROID)))
            }
        } else {
            dialogo.setPositiveButton("Descargar e instalar") { _, _ ->
                Toast.makeText(this, "Descargando actualización…", Toast.LENGTH_SHORT).show()
                Actualizaciones.descargarEInstalar(this, info) { lanzado ->
                    if (!lanzado) Toast.makeText(
                        this, "No se pudo descargar la actualización", Toast.LENGTH_SHORT
                    ).show()
                }
            }
            if (info.urlRelease.isNotBlank()) {
                dialogo.setNeutralButton("Ver en GitHub") { _, _ ->
                    abrir(Intent(Intent.ACTION_VIEW, Uri.parse(info.urlRelease)))
                }
            }
        }
        dialogo.show()
    }

    /** Lanza la acción indicada y muestra un mensaje si el sistema no puede abrirla. Devuelve Unit. */
    private fun abrir(accion: Intent) {
        try {
            startActivity(accion)
        } catch (_: ActivityNotFoundException) {
            Toast.makeText(this, "No se pudo abrir este enlace", Toast.LENGTH_SHORT).show()
        }
    }

    /** Devuelve el recurso gráfico del identificador de distro, con el logo de la app como respaldo. */
    private fun icono(id: String): Int = when (id) {
        "tails" -> R.drawable.distro_tails
        "cachyos" -> R.drawable.distro_cachyos
        "kali" -> R.drawable.distro_kalilinux
        "linuxmint" -> R.drawable.distro_linuxmint
        "arch" -> R.drawable.distro_archlinux
        "fedora" -> R.drawable.distro_fedora
        "ubuntu" -> R.drawable.distro_ubuntu
        "almalinux" -> R.drawable.distro_almalinux
        "rocky" -> R.drawable.distro_rockylinux
        "nixos" -> R.drawable.distro_nixos
        "opensuse-leap" -> R.drawable.distro_opensuse
        else -> R.drawable.logo_reoxlab
    }

    /** Devuelve un contenedor vertical vacío con el contexto de la pantalla. */
    private fun columna() = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }

    /** Devuelve una etiqueta Montserrat con el valor, tamaño en sp, color y peso solicitados. */
    private fun texto(valor: String, tamano: Int, color: Int, negrita: Boolean = false) =
        TextView(this).apply {
            text = valor
            textSize = tamano.toFloat()
            setTextColor(color)
            typeface = if (negrita) fuenteNegrita else fuente
        }

    /** Convierte el valor en dp a píxeles enteros en la pantalla actual. */
    private fun dp(valor: Int): Int = (valor * resources.displayMetrics.density + 0.5f).toInt()
}
