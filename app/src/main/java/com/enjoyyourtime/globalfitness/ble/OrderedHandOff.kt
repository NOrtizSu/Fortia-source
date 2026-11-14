package com.enjoyyourtime.globalfitness.ble

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.launch

/**
 * Takes items on the calling thread without blocking it ([offer]), turns them into results on one
 * [dispatcher] thread and hands the results to every subscriber of [output] in the order they were
 * offered, without losing any: the input queue is unbounded and [output] suspends (never drops) when
 * a subscriber is behind, so a slow subscriber only delays the others. An item whose [transform]
 * returns null or throws is skipped. Like any SharedFlow, a subscriber gets what is emitted after it
 * subscribed.
 */
class OrderedHandOff<I : Any, O : Any>(
    scope: CoroutineScope,
    dispatcher: CoroutineDispatcher,
    bufferCapacity: Int = 256,
    private val transform: (I) -> O?,
) {
    private val input = Channel<I>(Channel.UNLIMITED)
    private val _output = MutableSharedFlow<O>(extraBufferCapacity = bufferCapacity)

    val output: SharedFlow<O> = _output.asSharedFlow()

    /** How many subscribers [output] has. */
    val subscriptionCount: StateFlow<Int> = _output.subscriptionCount

    init {
        scope.launch(dispatcher) {
            try {
                for (item in input) {
                    val result = try {
                        transform(item)
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Throwable) {
                        // Whatever one item does (a malformed record, even an Error such as running out of
                        // memory or stack while reading it), it is skipped and the next ones go on.
                        null
                    }
                    if (result != null) _output.emit(result)
                }
            } finally {
                // Stopped (the scope was cancelled): nothing more is queued, so nothing piles up.
                input.close()
            }
        }
    }

    /** Queues [item]; never blocks. Once the hand-off has stopped with its scope, items are dropped (nothing reads them). */
    fun offer(item: I): Boolean = input.trySend(item).isSuccess
}
