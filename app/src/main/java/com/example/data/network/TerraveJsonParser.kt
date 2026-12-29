package com.example.data.network

import com.example.data.model.OrganisationDto
import com.example.data.model.PaginatedResponse
import com.example.data.model.SessionPayload
import com.example.data.model.UnitIdentifier
import com.example.data.model.UnitListItem
import com.example.data.model.UnitTypeDto
import com.example.data.model.UnitTypeRef
import com.example.data.model.UserDto
import org.json.JSONArray
import org.json.JSONObject

/**
 * Tolerant JSON parsers for Terrave API payloads so nullable older-record codes,
 * numeric/boolean identifier values, or nullable identifier field names never
 * cause Moshi JsonDataException failures or silent Room fallbacks.
 */
object TerraveJsonParser {

    fun optCleanString(obj: JSONObject, key: String, fallback: String = ""): String {
        if (!obj.has(key) || obj.isNull(key)) return fallback
        val raw = obj.opt(key)?.toString() ?: return fallback
        return if (raw == "null") fallback else raw
    }

    fun optNullableString(obj: JSONObject, key: String): String? {
        if (!obj.has(key) || obj.isNull(key)) return null
        val raw = obj.opt(key)?.toString()?.takeIf { it != "null" && it.isNotBlank() }
        return raw
    }

    fun parseIdentifiersArray(arr: JSONArray?): List<UnitIdentifier> {
        if (arr == null) return emptyList()
        return buildList {
            for (i in 0 until arr.length()) {
                val obj = arr.optJSONObject(i) ?: continue
                val fieldName = optCleanString(obj, "field_name").trim()
                val value = optCleanString(obj, "value").trim()
                if (value.isNotBlank()) {
                    add(UnitIdentifier(fieldName = fieldName, value = value))
                }
            }
        }
    }

    fun parseUnitTypeRef(obj: JSONObject): UnitTypeRef = UnitTypeRef(
        id = optCleanString(obj, "id"),
        name = optCleanString(obj, "name"),
        pluralName = optCleanString(obj, "plural_name"),
        icon = optCleanString(obj, "icon", "hexagon").ifBlank { "hexagon" },
        levelOrder = obj.optInt("level_order", 1)
    )

    fun parseUnitTypeDto(obj: JSONObject): UnitTypeDto = UnitTypeDto(
        id = optCleanString(obj, "id"),
        name = optCleanString(obj, "name"),
        pluralName = optCleanString(obj, "plural_name"),
        icon = optCleanString(obj, "icon", "hexagon").ifBlank { "hexagon" },
        levelOrder = obj.optInt("level_order", 1),
        codePrefix = optNullableString(obj, "code_prefix"),
        codeStrategy = optCleanString(obj, "code_strategy", "sequential").ifBlank { "sequential" },
        codePadding = obj.optInt("code_padding", 2),
        previewNextCode = optNullableString(obj, "preview_next_code"),
        isLeaf = obj.optBoolean("is_leaf", false),
        childTypeId = optNullableString(obj, "child_type_id")
    )

    fun parseUnitListItem(obj: JSONObject): UnitListItem {
        val unitTypeObj = obj.optJSONObject("unit_type") ?: JSONObject()
        val childTypeObj = obj.optJSONObject("child_type")
        val identifiers = parseIdentifiersArray(obj.optJSONArray("identifiers"))
        return UnitListItem(
            id = optCleanString(obj, "id"),
            code = optCleanString(obj, "code"),
            name = optCleanString(obj, "name"),
            path = optCleanString(obj, "path"),
            parentId = optNullableString(obj, "parent_id"),
            unitType = parseUnitTypeRef(unitTypeObj),
            childType = childTypeObj?.let { parseUnitTypeRef(it) },
            hasChildren = obj.optBoolean("has_children", false),
            childrenCount = obj.optInt("children_count", 0),
            gardensCount = obj.optInt("gardens_count", 0),
            identifiers = identifiers,
            createdAt = optCleanString(obj, "created_at")
        )
    }

    fun parsePaginatedUnitList(rawJson: String): PaginatedResponse<UnitListItem> {
        val root = JSONObject(rawJson)
        val dataArr = root.optJSONArray("data") ?: JSONArray()
        val items = buildList {
            for (i in 0 until dataArr.length()) {
                val obj = dataArr.optJSONObject(i) ?: continue
                add(parseUnitListItem(obj))
            }
        }
        val meta = root.optJSONObject("meta") ?: root
        val currentPage = meta.optInt("current_page", 1).coerceAtLeast(1)
        val lastPage = meta.optInt("last_page", 1).coerceAtLeast(1)
        val perPage = meta.optInt("per_page", items.size.coerceAtLeast(20)).coerceAtLeast(1)
        val total = meta.optInt("total", items.size)
        return PaginatedResponse(
            data = items,
            currentPage = currentPage,
            lastPage = lastPage,
            perPage = perPage,
            total = total,
            nextPageUrl = optNullableString(root, "next_page_url"),
            prevPageUrl = optNullableString(root, "prev_page_url")
        )
    }

    fun parseSessionPayload(rawJson: String): SessionPayload {
        val root = JSONObject(rawJson)
        val data = root.optJSONObject("data") ?: root
        val userObj = data.getJSONObject("user")
        val orgObj = data.getJSONObject("organisation")
        val role = optCleanString(data, "role", "field-officer").ifBlank { "field-officer" }
        val canCollect = if (!data.has("can_collect") || data.isNull("can_collect")) {
            role != "analyst"
        } else {
            data.optBoolean("can_collect", true)
        }
        val assignmentsArr: JSONArray = data.optJSONArray("assignments")
            ?: data.optJSONObject("assignments")?.optJSONArray("data")
            ?: JSONArray()
        val assignments = buildList {
            for (i in 0 until assignmentsArr.length()) {
                val obj = assignmentsArr.optJSONObject(i) ?: continue
                add(parseUnitListItem(obj))
            }
        }
        val unitTypesArr = data.optJSONArray("unit_types") ?: JSONArray()
        val unitTypes = buildList {
            for (i in 0 until unitTypesArr.length()) {
                val obj = unitTypesArr.optJSONObject(i) ?: continue
                add(parseUnitTypeDto(obj))
            }
        }
        return SessionPayload(
            token = optNullableString(data, "token"),
            user = UserDto(
                id = userObj.getInt("id"),
                name = optCleanString(userObj, "name"),
                email = optCleanString(userObj, "email")
            ),
            organisation = OrganisationDto(
                id = optCleanString(orgObj, "id"),
                name = optCleanString(orgObj, "name"),
                slug = optCleanString(orgObj, "slug")
            ),
            role = role,
            canCollect = canCollect,
            assignments = assignments,
            unitTypes = unitTypes
        )
    }
}
