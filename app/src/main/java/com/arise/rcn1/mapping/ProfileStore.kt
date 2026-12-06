package com.arise.rcn1.mapping

import android.content.Context
import android.util.Log
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json
import java.io.File
import java.util.UUID

/** Persists profiles and the hardware configuration as JSON in the app's private storage. */
class ProfileStore(context: Context) {
    private val dir = context.filesDir
    private val profilesFile = File(dir, "profiles.json")
    private val hwFile = File(dir, "hardware.json")
    private val json = Json { ignoreUnknownKeys = true; prettyPrint = true; encodeDefaults = true }

    private val _profiles = MutableStateFlow(loadProfiles())
    val profiles: StateFlow<List<Profile>> = _profiles

    private val _hw = MutableStateFlow(loadHw())
    val hardware: StateFlow<HardwareConfig> = _hw

    val activeProfile: Profile
        get() = _profiles.value.firstOrNull { it.id == _hw.value.activeProfileId } ?: _profiles.value.first()

    private fun loadProfiles(): List<Profile> = try {
        if (profilesFile.exists()) json.decodeFromString(ListSerializer(Profile.serializer()), profilesFile.readText())
            .ifEmpty { Defaults.profiles() }
        else Defaults.profiles()
    } catch (e: Exception) {
        Log.w(TAG, "profiles.json unreadable, using defaults", e); Defaults.profiles()
    }

    private fun loadHw(): HardwareConfig = try {
        if (hwFile.exists()) json.decodeFromString(HardwareConfig.serializer(), hwFile.readText()) else HardwareConfig()
    } catch (e: Exception) {
        Log.w(TAG, "hardware.json unreadable, using defaults", e); HardwareConfig()
    }

    private fun persist() {
        try {
            profilesFile.writeText(json.encodeToString(ListSerializer(Profile.serializer()), _profiles.value))
            hwFile.writeText(json.encodeToString(HardwareConfig.serializer(), _hw.value))
        } catch (e: Exception) {
            Log.e(TAG, "save failed", e)
        }
    }

    fun upsert(p: Profile) {
        val list = _profiles.value.toMutableList()
        val i = list.indexOfFirst { it.id == p.id }
        if (i >= 0) list[i] = p else list += p
        _profiles.value = list
        persist()
    }

    fun delete(id: String) {
        if (_profiles.value.size <= 1) return
        _profiles.value = _profiles.value.filterNot { it.id == id }
        if (_hw.value.activeProfileId == id) updateHw { it.copy(activeProfileId = _profiles.value.first().id) }
        persist()
    }

    fun duplicate(p: Profile): Profile {
        val copy = p.copy(id = UUID.randomUUID().toString().take(8), name = "${p.name} copy", packageName = null)
        upsert(copy)
        return copy
    }

    fun createBlank(name: String): Profile {
        val base = Defaults.profiles().first()
        val p = base.copy(id = UUID.randomUUID().toString().take(8), name = name, packageName = null)
        upsert(p)
        return p
    }

    fun setActive(id: String) = updateHw { it.copy(activeProfileId = id) }

    fun updateHw(f: (HardwareConfig) -> HardwareConfig) {
        _hw.value = f(_hw.value)
        persist()
    }

    fun resetAll() {
        _profiles.value = Defaults.profiles()
        _hw.value = HardwareConfig()
        persist()
    }

    fun exportJson(): String = json.encodeToString(ListSerializer(Profile.serializer()), _profiles.value)

    companion object { private const val TAG = "ProfileStore" }
}
