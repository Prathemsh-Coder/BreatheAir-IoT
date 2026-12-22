/**
 * BreatheAir IoT - Minimalist Clean Air Quality Controller
 * Real-time streaming from ESP32, mini spline charts, rainbow arc gauges, and cute emoji stickers.
 */

// Application State
const state = {
  espIp: localStorage.getItem('esp32_ip') || '192.168.43.19',
  isDemoMode: false,
  soundEnabled: true,
  isAlarmMuted: false,
  alarmActive: false,
  pollIntervalMs: 2000,
  pollTimer: null,
  safetyThreshold: Number(localStorage.getItem('breatheair_threshold')) || 1800, // MQ-2 raw ADC threshold
  history: {
    labels: [],
    mq2: [],
    dhtTemp: [],
    bmpPressure: []
  },
  maxHistory: 12
};

// DOM References
const el = {
  // Navigation
  espIpInput: document.getElementById('espIpInput'),
  connectBtn: document.getElementById('connectBtn'),
  connStatusPill: document.getElementById('connStatusPill'),
  statusDot: document.getElementById('statusDot'),
  connStatusText: document.getElementById('connStatusText'),
  soundToggleBtn: document.getElementById('soundToggleBtn'),
  soundIcon: document.getElementById('soundIcon'),
  demoModeBtn: document.getElementById('demoModeBtn'),
  demoIcon: document.getElementById('demoIcon'),

  // Alert Banner
  alertBanner: document.getElementById('alertBanner'),
  alertTitle: document.getElementById('alertTitle'),
  alertDesc: document.getElementById('alertDesc'),
  dismissAlertBtn: document.getElementById('dismissAlertBtn'),

  // Hero Skyline
  heroStatusWord: document.getElementById('heroStatusWord'),
  heroSubtext: document.getElementById('heroSubtext'),

  // MQ-2 Card
  mq2Sticker: document.getElementById('mq2Sticker'),
  mq2Emoji: document.getElementById('mq2Emoji'),
  mq2StickerText: document.getElementById('mq2StickerText'),
  mq2ArcMeter: document.getElementById('mq2ArcMeter'),
  mq2AqiNum: document.getElementById('mq2AqiNum'),
  mq2RawVal: document.getElementById('mq2RawVal'),
  mq2VoltVal: document.getElementById('mq2VoltVal'),
  mq2ThreatVal: document.getElementById('mq2ThreatVal'),
  mq2TrendDot: document.getElementById('mq2TrendDot'),

  // DHT11 Card
  dhtSticker: document.getElementById('dhtSticker'),
  dhtEmoji: document.getElementById('dhtEmoji'),
  dhtStickerText: document.getElementById('dhtStickerText'),
  dhtArcMeter: document.getElementById('dhtArcMeter'),
  dhtArcTemp: document.getElementById('dhtArcTemp'),
  dhtTempVal: document.getElementById('dhtTempVal'),
  dhtHumVal: document.getElementById('dhtHumVal'),
  dhtComfortVal: document.getElementById('dhtComfortVal'),
  dhtHeatIndexVal: document.getElementById('dhtHeatIndexVal'),

  // BMP180 Card
  bmpSticker: document.getElementById('bmpSticker'),
  bmpEmoji: document.getElementById('bmpEmoji'),
  bmpStickerText: document.getElementById('bmpStickerText'),
  bmpArcMeter: document.getElementById('bmpArcMeter'),
  bmpArcVal: document.getElementById('bmpArcVal'),
  bmpPressureVal: document.getElementById('bmpPressureVal'),
  bmpTempVal: document.getElementById('bmpTempVal'),
  bmpAltVal: document.getElementById('bmpAltVal'),
  bmpWeatherVal: document.getElementById('bmpWeatherVal'),

  // Safety Card Elements
  aqiRangeBadge: document.getElementById('aqiRangeBadge'),
  safetyThresholdSlider: document.getElementById('safetyThresholdSlider'),
  currentThreshVal: document.getElementById('currentThreshVal'),
  audioSirenStatus: document.getElementById('audioSirenStatus'),
  resetLimitsBtn: document.getElementById('resetLimitsBtn'),
  saveLimitsBtn: document.getElementById('saveLimitsBtn'),

  // Emoji Scale Items
  emojiStickers: [
    document.getElementById('emojiSticker1'),
    document.getElementById('emojiSticker2'),
    document.getElementById('emojiSticker3'),
    document.getElementById('emojiSticker4'),
    document.getElementById('emojiSticker5')
  ],

  // Bottom Chips
  bottomStationPill: document.getElementById('bottomStationPill'),
  bottomWifiPill: document.getElementById('bottomWifiPill')
};

// Mini Spline Charts
let chartMq2 = null;
let chartDht = null;
let chartBmp = null;

function initMiniCharts() {
  const commonOptions = {
    responsive: true,
    maintainAspectRatio: false,
    plugins: {
      legend: { display: false },
      tooltip: {
        backgroundColor: '#1e293b',
        titleFont: { family: "'Plus Jakarta Sans', sans-serif", size: 10 },
        bodyFont: { family: "'JetBrains Mono', monospace", size: 11 },
        padding: 6,
        displayColors: false
      }
    },
    scales: {
      x: {
        grid: { display: false },
        ticks: { display: false }
      },
      y: {
        grid: {
          color: '#f1f5f9',
          borderDash: [3, 3]
        },
        ticks: { display: false }
      }
    },
    elements: {
      point: {
        radius: 3,
        hoverRadius: 5
      }
    }
  };

  // 1. MQ-2 Spline Chart
  const ctxMq2 = document.getElementById('mq2MiniChart').getContext('2d');
  chartMq2 = new Chart(ctxMq2, {
    type: 'line',
    data: {
      labels: [],
      datasets: [{
        data: [],
        borderColor: '#10b981',
        backgroundColor: 'rgba(16, 185, 129, 0.08)',
        borderWidth: 2.2,
        tension: 0.4,
        fill: true,
        pointBackgroundColor: '#10b981'
      }]
    },
    options: commonOptions
  });

  // 2. DHT11 Spline Chart
  const ctxDht = document.getElementById('dhtMiniChart').getContext('2d');
  chartDht = new Chart(ctxDht, {
    type: 'line',
    data: {
      labels: [],
      datasets: [{
        data: [],
        borderColor: '#06b6d4',
        backgroundColor: 'rgba(6, 182, 212, 0.08)',
        borderWidth: 2.2,
        tension: 0.4,
        fill: true,
        pointBackgroundColor: '#06b6d4'
      }]
    },
    options: commonOptions
  });

  // 3. BMP180 Spline Chart
  const ctxBmp = document.getElementById('bmpMiniChart').getContext('2d');
  chartBmp = new Chart(ctxBmp, {
    type: 'line',
    data: {
      labels: [],
      datasets: [{
        data: [],
        borderColor: '#8b5cf6',
        backgroundColor: 'rgba(139, 92, 246, 0.08)',
        borderWidth: 2.2,
        tension: 0.4,
        fill: true,
        pointBackgroundColor: '#8b5cf6'
      }]
    },
    options: commonOptions
  });
}

// Web Audio Siren Synthesizer
let audioCtx = null;
let sirenInterval = null;

function initAudio() {
  if (!audioCtx) {
    const AudioContext = window.AudioContext || window.webkitAudioContext;
    if (AudioContext) audioCtx = new AudioContext();
  }
}

function startSirenSound() {
  if (!state.soundEnabled || state.isAlarmMuted) return;
  initAudio();
  if (!audioCtx || sirenInterval) return;

  let highTone = false;
  const beep = () => {
    if (!state.soundEnabled || state.isAlarmMuted || !state.alarmActive) {
      stopSirenSound();
      return;
    }
    try {
      const osc = audioCtx.createOscillator();
      const gain = audioCtx.createGain();
      osc.type = 'sine';
      osc.frequency.setValueAtTime(highTone ? 780 : 540, audioCtx.currentTime);
      gain.gain.setValueAtTime(0.12, audioCtx.currentTime);
      gain.gain.exponentialRampToValueAtTime(0.01, audioCtx.currentTime + 0.25);
      osc.connect(gain);
      gain.connect(audioCtx.destination);
      osc.start();
      osc.stop(audioCtx.currentTime + 0.28);
      highTone = !highTone;
    } catch (e) {
      console.warn('Audio play error:', e);
    }
  };

  beep();
  sirenInterval = setInterval(beep, 450);
}

function stopSirenSound() {
  if (sirenInterval) {
    clearInterval(sirenInterval);
    sirenInterval = null;
  }
}

// Update Arc Gauge SVG Meter (Arc length = ~110px)
function setArcProgress(element, percentage) {
  const arcLength = 110;
  const pct = Math.min(100, Math.max(0, percentage));
  const offset = arcLength - (arcLength * (pct / 100));
  element.style.strokeDashoffset = offset;
}

// Process Real Sensor Data & Update Minimalist UI
function processSensorData(data) {
  const gas = Number(data.gasRaw) || 0;
  const gasVoltage = data.gasVoltage !== undefined ? Number(data.gasVoltage) : (gas * 3.3 / 4095.0);
  const dhtTemp = Number(data.dhtTemp) || 25.0;
  const humidity = Number(data.humidity) || 45.0;
  const pressure = Number(data.pressure) || 1013.25;
  const bmpTemp = Number(data.bmpTemp) || 24.8;
  const rssi = data.wifiRssi !== undefined ? `${data.wifiRssi} dBm` : '-55 dBm';

  // Calculate Normalized AQI (0 to 300 scale)
  let aqi = Math.round((gas / 4095.0) * 250);
  if (aqi < 15) aqi = 15;

  // Append history for mini charts
  const timeStr = new Date().toLocaleTimeString([], { hour: '2-digit', minute: '2-digit', second: '2-digit' });
  state.history.labels.push(timeStr);
  state.history.mq2.push(gas);
  state.history.dhtTemp.push(dhtTemp);
  state.history.bmpPressure.push(pressure);

  if (state.history.labels.length > state.maxHistory) {
    state.history.labels.shift();
    state.history.mq2.shift();
    state.history.dhtTemp.shift();
    state.history.bmpPressure.shift();
  }

  // 1. Update MQ-2 Card
  el.mq2RawVal.innerText = gas;
  el.mq2VoltVal.innerText = gasVoltage.toFixed(2);
  el.mq2AqiNum.innerText = aqi;
  setArcProgress(el.mq2ArcMeter, (gas / 3500) * 100);

  const isDanger = gas >= state.safetyThreshold;
  const isElevated = gas >= 1100 && gas < state.safetyThreshold;

  // Update MQ-2 Sticker & Colors
  if (isDanger) {
    el.mq2Sticker.className = 'sticker-pill sticker-red';
    el.mq2Emoji.innerText = '🤢';
    el.mq2StickerText.innerText = 'Dangerous';
    el.mq2ThreatVal.innerText = 'HAZARD';
    el.mq2ThreatVal.style.color = 'var(--color-red)';
    el.mq2TrendDot.innerText = '● Spike!';
    el.mq2TrendDot.style.color = 'var(--color-red)';
    setActiveEmojiIndex(4); // Dangerous
  } else if (isElevated) {
    el.mq2Sticker.className = 'sticker-pill sticker-yellow';
    el.mq2Emoji.innerText = '😐';
    el.mq2StickerText.innerText = 'Moderate';
    el.mq2ThreatVal.innerText = 'ELEVATED';
    el.mq2ThreatVal.style.color = 'var(--color-yellow-text)';
    el.mq2TrendDot.innerText = '● Rising';
    el.mq2TrendDot.style.color = 'var(--color-yellow)';
    setActiveEmojiIndex(2); // Moderate
  } else {
    el.mq2Sticker.className = 'sticker-pill sticker-green';
    el.mq2Emoji.innerText = '😇';
    el.mq2StickerText.innerText = 'Very Good';
    el.mq2ThreatVal.innerText = 'CLEAN';
    el.mq2ThreatVal.style.color = 'var(--color-green)';
    el.mq2TrendDot.innerText = '● Stable';
    el.mq2TrendDot.style.color = 'var(--color-green)';
    setActiveEmojiIndex(0); // Very Good
  }

  // 2. Update DHT11 Card
  if (isNaN(dhtTemp) || isNaN(humidity)) {
    el.dhtSticker.className = 'sticker-pill sticker-yellow';
    el.dhtEmoji.innerText = '⚠️';
    el.dhtStickerText.innerText = 'Check Wire';
  } else {
    el.dhtTempVal.innerText = dhtTemp.toFixed(1);
    el.dhtHumVal.innerText = humidity.toFixed(0);
    el.dhtArcTemp.innerText = dhtTemp.toFixed(1);
    setArcProgress(el.dhtArcMeter, (dhtTemp / 45) * 100);

    // Heat index approximation
    const heatIndex = dhtTemp + (0.5555 * ((6.11 * Math.exp(5417.7530 * (1/273.16 - 1/(273.15 + dhtTemp)))) * (humidity/100) - 10));
    el.dhtHeatIndexVal.innerText = heatIndex.toFixed(1);

    if (dhtTemp > 38) {
      el.dhtSticker.className = 'sticker-pill sticker-orange';
      el.dhtEmoji.innerText = '🥵';
      el.dhtStickerText.innerText = 'High Heat';
      el.dhtComfortVal.innerText = 'Hot';
      el.dhtComfortVal.style.color = 'var(--color-orange)';
    } else if (humidity < 30) {
      el.dhtSticker.className = 'sticker-pill sticker-yellow';
      el.dhtEmoji.innerText = '🌵';
      el.dhtStickerText.innerText = 'Dry Air';
      el.dhtComfortVal.innerText = 'Dry';
    } else {
      el.dhtSticker.className = 'sticker-pill sticker-green';
      el.dhtEmoji.innerText = '😊';
      el.dhtStickerText.innerText = 'Comfortable';
      el.dhtComfortVal.innerText = 'Optimal';
      el.dhtComfortVal.style.color = 'var(--color-green)';
    }
  }

  // 3. Update BMP180 Card
  if (data.bmpAvailable === false || pressure <= 0) {
    el.bmpSticker.className = 'sticker-pill sticker-yellow';
    el.bmpEmoji.innerText = '🔌';
    el.bmpStickerText.innerText = 'Offline';
    el.bmpPressureVal.innerText = '--';
    el.bmpTempVal.innerText = '--';
    el.bmpAltVal.innerText = '--';
    el.bmpWeatherVal.innerText = 'Standby';
    el.bmpArcVal.innerText = '--';
  } else {
    el.bmpSticker.className = 'sticker-pill sticker-green';
    el.bmpEmoji.innerText = '🌤️';
    el.bmpStickerText.innerText = 'Baro Active';
    el.bmpPressureVal.innerText = pressure.toFixed(1);
    el.bmpTempVal.innerText = bmpTemp.toFixed(1);
    el.bmpArcVal.innerText = Math.round(pressure);
    
    // Altitude formula
    const alt = 44330.0 * (1.0 - Math.pow(pressure / 1013.25, 0.1903));
    el.bmpAltVal.innerText = `${Math.round(alt)} m`;
    el.bmpWeatherVal.innerText = pressure > 1015 ? 'Fair' : (pressure < 1000 ? 'Storm' : 'Stable');
    setArcProgress(el.bmpArcMeter, ((pressure - 950) / 100) * 100);
  }

  // 4. Update Hero Greeting & Alerts
  if (isDanger) {
    state.alarmActive = true;
    el.alertBanner.classList.add('active');
    el.alertTitle.innerText = `CRITICAL GAS SPIKE: ${gas} ADC`;
    el.alertDesc.innerText = `Levels crossed safety threshold (${state.safetyThreshold} ADC). Ventilate room!`;
    el.heroStatusWord.innerText = 'Hazard Detected!';
    el.heroStatusWord.style.color = 'var(--color-red)';
    el.bottomStationPill.className = 'sticker-chip-pill sticker-red';
    el.bottomStationPill.innerText = '🤢 Hazard Alert';
    startSirenSound();
  } else {
    state.alarmActive = false;
    el.alertBanner.classList.remove('active');
    stopSirenSound();
    el.heroStatusWord.innerText = isElevated ? 'Moderate Air' : 'Clean & Optimal';
    el.heroStatusWord.style.color = isElevated ? 'var(--color-yellow)' : 'var(--color-green)';
    if (el.bottomStationPill) {
      el.bottomStationPill.className = 'sticker-chip-pill sticker-green';
      el.bottomStationPill.innerText = '😇 Optimal Clean';
    }
  }

  if (el.bottomWifiPill) el.bottomWifiPill.innerText = `WiFi RSSI: ${rssi}`;

  // Update Mini Spline Charts
  updateMiniCharts();
}

function setActiveEmojiIndex(index) {
  el.emojiStickers.forEach((st, i) => {
    st.classList.toggle('active', i === index);
  });
}

function updateMiniCharts() {
  if (!chartMq2 || !chartDht || !chartBmp) return;

  // MQ-2 Chart
  chartMq2.data.labels = state.history.labels;
  chartMq2.data.datasets[0].data = state.history.mq2;
  const isDanger = (state.history.mq2[state.history.mq2.length - 1] || 0) >= state.safetyThreshold;
  chartMq2.data.datasets[0].borderColor = isDanger ? '#ef4444' : '#10b981';
  chartMq2.data.datasets[0].pointBackgroundColor = isDanger ? '#ef4444' : '#10b981';
  chartMq2.update('none');

  // DHT11 Chart
  chartDht.data.labels = state.history.labels;
  chartDht.data.datasets[0].data = state.history.dhtTemp;
  chartDht.update('none');

  // BMP180 Chart
  chartBmp.data.labels = state.history.labels;
  chartBmp.data.datasets[0].data = state.history.bmpPressure;
  chartBmp.update('none');
}

// Network Fetching with Auto Simulation Fallback
let demoStep = 0;
function generateDemoData() {
  demoStep++;
  const baseGas = 520 + Math.sin(demoStep / 3) * 120 + Math.random() * 30;
  // periodic spike every 25 ticks
  const spike = (demoStep % 24 > 19) ? 1400 : 0;
  const gasRaw = Math.round(baseGas + spike);

  return {
    gasRaw: gasRaw,
    gasVoltage: (gasRaw * 3.3 / 4095.0),
    dhtTemp: 25.1 + Math.sin(demoStep / 4) * 0.8,
    humidity: 46 + Math.cos(demoStep / 5) * 4,
    bmpAvailable: true,
    bmpTemp: 24.9 + Math.sin(demoStep / 4) * 0.6,
    pressure: 1014.2 + Math.sin(demoStep / 8) * 1.2,
    uptimeSec: demoStep * 2,
    wifiRssi: -58
  };
}

async function fetchFromEsp32() {
  if (state.isDemoMode) {
    const data = generateDemoData();
    processSensorData(data);
    setConnectionState('online', 'Demo Simulator');
    return;
  }

  const endpoint = `http://${state.espIp}/api/data`;

  try {
    const controller = new AbortController();
    const timeoutId = setTimeout(() => controller.abort(), 2000);

    const res = await fetch(endpoint, { signal: controller.signal });
    clearTimeout(timeoutId);

    if (!res.ok) throw new Error(`HTTP ${res.status}`);
    const data = await res.json();
    if (!data || !Number.isFinite(Number(data.gasRaw))) {
      throw new Error('Invalid sensor payload: gasRaw is missing');
    }

    setConnectionState('online', `ESP32 (${state.espIp})`);
    processSensorData(data);
  } catch (err) {
    console.warn(`Could not reach ESP32 at ${endpoint}:`, err.message);
    setConnectionState('offline', `Offline (${state.espIp})`);

    // Auto-fallback to demo simulation so user always has smooth graphs
    if (!state.hasAutoFailed) {
      state.hasAutoFailed = true;
      console.info('Switching to Demo Mode preview.');
      enableDemoMode();
    }
  } finally {
    // AbortController timers must not remain alive after a completed request.
    // The timeout is cleared in the success path and aborting is harmless here.
  }
}

function setConnectionState(status, text) {
  if (el.connStatusText) el.connStatusText.innerText = text;
  if (el.statusDot) {
    if (status === 'online') {
      el.statusDot.className = 'dot online';
    } else {
      el.statusDot.className = 'dot offline';
    }
  }
}

function enableDemoMode() {
  state.isDemoMode = true;
  el.demoModeBtn.classList.add('active');
  el.demoIcon.innerText = '🧪';
  el.demoModeBtn.innerHTML = '<span>🧪</span> Demo: ON';
}

function disableDemoMode() {
  state.isDemoMode = false;
  el.demoModeBtn.classList.remove('active');
  el.demoModeBtn.innerHTML = '<span>🧪</span> Demo Mode';
}

// Event Listeners
function setupEvents() {
  // IP Connection Button
  el.connectBtn.addEventListener('click', () => {
    let rawIp = el.espIpInput.value.trim();
    // Clean up if user typed http:// or trailing slashes
    rawIp = rawIp.replace(/^https?:\/\//i, '').replace(/\/.*$/, '').trim();
    if (rawIp && /^[a-z0-9.:-]+$/i.test(rawIp)) {
      state.espIp = rawIp;
      el.espIpInput.value = rawIp;
      localStorage.setItem('esp32_ip', rawIp);
      disableDemoMode();
      fetchFromEsp32();
    } else {
      setConnectionState('offline', 'Enter a valid ESP32 host');
    }
  });

  el.espIpInput.addEventListener('keypress', (e) => {
    if (e.key === 'Enter') el.connectBtn.click();
  });

  // Sound Bell Toggle
  el.soundToggleBtn.addEventListener('click', () => {
    state.soundEnabled = !state.soundEnabled;
    el.soundIcon.innerText = state.soundEnabled ? '🔔' : '🔕';
    el.audioSirenStatus.innerText = state.soundEnabled ? 'Enabled' : 'Muted';
    el.audioSirenStatus.className = state.soundEnabled ? 'green-text' : '';
    if (!state.soundEnabled) stopSirenSound();
  });

  // Demo Mode Toggle
  el.demoModeBtn.addEventListener('click', () => {
    if (state.isDemoMode) disableDemoMode();
    else enableDemoMode();
    fetchFromEsp32();
  });

  // Mute Banner Action
  el.dismissAlertBtn.addEventListener('click', () => {
    state.isAlarmMuted = true;
    stopSirenSound();
    el.alertBanner.classList.remove('active');
    setTimeout(() => { state.isAlarmMuted = false; }, 45000); // unmute after 45s
  });

  // Safety Rainbow Slider
  el.safetyThresholdSlider.addEventListener('input', (e) => {
    state.safetyThreshold = Number(e.target.value);
    el.currentThreshVal.innerText = `${state.safetyThreshold} ADC`;
    el.aqiRangeBadge.innerText = `Limit: ${state.safetyThreshold}`;
    localStorage.setItem('breatheair_threshold', String(state.safetyThreshold));
  });

  // Reset Limits
  el.resetLimitsBtn.addEventListener('click', () => {
    state.safetyThreshold = 1800;
    el.safetyThresholdSlider.value = 1800;
    el.currentThreshVal.innerText = '1800 ADC';
    el.aqiRangeBadge.innerText = 'Safe: < 50';
    localStorage.setItem('breatheair_threshold', '1800');
  });

  // Apply Limits feedback
  el.saveLimitsBtn.addEventListener('click', () => {
    localStorage.setItem('breatheair_threshold', String(state.safetyThreshold));
    el.saveLimitsBtn.innerText = '✓ Saved!';
    setTimeout(() => { el.saveLimitsBtn.innerText = 'Apply Limits'; }, 1500);
  });

  // Emoji Sticker item clicks
  el.emojiStickers.forEach((st, idx) => {
    st.addEventListener('click', () => {
      setActiveEmojiIndex(idx);
    });
  });
}

// Initializer
function init() {
  el.espIpInput.value = state.espIp;
  el.safetyThresholdSlider.value = state.safetyThreshold;
  el.currentThreshVal.innerText = `${state.safetyThreshold} ADC`;
  el.aqiRangeBadge.innerText = `Limit: ${state.safetyThreshold}`;
  initMiniCharts();
  setupEvents();
  fetchFromEsp32();
  state.pollTimer = setInterval(fetchFromEsp32, state.pollIntervalMs);
}

document.addEventListener('DOMContentLoaded', init);
