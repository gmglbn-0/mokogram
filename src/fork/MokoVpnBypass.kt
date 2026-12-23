package dev.mokogram

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.NetworkRequest
import android.os.Build
import org.thunderdog.challegram.unsorted.Settings

/**
 * Automatically disables Telegram proxy while an Android system VPN is active,
 * and restores the proxy once the VPN disconnects.
 */
object MokoVpnBypass {
  @Volatile
  private var initialized = false

  @Volatile
  private var disabledByVpn = false

  @Volatile
  private var appContext: Context? = null

  @JvmStatic
  fun init(context: Context) {
    val app = context.applicationContext
    appContext = app
    if (initialized || Build.VERSION.SDK_INT < Build.VERSION_CODES.N) return
    initialized = true

    val cm = app.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager ?: return
    val request = NetworkRequest.Builder()
      .addTransportType(NetworkCapabilities.TRANSPORT_VPN)
      .removeCapability(NetworkCapabilities.NET_CAPABILITY_NOT_VPN)
      .build()

    try {
      cm.registerNetworkCallback(request, object : ConnectivityManager.NetworkCallback() {
        override fun onAvailable(network: Network) {
          applyState(app, vpnActive = true)
        }

        override fun onLost(network: Network) {
          applyState(app, vpnActive = isVpnActive(cm))
        }
      })
      applyState(app, vpnActive = isVpnActive(cm))
    } catch (_: Throwable) {
      // Ignore if system restricts network callbacks
    }
  }

  @JvmStatic
  fun refresh(context: Context) {
    val app = context.applicationContext
    if (!initialized) {
      init(app)
      return
    }
    val cm = app.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager ?: return
    applyState(app, vpnActive = isVpnActive(cm))
  }

  private fun isVpnActive(cm: ConnectivityManager): Boolean {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.M) return false
    return try {
      @Suppress("DEPRECATION")
      cm.allNetworks.any { net ->
        cm.getNetworkCapabilities(net)?.hasTransport(NetworkCapabilities.TRANSPORT_VPN) == true
      }
    } catch (_: Throwable) {
      false
    }
  }

  @Synchronized
  private fun applyState(context: Context, vpnActive: Boolean) {
    val enabled = MokoPrefs.isVpnBypassProxyEnabled(context)
    if (!enabled) {
      if (disabledByVpn) {
        disabledByVpn = false
        Settings.instance().setProxySetting(Settings.PROXY_FLAG_ENABLED, true)
      }
      return
    }

    if (vpnActive) {
      if (Settings.instance().getEffectiveProxyId() != Settings.PROXY_ID_NONE) {
        disabledByVpn = true
        Settings.instance().disableProxy()
      }
    } else if (disabledByVpn) {
      disabledByVpn = false
      Settings.instance().setProxySetting(Settings.PROXY_FLAG_ENABLED, true)
    }
  }
}
