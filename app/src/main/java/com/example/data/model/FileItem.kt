package com.example.data.model

import com.squareup.moshi.JsonClass

@JsonClass(generateAdapter = true)
data class FileItem(
    val id: String,
    val name: String,
    val path: String,
    val size: Long, // in bytes
    val category: String, // "Videos", "Downloads", "Screenshots", "Documents", "Others"
    val extension: String,
    val isDuplicate: Boolean = false,
    val duplicateGroupId: String? = null,
    val isLargeFile: Boolean = false,
    val lastModified: Long = 0L
) {
    val sizeFormatted: String
        get() {
            if (size <= 0) return "0 B"
            val units = arrayOf("B", "KB", "MB", "GB", "TB")
            val digitGroups = (Math.log10(size.toDouble()) / Math.log10(1024.0)).toInt()
            return String.format("%.1f %s", size / Math.pow(1024.0, digitGroups.toDouble()), units[digitGroups])
        }
}
