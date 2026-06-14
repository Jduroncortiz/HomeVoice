package com.homeserver.homevoice

import android.content.Context
import android.util.Log
import java.text.Normalizer
import kotlin.math.max

object HomeVoiceFuzzyMatcher {
    private const val TAG = "HomeVoiceFuzzy"

    data class MatchResult(
        val original: String,
        val canonical: String,
        val scorePercent: Int,
        val matched: Boolean
    )

    fun correctIfSimilar(context: Context, input: String): MatchResult {
        val original = normalize(input)
        if (original.isBlank() || !HomeVoiceConfig.getFuzzyCommandCorrectionEnabled(context)) {
            return MatchResult(original = original, canonical = original, scorePercent = 0, matched = false)
        }

        val threshold = HomeVoiceConfig.getFuzzyCommandThresholdPercent(context)
        val candidates = buildCandidates(context)
        if (candidates.isEmpty()) {
            return MatchResult(original = original, canonical = original, scorePercent = 0, matched = false)
        }

        var bestCandidate = original
        var bestScore = 0

        for (candidate in candidates) {
            val candidateNorm = normalize(candidate)
            if (candidateNorm.isBlank()) continue

            val score = similarityPercent(original, candidateNorm)
            if (score > bestScore) {
                bestScore = score
                bestCandidate = candidateNorm
            }
        }

        val matched = bestScore >= threshold && bestCandidate != original
        if (matched) {
            Log.d(TAG, "Fuzzy command corrected: '$original' -> '$bestCandidate' score=$bestScore threshold=$threshold")
            return MatchResult(
                original = original,
                canonical = bestCandidate,
                scorePercent = bestScore,
                matched = true
            )
        }

        Log.d(TAG, "Fuzzy command no match: '$original' best='$bestCandidate' score=$bestScore threshold=$threshold")
        return MatchResult(original = original, canonical = original, scorePercent = bestScore, matched = false)
    }

    private fun buildCandidates(context: Context): List<String> {
        val remote = HomeVoiceRemotePhrases.getFuzzyCandidates(context)
            .map { normalize(stripWakePrefix(context, it)) }
            .filter { it.isNotBlank() }
            .filterNot { looksLikeNonHomeCommand(it) }
            .distinct()

        if (remote.isNotEmpty()) {
            Log.d(TAG, "Using ${remote.size} remote fuzzy candidates from server snapshot")
            return remote
        }

        Log.w(TAG, "No remote fuzzy candidates available; using local fallback candidates")

        val configured = HomeVoiceConfig.getFuzzyCommandPhrasesList(context)
        val extra = HomeVoiceConfig.getExtraPhrasesList(context)
            .filterNot { phrase -> startsWithWakePhrase(context, phrase) }

        return (configured + extra)
            .map { normalize(stripWakePrefix(context, it)) }
            .filter { it.isNotBlank() }
            .filterNot { looksLikeNonHomeCommand(it) }
            .distinct()
    }

    private fun looksLikeNonHomeCommand(text: String): Boolean {
        val questionPrefixes = listOf(
            "que ", "quien ", "cuando ", "donde ", "como ", "cual ", "cuanto ", "por que ",
            "pregunta", "consulta", "define", "explica", "dime la hora", "que hora"
        )
        return questionPrefixes.any { text == it.trim() || text.startsWith(it) }
    }

    private fun startsWithWakePhrase(context: Context, input: String): Boolean {
        val text = normalize(input)
        val wakePhrases = (HomeVoiceConfig.getWakePhrasesList(context) + HomeVoiceConfig.getMovieWakePhrasesList(context))
            .map { normalize(it) }
            .filter { it.isNotBlank() }

        return wakePhrases.any { wake -> text == wake || text.startsWith("$wake ") }
    }

    private fun stripWakePrefix(context: Context, input: String): String {
        var text = normalize(input)
        val wakePhrases = (HomeVoiceConfig.getWakePhrasesList(context) + HomeVoiceConfig.getMovieWakePhrasesList(context))
            .map { normalize(it) }
            .filter { it.isNotBlank() }
            .sortedByDescending { it.length }

        for (wake in wakePhrases) {
            if (text == wake) return ""
            if (text.startsWith("$wake ")) {
                text = text.removePrefix(wake).trim()
                break
            }
        }

        return text
    }

    private fun similarityPercent(a: String, b: String): Int {
        if (a == b) return 100
        if (a.isBlank() || b.isBlank()) return 0

        val charScore = normalizedLevenshteinPercent(a, b)
        val tokenScore = tokenSimilarityPercent(a, b)

        return max(charScore, tokenScore)
    }

    private fun normalizedLevenshteinPercent(a: String, b: String): Int {
        val distance = levenshtein(a, b)
        val maxLen = max(a.length, b.length).coerceAtLeast(1)
        return (((maxLen - distance).toDouble() / maxLen.toDouble()) * 100.0).toInt().coerceIn(0, 100)
    }

    private fun tokenSimilarityPercent(a: String, b: String): Int {
        val aTokens = a.split(Regex("\\s+")).filter { it.isNotBlank() }
        val bTokens = b.split(Regex("\\s+")).filter { it.isNotBlank() }
        if (aTokens.isEmpty() || bTokens.isEmpty()) return 0

        var scoreSum = 0
        for (tokenA in aTokens) {
            val best = bTokens.maxOf { tokenB -> normalizedLevenshteinPercent(tokenA, tokenB) }
            scoreSum += best
        }

        val average = scoreSum / aTokens.size
        val lengthPenalty = (minOf(aTokens.size, bTokens.size).toDouble() / maxOf(aTokens.size, bTokens.size).toDouble())
        return (average * lengthPenalty).toInt().coerceIn(0, 100)
    }

    private fun levenshtein(a: String, b: String): Int {
        val previous = IntArray(b.length + 1) { it }
        val current = IntArray(b.length + 1)

        for (i in 1..a.length) {
            current[0] = i
            for (j in 1..b.length) {
                val cost = if (a[i - 1] == b[j - 1]) 0 else 1
                current[j] = minOf(
                    current[j - 1] + 1,
                    previous[j] + 1,
                    previous[j - 1] + cost
                )
            }
            for (j in previous.indices) {
                previous[j] = current[j]
            }
        }

        return previous[b.length]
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
