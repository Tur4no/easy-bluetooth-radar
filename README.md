# Easy Bluetooth Radar

App Android para encontrar aparatos Bluetooth perdidos: auriculares, parlantes, llaveros o relojes.

## Qué hace

- Busca aparatos cercanos, Bluetooth clásico y de bajo consumo (BLE), y muestra la intensidad de cada señal.
- Radar para acercarte a uno: indica la distancia aproximada y, al girar con el teléfono, la dirección probable.
- Marca en verde los aparatos conectados y muestra su batería, si el aparato la informa.
- Seis apariencias: Radar, Claro, Cálido, Terminal, Pop y Cristal.

## Capturas

### App

| Lista de aparatos | Ajustes | Ajustes con aviso |
|:---:|:---:|:---:|
| ![Lista de aparatos](capturas/app-buscar.png) | ![Ajustes](capturas/ajustes-app.png) | ![Ajustes con aviso activo](capturas/ajustes-aviso-activo.png) |

### Widgets

| Widget de reloj | Widget con campanitas |
|:---:|:---:|
| ![Widget de reloj](capturas/widget-reloj.png) | ![Widget con campanitas](capturas/widget-campanitas.png) |

### Apariencias — lista de aparatos

| Radar | Claro | Cálido |
|:---:|:---:|:---:|
| ![Radar](capturas/maquetas/skin-a-radar.png) | ![Claro](capturas/maquetas/skin-b-claro.png) | ![Cálido](capturas/maquetas/skin-c-calido.png) |

| Terminal | Pop | Cristal |
|:---:|:---:|:---:|
| ![Terminal](capturas/maquetas/skin-d-terminal.png) | ![Pop](capturas/maquetas/skin-e-pop.png) | ![Cristal](capturas/maquetas/skin-f-cristal.png) |

### Apariencias — medidor de señal

| Radar | Claro | Cálido |
|:---:|:---:|:---:|
| ![Radar](capturas/maquetas/meter-a-radar.png) | ![Claro](capturas/maquetas/meter-b-claro.png) | ![Cálido](capturas/maquetas/meter-c-calido.png) |

| Terminal | Pop | Cristal |
|:---:|:---:|:---:|
| ![Terminal](capturas/maquetas/meter-d-terminal.png) | ![Pop](capturas/maquetas/meter-e-pop.png) | ![Cristal](capturas/maquetas/meter-f-cristal.png) |

## Widgets

Cinco widgets de inicio con hora, fecha y clima, interruptor de Bluetooth y lista de aparatos emparejados.

- El clima se actualiza cada 30 minutos, más o menos: Android puede demorarlo para ahorrar batería.
- Con la ubicación en segundo plano, el widget sabe dónde estás aunque la app esté cerrada.
- Con **Aviso de desconexión** (en Ajustes), cada aparato de la lista tiene una campanita. Encendida, avisa cuando ese aparato se desconecta o sale de alcance.

## Instalación

Funciona en Android 9 o superior con Bluetooth LE. El APK está en [Releases](https://github.com/Tur4no/easy-bluetooth-radar/releases); como no viene de una tienda, Android pide una autorización la primera vez.

Al abrirla aparece la pantalla **Permisos**. Solo el primer acceso es obligatorio, y la pantalla queda disponible en Ajustes.

## Límites

- La señal sirve de orientación: paredes, cuerpos y muebles la alteran.
- Android no informa la señal de un aparato clásico que ya está conectado, así que no se puede rastrear en ese estado.
- No todos los aparatos informan su batería. Muchos relojes y pulseras solo se la pasan a su propia app.
- El aviso de desconexión llega cuando se corta la conexión, es decir, cuando ya te alejaste varios metros.

## Para desarrolladores

El proyecto está en la carpeta `Frontend`, escrito en Kotlin con Jetpack Compose. Se abre y se compila con Android Studio (JDK 17 y SDK de Android 35).

La app apunta a Android 12L (`targetSdk 32`) a propósito: a partir de Android 13 una app ya no puede encender ni apagar el Bluetooth, y el widget lo necesita.

## Permisos

| Permiso | Para qué |
|---|---|
| Bluetooth (buscar y conectar) | Encontrar aparatos y leer su señal y batería |
| Ubicación precisa | Android la exige para buscar por Bluetooth; también sirve para el clima |
| Ubicación en segundo plano (opcional) | Que el widget actualice tu ubicación y maneje el Bluetooth |
| Datos en segundo plano (opcional) | Que el ahorro de batería no le corte internet al widget |
| Notificaciones (opcional) | Avisarte cuando un aparato con la campanita se desconecta |
| Internet | Clima y nombre de la localidad |
| Vibración | Aviso al acercarte |
| Alarmas | Abrir la lista de alarmas desde el widget |

## Qué datos salen del teléfono

La app no tiene cuentas, publicidad ni estadísticas. Para el clima del widget se conecta con servicios externos:

- [Open-Meteo](https://open-meteo.com/): recibe tus coordenadas para el pronóstico, o el nombre de la ciudad si la escribes a mano. Sus datos se publican con licencia [CC BY 4.0](https://creativecommons.org/licenses/by/4.0/).
- El buscador de direcciones de Android (en la mayoría de los teléfonos, el de Google): recibe tus coordenadas para devolver el nombre de la localidad. Si no lo da, la app te pide escribirlo y ese texto queda en el teléfono.
- AccuWeather: solo si tocas el clima y el teléfono no tiene una app de clima compatible; se abre en el navegador con tus coordenadas o la ciudad.

La lista de aparatos Bluetooth no se envía a ningún sitio.

## Licencia

MIT. Ver [LICENSE](LICENSE).

Las fuentes incluidas tienen sus propias licencias (SIL OFL 1.1 y, en Special Elite, Apache 2.0). Están en `Frontend/app/src/main/assets/licenses/` y en la app, en la pantalla Permisos, dentro de Licencias.
