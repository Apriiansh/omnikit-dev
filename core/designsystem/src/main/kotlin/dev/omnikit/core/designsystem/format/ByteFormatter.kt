package dev.omnikit.core.designsystem.format

import java.util.Locale

private const val BYTES_PER_KB = 1024.0
private const val BYTES_PER_MB = BYTES_PER_KB * 1024.0
private const val BYTES_PER_GB = BYTES_PER_MB * 1024.0

fun formatFileSize(bytes: Long): String {
    if (bytes < 0L) return "0 B"
    return when {
        bytes < BYTES_PER_KB -> "$bytes B"
        bytes < BYTES_PER_MB -> String.format(Locale.US, "%.1f KB", bytes / BYTES_PER_KB)
        bytes < BYTES_PER_GB -> String.format(Locale.US, "%.2f MB", bytes / BYTES_PER_MB)
        else -> String.format(Locale.US, "%.2f GB", bytes / BYTES_PER_GB)
    }
}
