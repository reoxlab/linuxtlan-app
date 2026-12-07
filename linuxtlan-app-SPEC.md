# SPEC — App Android Linuxtlan (avisos de lanzamientos)

## Idea
App Android nativa (Kotlin) que avisa los días de salida de las
distros principales. Es la compañera móvil de Linuxtlan: la web ya
tiene las fechas, la app solo avisa.

## Nombre
**Linuxtlan** (paquete `com.reoxlab.linuxtlan`). Icono: logo v2
(circuito dorado) sobre carbón.

## Datos (ya existen, no se inventa nada)
- Fuente: `proximos.json`, un archivo nuevo que emite `generador.py`
  de Linuxtlan junto a `proximos.html` (cambio pequeño en el repo
  `fpena/linuxtlan`): por cada próximo lanzamiento, nombre de distro,
  versión, fecha o ventana (p. ej. «8–10 dic 2026»), tipo
  (confirmada / aproximada), días restantes y enlace a la fuente.
- La app lo descarga cada 6 h (WorkManager) y guarda la última copia
  en local para uso sin conexión. Sin cuentas, sin registro, sin
  servidor de push en v1.

## Qué hace (v1)
1. **Lista de próximos lanzamientos** — las distros principales con
   fecha en Linuxtlan (las de fecha confirmada primero, luego las de
   fecha aproximada marcadas como «mes estimado»). Cada fila: logo,
   nombre, versión, fecha/ventana y «en N días».
2. **Seguir distros** — interruptor por distro; por defecto seguidas
   las de fecha confirmada. Solo avisa de las seguidas.
3. **Avisos locales** — notificación el día de salida y un día
   antes, por cada distro seguida (canal propio, sin sonido
   agresivo). Sin FCM ni servidor en v1.
4. **Detalle** — al tocar un lanzamiento: versión, fecha/ventana,
   fuente oficial (enlace) y enlace a su ficha en linuxtlan.reoxlab.com.
5. **Todo en español.** Marca Reox Lab (vino #80001E, dorado
   #CCA757, carbón #131315, Montserrat). Sin anuncios ni rastreo.

## Fuera de v1
- Cuenta atrás en vivo dentro de la app (la web ya la tiene).
- Comparador, feed de noticias, PWA.
- Publicación en Play Store (requiere cuenta de desarrollador de
  Google, 25 USD, y decisión de Francisco): v1 se distribuye como
  APK directo desde reoxlab.com y releases de GitHub.

## Técnica
- Kotlin, Gradle, minSdk 26 (Android 8.0), targetSdk vigente.
- WorkManager (descarga periódica) + AlarmManager exacto para el
  aviso del día. Notificaciones con canal propio.
- Sin dependencias de red salvo la descarga del JSON; Retrofit u
  OkHttp + kotlinx.serialization (o HttpURLConnection si se quiere
  cero dependencias externas — decidir en la construcción).
- Repo: `fpena/linuxtlan-app` (Gitea, privado, rama dev). Trabajo en
  Magi. Build con Gradle en Magi; APK de depuración primero, release
  firmado después (la firma la hace Francisco o se acuerda el
  keystore).

## Verificación (antes de entregar)
- App instalada en un emulador o dispositivo: lista carga desde
  `proximos.json` real; aviso de prueba dispara en hora programada;
  sin conexión muestra la última copia; textos en español, sin
  solapamientos; icono y colores de marca.
- APK en `~/workspace/reoxlab/linuxtlan-app-v1.0.0.apk` (o la versión
  que corresponda) + README con cómo instalarlo.

## Decisiones que toma Francisco
- Nombre «Linuxtlan» para la app (o propone otro).
- Distribución v1 por APK directo (Play Store después, si lo decide).
- Lanzamientos aproximados: se muestran como «mes estimado» sin
  aviso exacto, solo aviso cuando se confirme fecha (o se avisa
  igual el primer día del mes — decidir en la aprobación).
