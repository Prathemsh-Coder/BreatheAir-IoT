/*
  ==================================================================================
   AeroPulse - ESP32 IoT Air Pollution & Environmental Monitoring System
   Sensors:
    - BMP180 (I2C: SDA=21, SCL=22) -> Pressure (hPa) & Precision Temp (°C)
    - DHT11  (Data=GPIO 4)         -> Ambient Temp (°C) & Humidity (%)
    - MQ-2   (Analog=GPIO 34)      -> Smoke & Combustible Gas (ADC 0-4095)
   
   Features:
    - Connects to your local WiFi network
    - Built-in HTTP Web Server serving:
       * Embedded Real-time Dashboard at: http://<ESP32-IP>/
       * REST JSON Telemetry API at:      http://<ESP32-IP>/api/data
    - CORS enabled so local web dashboard (index.html) can also connect seamlessly
    - Non-blocking millis() sensor acquisition & noise filtering
  ==================================================================================
*/

#include <WiFi.h>
#include <WebServer.h>
#include <Wire.h>
#include <Adafruit_BMP085.h>
#include <DHT.h>

// ---------------- 1. WIFI CREDENTIALS ----------------
// CHANGE THESE TO YOUR WIFI NETWORK NAME & PASSWORD:
const char* ssid     = "YOUR_WIFI_SSID";
const char* password = "YOUR_WIFI_PASSWORD";

// ---------------- 2. PIN CONFIGURATION ----------------
#define DHT_PIN   4
#define DHT_TYPE  DHT11

#define MQ2_PIN   34      // ADC1_CH6 (Input-only, ideal for analog sensors)
#define SDA_PIN   21
#define SCL_PIN   22
#define STATUS_LED 2      // Built-in ESP32 LED for connection indicator

// ---------------- 3. SENSOR & SERVER OBJECTS ----------------
Adafruit_BMP085 bmp;
DHT dht(DHT_PIN, DHT_TYPE);
WebServer server(80);

// ---------------- 4. GLOBAL SENSOR DATA ----------------
bool bmpAvailable   = false;
float bmpTemp       = 0.0;
float pressure      = 0.0;
float dhtTemp       = 0.0;
float humidity      = 0.0;
int   gasRaw        = 0;
float gasVoltage    = 0.0;
String gasStatus    = "LOW";

unsigned long lastSensorReadTime = 0;
const unsigned long SENSOR_INTERVAL = 2000; // Sample every 2 seconds

// ---------------- 5. EMBEDDED DASHBOARD (HTML/CSS/JS) ----------------
const char INDEX_HTML[] PROGMEM = R"rawliteral(
<!DOCTYPE html>
<html lang="en">
<head>
  <meta charset="UTF-8">
  <meta name="viewport" content="width=device-width, initial-scale=1.0">
  <title>AeroPulse | ESP32 Real-Time Air Quality</title>
  <link rel="preconnect" href="https://fonts.googleapis.com">
  <link rel="preconnect" href="https://fonts.gstatic.com" crossorigin>
  <link href="https://fonts.googleapis.com/css2?family=Plus+Jakarta+Sans:wght@400;600;700;800&family=JetBrains+Mono:wght@500;700&display=swap" rel="stylesheet">
  <style>
    :root {
      --bg: #090d16;
      --card-bg: rgba(17, 24, 39, 0.75);
      --border: rgba(255, 255, 255, 0.08);
      --cyan: #00f2fe;
      --emerald: #10b981;
      --amber: #f59e0b;
      --rose: #f43f5e;
      --text: #f8fafc;
      --text-muted: #94a3b8;
    }
    * { box-sizing: border-box; margin: 0; padding: 0; font-family: 'Plus Jakarta Sans', sans-serif; }
    body {
      background-color: var(--bg);
      color: var(--text);
      min-height: 100vh;
      padding: 24px 16px;
      display: flex;
      flex-direction: column;
      align-items: center;
    }
    .wrapper { width: 100%; max-width: 1080px; display: flex; flex-direction: column; gap: 20px; }
    
    header {
      display: flex;
      justify-content: space-between;
      align-items: center;
      padding-bottom: 16px;
      border-bottom: 1px solid var(--border);
      flex-wrap: wrap;
      gap: 12px;
    }
    .brand h1 { font-size: 1.6rem; font-weight: 800; }
    .brand span { color: var(--cyan); }
    .brand p { font-size: 0.85rem; color: var(--text-muted); }
    
    .status-badge {
      display: flex;
      align-items: center;
      gap: 8px;
      background: rgba(16, 185, 129, 0.15);
      border: 1px solid rgba(16, 185, 129, 0.3);
      color: var(--emerald);
      padding: 6px 14px;
      border-radius: 999px;
      font-size: 0.8rem;
      font-weight: 700;
    }
    .dot { width: 8px; height: 8px; border-radius: 50%; background: var(--emerald); box-shadow: 0 0 10px var(--emerald); }

    /* Alert Banner */
    .danger-alert {
      display: none;
      background: linear-gradient(90deg, #dc2626, #991b1b);
      color: #fff;
      padding: 14px 20px;
      border-radius: 12px;
      font-weight: 700;
      box-shadow: 0 0 25px rgba(220, 38, 38, 0.4);
      animation: alertPulse 1s infinite alternate;
    }

    /* Hero Banner */
    .hero-banner {
      background: var(--card-bg);
      border: 1px solid var(--border);
      border-radius: 20px;
      padding: 24px;
      display: grid;
      grid-template-columns: auto 1fr;
      gap: 24px;
      align-items: center;
    }
    .aqi-circle {
      width: 110px;
      height: 110px;
      border-radius: 50%;
      border: 4px solid var(--emerald);
      display: flex;
      flex-direction: column;
      align-items: center;
      justify-content: center;
      box-shadow: 0 0 20px rgba(16, 185, 129, 0.25);
      transition: all 0.3s;
    }
    .aqi-num { font-size: 2.2rem; font-weight: 800; font-family: 'JetBrains Mono', monospace; line-height: 1; }
    .aqi-lbl { font-size: 0.65rem; color: var(--text-muted); font-weight: 700; letter-spacing: 1px; }

    .hero-text h2 { font-size: 1.35rem; font-weight: 700; margin-bottom: 4px; }
    .hero-text p { color: var(--text-muted); font-size: 0.9rem; }
    .meta-line { font-size: 0.8rem; color: var(--text-muted); margin-top: 8px; font-family: 'JetBrains Mono', monospace; }

    /* Grid */
    .grid {
      display: grid;
      grid-template-columns: repeat(auto-fit, minmax(310px, 1fr));
      gap: 20px;
    }
    .card {
      background: var(--card-bg);
      border: 1px solid var(--border);
      border-radius: 18px;
      padding: 22px;
      display: flex;
      flex-direction: column;
      gap: 14px;
      transition: transform 0.2s;
    }
    .card:hover { transform: translateY(-2px); }
    .card-top { display: flex; justify-content: space-between; align-items: center; }
    .card-title { font-size: 1.05rem; font-weight: 700; }
    .card-pin { font-size: 0.72rem; color: var(--text-muted); font-family: 'JetBrains Mono', monospace; }
    
    .pill {
      font-size: 0.7rem;
      font-weight: 700;
      padding: 3px 9px;
      border-radius: 999px;
    }
    .pill-green { background: rgba(16, 185, 129, 0.15); color: var(--emerald); }
    .pill-orange { background: rgba(245, 158, 11, 0.2); color: var(--amber); }
    .pill-red { background: rgba(244, 63, 94, 0.2); color: var(--rose); }

    .main-val { font-size: 2.6rem; font-weight: 800; font-family: 'JetBrains Mono', monospace; }
    .unit { font-size: 0.85rem; color: var(--text-muted); }

    .sub-grid {
      display: grid;
      grid-template-columns: 1fr 1fr;
      gap: 10px;
      padding-top: 10px;
      border-top: 1px solid var(--border);
      font-size: 0.82rem;
    }
    .sub-item span { display: block; color: var(--text-muted); font-size: 0.72rem; }
    .sub-item strong { font-family: 'JetBrains Mono', monospace; font-size: 0.95rem; }

    /* Progress bar */
    .progress-track { width: 100%; height: 8px; background: rgba(255,255,255,0.08); border-radius: 999px; overflow: hidden; margin-top: 6px; }
    .progress-fill { height: 100%; background: linear-gradient(90deg, var(--emerald), var(--amber), var(--rose)); border-radius: 999px; width: 10%; transition: width 0.4s; }

    footer { text-align: center; font-size: 0.78rem; color: var(--text-muted); margin-top: 20px; }

    @keyframes alertPulse { from { opacity: 0.85; } to { opacity: 1; transform: scale(1.01); } }
    @media (max-width: 600px) {
      .hero-banner { grid-template-columns: 1fr; text-align: center; }
      .aqi-circle { margin: 0 auto; }
    }
  </style>
</head>
<body>
  <div class="wrapper">
    <header>
      <div class="brand">
        <h1>AeroPulse <span>ESP32</span></h1>
        <p>Live IoT Pollution & Atmosphere Telemetry</p>
      </div>
      <div class="status-badge">
        <div class="dot"></div>
        <span id="uptime">Connected</span>
      </div>
    </header>

    <div class="danger-alert" id="dangerAlert">
      ⚠️ CRITICAL HAZARD: High Gas or Smoke detected! Immediate ventilation advised.
    </div>

    <section class="hero-banner" id="heroBanner">
      <div class="aqi-circle" id="aqiCircle">
        <span class="aqi-num" id="aqiNum">--</span>
        <span class="aqi-lbl">AQI INDEX</span>
      </div>
      <div class="hero-text">
        <h2 id="statusTitle">Air Quality Safe</h2>
        <p id="statusDesc">Gas sensors indicate clean ambient conditions.</p>
        <div class="meta-line" id="metaInfo">Syncing with ESP32...</div>
      </div>
    </section>

    <div class="grid">
      <!-- MQ-2 Gas Sensor -->
      <div class="card" id="mq2Card">
        <div class="card-top">
          <div>
            <div class="card-title">MQ-2 Smoke & Gas</div>
            <div class="card-pin">GPIO 34 (Analog)</div>
          </div>
          <span class="pill pill-green" id="mq2Pill">NORMAL</span>
        </div>
        <div>
          <div class="main-val" id="mq2Val">--</div>
          <div class="unit">ADC Raw (0 - 4095)</div>
          <div class="progress-track"><div class="progress-fill" id="mq2Fill"></div></div>
        </div>
        <div class="sub-grid">
          <div class="sub-item"><span>Voltage:</span><strong id="mq2Volt">-- V</strong></div>
          <div class="sub-item"><span>Relative State:</span><strong id="mq2Rel">LOW</strong></div>
        </div>
      </div>

      <!-- DHT11 Ambient Sensor -->
      <div class="card">
        <div class="card-top">
          <div>
            <div class="card-title">DHT11 Climate</div>
            <div class="card-pin">GPIO 4 (Digital)</div>
          </div>
          <span class="pill pill-green" id="dhtPill">ACTIVE</span>
        </div>
        <div>
          <div class="main-val" id="dhtTempVal">-- <span style="font-size:1.4rem;">°C</span></div>
          <div class="unit">Ambient Room Temperature</div>
        </div>
        <div class="sub-grid">
          <div class="sub-item"><span>Humidity:</span><strong id="dhtHumVal">-- %</strong></div>
          <div class="sub-item"><span>Comfort:</span><strong id="dhtStatus">Normal</strong></div>
        </div>
      </div>

      <!-- BMP180 Barometer Sensor -->
      <div class="card">
        <div class="card-top">
          <div>
            <div class="card-title">BMP180 Barometer</div>
            <div class="card-pin">I2C (SDA 21, SCL 22)</div>
          </div>
          <span class="pill pill-green" id="bmpPill">CONNECTED</span>
        </div>
        <div>
          <div class="main-val" id="bmpPresVal">-- <span style="font-size:1.2rem;">hPa</span></div>
          <div class="unit">Atmospheric Pressure</div>
        </div>
        <div class="sub-grid">
          <div class="sub-item"><span>Precision Temp:</span><strong id="bmpTempVal">-- °C</strong></div>
          <div class="sub-item"><span>Est. Altitude:</span><strong id="bmpAltVal">-- m</strong></div>
        </div>
      </div>
    </div>

    <footer>AeroPulse IoT Platform • Real-time ESP32 Streaming Server</footer>
  </div>

  <script>
    async function updateData() {
      try {
        const res = await fetch('/api/data');
        if (!res.ok) return;
        const d = await res.json();

        // MQ-2
        document.getElementById('mq2Val').innerText = d.gasRaw;
        document.getElementById('mq2Volt').innerText = d.gasVoltage.toFixed(2) + ' V';
        document.getElementById('mq2Rel').innerText = d.gasStatus;
        
        const pct = Math.min(100, Math.max(5, (d.gasRaw / 4095) * 100));
        document.getElementById('mq2Fill').style.width = pct + '%';

        // DHT11
        if (isNaN(d.dhtTemp) || isNaN(d.humidity)) {
          document.getElementById('dhtPill').className = 'pill pill-red';
          document.getElementById('dhtPill').innerText = 'READ ERR';
        } else {
          document.getElementById('dhtTempVal').innerHTML = d.dhtTemp.toFixed(1) + ' <span style="font-size:1.4rem;">°C</span>';
          document.getElementById('dhtHumVal').innerText = d.humidity.toFixed(0) + ' %';
          document.getElementById('dhtPill').className = 'pill pill-green';
          document.getElementById('dhtPill').innerText = 'ACTIVE';
          document.getElementById('dhtStatus').innerText = (d.humidity < 35) ? 'Dry Air' : (d.humidity > 65 ? 'Humid' : 'Comfortable');
        }

        // BMP180
        if (d.bmpAvailable) {
          document.getElementById('bmpPresVal').innerHTML = d.pressure.toFixed(1) + ' <span style="font-size:1.2rem;">hPa</span>';
          document.getElementById('bmpTempVal').innerText = d.bmpTemp.toFixed(1) + ' °C';
          const alt = 44330.0 * (1.0 - Math.pow(d.pressure / 1013.25, 0.1903));
          document.getElementById('bmpAltVal').innerText = Math.round(alt) + ' m';
        } else {
          document.getElementById('bmpPill').className = 'pill pill-orange';
          document.getElementById('bmpPill').innerText = 'OFFLINE';
        }

        // Threat & AQI calculation
        let aqi = Math.round((d.gasRaw / 4095.0) * 350);
        if (aqi < 20) aqi = 20;
        document.getElementById('aqiNum').innerText = aqi;

        const danger = d.gasRaw >= 2200;
        const warning = d.gasRaw >= 1200;
        const alertEl = document.getElementById('dangerAlert');
        const circle = document.getElementById('aqiCircle');

        if (danger) {
          alertEl.style.display = 'block';
          circle.style.borderColor = 'var(--rose)';
          document.getElementById('statusTitle').innerText = 'CRITICAL GAS HAZARD';
          document.getElementById('statusDesc').innerText = 'Dangerous concentration of smoke/gas detected in environment.';
          document.getElementById('mq2Pill').className = 'pill pill-red';
          document.getElementById('mq2Pill').innerText = 'DANGER';
        } else if (warning) {
          alertEl.style.display = 'none';
          circle.style.borderColor = 'var(--amber)';
          document.getElementById('statusTitle').innerText = 'Moderate Pollution Alert';
          document.getElementById('statusDesc').innerText = 'Elevated smoke or gas levels detected.';
          document.getElementById('mq2Pill').className = 'pill pill-orange';
          document.getElementById('mq2Pill').innerText = 'WARNING';
        } else {
          alertEl.style.display = 'none';
          circle.style.borderColor = 'var(--emerald)';
          document.getElementById('statusTitle').innerText = 'Air Quality Safe';
          document.getElementById('statusDesc').innerText = 'Clean air, no hazardous smoke or gas detected.';
          document.getElementById('mq2Pill').className = 'pill pill-green';
          document.getElementById('mq2Pill').innerText = 'NORMAL';
        }

        document.getElementById('metaInfo').innerText = 'WiFi RSSI: ' + d.wifiRssi + ' dBm | Uptime: ' + d.uptimeSec + 's';
      } catch (e) {
        console.error(e);
      }
    }

    setInterval(updateData, 2000);
    updateData();
  </script>
</body>
</html>
)rawliteral";

// ---------------- 6. SENSOR READING LOGIC ----------------
void readSensors() {
  // 1. BMP180 Reading
  if (bmpAvailable) {
    pressure = bmp.readPressure() / 100.0F; // Convert Pa to hPa
    bmpTemp  = bmp.readTemperature();
  }

  // 2. DHT11 Reading
  float h = dht.readHumidity();
  float t = dht.readTemperature();
  if (!isnan(h) && !isnan(t)) {
    humidity = h;
    dhtTemp  = t;
  }

  // 3. MQ-2 Sensor Reading (Averaged 10 samples to eliminate noise)
  long total = 0;
  for (int i = 0; i < 10; i++) {
    total += analogRead(MQ2_PIN);
    delay(5);
  }
  gasRaw = total / 10;
  gasVoltage = (gasRaw * 3.3F) / 4095.0F;

  if (gasRaw < 1000) {
    gasStatus = "LOW";
  } else if (gasRaw < 2200) {
    gasStatus = "ELEVATED";
  } else {
    gasStatus = "HIGH";
  }
}

// ---------------- 7. HTTP HANDLERS ----------------
void handleRoot() {
  server.send_P(200, "text/html", INDEX_HTML);
}

void handleApiData() {
  // Construct fast, lightweight JSON response
  String json = "{";
  json += "\"bmpAvailable\":" + String(bmpAvailable ? "true" : "false") + ",";
  json += "\"bmpTemp\":" + String(bmpTemp, 2) + ",";
  json += "\"pressure\":" + String(pressure, 2) + ",";
  json += "\"dhtTemp\":" + String(dhtTemp, 1) + ",";
  json += "\"humidity\":" + String(humidity, 1) + ",";
  json += "\"gasRaw\":" + String(gasRaw) + ",";
  json += "\"gasVoltage\":" + String(gasVoltage, 2) + ",";
  json += "\"gasStatus\":\"" + gasStatus + "\",";
  json += "\"uptimeSec\":" + String(millis() / 1000) + ",";
  json += "\"wifiRssi\":" + String(WiFi.RSSI());
  json += "}";

  // Enable CORS headers so external browsers/dashboards can poll without security blocks
  server.sendHeader("Access-Control-Allow-Origin", "*");
  server.sendHeader("Access-Control-Allow-Methods", "GET");
  server.sendHeader("Access-Control-Allow-Headers", "*");
  server.send(200, "application/json", json);
}

void handleNotFound() {
  server.send(404, "text/plain", "Endpoint Not Found");
}

// ---------------- 8. SETUP ----------------
void setup() {
  pinMode(STATUS_LED, OUTPUT);
  digitalWrite(STATUS_LED, LOW);

  Serial.begin(115200);
  delay(1500);

  Serial.println("\n==========================================");
  Serial.println("  AEROPULSE - ESP32 AIR QUALITY MONITOR   ");
  Serial.println("==========================================");

  // Initialize I2C for BMP180
  Wire.begin(SDA_PIN, SCL_PIN);
  if (bmp.begin()) {
    bmpAvailable = true;
    Serial.println("[OK] BMP180 detected successfully.");
  } else {
    bmpAvailable = false;
    Serial.println("[WARN] BMP180 not detected. Verify SDA (21), SCL (22).");
  }

  // Initialize DHT11
  dht.begin();
  Serial.println("[OK] DHT11 initialized on GPIO 4.");

  // Initialize MQ-2 Pin
  pinMode(MQ2_PIN, INPUT);
  Serial.println("[OK] MQ-2 analog initialized on GPIO 34.");

  // Connect to WiFi
  Serial.print("\nConnecting to WiFi: ");
  Serial.println(ssid);
  WiFi.mode(WIFI_STA);
  WiFi.begin(ssid, password);

  int attempts = 0;
  while (WiFi.status() != WL_CONNECTED && attempts < 25) {
    delay(500);
    Serial.print(".");
    digitalWrite(STATUS_LED, !digitalRead(STATUS_LED)); // Toggle LED
    attempts++;
  }

  if (WiFi.status() == WL_CONNECTED) {
    digitalWrite(STATUS_LED, HIGH); // Steady ON when connected
    Serial.println("\n\n[SUCCESS] Connected to WiFi!");
    Serial.print("ESP32 IP Address : http://");
    Serial.println(WiFi.localIP());
    Serial.print("REST API URL     : http://");
    Serial.print(WiFi.localIP());
    Serial.println("/api/data");
    Serial.println("==========================================");
    Serial.println("Open the IP address above in your browser!");
    Serial.println("==========================================\n");
  } else {
    Serial.println("\n[FAIL] WiFi connection timeout.");
    Serial.println("Check SSID & password. ESP32 will keep trying in loop.");
  }

  // Setup Web Server Routes
  server.on("/", HTTP_GET, handleRoot);
  server.on("/api/data", HTTP_GET, handleApiData);
  server.onNotFound(handleNotFound);
  server.begin();
  Serial.println("[OK] HTTP Web Server started on port 80.");

  // Initial read
  readSensors();
}

// ---------------- 9. MAIN LOOP ----------------
void loop() {
  server.handleClient();

  // Read sensors every 2 seconds without blocking HTTP requests
  unsigned long currentMillis = millis();
  if (currentMillis - lastSensorReadTime >= SENSOR_INTERVAL) {
    lastSensorReadTime = currentMillis;
    readSensors();

    // Reconnect WiFi if dropped
    if (WiFi.status() != WL_CONNECTED) {
      digitalWrite(STATUS_LED, LOW);
      WiFi.reconnect();
    } else {
      digitalWrite(STATUS_LED, HIGH);
    }
  }
}
