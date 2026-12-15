# Easy Bluetooth Radar

App Android para encontrar aparatos Bluetooth perdidos: auriculares, parlantes, llaveros o relojes.

## Qué hace

- Busca aparatos cercanos, Bluetooth clásico y de bajo consumo (BLE), y muestra la intensidad de cada señal.
- Radar para acercarte a uno: indica la distancia aproximada y, al girar con el teléfono, la dirección probable.
- Muestra en verde los aparatos ya conectados.
- Seis apariencias: Radar, Claro, Cálido, Terminal, Pop y Cristal.
- Cinco widgets de inicio con hora, clima, interruptor de Bluetooth y lista de emparejados.

## Límites

- La señal sirve de orientación: paredes, cuerpos y muebles la alteran.
- Android no informa la señal de un aparato clásico que ya está conectado, así que no se puede rastrear en ese estado.

## Instalar y compilar

Requiere Android 9 o superior y Bluetooth LE.

Para compilar hacen falta JDK 17 y el SDK de Android 35. Define la variable `ANDROID_HOME` con la carpeta del SDK y ejecuta:

```bash
cd Frontend
./gradlew assembleRelease
```

En Windows, `.\gradlew.bat assembleRelease`. El APK queda en `Frontend/app/build/outputs/apk/release/`. Se firma con la clave de depuración, que sirve para instalarlo a mano pero no para publicarlo en una tienda.

La app apunta a Android 12L (`targetSdk 32`) a propósito: a partir de Android 13, una app ya no puede encender ni apagar el Bluetooth, y el widget lo necesita.

## Permisos

| Permiso | Para qué |
|---|---|
| Bluetooth (buscar y conectar) | Encontrar aparatos y leer su señal |
| Ubicación precisa | Android la exige para buscar por Bluetooth; también sirve para el clima del widget |
| Ubicación en segundo plano | Que el widget busque y actualice el clima con la app cerrada |
| Internet | Clima y nombre de la localidad |
| Sin restricciones de batería (opcional) | Que el ahorro de batería no le corte internet al widget |
| Notificaciones (opcional) | Avisar si un equipo con la campanita se desconecta |
| Vibración | Aviso al acercarte |
| Alarmas | Abrir la lista de alarmas desde el widget |

## Qué datos salen del teléfono

La app no tiene cuentas, publicidad ni estadísticas. Para el clima del widget se conecta con servicios externos:

- [Open-Meteo](https://open-meteo.com/): recibe tus coordenadas para el pronóstico, o el nombre de la ciudad si la escribes a mano.
- El buscador de direcciones de Android (en la mayoría de los teléfonos, el de Google): recibe tus coordenadas para devolver el nombre de la localidad. Si no lo da, la app te pide escribirlo y ese texto queda en el teléfono.
- Datos del clima: [Open-Meteo](https://open-meteo.com/), con licencia [CC BY 4.0](https://creativecommons.org/licenses/by/4.0/).
- AccuWeather: solo si tocas el clima y el teléfono no tiene una app de clima compatible; se abre en el navegador con tus coordenadas o la ciudad.

La lista de aparatos Bluetooth no se envía a ningún sitio.

## Licencia  MIT. Ver [LICENSE](LICENSE).  Las fuentes incluidas tienen sus propias licencias (SIL OFL 1.1 y, en Special Elite, Apache 2.0), en `Frontend/app/src/main/assets/licenses/`; también van dentro del APK.
