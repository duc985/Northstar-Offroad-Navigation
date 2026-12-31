package app.northstar.testing

import java.util.concurrent.Executors
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.test.setMain

/**
 * One main thread for all tests that need it, and it stays: singletons such as RouteNavigator go on listening after their
 * test. Without it the next position of another test class would throw there and end that listening for the rest of the run.
 */
object MainThread {
    private val dispatcher = Executors.newSingleThreadExecutor { Thread(it, "test main").apply { isDaemon = true } }.asCoroutineDispatcher()

    @OptIn(ExperimentalCoroutinesApi::class)
    fun install() = Dispatchers.setMain(dispatcher)
}
