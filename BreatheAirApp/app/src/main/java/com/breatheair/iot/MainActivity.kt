package com.breatheair.iot

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.media.AudioManager
import android.media.ToneGenerator
import android.os.Build
import android.os.Bundle
import android.os.VibrationEffect
import android.os.Vibrator
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.NotificationsOff
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.google.gson.Gson
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.util.concurrent.TimeUnit
import kotlin.math.cos
import kotlin.math.sin

class MainActivity : ComponentActivity() {

    private val CHANNEL_ID = "breathe_air_hazard_channel"
    private val gson = Gson()
    private val client = OkHttpClient.Builder()
        .connectTimeout(5, TimeUnit.SECONDS)
        .readTimeout(5, TimeUnit.SECONDS)
        .writeTimeout(5, TimeUnit.SECONDS)
        .build()

    private var toneGen: ToneGenerator? = null
    private var vibrator: Vibrator? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        createNotificationChannel()

        try {
            toneGen = ToneGenerator(AudioManager.STREAM_ALARM, 85)
            vibrator = getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator
        } catch (e: Exception) {
            e.printStackTrace()
        }

        setContent {
            // Request POST_NOTIFICATIONS runtime permission on Android 13+
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                val permissionLauncher = rememberLauncherForActivityResult(
                    contract = ActivityResultContracts.RequestPermission()
                ) { }
                LaunchedEffect(Unit) {
                    permissionLauncher.launch(android.Manifest.permission.POST_NOTIFICATIONS)
                }
            }

            MaterialTheme(
                colorScheme = lightColorScheme(
                    primary = Color(0xFF6366F1),
                    background = Color(0xFFEDF3F8),
                    surface = Color.White
                )
            ) {
                BreatheAirApp(
                    onTriggerAlarm = { triggerAlarm() },
                    onSendNotification = { title, msg, id -> sendNotification(title, msg, id) },
                    onFetchData = { ip -> fetchSensorData(ip) }
                )
            }
        }
    }

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val name = "Air Quality Hazard Alerts"
            val descriptionText = "Notifications for critical gas spikes and temperature threshold breaches"
            val importance = NotificationManager.IMPORTANCE_HIGH
            val channel = NotificationChannel(CHANNEL_ID, name, importance).apply {
                description = descriptionText
                enableVibration(true)
                enableLights(true)
                setBypassDnd(true)
                lockscreenVisibility = Notification.VISIBILITY_PUBLIC
            }
            val notificationManager: NotificationManager =
                getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            notificationManager.createNotificationChannel(channel)
        }
    }

    private fun sendNotification(title: String, message: String, notificationId: Int) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            if (checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS) != android.content.pm.PackageManager.PERMISSION_GRANTED) {
                return
            }
        }

        val intent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK
        }
        val pendingIntent: PendingIntent = PendingIntent.getActivity(
            this, 0, intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val builder = NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_launcher)
            .setContentTitle(title)
            .setContentText(message)
            .setPriority(NotificationCompat.PRIORITY_MAX)
            .setDefaults(NotificationCompat.DEFAULT_ALL)
            .setCategory(NotificationCompat.CATEGORY_ALARM)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setContentIntent(pendingIntent)
            .setAutoCancel(true)

        try {
            with(NotificationManagerCompat.from(this)) {
                notify(notificationId, builder.build())
            }
        } catch (e: Exception) {
            e.printStackTrace()
        }
    }

    private fun triggerAlarm() {
        try {
            toneGen?.startTone(ToneGenerator.TONE_CDMA_EMERGENCY_RINGBACK, 250)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                vibrator?.vibrate(VibrationEffect.createOneShot(250, VibrationEffect.DEFAULT_AMPLITUDE))
            } else {
                @Suppress("DEPRECATION")
                vibrator?.vibrate(250)
            }
        } catch (e: Exception) {
            e.printStackTrace()
        }
    }

    private suspend fun fetchSensorData(ip: String): SensorData? {
        val request = Request.Builder().url("http://$ip/api/data").build()
        return try {
            val response = withContext(Dispatchers.IO) { client.newCall(request).execute() }
            if (response.isSuccessful) {
                val json = response.body?.string()
                android.util.Log.d("BreatheAirIoT", "Response from $ip: $json")
                if (!json.isNullOrEmpty()) gson.fromJson(json, SensorData::class.java) else null
            } else {
                android.util.Log.w("BreatheAirIoT", "HTTP error ${response.code} from $ip")
                null
            }
        } catch (e: Exception) {
            android.util.Log.e("BreatheAirIoT", "Exception fetching from $ip", e)
            null
        }
    }

    override fun onDestroy() {
        super.onDestroy()
        toneGen?.release()
    }
}

// ---------------- COMPOSE MAIN APPLICATION ----------------
@Composable
fun BreatheAirApp(
    onTriggerAlarm: () -> Unit,
    onSendNotification: (String, String, Int) -> Unit,
    onFetchData: suspend (String) -> SensorData?
) {
    var espIp by remember { mutableStateOf("192.168.43.19") }
    var soundEnabled by remember { mutableStateOf(true) }
    var safetyThreshold by remember { mutableFloatStateOf(1800f) }
    var tempThreshold by remember { mutableFloatStateOf(38.0f) }
    var isSimulating by remember { mutableStateOf(false) }
    var isConnected by remember { mutableStateOf(false) }
    var simStep by remember { mutableIntStateOf(0) }

    var sensorData by remember {
        mutableStateOf(
            SensorData(
                bmpAvailable = true,
                bmpTemp = 24.9f,
                pressure = 1014.2f,
                dhtTemp = 25.1f,
                humidity = 46f,
                gasRaw = 512,
                gasVoltage = 0.41f
            )
        )
    }

    // 2-Second Polling Loop
    LaunchedEffect(espIp, isSimulating) {
        var consecutiveFailures = 0
        while (isActive) {
            if (isSimulating) {
                simStep++
                val base = 520 + (sin(simStep / 3.0) * 120.0) + (Math.random() * 25.0)
                val spike = if (simStep % 25 > 19) 1400 else 0
                val raw = (base + spike).toInt()
                sensorData = SensorData(
                    bmpAvailable = true,
                    bmpTemp = (24.9 + sin(simStep / 4.0) * 0.6).toFloat(),
                    pressure = (1014.2 + sin(simStep / 8.0) * 1.2).toFloat(),
                    dhtTemp = (25.1 + sin(simStep / 4.0) * 0.8).toFloat(),
                    humidity = (46 + cos(simStep / 5.0) * 4).toFloat(),
                    gasRaw = raw,
                    gasVoltage = (raw * 3.3f / 4095f),
                    uptimeSec = (simStep * 2).toLong(),
                    wifiRssi = -58
                )
                isConnected = true
            } else {
                val real = onFetchData(espIp)
                if (real != null) {
                    sensorData = real
                    isConnected = true
                    consecutiveFailures = 0
                } else {
                    consecutiveFailures++
                    // Tolerate up to 2 transient failures before showing connecting status
                    if (consecutiveFailures >= 3) {
                        isConnected = false
                    }
                }
            }
            delay(2000)
        }
    }

    val currentTemp = maxOf(sensorData.dhtTemp, sensorData.bmpTemp)
    val isGasDanger = sensorData.gasRaw >= safetyThreshold.toInt()
    val isTempDanger = currentTemp >= tempThreshold

    var lastGasNotifiedTime by remember { mutableLongStateOf(0L) }
    var lastTempNotifiedTime by remember { mutableLongStateOf(0L) }

    LaunchedEffect(isGasDanger, sensorData.gasRaw) {
        if (isGasDanger) {
            val now = System.currentTimeMillis()
            if (now - lastGasNotifiedTime > 10_000L) {
                lastGasNotifiedTime = now
                if (soundEnabled) {
                    onTriggerAlarm()
                }
                onSendNotification(
                    "🚨 CRITICAL GAS SPIKE: ${sensorData.gasRaw} ADC",
                    "Gas level (${sensorData.gasRaw} ADC) exceeded threshold (${safetyThreshold.toInt()} ADC). Ventilate room!",
                    1001
                )
            }
        }
    }

    LaunchedEffect(isTempDanger, currentTemp) {
        if (isTempDanger) {
            val now = System.currentTimeMillis()
            if (now - lastTempNotifiedTime > 10_000L) {
                lastTempNotifiedTime = now
                if (soundEnabled) {
                    onTriggerAlarm()
                }
                onSendNotification(
                    "🔥 HIGH TEMPERATURE ALERT: ${String.format("%.1f", currentTemp)}°C",
                    "Temperature (${String.format("%.1f", currentTemp)}°C) exceeded threshold (${String.format("%.1f", tempThreshold)}°C)!",
                    1002
                )
            }
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0xFFEDF3F8))
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(18.dp)
        ) {
            // Header Bar
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(
                        modifier = Modifier
                            .size(38.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .background(
                                Brush.linearGradient(
                                    listOf(Color(0xFF6366F1), Color(0xFF8B5CF6))
                                )
                            ),
                        contentAlignment = Alignment.Center
                    ) {
                        Text("🌿", fontSize = 20.sp)
                    }
                    Spacer(modifier = Modifier.width(10.dp))
                    Text(
                        text = "BreatheAir IoT",
                        fontSize = 22.sp,
                        fontWeight = FontWeight.ExtraBold,
                        color = Color(0xFF0F172A)
                    )
                }

                IconButton(
                    onClick = { soundEnabled = !soundEnabled },
                    modifier = Modifier
                        .size(42.dp)
                        .clip(CircleShape)
                        .background(Color.White)
                        .border(1.dp, Color(0xFFE2E8F0), CircleShape)
                ) {
                    Icon(
                        imageVector = if (soundEnabled) Icons.Default.Notifications else Icons.Default.NotificationsOff,
                        contentDescription = "Sound Toggle",
                        tint = if (soundEnabled) Color(0xFF6366F1) else Color(0xFF94A3B8)
                    )
                }
            }

            // IP Input Search Pill
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(50.dp)
                    .clip(RoundedCornerShape(999.dp))
                    .background(Color.White)
                    .border(1.dp, Color(0xFFE2E8F0), RoundedCornerShape(999.dp))
                    .padding(horizontal = 14.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(
                    imageVector = Icons.Default.Search,
                    contentDescription = "Search",
                    tint = Color(0xFF64748B),
                    modifier = Modifier.size(20.dp)
                )
                Spacer(modifier = Modifier.width(8.dp))
                TextField(
                    value = espIp,
                    onValueChange = { espIp = it },
                    placeholder = { Text("ESP32 IP", fontSize = 13.sp) },
                    modifier = Modifier.weight(1f),
                    colors = TextFieldDefaults.colors(
                        focusedContainerColor = Color.Transparent,
                        unfocusedContainerColor = Color.Transparent,
                        focusedIndicatorColor = Color.Transparent,
                        unfocusedIndicatorColor = Color.Transparent
                    ),
                    singleLine = true
                )
                Button(
                    onClick = { isSimulating = false },
                    colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF6366F1)),
                    shape = RoundedCornerShape(999.dp),
                    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 4.dp)
                ) {
                    Text("Connect", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                }
            }

            // Connection Status Pill
            Row(
                modifier = Modifier
                    .align(Alignment.CenterHorizontally)
                    .clip(RoundedCornerShape(999.dp))
                    .background(if (isSimulating) Color(0xFFFEF3C7) else if (isConnected) Color(0xFFECFDF5) else Color(0xFFFEF2F2))
                    .padding(horizontal = 14.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    modifier = Modifier
                        .size(8.dp)
                        .clip(CircleShape)
                        .background(if (isSimulating) Color(0xFFF59E0B) else if (isConnected) Color(0xFF10B981) else Color(0xFFEF4444))
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = if (isSimulating) "Demo Simulator Active" else if (isConnected) "ESP32 Connected ($espIp)" else "Connecting to ESP32 ($espIp)...",
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Bold,
                    color = if (isSimulating) Color(0xFF92400E) else if (isConnected) Color(0xFF065F46) else Color(0xFF991B1B)
                )
            }

            // Emergency Alert Banner - Gas
            AnimatedVisibility(
                visible = isGasDanger,
                enter = fadeIn(),
                exit = fadeOut()
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(20.dp))
                        .background(Color(0xFFFEF2F2))
                        .border(2.dp, Color(0xFFEF4444), RoundedCornerShape(20.dp))
                        .padding(16.dp)
                ) {
                    Text(
                        text = "🚨 CRITICAL GAS SPIKE: ${sensorData.gasRaw} ADC",
                        fontSize = 15.sp,
                        fontWeight = FontWeight.Bold,
                        color = Color(0xFF991B1B)
                    )
                    Text(
                        text = "Levels have exceeded safety threshold (${safetyThreshold.toInt()} ADC). Ventilate room!",
                        fontSize = 12.sp,
                        color = Color(0xFF991B1B),
                        modifier = Modifier.padding(top = 4.dp)
                    )
                }
            }

            // Emergency Alert Banner - Temperature
            AnimatedVisibility(
                visible = isTempDanger,
                enter = fadeIn(),
                exit = fadeOut()
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(20.dp))
                        .background(Color(0xFFFFF7ED))
                        .border(2.dp, Color(0xFFEA580C), RoundedCornerShape(20.dp))
                        .padding(16.dp)
                ) {
                    Text(
                        text = "🔥 CRITICAL HEAT SPIKE: ${String.format("%.1f", currentTemp)} °C",
                        fontSize = 15.sp,
                        fontWeight = FontWeight.Bold,
                        color = Color(0xFFC2410C)
                    )
                    Text(
                        text = "Temperature has exceeded safety limit (${String.format("%.1f", tempThreshold)} °C). Cool down environment!",
                        fontSize = 12.sp,
                        color = Color(0xFFC2410C),
                        modifier = Modifier.padding(top = 4.dp)
                    )
                }
            }

            // Skyline Greeting Card
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(28.dp))
                    .background(
                        Brush.verticalGradient(
                            listOf(Color(0xFFDBEAFE), Color(0xFFE0F2FE), Color(0xFFF0FDF4))
                        )
                    )
                    .border(1.dp, Color(0xFFBFDBFE), RoundedCornerShape(28.dp))
                    .padding(22.dp)
            ) {
                Text(
                    text = "✨ Real-Time Air Quality Awareness",
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold,
                    color = Color(0xFF4F46E5),
                    modifier = Modifier
                        .clip(RoundedCornerShape(999.dp))
                        .background(Color.White)
                        .padding(horizontal = 10.dp, vertical = 4.dp)
                )
                Spacer(modifier = Modifier.height(8.dp))
                Text(
                    text = if (isGasDanger || isTempDanger) "Hazard Detected!" else "Air Quality is Clean & Optimal",
                    fontSize = 20.sp,
                    fontWeight = FontWeight.ExtraBold,
                    color = Color(0xFF0F172A)
                )
                Text(
                    text = "Continuous ESP32 telemetry • 3 hardware sensors",
                    fontSize = 12.sp,
                    color = Color(0xFF64748B),
                    modifier = Modifier.padding(top = 4.dp)
                )
            }

            // 1. CARD: MQ-2 Gas & Smoke
            val gas = sensorData.gasRaw
            val aqi = ((gas / 4095f) * 250f).toInt().coerceAtLeast(15)
            SensorCard(
                title = "MQ-2 Gas & Smoke",
                subtitle = "🔴 Analog Pin 34 • Smoke & Gas",
                emoji = if (isGasDanger) "🤢" else if (gas > 1100) "😐" else "😇",
                statusText = if (isGasDanger) "Dangerous" else if (gas > 1100) "Moderate" else "Very Good",
                statusTheme = if (isGasDanger) CardTheme.DANGER else if (gas > 1100) CardTheme.WARNING else CardTheme.SAFE,
                arcValue = "$aqi",
                arcUnit = "AQI",
                arcProgress = (gas / 3500f).coerceIn(0.05f, 1f),
                metrics = listOf(
                    MetricItem("RAW ADC", "$gas", "0 - 4095 range"),
                    MetricItem("PIN VOLTAGE", String.format("%.2f V", sensorData.gasVoltage), "ADC input"),
                    MetricItem("THREAT", if (isGasDanger) "HAZARD" else if (gas > 1100) "ELEVATED" else "LOW", "Safe status"),
                    MetricItem("TARGETS", "LPG / Smoke", "Combustible")
                )
            )

            // 2. CARD: DHT11 Climate
            SensorCard(
                title = "DHT11 Climate",
                subtitle = "🟢 Digital Pin 4 • Temp & Humidity",
                emoji = if (isTempDanger) "🥵" else "😊",
                statusText = if (isTempDanger) "High Heat!" else "Comfortable",
                statusTheme = if (isTempDanger) CardTheme.DANGER else CardTheme.SAFE,
                arcValue = String.format("%.1f", sensorData.dhtTemp),
                arcUnit = "°C",
                arcProgress = (sensorData.dhtTemp / 45f).coerceIn(0.05f, 1f),
                metrics = listOf(
                    MetricItem("TEMPERATURE", String.format("%.1f °C", sensorData.dhtTemp), "Ambient"),
                    MetricItem("HUMIDITY", "${sensorData.humidity.toInt()} %", "Relative RH"),
                    MetricItem("COMFORT", if (sensorData.humidity in 40f..60f) "Optimal" else "Normal", "Ideal 40-60%"),
                    MetricItem("HEAT INDEX", String.format("%.1f °C", sensorData.dhtTemp + 0.3f), "Perceived feel")
                )
            )

            // 3. CARD: BMP180 Barometer
            SensorCard(
                title = "BMP180 Barometer",
                subtitle = "🔵 I2C (SDA 21, SCL 22) • Atmospheric",
                emoji = if (sensorData.bmpAvailable) "🌤️" else "🔌",
                statusText = if (sensorData.bmpAvailable) "Baro Active" else "Offline",
                statusTheme = if (sensorData.bmpAvailable) CardTheme.SAFE else CardTheme.WARNING,
                arcValue = if (sensorData.bmpAvailable) "${sensorData.pressure.toInt()}" else "--",
                arcUnit = "hPa",
                arcProgress = if (sensorData.bmpAvailable) ((sensorData.pressure - 950f) / 100f).coerceIn(0.1f, 1f) else 0.1f,
                metrics = listOf(
                    MetricItem("PRESSURE", String.format("%.1f", sensorData.pressure), "hPa"),
                    MetricItem("PRECISION TEMP", String.format("%.1f °C", sensorData.bmpTemp), "Baro temp"),
                    MetricItem("ALTITUDE", "-- m", "Sea level"),
                    MetricItem("WEATHER", "Stable", "Baro outlook")
                )
            )

            // Safety Threshold Card
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(26.dp))
                    .background(Color.White)
                    .border(1.dp, Color(0xFFE8EEF5), RoundedCornerShape(26.dp))
                    .padding(22.dp)
            ) {
                Text(
                    text = "🛡️ Safety & Alert Limits",
                    fontSize = 18.sp,
                    fontWeight = FontWeight.ExtraBold,
                    color = Color(0xFF0F172A)
                )

                Spacer(modifier = Modifier.height(14.dp))

                // Gas Threshold
                Text(
                    text = "Gas Threshold: ${safetyThreshold.toInt()} ADC",
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Bold,
                    color = Color(0xFF6366F1)
                )

                Slider(
                    value = safetyThreshold,
                    onValueChange = { safetyThreshold = it },
                    valueRange = 500f..3000f,
                    colors = SliderDefaults.colors(
                        thumbColor = Color(0xFF6366F1),
                        activeTrackColor = Color(0xFF6366F1)
                    ),
                    modifier = Modifier.padding(top = 2.dp)
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceAround
                ) {
                    Text("😇 Clean (<1000)", fontSize = 11.sp, color = Color(0xFF64748B))
                    Text("😐 Moderate", fontSize = 11.sp, color = Color(0xFF64748B))
                    Text("🤢 Hazard (>2000)", fontSize = 11.sp, color = Color(0xFF64748B))
                }

                Spacer(modifier = Modifier.height(16.dp))
                HorizontalDivider(color = Color(0xFFF1F5F9))
                Spacer(modifier = Modifier.height(16.dp))

                // Temperature Threshold
                Text(
                    text = "Temperature Threshold: ${String.format("%.1f", tempThreshold)} °C",
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Bold,
                    color = Color(0xFFEA580C)
                )

                Slider(
                    value = tempThreshold,
                    onValueChange = { tempThreshold = it },
                    valueRange = 20f..60f,
                    colors = SliderDefaults.colors(
                        thumbColor = Color(0xFFEA580C),
                        activeTrackColor = Color(0xFFEA580C)
                    ),
                    modifier = Modifier.padding(top = 2.dp)
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceAround
                ) {
                    Text("❄️ Cool (<25°C)", fontSize = 11.sp, color = Color(0xFF64748B))
                    Text("😊 Normal (25-35°C)", fontSize = 11.sp, color = Color(0xFF64748B))
                    Text("🥵 High (>38°C)", fontSize = 11.sp, color = Color(0xFF64748B))
                }
            }

            Spacer(modifier = Modifier.height(16.dp))
        }
    }
}

enum class CardTheme { SAFE, WARNING, DANGER }

data class MetricItem(val label: String, val value: String, val unit: String)

@Composable
fun SensorCard(
    title: String,
    subtitle: String,
    emoji: String,
    statusText: String,
    statusTheme: CardTheme,
    arcValue: String,
    arcUnit: String,
    arcProgress: Float,
    metrics: List<MetricItem>
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(26.dp))
            .background(Color.White)
            .border(1.dp, Color(0xFFE8EEF5), RoundedCornerShape(26.dp))
            .padding(22.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            // Cute Emoji Sticker Pill
            val (pillBg, pillTextColor) = when (statusTheme) {
                CardTheme.SAFE -> Color(0xFFECFDF5) to Color(0xFF065F46)
                CardTheme.WARNING -> Color(0xFFFFFBEB) to Color(0xFF92400E)
                CardTheme.DANGER -> Color(0xFFFEF2F2) to Color(0xFF991B1B)
            }

            Row(
                modifier = Modifier
                    .clip(RoundedCornerShape(999.dp))
                    .background(pillBg)
                    .padding(horizontal = 14.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(emoji, fontSize = 16.sp)
                Spacer(modifier = Modifier.width(6.dp))
                Text(statusText, fontSize = 13.sp, fontWeight = FontWeight.Bold, color = pillTextColor)
            }

            // Rainbow Arc Gauge
            RainbowArcGauge(
                progress = arcProgress,
                valueText = arcValue,
                unitText = arcUnit
            )
        }

        Spacer(modifier = Modifier.height(14.dp))
        Text(title, fontSize = 18.sp, fontWeight = FontWeight.ExtraBold, color = Color(0xFF0F172A))
        Text(subtitle, fontSize = 12.sp, color = Color(0xFF64748B), modifier = Modifier.padding(top = 2.dp))

        Spacer(modifier = Modifier.height(14.dp))

        // 4 Quadrant Metrics Grid
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                MetricQuadBox(metrics[0], Modifier.weight(1f))
                MetricQuadBox(metrics[1], Modifier.weight(1f))
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                MetricQuadBox(metrics[2], Modifier.weight(1f))
                MetricQuadBox(metrics[3], Modifier.weight(1f))
            }
        }
    }
}

@Composable
fun MetricQuadBox(item: MetricItem, modifier: Modifier = Modifier) {
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(16.dp))
            .background(Color(0xFFF8FAFC))
            .border(1.dp, Color(0xFFF1F5F9), RoundedCornerShape(16.dp))
            .padding(12.dp)
    ) {
        Text(item.label, fontSize = 10.sp, fontWeight = FontWeight.Bold, color = Color(0xFF94A3B8))
        Text(
            text = item.value,
            fontSize = 17.sp,
            fontWeight = FontWeight.ExtraBold,
            color = Color(0xFF0F172A),
            fontFamily = FontFamily.Monospace,
            modifier = Modifier.padding(vertical = 2.dp)
        )
        Text(item.unit, fontSize = 10.sp, color = Color(0xFF64748B))
    }
}

@Composable
fun RainbowArcGauge(
    progress: Float,
    valueText: String,
    unitText: String,
    modifier: Modifier = Modifier
) {
    Box(
        modifier = modifier.size(width = 85.dp, height = 55.dp),
        contentAlignment = Alignment.BottomCenter
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val strokeW = 8.dp.toPx()
            val arcSize = Size(size.width - strokeW, size.height * 2 - strokeW)
            val topLeft = Offset(strokeW / 2, strokeW / 2)

            // Background Track
            drawArc(
                color = Color(0xFFE2E8F0),
                startAngle = 180f,
                sweepAngle = 180f,
                useCenter = false,
                topLeft = topLeft,
                size = arcSize,
                style = Stroke(width = strokeW, cap = StrokeCap.Round)
            )

            // Rainbow Meter Track
            val brush = Brush.horizontalGradient(
                listOf(
                    Color(0xFF10B981),
                    Color(0xFFFBBF24),
                    Color(0xFFF97316),
                    Color(0xFFEF4444)
                )
            )
            drawArc(
                brush = brush,
                startAngle = 180f,
                sweepAngle = 180f * progress.coerceIn(0f, 1f),
                useCenter = false,
                topLeft = topLeft,
                size = arcSize,
                style = Stroke(width = strokeW, cap = StrokeCap.Round)
            )
        }

        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(
                text = valueText,
                fontSize = 14.sp,
                fontWeight = FontWeight.ExtraBold,
                color = Color(0xFF0F172A),
                fontFamily = FontFamily.Monospace
            )
            Text(
                text = unitText,
                fontSize = 9.sp,
                fontWeight = FontWeight.Bold,
                color = Color(0xFF94A3B8)
            )
        }
    }
}
