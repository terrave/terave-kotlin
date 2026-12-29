package com.example.data.network

import com.example.data.model.OrganisationOption

class TerraveApiException(
    val statusCode: Int,
    override val message: String,
    val fieldErrors: Map<String, List<String>> = emptyMap(),
    val technicalDetails: String? = null,
    val organisations: List<OrganisationOption> = emptyList()
) : Exception(message) {
    val isUnauthorized: Boolean get() = statusCode == 401
    val isForbidden: Boolean get() = statusCode == 403
    val isNotFound: Boolean get() = statusCode == 404
    val isValidationError: Boolean get() = statusCode == 422
    val isRateLimited: Boolean get() = statusCode == 429

    fun firstErrorFor(fieldKey: String): String? = fieldErrors[fieldKey]?.firstOrNull()
}
