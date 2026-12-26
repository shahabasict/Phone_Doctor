package com.example.phonedoctor.core

/** Time source, injectable so session logic can be tested with a fake clock. */
fun interface Clock {
    fun now(): Long
}

object SystemClock : Clock {
    override fun now(): Long = System.currentTimeMillis()
}
