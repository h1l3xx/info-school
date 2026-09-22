package ru.infoschool

import io.ktor.server.application.Application
import io.ktor.server.application.install
import io.ktor.server.metrics.micrometer.MicrometerMetrics
import io.micrometer.core.instrument.config.MeterFilter
import io.micrometer.core.instrument.distribution.DistributionStatisticConfig
import io.micrometer.prometheusmetrics.PrometheusConfig
import io.micrometer.prometheusmetrics.PrometheusMeterRegistry
import java.time.Duration

fun Application.configureMonitoring(): PrometheusMeterRegistry {
    val registry = PrometheusMeterRegistry(PrometheusConfig.DEFAULT)
    // Never use concrete URLs (IDs and query strings) as Prometheus label values.
    registry.config().meterFilter(MeterFilter.ignoreTags("address"))
    install(MicrometerMetrics) {
        this.registry = registry
        distributionStatisticConfig = DistributionStatisticConfig.Builder()
            .serviceLevelObjectives(
                Duration.ofMillis(50).toNanos().toDouble(),
                Duration.ofMillis(100).toNanos().toDouble(),
                Duration.ofMillis(250).toNanos().toDouble(),
                Duration.ofMillis(500).toNanos().toDouble(),
                Duration.ofSeconds(1).toNanos().toDouble(),
                Duration.ofSeconds(2).toNanos().toDouble(),
                Duration.ofSeconds(5).toNanos().toDouble()
            )
            .build()
    }
    return registry
}
