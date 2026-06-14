package com.homeserver.homevoice

import android.content.Context
import android.util.Log
import org.json.JSONObject
import java.text.Normalizer

object HomeVoiceRemotePhrases {
    private const val TAG = "HomeVoiceRemotePhrases"

    data class RemotePhrase(
        val text: String,
        val normalized: String,
        val canonical: String,
        val ruleId: Int,
        val ruleName: String,
        val requiresConfirmation: Boolean,
        val fuzzy: Boolean,
        val risk: String
    )

    data class SnapshotInfo(
        val version: String,
        val lastSyncMs: Long,
        val phraseCount: Int,
        val fuzzyPhraseCount: Int,
        val ruleCount: Int,
        val enabledRuleCount: Int
    )

    fun saveSnapshot(context: Context, json: JSONObject): Boolean {
        if (!json.optBoolean("ok", false)) {
            Log.w(TAG, "Ignoring remote phrase snapshot because ok=false")
            return false
        }

        val version = json.optString("version", "")
        HomeVoiceConfig.saveRemoteVoicePhrasesSnapshot(
            context = context,
            jsonText = json.toString(),
            version = version
        )

        val info = getSnapshotInfo(context)
        Log.d(TAG, "Saved remote voice phrases: version=${info.version} rules=${info.ruleCount} phrases=${info.phraseCount} fuzzy=${info.fuzzyPhraseCount}")
        return true
    }

    fun getSnapshotInfo(context: Context): SnapshotInfo {
        val jsonText = HomeVoiceConfig.getRemoteVoicePhrasesSnapshotJson(context)
        if (jsonText.isBlank()) {
            return SnapshotInfo(
                version = "",
                lastSyncMs = HomeVoiceConfig.getRemoteVoicePhrasesLastSyncMs(context),
                phraseCount = 0,
                fuzzyPhraseCount = 0,
                ruleCount = 0,
                enabledRuleCount = 0
            )
        }

        return try {
            val json = JSONObject(jsonText)
            val counts = json.optJSONObject("counts")
            SnapshotInfo(
                version = json.optString("version", HomeVoiceConfig.getRemoteVoicePhrasesVersion(context)),
                lastSyncMs = HomeVoiceConfig.getRemoteVoicePhrasesLastSyncMs(context),
                phraseCount = counts?.optInt("phrases", -1)?.takeIf { it >= 0 } ?: json.optJSONArray("phrases")?.length() ?: 0,
                fuzzyPhraseCount = counts?.optInt("fuzzyPhrases", -1)?.takeIf { it >= 0 } ?: countFuzzyPhrases(json),
                ruleCount = counts?.optInt("rules", -1)?.takeIf { it >= 0 } ?: json.optJSONArray("rules")?.length() ?: 0,
                enabledRuleCount = counts?.optInt("enabledRules", -1)?.takeIf { it >= 0 } ?: countEnabledRules(json)
            )
        } catch (e: Exception) {
            Log.w(TAG, "Failed to read remote phrase snapshot info", e)
            SnapshotInfo(
                version = HomeVoiceConfig.getRemoteVoicePhrasesVersion(context),
                lastSyncMs = HomeVoiceConfig.getRemoteVoicePhrasesLastSyncMs(context),
                phraseCount = 0,
                fuzzyPhraseCount = 0,
                ruleCount = 0,
                enabledRuleCount = 0
            )
        }
    }

    fun getFuzzyCandidates(context: Context): List<String> {
        return getFuzzyRemotePhrases(context)
            .flatMap { phrase ->
                listOf(
                    phrase.normalized,
                    normalize(phrase.canonical),
                    normalize(phrase.text)
                )
            }
            .filter { it.isNotBlank() }
            .distinct()
    }

    fun getFuzzyRemotePhrases(context: Context): List<RemotePhrase> {
        val jsonText = HomeVoiceConfig.getRemoteVoicePhrasesSnapshotJson(context)
        if (jsonText.isBlank()) return emptyList()

        return try {
            val json = JSONObject(jsonText)
            val phrases = json.optJSONArray("phrases") ?: return emptyList()
            val result = mutableListOf<RemotePhrase>()

            for (i in 0 until phrases.length()) {
                val item = phrases.optJSONObject(i) ?: continue
                val requiresConfirmation = item.optBoolean("requiresConfirmation", false)
                val fuzzy = item.optBoolean("fuzzy", !requiresConfirmation)
                if (!fuzzy || requiresConfirmation) continue

                val normalized = normalize(item.optString("normalized", item.optString("text", "")))
                val canonical = item.optString("canonical", item.optString("text", normalized))
                val text = item.optString("text", canonical)
                if (normalized.isBlank() && canonical.isBlank() && text.isBlank()) continue

                result.add(
                    RemotePhrase(
                        text = text,
                        normalized = normalized.ifBlank { normalize(canonical.ifBlank { text }) },
                        canonical = canonical,
                        ruleId = item.optInt("ruleId", 0),
                        ruleName = item.optString("ruleName", ""),
                        requiresConfirmation = requiresConfirmation,
                        fuzzy = fuzzy,
                        risk = item.optString("risk", "")
                    )
                )
            }

            result.distinctBy { it.normalized }
        } catch (e: Exception) {
            Log.w(TAG, "Failed to parse remote fuzzy phrases", e)
            emptyList()
        }
    }

    private fun countFuzzyPhrases(json: JSONObject): Int {
        val phrases = json.optJSONArray("phrases") ?: return 0
        var count = 0
        for (i in 0 until phrases.length()) {
            val item = phrases.optJSONObject(i) ?: continue
            if (item.optBoolean("fuzzy", false) && !item.optBoolean("requiresConfirmation", false)) count += 1
        }
        return count
    }

    private fun countEnabledRules(json: JSONObject): Int {
        val rules = json.optJSONArray("rules") ?: return 0
        var count = 0
        for (i in 0 until rules.length()) {
            val item = rules.optJSONObject(i) ?: continue
            if (item.optBoolean("enabled", false)) count += 1
        }
        return count
    }

    private fun normalize(input: String): String {
        val lower = input.lowercase().trim()
        val noAccents = Normalizer.normalize(lower, Normalizer.Form.NFD)
            .replace(Regex("\\p{Mn}+"), "")

        return noAccents
            .replace(Regex("[^a-z0-9\\s]"), " ")
            .replace(Regex("\\s+"), " ")
            .trim()
    }
}
