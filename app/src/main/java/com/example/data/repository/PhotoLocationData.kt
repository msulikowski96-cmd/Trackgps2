package com.example.data.repository

data class PhotoLocationData(
    val uriString: String = "",
    val latitude: Double,
    val longitude: Double,
    val title: String = "",
    val timestamp: Long = System.currentTimeMillis()
)
