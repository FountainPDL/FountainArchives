package com.fountainpdl.archives.core.model

enum class PlatformKind(val label: String) {
    ANDROID("Android"),
    DESKTOP("Desktop"),
    IOS("iOS"),
}

data class PlatformInfo(
    val kind: PlatformKind,
    val osDescription: String,
)
