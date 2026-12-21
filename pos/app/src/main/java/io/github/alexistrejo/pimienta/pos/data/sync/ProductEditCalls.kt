package io.github.alexistrejo.pimienta.pos.data.sync

// Runs the planned calls in order and persists each success before the next call.
internal suspend fun applyPlannedProductEdit(
    plan: ProductEditPlan,
    rename: suspend () -> ProductDto,
    offer: suspend () -> ProductDto,
    persist: (ProductDto) -> Unit,
): ProductDto? {
    if (!plan.rename && !plan.offer) return null
    var latest: ProductDto? = null
    if (plan.rename) {
        latest = rename()
        persist(latest)
    }
    if (plan.offer) {
        latest = offer()
        persist(latest)
    }
    return latest
}
