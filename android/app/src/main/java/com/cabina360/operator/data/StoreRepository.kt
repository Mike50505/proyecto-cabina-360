package com.cabina360.operator.data

import android.content.Context
import com.cabina360.operator.data.remote.CabinaApi
import com.cabina360.operator.data.remote.StoreDto
import com.cabina360.operator.data.remote.networkJson

class StoreRepository(context: Context, private val api: CabinaApi) {
    private val preferences = context.getSharedPreferences("store_catalog", Context.MODE_PRIVATE)

    fun cached(): StoreDto? = preferences.getString("store", null)?.let {
        runCatching { networkJson.decodeFromString<StoreDto>(it) }.getOrNull()
    }

    suspend fun refresh(): StoreDto = api.store().also {
        preferences.edit().putString("store", networkJson.encodeToString(it)).apply()
    }
}
