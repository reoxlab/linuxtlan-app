package com.reoxlab.linuxtlan

import android.Manifest
import android.app.AlarmManager
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import java.time.LocalDate
import java.time.ZoneId

internal object Avisos {
    const val CANAL = "lanzamientos"

    /** Crea el canal de lanzamientos en el contexto. Devuelve Unit y conserva los ajustes del usuario. */
    fun crearCanal(contexto: Context) {
        val canal = NotificationChannel(CANAL, "Lanzamientos de distros", NotificationManager.IMPORTANCE_LOW)
        contexto.getSystemService(NotificationManager::class.java).createNotificationChannel(canal)
    }

    /** Indica si el contexto tiene permiso para programar alarmas exactas. */
    fun permiteExactas(contexto: Context): Boolean =
        Build.VERSION.SDK_INT < 31 || contexto.getSystemService(AlarmManager::class.java).canScheduleExactAlarms()

    /** Reconcilia las alarmas del contexto con el calendario y las preferencias. Devuelve Unit.
     * Los dos avisos se fijan a las 09:00 locales y se omiten las horas ya transcurridas.
     */
    @Synchronized
    fun programar(contexto: Context) {
        val alarmas = contexto.getSystemService(AlarmManager::class.java)
        val registro = contexto.getSharedPreferences("alarmas", Context.MODE_PRIVATE)
        val anteriores = registro.getStringSet("programadas", emptySet()).orEmpty()
        val vigentes = mutableSetOf<String>()
        val exactas = permiteExactas(contexto)
        val ahora = System.currentTimeMillis()
        val zona = ZoneId.systemDefault()
        for (lanzamiento in Calendario.leer(contexto)) {
            val fecha = lanzamiento.fecha ?: continue
            if (!Calendario.seguida(contexto, lanzamiento)) continue
            for (dias in 0L..1L) {
                val dia = fecha.minusDays(dias)
                val hora = dia.atTime(9, 0).atZone(zona).toInstant().toEpochMilli()
                if (hora <= ahora) continue
                val clave = "linuxtlan://aviso/${lanzamiento.clave()}/$dia/$dias"
                val operacion = operacion(contexto, clave, PendingIntent.FLAG_UPDATE_CURRENT) ?: continue
                if (exactas) {
                    try {
                        alarmas.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, hora, operacion)
                    } catch (_: SecurityException) {
                        alarmas.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, hora, operacion)
                    }
                } else {
                    alarmas.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, hora, operacion)
                }
                vigentes.add(clave)
            }
        }
        for (clave in anteriores - vigentes) {
            operacion(contexto, clave, PendingIntent.FLAG_NO_CREATE)?.let {
                alarmas.cancel(it)
                it.cancel()
            }
        }
        registro.edit().putStringSet("programadas", vigentes).apply()
    }

    /** Crea o recupera el PendingIntent de la clave con las banderas indicadas y el contexto dado. */
    private fun operacion(contexto: Context, clave: String, bandera: Int): PendingIntent? =
        PendingIntent.getBroadcast(
            contexto, 0, Intent(contexto, AvisoReceiver::class.java).setData(Uri.parse(clave)),
            PendingIntent.FLAG_IMMUTABLE or bandera
        )
}

class ReprogramarReceiver : BroadcastReceiver() {
    /** Atiende el evento del sistema con el contexto recibido. Devuelve Unit tras reconstruir las alarmas. */
    override fun onReceive(context: Context, intent: Intent) {
        when (intent.action) {
            Intent.ACTION_BOOT_COMPLETED,
            Intent.ACTION_MY_PACKAGE_REPLACED,
            Intent.ACTION_TIME_CHANGED,
            Intent.ACTION_TIMEZONE_CHANGED,
            AlarmManager.ACTION_SCHEDULE_EXACT_ALARM_PERMISSION_STATE_CHANGED -> Avisos.programar(context)
        }
    }
}

class AvisoReceiver : BroadcastReceiver() {
    /** Valida la alarma del intent contra el calendario del contexto y publica el aviso. Devuelve Unit. */
    override fun onReceive(context: Context, intent: Intent) {
        if (Build.VERSION.SDK_INT >= 33 &&
            context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) return
        val partes = intent.data?.pathSegments ?: return
        if (partes.size != 4) return
        val dias = partes[3].toLongOrNull() ?: return
        if (dias !in 0L..1L || partes[2] != LocalDate.now().toString()) return
        val lanzamiento = Calendario.leer(context).firstOrNull {
            it.id == partes[0] && it.version == partes[1] &&
                it.fecha?.minusDays(dias)?.toString() == partes[2] && Calendario.seguida(context, it)
        } ?: return
        Avisos.crearCanal(context)
        val abrir = PendingIntent.getActivity(
            context, 0, Intent(context, MainActivity::class.java)
                .setData(Uri.parse("linuxtlan://detalle/${lanzamiento.clave()}")),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        val aviso = Notification.Builder(context, Avisos.CANAL)
            .setSmallIcon(R.drawable.ic_aviso)
            .setContentTitle("${lanzamiento.distro} · ${lanzamiento.version}")
            .setContentText(if (dias == 0L) "Lanzamiento previsto para hoy" else "Lanzamiento previsto para mañana")
            .setContentIntent(abrir)
            .setAutoCancel(true)
            .build()
        context.getSystemService(NotificationManager::class.java).notify(intent.dataString, 1, aviso)
    }
}
