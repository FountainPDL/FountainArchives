package com.fountainpdl.archives.core.operations

enum class HashAlgorithm(val label: String) {
    MD5("MD5"),
    SHA1("SHA-1"),
    SHA256("SHA-256"),
    SHA512("SHA-512"),
    CRC32("CRC-32"),
}

/** Computes file fingerprints from a stream. [compute] blocks and checks [cancelled] as it reads. */
interface Checksums {
    /** Returns lower-case hex for each algorithm, or null if [cancelled] became true. */
    fun compute(
        reader: FileReader,
        algorithms: List<HashAlgorithm>,
        cancelled: () -> Boolean,
        onProgress: (bytesRead: Long) -> Unit,
    ): Map<HashAlgorithm, String>?
}
