package com.mawaqiti.chatgptnative

/**
 * Shared path and command policy for the embedded Termux agent.
 *
 * This is a guardrail, not an OS sandbox: Android still enforces the app UID and
 * Termux's own filesystem permissions. Commands never run as root.
 */
internal object TermuxAgentPolicy {
    const val HOME = "/data/data/com.termux/files/home"
    const val SHARED = "/storage/emulated/0"

    fun normalizeWorkspacePath(input: String?): String? {
        var value = input?.trim().orEmpty()
        if (value.isBlank()) return HOME
        if (value.any { it == '\u0000' || it == '\n' || it == '\r' }) return null
        value = when {
            value == "~" || value == "$" + "HOME" -> HOME
            value.startsWith("~/") -> HOME + value.substring(1)
            value == "$" + "HOME/" || value.startsWith("$" + "HOME/") -> HOME + value.removePrefix("$" + "HOME")
            !value.startsWith("/") -> "$HOME/$value"
            else -> value
        }
        val segments = value.split('/')
        if (segments.any { it == ".." }) return null
        val normalized = value.replace(Regex("/{2,}"), "/").removeSuffix("/").ifBlank { "/" }
        return normalized.takeIf { isWorkspacePath(it) }
    }

    fun isWorkspacePath(path: String): Boolean =
        path == HOME || path.startsWith("$HOME/") ||
            path == SHARED || path.startsWith("$SHARED/") ||
            path == "/sdcard" || path.startsWith("/sdcard/")

    fun isWorkspaceRoot(path: String): Boolean =
        path == HOME || path == SHARED || path == "/sdcard"

    fun isSensitivePath(path: String): Boolean {
        val lower = path.lowercase()
        val markers = listOf(
            "/.ssh", "/.gnupg", "/.termux", "/.env", "/.npmrc", "/.pypirc",
            "credential", "secret", "token", "keystore", "password",
            "id_rsa", "id_ed25519", "authorized_keys"
        )
        return markers.any { lower.contains(it) }
    }

    fun isValidJobId(value: String): Boolean = value.matches(Regex("[a-fA-F0-9]{32}"))

    fun requiresApproval(command: String): Boolean {
        val c = command.lowercase()
        val patterns = listOf(
            Regex("""(^|[^a-z0-9_])(rm|rmdir|shred|wipefs|mkfs|fdisk|parted|dd)([;&|\s]|$)"""),
            Regex("""(^|[^a-z0-9_])(su|sudo|doas|reboot|shutdown|poweroff)([;&|\s]|$)"""),
            Regex("""chmod\s+(-r\s+)?777|chown\s+-r"""),
            Regex("""(^|[^a-z0-9_])(curl|wget|nc|netcat|scp|sftp|ssh|ftp)([;&|\s]|$)"""),
            Regex("""(^|[^a-z0-9_])git\s+push([;&|\s]|$)"""),
            Regex("""(^|[^a-z0-9_])gh\s+(release|repo\s+create|gist\s+create)([;&|\s]|$)"""),
            Regex("""(https?://|/\.ssh/|/\.gnupg/|\.env|id_rsa|id_ed25519|credentials|password|secret|token)"""),
            Regex("""(>\s*/data/data/|>\s*/system/|>\s*/vendor/)""")
        )
        return patterns.any { it.containsMatchIn(c) }
    }

    fun shellQuote(value: String): String = "'" + value.replace("'", "'\\''") + "'"
}
