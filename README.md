# Linuxtlan para Android

Compañera móvil del calendario de Linuxtlan. Se muestran primero los lanzamientos con fecha confirmada, seguidos por los marcados como «Mes estimado». Cada lanzamiento abre un detalle con enlaces a la fuente y a la ficha de la distro. Las preferencias se guardan en el dispositivo.

## Descarga

La versión 1.1.0 está publicada en GitHub: [reoxlab/linuxtlan-app](https://github.com/reoxlab/linuxtlan-app). El APK se descarga desde [la release v1.1.0](https://github.com/reoxlab/linuxtlan-app/releases/tag/v1.1.0) o desde [`releases/linuxtlan-app-v1.1.0-debug.apk`](releases/linuxtlan-app-v1.1.0-debug.apk) en este repo (3,0 MB). Se instala por sideload; la versión mínima es Android 8.0. La inclusión en F-Droid está solicitada (ver `docs/f-droid/`); mientras tanto, GitHub es la única descarga oficial.

## Actualizaciones

La app comprueba si hay una versión mayor al arrancar (como mucho una vez al día) y con el botón «Buscar actualizaciones» de la pantalla principal. Consulta `https://api.github.com/repos/reoxlab/linuxtlan-app/releases/latest` y muestra el changelog de la release en un diálogo.

Convención de las releases (la API de GitHub no devuelve el `versionCode`): cada cuerpo de release lleva una línea `versionCode: N` con el versionCode del APK que publica (la 1.1.0 lleva `versionCode: 2`). La app lee el versionCode de esa línea; si falta, compara por `versionName`/tag como respaldo. La línea es metadato para la app y no se muestra en el diálogo de actualización. Las releases futuras deben seguir esta convención.

El comportamiento depende del instalador: si la app se instaló desde F-Droid (`org.fdroid.fdroid`), solo avisa de la nueva versión y abre su página en F-Droid, sin descargar ningún APK. En cualquier otro caso (APK de GitHub) ofrece descargar el APK de la release y lanzar la instalación (permiso `REQUEST_INSTALL_PACKAGES` + `FileProvider`).

## Licencia

GPL-3.0 (ver `LICENSE`).

## Compilar e instalar

Se requiere JDK 17 y Android SDK con la plataforma Android 17 (API 37.0) y Build Tools 36.0.0. En Magi, el wrapper configura `JAVA_HOME` y `ANDROID_HOME` cuando encuentra las herramientas instaladas bajo `.toolchain/`. En otro equipo se pueden exportar ambas variables antes de compilar.

```sh
chmod +x gradlew   # solo si el sistema niega la ejecución
./gradlew assembleDebug
```

Se genera `app/build/outputs/apk/debug/app-debug.apk`. Con un emulador o un dispositivo conectado mediante depuración USB, se instala así:

```sh
export ANDROID_HOME="$PWD/.toolchain/android"  # Ruta del SDK instalado en Magi
"$ANDROID_HOME/platform-tools/adb" install -r app/build/outputs/apk/debug/app-debug.apk
```

También se puede transferir el APK al teléfono y abrirlo desde el gestor de archivos. Si Android lo solicita, se habilita la instalación desde esa aplicación. La versión mínima es Android 8.0.

## Probar el calendario y los avisos

1. Se abre la aplicación en modo avión. Deben aparecer los once registros del JSON integrado, con Arch Linux, Fedora Workstation y Ubuntu seguidos por defecto antes de sus fechas.
2. Se toca una fila para abrir su detalle. Se cambia el interruptor «Seguir», se cierra la app y se vuelve a abrir para comprobar que se conservó la selección.
3. Se activan las notificaciones y, si Android lo solicita, el permiso «Alarmas y recordatorios». Los avisos exactos se fijan a las 09:00 de la zona horaria del dispositivo, un día antes y el día del lanzamiento. Si se concede solo el permiso de notificaciones, Android puede entregar el aviso con retraso.
4. Para una prueba rápida en un emulador, se desactiva la hora automática y se fija el 31 de diciembre de 2026 a las 08:58. Se abre Linuxtlan y se comprueba el aviso de Arch Linux a las 09:00. Se repite para el 1 de enero de 2027. Si se desactiva «Seguir» antes de las 09:00, se cancelan los avisos pendientes de esa distro.

## Benchmark DistroRL

Debajo del calendario, la app muestra la tabla del benchmark DistroRL: las 82
distros de la campaña ordenadas por media geométrica descendente (mayor es
mejor), con su rango y n (número de pruebas con resultado, de 15). Los datos se
descargan cada 6 h de
`https://linuxtlan.reoxlab.com/assets/distrorl/valores-graficados.json` y se
guardan en local para uso sin conexión; si no hay copia descargada, se usa el
JSON integrado en la app. Cuando el JSON en vivo traiga distros extra (fuera de
las 82), aparecen en una sección aparte marcadas como «extra, fuera de las 82».

## Contrato del calendario

La raíz del JSON tiene un arreglo `lanzamientos`. Cada registro incluye `id` (slug estable de la distro), `distro`, `version`, `ventana` (texto que se muestra), `tipo` (`confirmada` o `aproximada`), `fecha` (ISO `AAAA-MM-DD` para las confirmadas), `inicio_ventana` (fecha ISO opcional), `dias_restantes` (entero o nulo), `fuente` (URL HTTPS) y `ficha` (URL HTTPS de Linuxtlan, opcional). Si se omite `ficha`, se usa `/distro/<id>.html`. Se calculan los días restantes con las fechas ISO y la fecha local al actualizar la lista, para evitar que la cifra quede congelada en la copia sin conexión.

WorkManager solicita `https://linuxtlan.reoxlab.com/proximos.json` cada seis horas con conexión disponible. Se guarda de forma atómica la última respuesta válida. Si no existe una copia válida, se usa `app/src/main/assets/proximos.json`. Una fecha aproximada puede mostrarse como mes o ventana y permite seguir la distro para recibir avisos cuando se confirme una fecha.
