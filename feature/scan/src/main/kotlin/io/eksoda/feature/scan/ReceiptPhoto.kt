package io.eksoda.feature.scan

import io.eksoda.engine.providers.REGISTRY
import io.eksoda.engine.providers.aadefhm.PROVIDER_CODE

/** Kept only in memory until the user picks a single import path. */
class ReceiptPhoto internal constructor(val text: String?, internal val link: String) {
    val canCombine: Boolean = text != null && isCashRegister(link)
}

internal fun isCashRegister(link: String): Boolean = runCatching {
    REGISTRY.resolveUrl(link).second.providerCode == PROVIDER_CODE
}.getOrDefault(false)

/** Prefer a supported receipt over an unrelated loyalty code. Never pick between two receipts. */
internal fun receiptCode(codes: List<String>): String? {
    val unique = codes.map(String::trim).filter(String::isNotEmpty).distinct()
    if (unique.size <= 1) return unique.singleOrNull()
    return unique.filter { code ->
        runCatching { REGISTRY.resolveUrl(code) }.isSuccess
    }.singleOrNull()
}
