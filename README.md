# AeroPulse - ESP32 IoT Air Pollution Monitoring & Alert System

Real-time air pollution, environmental telemetry, and early warning alert system built with **ESP32**, **BMP180**, **DHT11**, and **MQ-2**.

---

## 📌 Hardware Pin Connections

| Sensor | Sensor Pin | ESP32 GPIO Pin | Description |
| :--- | :--- | :--- | :--- |
| **BMP180** | VCC | **3.3V** | Power |
| | GND | **GND** | Ground |
| | SDA | **GPIO 21** | I2C Data |
| | SCL | **GPIO 22** | I2C Clock |
| **DHT11** | VCC | **3.3V or 5V** | Power |
| | GND | **GND** | Ground |
| | DATA | **GPIO 4** | Digital Data |
| **MQ-2** | VCC | **5V (VIN)** | Heater & Sensor Power |
| | GND | **GND** | Ground |
| | A0 (Analog) | **GPIO 34** | ADC1 Channel 6 |

---

## 🚀 How to Run the ESP32 Code

1. Open Arduino IDE.
2. Open [`esp32_air_monitor/esp32_air_monitor.ino`](file:///d:/iot/esp32_air_monitor/esp32_air_monitor.ino).
3. Change your WiFi credentials:
   ```cpp
   const char* ssid     = "YOUR_WIFI_SSID";
   const char* password = "YOUR_WIFI_PASSWORD";
   ```
4. Install the required Arduino libraries if not already installed:
   - `Adafruit BMP085 Library`
   - `DHT sensor library` by Adafruit
   - `Adafruit Unified Sensor`
5. Select Board: **ESP32 Dev Module** (or your ESP32 model) and the correct COM Port.
6. Click **Upload**.
7. Open Serial Monitor at **115200 baud**. Once connected to WiFi, the ESP32 will print its IP address:
   ```text
   [SUCCESS] Connected to WiFi!
   ESP32 IP Address : http://192.168.1.105
   REST API URL     : http://192.168.1.105/api/data
   ```

---

## 🌐 How to Access the Website

You have **two seamless ways** to use the website:

### Option 1: Direct Web Page Hosted on ESP32 (Zero Extra Setup)
- Once the ESP32 is powered and connected to WiFi, open any web browser on your phone, laptop, or tablet on the same WiFi network.
- Enter the ESP32 IP: `http://<ESP32-IP>/` (e.g., `http://192.168.1.105/`).
- The complete live dashboard will load directly from the ESP32!

### Option 2: Standalone Dashboard (index.html)
- Open [`index.html`](file:///d:/iot/index.html) in any web browser.
- In the top right corner, type your ESP32 IP address and click **Connect**.
- Includes live dynamic charting, adjustable warning sliders, and an audio siren alert synthesizer.
