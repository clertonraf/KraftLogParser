package com.kraftlog

import org.springframework.boot.autoconfigure.SpringBootApplication
import org.springframework.boot.runApplication

@SpringBootApplication
class KraftLogApplication

fun main(args: Array<String>) {
    runApplication<KraftLogApplication>(*args)
}
