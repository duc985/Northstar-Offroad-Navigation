package app.northstar.core.fuzz

import app.northstar.core.dem.ByteArraySource
import app.northstar.core.dem.GeoTiffDem
import app.northstar.core.dem.TestTiff
import java.io.IOException
import java.io.OutputStream
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.TimeoutException
import kotlin.test.Test
import kotlin.test.fail

/**
 * Elevation GeoTIFFs come from a download (USGS 3DEP): a broken or hostile file may be rejected with an
 * IOException, but must neither hang, crash nor allocate without bound.
 */
class GeoTiffFuzzTest {
    private val iterations = System.getProperty("fuzz.iterations")?.toIntOrNull() ?: 300
    private val pool = Executors.newSingleThreadExecutor { Thread(it).apply { isDaemon = true } }

    @Test
    fun `mutated GeoTIFFs are converted or rejected, never hang or crash`() {
        val seeds = listOf(
            TestTiff.write(40, 37, { x, y -> 1000f + x * 3 + y * 7 }, lon0 = 12.9, lat0 = 47.1, pixel = 0.04, block = 16, compression = 5, predictor = 3),
            TestTiff.write(30, 30, { x, y -> 200f + (x xor y) }, lon0 = 12.95, lat0 = 47.05, pixel = 0.04, block = 8, compression = 8, predictor = 1, little = false),
            TestTiff.write(25, 25, { x, _ -> x.toFloat() }, lon0 = 12.98, lat0 = 47.02, pixel = 0.05, block = 32, compression = 1, predictor = 3),
        )
        val failures = mutableListOf<String>()
        for (iteration in 0 until iterations) {
            val input = Mutator(iteration.toLong()).mutate(seeds[iteration % seeds.size])
            val result = runCatching { withTimeout(5_000) { convert(input) } }
            result.exceptionOrNull()?.let { e -> failures += "iteration $iteration: ${e::class.simpleName}: ${e.message?.take(160)}" }
        }
        if (failures.isNotEmpty()) fail("${failures.size} of $iterations inputs failed:\n" + failures.take(15).joinToString("\n"))
    }

    private fun convert(input: ByteArray) {
        try {
            val share = GeoTiffDem.open(ByteArraySource(input)).toHgt(46, 13, Counting, posts = 101)
            check(share in 0.0..1.0) { "share $share" }
        } catch (e: IOException) {
            // rejected: fine
        }
    }

    private object Counting : OutputStream() {
        override fun write(b: Int) {}
        override fun write(b: ByteArray, off: Int, len: Int) {}
    }

    private fun <T> withTimeout(ms: Long, block: () -> T): T {
        val f = pool.submit<T> { block() }
        try { return f.get(ms, TimeUnit.MILLISECONDS) } catch (e: TimeoutException) {
            f.cancel(true); throw IllegalStateException("hangs (> $ms ms)")
        } catch (e: java.util.concurrent.ExecutionException) { throw e.cause ?: e }
    }
}
