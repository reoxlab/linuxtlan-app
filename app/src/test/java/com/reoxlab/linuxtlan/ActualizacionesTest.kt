package com.reoxlab.linuxtlan

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Pruebas del parseador de releases y de la comparación de versiones de
 * Actualizaciones. No tocan red: usan cuerpos de release de ejemplo.
 */
class ActualizacionesTest {

    /** Cuerpo de ejemplo de una release con la línea `versionCode: 3`. */
    private val cuerpoConCodigo = """
        {
          "tag_name": "v1.2.0",
          "name": "Linuxtlan 1.2.0",
          "body": "Cambios de la 1.2.0\n\nversionCode: 3\n",
          "html_url": "https://github.com/reoxlab/linuxtlan-app/releases/tag/v1.2.0",
          "assets": [
            {"name": "linuxtlan-app-v1.2.0-debug.apk",
             "browser_download_url": "https://github.com/reoxlab/linuxtlan-app/releases/download/v1.2.0/linuxtlan-app-v1.2.0-debug.apk"}
          ]
        }
    """.trimIndent()

    /** Cuerpo de ejemplo de una release sin la línea versionCode (caso 1.0.0). */
    private val cuerpoSinCodigo = """
        {
          "tag_name": "v1.0.0",
          "name": "Linuxtlan 1.0.0",
          "body": "Primera versión pública.",
          "html_url": "https://github.com/reoxlab/linuxtlan-app/releases/tag/v1.0.0",
          "assets": []
        }
    """.trimIndent()

    /** El parseador lee tag, versionName, versionCode y APK de la release. */
    @Test
    fun parsearConVersionCode() {
        val info = Actualizaciones.parsear(cuerpoConCodigo)
        assertEquals("v1.2.0", info.etiqueta)
        assertEquals("1.2.0", info.nombreVersion)
        assertEquals(3, info.codigoVersion)
        assertTrue(info.notas.contains("versionCode: 3"))
        assertEquals(
            "https://github.com/reoxlab/linuxtlan-app/releases/download/v1.2.0/linuxtlan-app-v1.2.0-debug.apk",
            info.urlApk
        )
    }

    /** Sin la línea versionCode, el código queda null y no hay APK. */
    @Test
    fun parsearSinVersionCode() {
        val info = Actualizaciones.parsear(cuerpoSinCodigo)
        assertEquals("v1.0.0", info.etiqueta)
        assertEquals("1.0.0", info.nombreVersion)
        assertNull(info.codigoVersion)
        assertNull(info.urlApk)
    }

    /** Con versionCode manda el código: 3 es mayor que el instalado 2. */
    @Test
    fun hayNuevaVersionPorCodigo() {
        val info = Actualizaciones.parsear(cuerpoConCodigo)
        assertTrue(Actualizaciones.hayNuevaVersion(info, 2, "1.1.0"))
        assertFalse(Actualizaciones.hayNuevaVersion(info, 3, "1.2.0"))
        assertFalse(Actualizaciones.hayNuevaVersion(info, 4, "1.2.0"))
    }

    /** Sin versionCode manda el nombre: la 1.0.0 no es mayor que la 1.1.0. */
    @Test
    fun hayNuevaVersionPorNombreComoRespaldo() {
        val info = Actualizaciones.parsear(cuerpoSinCodigo)
        assertFalse(Actualizaciones.hayNuevaVersion(info, 2, "1.1.0"))
        assertTrue(Actualizaciones.hayNuevaVersion(info, 1, "0.9.0"))
    }

    /** La comparación por nombre es numérica: 1.10.0 es mayor que 1.2.0. */
    @Test
    fun compararNombresNumerica() {
        assertTrue(Actualizaciones.compararNombres("1.10.0", "1.2.0") > 0)
        assertEquals(0, Actualizaciones.compararNombres("1.1.0", "1.1.0"))
        assertTrue(Actualizaciones.compararNombres("1.0.0", "1.1.0") < 0)
    }

    /** Solo el instalador de F-Droid cuenta como instalación de F-Droid. */
    @Test
    fun esFDroidSoloSuInstalador() {
        assertTrue(Actualizaciones.esFDroid("org.fdroid.fdroid"))
        assertFalse(Actualizaciones.esFDroid(null))
        assertFalse(Actualizaciones.esFDroid("com.android.vending"))
    }
}
