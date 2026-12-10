package com.kampplus.hava.core.time

import javax.inject.Inject

/** Zaman kaynağı soyutlaması; önbellek süresi ve "son güncelleme" mantığını test edilebilir kılar. */
fun interface Clock {
    fun nowMs(): Long
}

class SystemClock @Inject constructor() : Clock {
    override fun nowMs(): Long = System.currentTimeMillis()
}
