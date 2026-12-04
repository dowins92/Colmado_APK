package com.example.colmado

interface Platform {
    val name: String
}

expect fun getPlatform(): Platform
