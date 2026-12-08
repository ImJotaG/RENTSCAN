# RentScan

App Android para tablet que usa un ELM327 por Bluetooth para leer y borrar fallas de autos, con un panel PHP en la PC.

## Plan por partes

Cada parte se prueba antes de pasar a la siguiente.

1. **Conectar y leer motor.** La app se conecta al ELM327, lee las fallas de motor y las borra.
2. **Datos del auto.** Lee el VIN y datos en vivo (RPM, temperatura, batería).
3. **Módulos.** Busca airbag, ABS y otros módulos del auto, y lee o borra sus fallas.
4. **Panel PHP.** La app manda cada escaneo al panel y desde la PC se ven las fallas de cada auto.
5. **Aprender por modelo.** El panel guarda los módulos de cada modelo para que el próximo auto igual conecte directo.
6. **Actualizaciones.** Desde el panel se sube una versión nueva y la tablet se actualiza.

## Estado

- [x] Parte 1
- [x] Parte 2
- [ ] Parte 3
- [ ] Parte 4
- [ ] Parte 5
- [ ] Parte 6## Cómo instalar en la tablet

1. En la tablet, entrar a GitHub (navegador o app), repo **RENTSCAN** → **Releases**.
2. Bajar `RentScan.apk` de la versión más nueva y abrirlo. La primera vez Android pide permitir instalar desde el navegador.
3. Cada vez que se sube código, GitHub compila solo y aparece una versión nueva en Releases (tarda unos 5 minutos).

Por ahora cada versión se firma con una clave distinta: para instalar una nueva hay que desinstalar la anterior. En la parte 6 se fija una clave para que se actualice encima.
