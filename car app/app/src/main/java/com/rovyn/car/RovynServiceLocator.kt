package com.rovyn.car

import android.content.Context
import com.rovyn.car.data.db.RovynDatabase
import com.rovyn.car.data.repo.LocationRepository
import com.rovyn.car.data.repo.TripRepository
import com.rovyn.car.platform.HealthMonitor

/** Manual dependency graph for the Car App. Created once per process. */
class RovynServiceLocator private constructor(context: Context) {
    val database = RovynDatabase.create(context)
    val locations = LocationRepository(database.locationDao())
    val trips = TripRepository(database.tripDao(), database.locationDao())
    val trustedOwners = database.trustedOwnerDao()
    val security = database.securityDao()
    val health = HealthMonitor(context.applicationContext)
    val api by lazy { com.rovyn.car.api.CarApiServer(context.applicationContext) }
    val relay by lazy { com.rovyn.car.api.CarRelayClient(context.applicationContext) }

    companion object {
        @Volatile
        private var instance: RovynServiceLocator? = null

        fun get(context: Context): RovynServiceLocator =
            instance ?: synchronized(this) {
                instance ?: RovynServiceLocator(context.applicationContext).also { instance = it }
            }
    }
}
