# Physio_A Bluetooth pair sketches

The Arduino sketches of the `Physio_A` sensor pair, kept as supplied. Both run on an
ESP32-C3 with a BNO080 (SDA GPIO 6, SCL GPIO 7, address `0x4B`).

| Sketch | Sensor |
| --- | --- |
| [master/master.ino](master/master.ino) | The master on the upper arm. It advertises `Physio_A` over Bluetooth LE and sends eight quaternion values as CSV: the upper arm, then the forearm. |
| [slave/slave.ino](slave/slave.ino) | The forearm sensor. It sends its orientation to the master over ESP-NOW. It lacks its BNO080 library header; [../physio-slave](../physio-slave/README.md) is a buildable PlatformIO port with the same protocol. |

Kinetism for Android and Kinetism Desktop read the pair through the master. Flashing
replaces a board's firmware: back the board up first, as shown in
[../physio-slave](../physio-slave/README.md).
