package com.example.phonedoctor.diagnostics.system

import android.content.Context
import android.os.StatFs
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.RandomAccessFile
import java.nio.ByteBuffer
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicLong
import javax.inject.Inject
import kotlin.math.sqrt
import kotlin.random.Random

/** Saturates all CPU cores with arithmetic and reports throughput per window (drops = throttling). */
class CpuLoadGenerator @Inject constructor() {
    @Volatile private var sink = 0.0

    suspend fun run(
        durationMs: Long,
        windowMs: Long = 5_000,
        threads: Int = Runtime.getRuntime().availableProcessors(),
        onWindow: suspend (index: Int, opsPerSec: Double) -> Boolean,
    ): List<Double> = withContext(Dispatchers.Default) {
        val running = AtomicBoolean(true)
        val counter = AtomicLong(0)
        val workers = List(threads) {
            Thread {
                var x = 1.0001
                while (running.get()) {
                    for (i in 0 until 2_000) x = sqrt(x * 1.0000001 + 0.5)
                    counter.addAndGet(2_000)
                }
                sink = x
            }.apply { isDaemon = true; name = "pd-load-$it"; start() }
        }
        val windows = mutableListOf<Double>()
        try {
            var elapsed = 0L
            var last = 0L
            var idx = 0
            while (elapsed < durationMs) {
                delay(windowMs)
                ensureActive()
                elapsed += windowMs
                val now = counter.get()
                val ops = (now - last) * 1000.0 / windowMs
                last = now
                windows += ops
                if (!onWindow(idx++, ops)) break // caller asked to abort (e.g. too hot)
            }
        } finally {
            running.set(false)
            workers.forEach { it.join(500) }
        }
        windows
    }
}

/** Small storage benchmark in the app cache. Writes at most 256 MB once per run, then deletes it. */
class StorageBenchmark @Inject constructor(@ApplicationContext private val context: Context) {
    data class Result(val seqWriteMBps: Double, val seqReadMBps: Double, val randWriteIops: Double, val randReadIops: Double, val fileMb: Int)

    suspend fun run(onProgress: (String, Float) -> Unit): Result = withContext(Dispatchers.IO) {
        val free = StatFs(context.cacheDir.path).availableBytes
        val sizeMb = when {
            free > 2_000_000_000L -> 256
            free > 600_000_000L -> 64
            else -> error("Needs at least 600 MB free storage")
        }
        val file = File(context.cacheDir, "pd_bench.bin")
        val rnd = Random(42)
        try {
            val chunk = ByteArray(1 shl 20).also { rnd.nextBytes(it) }
            var t0 = System.nanoTime()
            FileOutputStream(file).use { out ->
                for (i in 0 until sizeMb) {
                    ensureActive()
                    out.write(chunk)
                    if (i % 8 == 0) onProgress("Sequential write", 0.25f * i / sizeMb)
                }
                out.fd.sync()
            }
            val seqWrite = sizeMb / secs(t0)

            t0 = System.nanoTime()
            FileInputStream(file).use { input ->
                val buf = ByteArray(1 shl 20)
                var i = 0
                while (input.read(buf) > 0) {
                    if (i++ % 8 == 0) onProgress("Sequential read", 0.25f + 0.25f * i / sizeMb)
                }
            }
            val seqRead = sizeMb / secs(t0)

            val blocks = sizeMb * 256L // 4 KiB blocks
            val writeOps = 2_000
            t0 = System.nanoTime()
            RandomAccessFile(file, "rw").use { raf ->
                val ch = raf.channel
                val b = ByteBuffer.allocate(4096)
                for (i in 0 until writeOps) {
                    b.clear()
                    ch.write(b, rnd.nextLong(blocks) * 4096)
                    if (i % 200 == 0) onProgress("Random write", 0.5f + 0.25f * i / writeOps)
                }
                ch.force(false)
            }
            val randWrite = writeOps / secs(t0)

            val readOps = 4_000
            t0 = System.nanoTime()
            RandomAccessFile(file, "r").use { raf ->
                val ch = raf.channel
                val b = ByteBuffer.allocate(4096)
                for (i in 0 until readOps) {
                    b.clear()
                    ch.read(b, rnd.nextLong(blocks) * 4096)
                    if (i % 400 == 0) onProgress("Random read", 0.75f + 0.25f * i / readOps)
                }
            }
            val randRead = readOps / secs(t0)
            onProgress("Done", 1f)
            Result(seqWrite, seqRead, randWrite, randRead, sizeMb)
        } finally {
            file.delete()
        }
    }

    private fun secs(t0: Long) = ((System.nanoTime() - t0) / 1e9).coerceAtLeast(1e-6)
}

/** Best-effort direct voltage read (finer than the broadcast). Many devices block it: returns null. */
object SysfsBattery {
    private val voltagePaths = listOf(
        "/sys/class/power_supply/battery/voltage_now",
        "/sys/class/power_supply/Battery/voltage_now",
    )

    fun voltageMv(): Int? {
        for (p in voltagePaths) {
            val v = runCatching { File(p).readText().trim().toLong() }.getOrNull() ?: continue
            return when {
                v > 1_000_000 -> (v / 1000).toInt() // µV
                v in 2_500..5_000 -> v.toInt() // mV
                else -> null
            }
        }
        return null
    }
}
