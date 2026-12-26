package io.inkrealm.app.engine

import android.content.ComponentName
import android.content.Context
import android.content.ServiceConnection
import android.content.pm.PackageManager
import android.os.IBinder
import android.os.ParcelFileDescriptor
import io.inkrealm.app.IShellService
import java.io.File
import java.io.IOException
import java.io.InputStream
import kotlin.coroutines.resume
import kotlin.system.exitProcess
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withTimeoutOrNull
import rikka.shizuku.Shizuku

/** 在 shell 用户下执行的部分：列目录、只读打开文件、执行系统命令。 */
class ShellService : IShellService.Stub() {
    override fun destroy() = exitProcess(0)

    /** 子目录以 / 结尾；读不到返回 null。 */
    override fun list(path: String): Array<String>? =
        File(path).listFiles()?.map { if (it.isDirectory) it.name + "/" else it.name }?.toTypedArray()

    override fun open(path: String): ParcelFileDescriptor =
        ParcelFileDescriptor.open(File(path), ParcelFileDescriptor.MODE_READ_ONLY)

    override fun run(command: Array<String>): String = runCatching {
        val p = ProcessBuilder(*command).redirectErrorStream(true).start()
        val out = p.inputStream.bufferedReader().readText().trim()
        "exit ${p.waitFor()} $out"
    }.getOrElse { it.message ?: "error" }
}

object ShizukuAccess {
    private var service: IShellService? = null

    fun running(): Boolean = runCatching { Shizuku.pingBinder() }.getOrDefault(false)

    fun granted(): Boolean = running() && runCatching { Shizuku.checkSelfPermission() == PackageManager.PERMISSION_GRANTED }.getOrDefault(false)

    fun request() {
        if (running()) runCatching { Shizuku.requestPermission(1) }
    }

    suspend fun connect(context: Context): IShellService? {
        service?.takeIf { it.asBinder().pingBinder() }?.let { return it }
        if (!granted()) return null
        val args = Shizuku.UserServiceArgs(ComponentName(context.packageName, ShellService::class.java.name))
            .daemon(false).processNameSuffix("shell").version(1)
        return withTimeoutOrNull(8000) {
            suspendCancellableCoroutine { cont ->
                val connection = object : ServiceConnection {
                    override fun onServiceConnected(name: ComponentName?, binder: IBinder?) {
                        service = binder?.let { IShellService.Stub.asInterface(it) }
                        if (cont.isActive) cont.resume(service)
                    }

                    override fun onServiceDisconnected(name: ComponentName?) {
                        service = null
                    }
                }
                runCatching { Shizuku.bindUserService(args, connection) }.onFailure { if (cont.isActive) cont.resume(null) }
            }
        }
    }
}

/** 模型来源：普通文件系统，或经 Shizuku 读取其他应用的目录。 */
interface FileSource {
    /** 子目录以 / 结尾；读不到返回 null。 */
    fun list(path: String): List<String>?
    fun open(path: String): InputStream
}

object LocalSource : FileSource {
    override fun list(path: String) = File(path).listFiles()?.map { if (it.isDirectory) it.name + "/" else it.name }
    override fun open(path: String): InputStream = File(path).inputStream()
}

class ShellSource(private val shell: IShellService) : FileSource {
    override fun list(path: String) = shell.list(path)?.toList()
    override fun open(path: String): InputStream =
        ParcelFileDescriptor.AutoCloseInputStream(shell.open(path) ?: throw IOException(path))
}
