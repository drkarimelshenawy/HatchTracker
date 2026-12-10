package com.hatchtracker.app

import java.math.BigDecimal

/** Presentation/report rules only. Stable catalog IDs and backup schema remain intact. */
internal object CustomerFeedback {
    private val retired = setOf("spray", "other")
    fun retiredProduct(item: CatalogItem): Boolean =
        item.kind == CatalogKind.PRODUCT && CatalogSearch.normalize(item.name) in retired

    fun visibleProduct(item: CatalogItem, amounts: Map<String, String>): Boolean =
        item.kind == CatalogKind.PRODUCT &&
            ((!item.archived && !retiredProduct(item)) || !amounts[item.id].isNullOrBlank())

    /** Allows an incomplete decimal while typing, but never letters, signs or exponent notation. */
    fun quantityInput(value: String): Boolean =
        value == value.trim() && HatchInputValidation.normalized(value).matches(Regex("[0-9]*([.][0-9]*)?"))

    fun unit(item: CatalogItem): String = item.unit.trim()

    fun totals(products: List<CatalogItem>, amounts: Map<String, BigDecimal>): Map<String, BigDecimal> {
        val sums = linkedMapOf<String, BigDecimal>()
        products.filter { it.kind == CatalogKind.PRODUCT && amounts.containsKey(it.id) }.forEach {
            val key = unit(it)
            sums[key] = (sums[key] ?: BigDecimal.ZERO).add(amounts.getValue(it.id))
        }
        return sums
    }

    enum class Injection(val ar: String, val en: String) {
        MANUAL("يدوي", "Manual"), MACHINE("مكن", "Machine")
    }

    fun injection(name: String): Injection? = when (CatalogSearch.normalize(name)) {
        "يدوي", "manual", "يدوي manual", "manual يدوي" -> Injection.MANUAL
        "مكن", "ماكينه", "ماكين", "الي", "ميكانيكي", "machine", "automatic" -> Injection.MACHINE
        else -> null
    }

    fun method(w: Workspace, id: String): CatalogItem? =
        w.items.firstOrNull { it.kind == CatalogKind.METHOD && it.id == id }

    fun findMethod(w: Workspace, injection: Injection): CatalogItem? =
        w.items.filter { it.kind == CatalogKind.METHOD && injection(it.name) == injection }
            .sortedBy { it.archived }.firstOrNull()

    fun allowedMethod(w: Workspace, id: String, old: Hatch?): Boolean =
        method(w, id)?.let { injection(it.name) != null || old?.methodId == id } == true

    fun reportMethod(name: String): String =
        injection(name)?.let { it.ar + " / " + it.en } ?: name

    fun reportProducts(products: List<CatalogItem>, records: List<Hatch>): List<CatalogItem> =
        products.filter { item -> !retiredProduct(item) ||
            records.any { it.consumption[item.id]?.signum() != null && it.consumption.getValue(item.id).signum() != 0 } }
}
