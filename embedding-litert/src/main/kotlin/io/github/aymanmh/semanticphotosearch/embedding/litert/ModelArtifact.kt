/*
 * Semantic Photo Search
 * Copyright (C) 2026 aymanmh
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.aymanmh.semanticphotosearch.embedding.litert

object ModelArtifact {
    const val MODEL_ID = "embeddinggemma-2-text-vision-440m"
    const val REPO = "litert-community/embeddinggemma-2-text-vision-440m-litert-lm"
    const val COMMIT = "e301f74d5551b0c2641bd5cb4652a76239d5c5f8"
    const val FILE = "embeddinggemma-2-text-vision-440m.litertlm"
    const val SHA256 = "92dcbea108899e5d6e30d919b0744f90d9967e80c67a4ab5503ac16d54f62eb0"
    const val SIZE_BYTES = 387_710_976L

    val URL: String = "https://huggingface.co/$REPO/resolve/$COMMIT/$FILE"
}

/** The quantization tag that makes the index key follow the model file. */
internal fun artifactTag(sha256: String): String {
    require(SHA256_LOWER_HEX.matches(sha256)) { "SHA-256 must be 64 lowercase hex characters" }
    return "bundle-" + sha256.take(12)
}

private val SHA256_LOWER_HEX = Regex("[0-9a-f]{64}")
