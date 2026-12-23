package com.arisa.towerbot.android.updates

import android.content.Context
import com.arisa.towerbot.core.Farming
import android.util.Log
import com.arisa.towerbot.core.updates.RevisionLedger
import com.arisa.towerbot.core.Upgrade
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import java.security.MessageDigest

/** Runs on IO. Never imports executable content or rewrites a calibration or purchase target. */
internal object RevisionMonitor {
    private const val GAME = "com.TechTreeGames.TheTower"
    private const val KEY = "ledger-v1"
    private const val TAG = "TowerBot"
    private val mutable = MutableStateFlow(RevisionLedger())
    val state = mutable.asStateFlow()
    private var loaded = false
    private var digest: String? = null
    private var known = emptySet<String>()

    private fun bundled(context: Context): String {
        val sha = MessageDigest.getInstance("SHA-256")
        val labels = mutableSetOf<String>()
        val names = context.assets.list("knowledge").orEmpty().filter { it.endsWith(".json") }.sorted()
        require(names == listOf("collections.json", "growth.json", "milestones.json", "workshop.json"))
        for (name in names) {
            val bytes = context.assets.open("knowledge/$name").use { it.readBytes() }
            val doc = Json.parseToJsonElement(bytes.decodeToString()).jsonObject
            require(doc.getValue("schemaVersion").jsonPrimitive.int == 1)
            sha.update("$name:${bytes.size}:".toByteArray())
            sha.update(bytes)
            if (name == "workshop.json") {
                val ids = doc.getValue("upgrades").jsonArray.map {
                    val item = it.jsonObject
                    labels += item.getValue("ko").jsonPrimitive.content.filter { c -> c in '가'..'힣' }
                    val id = Upgrade.valueOf(item.getValue("id").jsonPrimitive.content)
                    require(id.tab.name == item.getValue("tab").jsonPrimitive.content)
                    id
                }
                require(ids.size == Upgrade.entries.size && ids.toSet().size == ids.size)
            }
        }
        known = labels + com.arisa.towerbot.core.vision.UpgradeRows.presetCaptions
        return sha.digest().joinToString("") { "%02x".format(it.toInt() and 255) }
    }

    private fun save(context: Context, next: RevisionLedger) {
        if (next == mutable.value) return
        mutable.value = next
        context.getSharedPreferences("updates", Context.MODE_PRIVATE).edit()
            .putString(KEY, Json.encodeToString(RevisionLedger.serializer(), next)).apply()
    }

    @Suppress("DEPRECATION")
    @Synchronized
    fun refresh(context: Context) {
        if (!loaded) {
            val raw = context.getSharedPreferences("updates", Context.MODE_PRIVATE).getString(KEY, null)
            mutable.value = runCatching { Json.decodeFromString(RevisionLedger.serializer(), raw.orEmpty()) }
                .getOrDefault(RevisionLedger())
            loaded = true
        }
        if (digest == null) {
            digest = runCatching { bundled(context) }
                .onFailure { Log.w(TAG, "Bundled knowledge validation failed", it) }.getOrNull()
        }
        val version = runCatching {
            val info = context.packageManager.getPackageInfo(GAME, 0)
            "${info.versionName.orEmpty()} (${info.longVersionCode})"
        }.getOrNull()
        val previous = mutable.value
        val current = previous.observe(version, digest, System.currentTimeMillis())
        if (previous != current) Log.i(TAG, "Upgrade data: ${current.game} / ${current.knowledge.take(12)}")
        Farming.revisionKey = if (digest == null) Farming.INVALID_DATA else ":game=${current.game}:data=${current.knowledge.take(16)}"
        save(context, current)
    }

    @Synchronized
    fun observeTrace(context: Context, line: String) {
        if (!line.startsWith("Observed upgrade label ")) return
        val value = line.removePrefix("Observed upgrade label ")
        save(context, mutable.value.unknown(value.substringBefore(' '), value.substringAfter(' '),
            known, System.currentTimeMillis()))
    }
}
