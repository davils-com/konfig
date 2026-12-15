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

package com.davils.konfig.store.fixture

import com.davils.kollect.core.MeterRegistry
import com.davils.kollect.core.name.MetricName
import com.davils.kollect.core.snapshot.GaugePoint
import com.davils.kollect.core.snapshot.HistogramPoint
import com.davils.kollect.core.snapshot.InfoPoint
import com.davils.kollect.core.snapshot.Point
import com.davils.kollect.core.snapshot.StateSetPoint
import com.davils.kollect.core.snapshot.SumPoint

internal fun numberOf(point: Point): Double? = when (point) {
    is SumPoint -> point.value
    is GaugePoint -> point.value
    is HistogramPoint, is InfoPoint, is StateSetPoint -> null
}

internal fun MeterRegistry.valueOf(name: String, labels: List<String>): Double? {
    val family = snapshot().family(MetricName.of(name)) ?: return null
    val point = family.points.firstOrNull { found -> found.labels.values == labels }
    return point?.let(::numberOf)
}
