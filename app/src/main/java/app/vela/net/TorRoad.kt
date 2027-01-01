package app.vela.net

import android.app.Service
import android.content.Intent
import android.net.ConnectivityManager
import android.net.Network
import android.os.Binder
import android.os.IBinder
import android.os.Parcel

/**
 * Lives in Tor's process (`:tor`) and says which network the connections take that Tor opens from now
 * on ([TorLink.take]). Only from inside a process can its network be chosen, and Tor has no setting
 * for it.
 */
class TorRoad : Service() {
    override fun onBind(intent: Intent?): IBinder = object : Binder() {
        override fun onTransact(code: Int, data: Parcel, reply: Parcel?, flags: Int): Boolean {
            if (code != TAKE) return super.onTransact(code, data, reply, flags)
            val network = if (data.readInt() == 1) Network.CREATOR.createFromParcel(data) else null
            val ok = getSystemService(ConnectivityManager::class.java).bindProcessToNetwork(network)
            reply?.writeInt(if (ok) 1 else 0)
            return true
        }
    }

    companion object {
        private const val TAKE = IBinder.FIRST_CALL_TRANSACTION

        /** Null is the phone's own network. False when Android refused, as for a network that is gone. */
        fun take(road: IBinder, network: Network?): Boolean {
            val data = Parcel.obtain()
            val reply = Parcel.obtain()
            return try {
                data.writeInt(if (network != null) 1 else 0)
                network?.writeToParcel(data, 0)
                road.transact(TAKE, data, reply, 0) && reply.readInt() == 1
            } finally {
                data.recycle()
                reply.recycle()
            }
        }
    }
}
