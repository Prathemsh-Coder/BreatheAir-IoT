# BreatheAir IoT - Native Android App

A clean, minimalist native Android application written in **Kotlin** for the ESP32 Air Quality Monitoring System.

---

## 📱 How to Open and Run in Android Studio

1. Open **Android Studio**.
2. Click **File** > **Open...**
3. Navigate to and select the folder:
   ```
   D:\iot\BreatheAirApp
   ```
4. Click **OK** and wait for Gradle Sync to complete (10–30 seconds).
5. Connect your Android phone via USB (with USB Debugging enabled) or choose an Android Emulator.
6. Click the green **Run ( ▶ )** button.

---

## 🚀 Features
- **Real-Time ESP32 Polling**: Reads from `http://<ESP32_IP>/api/data` every 2 seconds.
- **Cute Emoji Stickers**: `😇 Very Good`, `😊 Comfortable`, `😐 Moderate`, `🤢 Dangerous`.
- **Emergency Siren & Vibration**: Audible tone generator and phone vibration when gas crosses the safety threshold.
- **Safety Limit Slider**: Easily adjust trigger threshold on the fly.
- **Offline Simulation Mode**: If disconnected from the ESP32, the app automatically transitions to live demo mode so you can test all features and UI elements!
