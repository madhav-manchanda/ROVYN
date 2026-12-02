package com.rovyn.car.platform

import android.Manifest
import android.annotation.SuppressLint
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.IBinder
import android.os.Looper
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import com.google.android.gms.location.LocationCallback
import com.google.android.gms.location.Granularity
import com.google.android.gms.location.LocationRequest
import com.google.android.gms.location.LocationResult
import com.google.android.gms.location.LocationServices
import com.google.android.gms.location.Priority
import com.rovyn.car.RovynServiceLocator
import com.rovyn.car.domain.trip.LocationSample
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.isActive
import kotlinx.coroutines.channels.Channel
import android.media.AudioRecord
import android.media.AudioFormat
import android.media.MediaRecorder
import android.app.PendingIntent

/**
 * User-visible foreground service for ongoing trip/location recording and explicitly approved audio.
 * Permission is checked before every start;
 * if it is revoked the service stops itself and reports PermissionMissing through the repository.
 */
class LocationTrackingService : Service() {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private lateinit var callback: LocationCallback
    private var lastRetentionPruneMillis = 0L
    private var lastTripRebuildMillis = 0L
    private var fallbackListener: LocationListener? = null
    @Volatile private var audioSessionId: String? = null
    @Volatile private var audioRecord: AudioRecord? = null
    private var audioJob: kotlinx.coroutines.Job? = null
    private val locationQueue = Channel<LocationSample>(Channel.UNLIMITED)
    private var locationWorker: kotlinx.coroutines.Job? = null
    private lateinit var sensorManager: SensorManager
    private var motionSensor: Sensor? = null
    private var significantMotionSensor: Sensor? = null
    private var accelerometerFallback = false
    private var gravity = floatArrayOf(0f, 0f, 0f)
    private var motionSamples = 0
    private var motionLikelyUntil = 0L
    private var motionMode: Boolean? = null
    private var lastSpeedMotionAt = 0L

    private val motionListener = object : SensorEventListener {
        override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) = Unit
        override fun onSensorChanged(event: SensorEvent) {
            val values = event.values
            val linearMagnitude = if (accelerometerFallback) {
                val alpha = 0.8f
                for (index in 0..2) gravity[index] = alpha * gravity[index] + (1f - alpha) * values[index]
                kotlin.math.sqrt((0..2).sumOf { index -> ((values[index] - gravity[index]).toDouble()).let { it * it } }).toFloat()
            } else kotlin.math.sqrt((0..2).sumOf { index -> values[index].toDouble() * values[index] }).toFloat()
            val now = android.os.SystemClock.elapsedRealtime()
            if (linearMagnitude >= MOTION_ACCELERATION_THRESHOLD) motionSamples++ else motionSamples = (motionSamples - 1).coerceAtLeast(0)
            if (motionSamples >= MOTION_REQUIRED_SAMPLES) {
                motionLikelyUntil = now + MOTION_HOLD_MILLIS
                motionSamples = 0
            }
            if (motionMode != shouldUseLiveInterval()) startUpdates()
        }
    }

    private val significantMotionListener = object : android.hardware.TriggerEventListener() {
        override fun onTrigger(event: android.hardware.TriggerEvent?) {
            motionLikelyUntil = android.os.SystemClock.elapsedRealtime() + MOTION_HOLD_MILLIS
            motionSamples = MOTION_REQUIRED_SAMPLES
            startUpdates()
            armSignificantMotionSensor()
        }
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (!hasLocationPermission(this)) {
            stopSelf()
            return START_NOT_STICKY
        }
        ensureChannel()
        ensureMotionSensor()
        if (intent?.action == ACTION_AUDIO_STOP) {
            stopLiveAudio()
            return START_STICKY
        }
        updateForeground(audioSessionId != null)
        if (intent?.action == ACTION_AUDIO_START) startLiveAudio(intent.getStringExtra(EXTRA_AUDIO_SESSION))
        isRunning = true
        val services = RovynServiceLocator.get(this)
        services.api.start()
        services.relay.start(scope)
        scope.launch { runCatching { services.relay.publishPairingCode(services.api.pairingDisplay.value.code, services.api.pairingDisplay.value.expiresAtMillis) } }
        if (locationWorker == null) {
            locationWorker = scope.launch {
                for (sample in locationQueue) {
                    var retryMillis = LOCATION_WRITE_RETRY_INITIAL_MILLIS
                    while (isActive) {
                        try {
                            processLocation(sample)
                            break
                        } catch (_: Exception) {
                            kotlinx.coroutines.delay(retryMillis)
                            retryMillis = (retryMillis * 2).coerceAtMost(LOCATION_WRITE_RETRY_MAX_MILLIS)
                        }
                    }
                }
            }
        }
        startUpdates()
        return START_STICKY
    }

    private fun startLiveAudio(sessionId: String?) {
        if (sessionId.isNullOrBlank() || audioSessionId == sessionId) return
        val api = RovynServiceLocator.get(this).api
        val request = api.audioRequest.value?.takeIf { it.sessionId == sessionId && it.status == "approved" } ?: return
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            api.setAudioStatus(sessionId, "failed")
            return
        }
        audioSessionId = sessionId
        if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.Q) {
            startForeground(NOTIFICATION_ID, buildNotification(true), audioForegroundServiceType())
        } else startForeground(NOTIFICATION_ID, buildNotification(true))
        audioJob?.cancel()
        audioJob = scope.launch {
            var relay: com.rovyn.car.api.CarAudioSocket? = null
            try {
                relay = RovynServiceLocator.get(this@LocationTrackingService).relay.openAudio(sessionId, request.ownerKey)
                val minBuffer = AudioRecord.getMinBufferSize(AUDIO_RATE, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT)
                check(minBuffer > 0) { "Microphone is unavailable" }
                val record = AudioRecord(MediaRecorder.AudioSource.MIC, AUDIO_RATE, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT, maxOf(minBuffer, AUDIO_FRAME_BYTES * 4))
                check(record.state == AudioRecord.STATE_INITIALIZED) { "Microphone could not start" }
                audioRecord = record
                record.startRecording()
                api.setAudioStatus(sessionId, "active")
                while (isActive && audioSessionId == sessionId && api.audioRequest.value?.status in setOf("approved", "active")) {
                    val frame = ByteArray(AUDIO_FRAME_BYTES)
                    val count = record.read(frame, 0, frame.size)
                    if (count > 0) relay.sendPcm(if (count == frame.size) frame else frame.copyOf(count))
                }
                if (api.audioRequest.value?.status != "stopped") api.setAudioStatus(sessionId, "complete")
            } catch (_: Exception) {
                if (api.audioRequest.value?.status != "stopped") api.setAudioStatus(sessionId, "failed")
            } finally {
                runCatching { audioRecord?.stop() }; runCatching { audioRecord?.release() }; audioRecord = null
                relay?.close()
                audioSessionId = null
                updateForeground(false)
            }
        }
    }

    private fun stopLiveAudio() {
        audioSessionId?.let { RovynServiceLocator.get(this).api.stopAudio(it) }
        audioSessionId = null
        audioJob?.cancel(); audioJob = null
        runCatching { audioRecord?.stop() }; runCatching { audioRecord?.release() }; audioRecord = null
        updateForeground(false)
    }

    @SuppressLint("MissingPermission")
    private fun startUpdates() {
        if (::callback.isInitialized) LocationServices.getFusedLocationProviderClient(this).removeLocationUpdates(callback)
        fallbackListener?.let { getSystemService(LocationManager::class.java)?.removeUpdates(it) }
        fallbackListener = null
        callback = object : LocationCallback() {
            override fun onLocationResult(result: LocationResult) {
                result.locations.sortedBy { it.time }.forEach(::recordLocation)
            }
        }
        val profile = getSharedPreferences(PREFERENCES, MODE_PRIVATE).getString(TRACKING_PROFILE, "Parked")
        val moving = shouldUseLiveInterval()
        motionMode = moving
        val interval = if (moving) LIVE_INTERVAL_MILLIS else when (profile) {
            "Driving" -> INTERVAL_MILLIS
            "Security" -> 10_000L
            "Low power" -> 60_000L
            else -> 30_000L
        }
        val request = LocationRequest.Builder(Priority.PRIORITY_HIGH_ACCURACY, interval)
            .setGranularity(if (ContextCompat.checkSelfPermission(this, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED)
                Granularity.GRANULARITY_FINE else Granularity.GRANULARITY_PERMISSION_LEVEL)
            .setMinUpdateIntervalMillis(minOf(if (moving) LIVE_MIN_INTERVAL_MILLIS else MIN_INTERVAL_MILLIS, interval))
            .setMinUpdateDistanceMeters(0f)
            .setMaxUpdateDelayMillis(0L)
            .setWaitForAccurateLocation(true)
            .build()
        runCatching {
            LocationServices.getFusedLocationProviderClient(this)
                .requestLocationUpdates(request, callback, Looper.getMainLooper())
                .addOnFailureListener { startFallbackLocationUpdates() }
        }.onFailure { startFallbackLocationUpdates() }
    }

    private fun recordLocation(loc: Location) {
        if (!hasLocationPermission(this)) {
            stopSelf()
            return
        }
        val sample = LocationSample(
            timeMillis = loc.time,
            latitude = loc.latitude,
            longitude = loc.longitude,
            accuracyMeters = loc.accuracy,
            speedMps = if (loc.hasSpeed()) loc.speed else null,
            altitudeMeters = if (loc.hasAltitude()) loc.altitude else null
        )
        if (loc.hasSpeed() && loc.speed >= VEHICLE_MOTION_SPEED_MPS) {
            lastSpeedMotionAt = android.os.SystemClock.elapsedRealtime()
            if (motionMode != true) startUpdates()
        }
        locationQueue.trySend(sample)
    }

    private suspend fun processLocation(sample: LocationSample) {
        val services = RovynServiceLocator.get(this)
        // Persist first so a newly received point is immediately visible on the live event stream.
        services.locations.record(sample)
        recordGeofenceObservation(services.security, sample)
        if (sample.timeMillis - lastRetentionPruneMillis >= RETENTION_CHECK_MILLIS) {
            val cutoff = sample.timeMillis - RETENTION_MILLIS
            services.security.deleteOldEvents(cutoff)
            services.locations.pruneBefore(cutoff)
            services.trips.deleteOlderThan(cutoff)
            lastRetentionPruneMillis = sample.timeMillis
        }
        if (getSharedPreferences(PREFERENCES, MODE_PRIVATE).getBoolean(AUTO_TRIPS, true) &&
            lastTripRebuildMillis == 0L
        ) {
            lastTripRebuildMillis = sample.timeMillis
        } else if (getSharedPreferences(PREFERENCES, MODE_PRIVATE).getBoolean(AUTO_TRIPS, true) &&
            sample.timeMillis - lastTripRebuildMillis >= TRIP_REBUILD_INTERVAL_MILLIS
        ) {
            lastTripRebuildMillis = sample.timeMillis
            scope.launch {
                var retryMillis = TRIP_REBUILD_RETRY_INITIAL_MILLIS
                while (isActive) {
                    try {
                        services.trips.rebuildFrom(sinceMillis = sample.timeMillis - TRIP_LOOKBACK_MILLIS)
                        break
                    } catch (_: Exception) {
                        kotlinx.coroutines.delay(retryMillis)
                        retryMillis = (retryMillis * 2).coerceAtMost(TRIP_REBUILD_RETRY_MAX_MILLIS)
                    }
                }
            }
        }
        services.health.recordFix(sample.timeMillis)
    }

    private fun ensureMotionSensor() {
        if (!::sensorManager.isInitialized) sensorManager = getSystemService(SensorManager::class.java)
        if (motionSensor == null) {
            motionSensor = sensorManager.getDefaultSensor(Sensor.TYPE_LINEAR_ACCELERATION)
            accelerometerFallback = motionSensor == null
            if (accelerometerFallback) motionSensor = sensorManager.getDefaultSensor(Sensor.TYPE_ACCELEROMETER)
            motionSensor?.let { sensorManager.registerListener(motionListener, it, SensorManager.SENSOR_DELAY_NORMAL, android.os.Handler(Looper.getMainLooper())) }
            significantMotionSensor = sensorManager.getDefaultSensor(Sensor.TYPE_SIGNIFICANT_MOTION)
        }
        armSignificantMotionSensor()
    }

    private fun armSignificantMotionSensor() {
        val sensor = significantMotionSensor ?: return
        if (::sensorManager.isInitialized) runCatching { sensorManager.requestTriggerSensor(significantMotionListener, sensor) }
    }

    private fun isMotionLikely(): Boolean = android.os.SystemClock.elapsedRealtime() < motionLikelyUntil
    private fun shouldUseLiveInterval(): Boolean = isMotionLikely() ||
        android.os.SystemClock.elapsedRealtime() - lastSpeedMotionAt < MOTION_HOLD_MILLIS

    @SuppressLint("MissingPermission")
    private fun startFallbackLocationUpdates() {
        if (fallbackListener != null || !hasLocationPermission(this)) return
        val manager = getSystemService(LocationManager::class.java) ?: return
        val listener = LocationListener { location -> recordLocation(location) }
        fallbackListener = listener
        listOf(LocationManager.GPS_PROVIDER, LocationManager.NETWORK_PROVIDER).forEach { provider ->
            runCatching {
                if (manager.isProviderEnabled(provider)) manager.requestLocationUpdates(provider, FALLBACK_INTERVAL_MILLIS, 0f, listener, Looper.getMainLooper())
            }
        }
    }

    override fun onDestroy() {
        isRunning = false
        if (::callback.isInitialized) {
            RovynServiceLocator.get(this).api.stop()
            RovynServiceLocator.get(this).relay.stop()
        }
        if (::callback.isInitialized) {
            LocationServices.getFusedLocationProviderClient(this).removeLocationUpdates(callback)
        }
        fallbackListener?.let { listener ->
            getSystemService(LocationManager::class.java)?.removeUpdates(listener)
        }
        fallbackListener = null
        locationQueue.close()
        if (::sensorManager.isInitialized) {
            sensorManager.unregisterListener(motionListener)
            significantMotionSensor?.let { sensorManager.cancelTriggerSensor(significantMotionListener, it) }
        }
        scope.cancel()
        super.onDestroy()
    }

    private fun ensureChannel() {
        val manager = getSystemService(NotificationManager::class.java)
        if (manager.getNotificationChannel(CHANNEL_ID) == null) {
            manager.createNotificationChannel(
                NotificationChannel(CHANNEL_ID, "Trip recording", NotificationManager.IMPORTANCE_LOW).apply {
                    description = "Shown while ROVYN records location for trips"
                }
            )
        }
    }

    private fun buildNotification(audioActive: Boolean): Notification {
        val stopIntent = PendingIntent.getService(this, 20, Intent(this, LocationTrackingService::class.java).setAction(ACTION_AUDIO_STOP), PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.ic_menu_mylocation)
            .setContentTitle(if (audioActive) "ROVYN live audio is active" else "ROVYN is recording location")
            .setContentText(if (audioActive) "Microphone is streaming live audio · nothing is recorded" else "Trip recording is active on this vehicle device")
            .apply { if (audioActive) addAction(0, "Stop live audio", stopIntent) }
            .setOngoing(true)
            .setSilent(true)
            .build()
    }

    private fun updateForeground(audioActive: Boolean) {
        if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.Q) {
            val type = if (audioActive) audioForegroundServiceType() else android.content.pm.ServiceInfo.FOREGROUND_SERVICE_TYPE_LOCATION
            startForeground(NOTIFICATION_ID, buildNotification(audioActive), type)
        } else startForeground(NOTIFICATION_ID, buildNotification(audioActive))
    }

    private fun audioForegroundServiceType(): Int {
        val location = android.content.pm.ServiceInfo.FOREGROUND_SERVICE_TYPE_LOCATION
        return if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.R) {
            location or android.content.pm.ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE
        } else location
    }

    companion object {
        @Volatile var isRunning: Boolean = false
            private set
        const val CHANNEL_ID = "rovyn_location"
        const val NOTIFICATION_ID = 1001
        const val ACTION_AUDIO_START = "com.rovyn.car.action.AUDIO_START"
        const val ACTION_AUDIO_STOP = "com.rovyn.car.action.AUDIO_STOP"
        const val EXTRA_AUDIO_SESSION = "audio_session_id"
        const val AUDIO_RATE = 16_000
        const val AUDIO_FRAME_BYTES = 640
        const val INTERVAL_MILLIS = 5_000L
        const val LIVE_INTERVAL_MILLIS = 1_000L
        const val LIVE_MIN_INTERVAL_MILLIS = 500L
        const val LOCATION_WRITE_RETRY_INITIAL_MILLIS = 250L
        const val LOCATION_WRITE_RETRY_MAX_MILLIS = 30_000L
        const val TRIP_REBUILD_RETRY_INITIAL_MILLIS = 1_000L
        const val TRIP_REBUILD_RETRY_MAX_MILLIS = 30_000L
        const val MIN_INTERVAL_MILLIS = 2_000L
        const val FALLBACK_INTERVAL_MILLIS = 10_000L
        const val TRIP_LOOKBACK_MILLIS = 4 * 60 * 60 * 1000L
        const val TRIP_REBUILD_INTERVAL_MILLIS = 60_000L
        const val MOTION_ACCELERATION_THRESHOLD = 0.75f
        const val MOTION_REQUIRED_SAMPLES = 4
        const val MOTION_HOLD_MILLIS = 90_000L
        const val VEHICLE_MOTION_SPEED_MPS = 1.2f
        const val PREFERENCES = "rovyn_tracking"
        const val VEHICLE_NAME = "vehicle_name"
        const val TRACKING_PROFILE = "profile"
        const val AUTO_TRIPS = "auto_trips"
        const val TRACKING_ENABLED = "tracking_enabled"
        const val ACTION_RECONFIGURE = "com.rovyn.car.action.RECONFIGURE_TRACKING"
        const val RETENTION_CHECK_MILLIS = 6 * 60 * 60 * 1000L
        const val RETENTION_MILLIS = 30L * 24 * 60 * 60 * 1000

        fun hasLocationPermission(context: Context): Boolean =
            ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED ||
                ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED

        fun start(context: Context) {
            ContextCompat.startForegroundService(context, Intent(context, LocationTrackingService::class.java))
        }

        fun stop(context: Context) {
            context.stopService(Intent(context, LocationTrackingService::class.java))
        }
    }
}
