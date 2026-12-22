package com.breatheair.iot

import com.google.gson.annotations.SerializedName

data class SensorData(
    @SerializedName("bmpAvailable") val bmpAvailable: Boolean = false,
    @SerializedName("bmpTemp") val bmpTemp: Float = 0f,
    @SerializedName("pressure") val pressure: Float = 0f,
    @SerializedName("dhtTemp") val dhtTemp: Float = 0f,
    @SerializedName("humidity") val humidity: Float = 0f,
    @SerializedName("gasRaw") val gasRaw: Int = 0,
    @SerializedName("gasVoltage") val gasVoltage: Float = 0f,
    @SerializedName("gasStatus") val gasStatus: String = "LOW",
    @SerializedName("uptimeSec") val uptimeSec: Long = 0,
    @SerializedName("wifiRssi") val wifiRssi: Int = 0
)
