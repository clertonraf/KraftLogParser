package com.kraftlog

import org.springframework.boot.autoconfigure.SpringBootApplication
import org.springframework.boot.context.properties.ConfigurationPropertiesScan
import org.springframework.boot.runApplication

@SpringBootApplication
@ConfigurationPropertiesScan
class KraftLogApplication

fun main(args: Array<String>) {
    runApplication<KraftLogApplication>(*args)
}
