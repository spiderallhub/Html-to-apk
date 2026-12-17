package com.example.data.model

import kotlinx.serialization.Serializable

@Serializable
data class HomeSection(
    val id: String,
    val title: String,
    val songs: List<Song>,
)
