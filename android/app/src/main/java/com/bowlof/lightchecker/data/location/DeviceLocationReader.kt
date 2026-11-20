package com.bowlof.lightchecker.data.location

import android.annotation.SuppressLint
import android.content.Context
import android.location.Address
import android.location.Geocoder
import android.os.Build
import androidx.annotation.RequiresApi
import com.bowlof.lightchecker.domain.location.DeviceLocationProvider
import com.bowlof.lightchecker.domain.model.DeviceLocation
import com.google.android.gms.location.LocationServices
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.util.Locale
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.coroutines.resume
import kotlin.time.Duration.Companion.milliseconds

@Singleton
class DeviceLocationReader @Inject constructor(
    @ApplicationContext private val context: Context,
) : DeviceLocationProvider {

    private val fused by lazy { LocationServices.getFusedLocationProviderClient(context) }

    @SuppressLint("MissingPermission")
    override suspend fun getLastLocationOrNull(): DeviceLocation? = withContext(Dispatchers.IO) {
        val loc = runCatching { fused.lastLocation.await() }.getOrNull() ?: return@withContext null
        val addresses = if (!Geocoder.isPresent()) {
            null
        } else {
            val geocoder = Geocoder(context, Locale.forLanguageTag("uk"))
            runCatching {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    withTimeoutOrNull(GEOCODE_TIMEOUT_MS.milliseconds) {
                        geocoder.getSingleAddressAsync(loc.latitude, loc.longitude)
                    }
                } else {
                    @Suppress("DEPRECATION")
                    geocoder.getFromLocation(loc.latitude, loc.longitude, 1)
                }
            }.getOrNull()
        }
        val first = addresses?.firstOrNull()
        val locality = first?.locality ?: first?.subAdminArea ?: first?.adminArea
        DeviceLocation(loc.latitude, loc.longitude, locality)
    }

    @RequiresApi(Build.VERSION_CODES.TIRAMISU)
    private suspend fun Geocoder.getSingleAddressAsync(
        latitude: Double,
        longitude: Double,
    ): List<Address>? = suspendCancellableCoroutine { cont ->
        getFromLocation(
            latitude,
            longitude,
            1,
            object : Geocoder.GeocodeListener {
                override fun onGeocode(addresses: MutableList<Address>) {
                    if (cont.isActive) cont.resume(addresses)
                }

                override fun onError(errorMessage: String?) {
                    if (cont.isActive) cont.resume(null)
                }
            },
        )
    }

    private companion object {
        const val GEOCODE_TIMEOUT_MS = 5_000L
    }
}
