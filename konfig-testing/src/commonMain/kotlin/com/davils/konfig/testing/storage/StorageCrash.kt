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

package com.davils.konfig.testing.storage

/**
 * The crash of a process, simulated by a [FaultyStorage] or by the crash checks of a contract: it is thrown by the
 * mutation that is due to crash and by every mutation after it, so that nothing more reaches the storage, as if the
 * process had ended there.
 *
 * A store passes it on, because a storage never throws, so a test catches it where it simulates the end of the
 * process and then opens a new store on the same storage to see what a restart recovers.
 *
 * @since 1.0.0
 */
public class StorageCrash : IllegalStateException("The process crashed while it changed the storage")
