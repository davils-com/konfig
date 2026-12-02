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

@file:OptIn(ExperimentalWasmJsInterop::class, DavilsInternal::class)

package com.davils.konfig.store.internal

import com.davils.konfig.store.storage.ResourceLock
import com.davils.konfig.store.storage.ResourceLocking
import com.davils.konfig.store.storage.StorageFailure
import com.davils.kore.core.annotation.DavilsInternal
import com.davils.kore.core.annotation.DavilsPlatformBinding
import com.davils.kore.core.concurrency.OnceFlag
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.await
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.js.Promise
import kotlin.time.Duration

@DavilsPlatformBinding
internal object BrowserWebLocks : NamedLocks {
    override suspend fun lock(name: String, timeout: Duration): ResourceLocking {
        val isWaiting = timeout.isPositive()
        val request = requestLock(name, isWaiting = isWaiting)
            ?: return ResourceLocking.Failed(StorageFailure.Unavailable)
        val isGranted = isGranted(request, timeout.takeIf { isWaiting } ?: Duration.INFINITE)
        if (!isGranted) abortLock(request)
        val once = OnceFlag()
        val lock = ResourceLock { if (once.trySet()) releaseLock(request) }
        return ResourceLocking.Locked(lock).takeIf { isGranted } ?: ResourceLocking.Failed(StorageFailure.Locked)
    }

    private suspend fun isGranted(request: JsAny, timeout: Duration): Boolean = try {
        withTimeoutOrNull(timeout) { isTrue(lockGranted(request).await()) } ?: false
    } catch (cancelled: CancellationException) {
        abortLock(request)
        throw cancelled
    }
}

@JsFun(
    """() => { try { const scope = globalThis; return !!(scope.navigator && scope.navigator.locks &&
        typeof scope.navigator.locks.request === "function"); } catch (e) { return false; } }""",
)
internal external fun hasWebLocks(): Boolean

@JsFun(
    """(name, isWaiting) => { try { const locks = globalThis.navigator.locks; let release = () => { };
        const held = new Promise((resolve) => { release = resolve; });
        const controller = (isWaiting && typeof AbortController === "function") ? new AbortController() : null;
        const options = { mode: "exclusive" };
        if (!isWaiting) { options.ifAvailable = true; } else if (controller !== null) {
        options.signal = controller.signal; }
        const granted = new Promise((resolve) => { locks.request(name, options, (lock) => {
        resolve(lock !== null); return lock === null ? undefined : held; }).catch(() => resolve(false)); });
        return { granted: granted, release: () => release(), abort: () => { if (controller !== null) {
        controller.abort(); } release(); } }; } catch (e) { return null; } }""",
)
private external fun requestLock(name: String, isWaiting: Boolean): JsAny?

@JsFun("(request) => request.granted")
private external fun lockGranted(request: JsAny): Promise<JsAny?>

@JsFun("(value) => value === true")
private external fun isTrue(value: JsAny?): Boolean

@JsFun("(request) => { try { request.release(); } catch (e) { } }")
private external fun releaseLock(request: JsAny)

@JsFun("(request) => { try { request.abort(); } catch (e) { } }")
private external fun abortLock(request: JsAny)
