/*
 * Copyright 2026 Davils
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *     http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */

@file:OptIn(DavilsInternal::class)

package com.davils.konfig.store.internal

import com.davils.konfig.store.ConfigUpdate
import com.davils.kore.core.annotation.DavilsInternal
import com.davils.kore.core.concurrency.Guard
import com.davils.kore.core.concurrency.guard
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow

internal class Fanout(private val capacity: Int) {
    private val guard: Guard = guard()
    private val subscribers: MutableList<Subscriber> = mutableListOf()

    fun subscribe(): Flow<ConfigUpdate> = flow {
        val subscriber = Subscriber()
        guard.locked { subscribers += subscriber }
        try {
            for (update in subscriber.channel) {
                subscriber.taken(update)
                emit(update)
            }
        } finally {
            guard.locked { subscribers -= subscriber }
        }
    }

    fun publish(update: ConfigUpdate) {
        guard.locked { subscribers.toList() }.forEach { subscriber -> subscriber.offer(update) }
    }

    fun close() {
        guard.locked { subscribers.toList() }.forEach { subscriber -> subscriber.channel.close() }
    }

    private inner class Subscriber {
        val channel: Channel<ConfigUpdate> = Channel(Channel.UNLIMITED)
        private var pending: Int = 0
        private var isOverflowed: Boolean = false

        fun offer(update: ConfigUpdate) {
            guard.locked {
                val isFull = pending >= capacity
                val next = ConfigUpdate.Resynchronized.takeIf { isFull } ?: update
                if (!isOverflowed) {
                    pending += 1
                    isOverflowed = isFull
                    channel.trySend(next)
                }
            }
        }

        fun taken(update: ConfigUpdate) {
            guard.locked {
                pending -= 1
                if (update == ConfigUpdate.Resynchronized) isOverflowed = false
            }
        }
    }
}
