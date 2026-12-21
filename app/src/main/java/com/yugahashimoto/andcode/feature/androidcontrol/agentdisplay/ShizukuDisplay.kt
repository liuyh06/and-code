package com.yugahashimoto.andcode.feature.androidcontrol.agentdisplay

import android.content.ComponentName
import android.content.Context
import android.content.ServiceConnection
import android.content.pm.PackageManager
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.ParcelFileDescriptor
import com.yugahashimoto.andcode.BuildConfig
import com.yugahashimoto.andcode.feature.androidcontrol.PrivilegedOperation
import com.yugahashimoto.andcode.runtime.local.LocalRuntimeCommandResult
import kotlinx.coroutines.flow.MutableStateFlow
import rikka.shizuku.Shizuku

/** Application-scoped, separate from agent-editable preferences. */
internal object ShizukuDisplay {
    private const val REQUEST = 584
    private const val ENABLED = "enabled"
    val backend = MutableStateFlow(DisplayBackend.ADB)
    val available = MutableStateFlow(false)
    val failed = MutableStateFlow(false)
    private lateinit var args: Shizuku.UserServiceArgs
    private lateinit var context: Context
    @Volatile private var service: IDisplayService? = null
    private var connection: ServiceConnection? = null

    private val handler by lazy { Handler(Looper.getMainLooper()) }
    private var retries = 0

    fun initialize(app: Context) {
        if (::args.isInitialized) return
        context = app.applicationContext
        args = Shizuku.UserServiceArgs(ComponentName(context, ShizukuDisplayService::class.java))
            .daemon(false).processNameSuffix("display").version(BuildConfig.VERSION_CODE * 10 + 1)
        if (prefs().getBoolean(ENABLED, false)) backend.value = DisplayBackend.WAITING
        Shizuku.addBinderDeadListener {
            available.value = false
            clearConnection()
        }
        Shizuku.addBinderReceivedListenerSticky {
            available.value = true
            if (backend.value != DisplayBackend.ADB) {
                retries = 0
                enable(false)
            }
        }
        Shizuku.addRequestPermissionResultListener { code, grant ->
            if (code == REQUEST && backend.value == DisplayBackend.WAITING) {
                if (grant == PackageManager.PERMISSION_GRANTED) enable(false) else disable()
            }
        }
    }

    private fun prefs() = context.getSharedPreferences("display_shizuku", Context.MODE_PRIVATE)

    fun enable(request: Boolean = true) {
        if (request) retries = 0
        failed.value = false
        backend.value = DisplayBackend.WAITING
        runCatching {
            if (Shizuku.checkSelfPermission() != PackageManager.PERMISSION_GRANTED) {
                if (request) Shizuku.requestPermission(REQUEST) else failed.value = true
                return
            }
            prefs().edit().putBoolean(ENABLED, true).apply()
            bind()
        }.onFailure { failed.value = true }
    }

    private fun bind() {
        val listener = object : ServiceConnection {
            override fun onServiceConnected(name: ComponentName, binder: IBinder) {
                if (connection !== this || !binder.pingBinder()) return
                retries = 0
                service = IDisplayService.Stub.asInterface(binder)
                backend.value = DisplayBackend.SHIZUKU
                failed.value = false
            }

            override fun onServiceDisconnected(name: ComponentName) {
                if (connection !== this) return
                retry(this)
            }
        }
        connection = listener
        handler.postDelayed({ if (connection === listener && service == null) retry(listener) }, 32000L)
        Shizuku.bindUserService(args, listener)
    }

    private fun retry(previous: ServiceConnection) {
        if (connection !== previous || backend.value == DisplayBackend.ADB) return
        clearConnection()
        failed.value = true
        runCatching { Shizuku.unbindUserService(args, previous, false) }
        if (++retries > 3) return
        handler.postDelayed({
            if (backend.value == DisplayBackend.WAITING && available.value && connection == null) enable(false)
        }, 1000L shl retries)
    }

    fun disable() {
        prefs().edit().putBoolean(ENABLED, false).apply()
        val previous = connection
        backend.value = DisplayBackend.ADB
        clearConnection()
        failed.value = false
        if (previous != null) runCatching { Shizuku.unbindUserService(args, previous, true) }
    }

    private fun clearConnection() {
        connection = null
        service = null
        if (backend.value != DisplayBackend.ADB) backend.value = DisplayBackend.WAITING
    }

    fun tool(
        op: PrivilegedOperation,
        argument: String = "",
        count: Long = 0,
        stream: ParcelFileDescriptor? = null,
    ): LocalRuntimeCommandResult {
        val result = authorizedService().runTool(op.name, argument, count, stream)
        return LocalRuntimeCommandResult(result.getInt("code", -1), result.getString("output").orEmpty())
    }

    private fun authorizedService(): IDisplayService {
        val remote = checkNotNull(service) { "Shizuku disconnected" }
        check(Shizuku.checkSelfPermission() == PackageManager.PERMISSION_GRANTED)
        return remote
    }

    fun perform(call: DisplayCall, timeoutSeconds: Long): LocalRuntimeCommandResult {
        val result = authorizedService().perform(call.operation.name, call.argument, call.x, call.y, call.z, timeoutSeconds)
        return LocalRuntimeCommandResult(result.getInt("code", -1), result.getString("output").orEmpty())
    }
}
