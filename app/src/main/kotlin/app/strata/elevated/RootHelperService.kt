package app.strata.elevated

import android.content.Intent
import android.os.IBinder
import com.topjohnwu.superuser.ipc.RootService

/** Hosts the file helper in a root process on rooted phones. */
class RootHelperService : RootService() {
    override fun onBind(intent: Intent): IBinder = FileHelperImpl()
}
