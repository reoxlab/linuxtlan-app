# Linuxtlan 1.0.0

Se construyó la app nativa en Kotlin con el paquete `com.reoxlab.linuxtlan`, Android 8.0 como mínimo y Android 17 como objetivo. La lista y el detalle están en español, usan Montserrat y los colores de Reox Lab. El icono adaptable incorpora `logo-reoxlab-v2.png`. El JSON integrado contiene los once lanzamientos entregados, tres confirmados y ocho aproximados.

Se guardan localmente las distros seguidas. WorkManager solicita el JSON cada seis horas y conserva la última copia válida. AlarmManager programa dos avisos para cada lanzamiento confirmado de una distro seguida, a las 09:00 locales el día anterior y el día de salida. En Android 12 o posterior se solicita el permiso de alarmas exactas desde la app. Las fechas aproximadas se muestran como «Mes estimado».

## Compilación y prueba

Se instalaron JDK 17 y Android SDK dentro de `.toolchain/` en Magi. `./gradlew` configura `JAVA_HOME` y `ANDROID_HOME` para la compilación. Se ejecutaron `./gradlew assembleDebug lintDebug`, con cero errores de lint, y se verificaron la firma de depuración, el manifiesto y el JSON dentro del APK.

El APK se generó en `app/build/outputs/apk/debug/app-debug.apk` y se dejó una copia en `linuxtlan-app-v1.0.0-debug.apk`, dentro del repositorio. Las instrucciones de instalación, de prueba sin conexión y de prueba de avisos están en [README.md](README.md).

En un emulador Android 9 sin red se comprobó el arranque con el JSON integrado, el orden de las secciones, los seguimientos iniciales y los enlaces en el detalle. Se revisó la pantalla y se ajustó el peso de Montserrat. Con el reloj simulado se registraron los dos avisos de Arch Linux 2027.01.01 a las 09:00 locales, el 31 de diciembre de 2026 y el 1 de enero de 2027. Se cargó una copia de prueba desde el almacenamiento local sin red. Al dejar de seguir Fedora, se comprobó que la preferencia quedó guardada y que se cancelaron sus dos alarmas.

## Pendiente

- Validar la descarga con el servidor cuando publique `proximos.json` con la estructura documentada en el README.
- Generar y firmar el APK de distribución con la clave de release que indique Francisco. La publicación en Play Store queda para cuando se decida distribuir por ese canal.
