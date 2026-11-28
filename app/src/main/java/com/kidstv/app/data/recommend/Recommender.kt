package com.kidstv.app.data.recommend

import com.kidstv.app.data.db.VideoEntity
import com.kidstv.app.data.db.VideoStatsEntity
import java.text.Normalizer
import kotlin.math.ln
import kotlin.math.sqrt

data class ScoredVideo(
    val video: VideoEntity,
    val score: Double,
    /** Explicação curta, mostrada para os pais. */
    val reason: String
)

/** Perfil de gosto da criança, montado a partir das curtidas e do que ela assiste até o fim. */
data class TasteProfile(
    val tokenWeights: Map<String, Double>,
    val channelWeights: Map<String, Double>
) {
    /** Palavras e canais de que a criança mais gosta (para sugerir buscas aos pais). */
    fun topInterests(limit: Int = 8): List<String> {
        val channels = channelWeights.filterValues { it > 0.5 }.entries.sortedByDescending { it.value }
            .map { it.key }
        val tokens = tokenWeights.filterValues { it > 0.5 }.entries.sortedByDescending { it.value }
            .map { it.key }
        return (channels.take(limit / 2) + tokens).distinct().take(limit)
    }
}

/**
 * Recomendação "inteligente" local (nada sai do aparelho). Mistura:
 *  - avaliação explícita (gostei / não gostei);
 *  - sinais implícitos: assistiu até o fim, repetiu, pulou logo no começo;
 *  - semelhança de conteúdo (palavras do título e canal) com o que a criança gosta;
 *  - novidade (vídeos ainda não vistos ganham chance) e anti-repetição (viu há pouco, desce).
 */
object Recommender {

    private const val HOUR = 60L * 60L * 1000L

    private val STOPWORDS = setOf(
        "the", "and", "for", "with", "you", "your", "from", "official", "video", "videos", "music",
        "para", "com", "uma", "um", "dos", "das", "que", "por", "como", "mais", "seu", "sua",
        "oficial", "clipe", "infantil", "infantis", "crianca", "criancas", "kids", "episodio",
        "ep", "full", "hd", "completo", "parte", "temporada", "nova", "novo", "youtube"
    )

    fun tokenize(text: String?): List<String> {
        if (text.isNullOrBlank()) return emptyList()
        val plain = Normalizer.normalize(text.lowercase(), Normalizer.Form.NFD)
            .replace(Regex("\\p{M}+"), "")
        return plain.split(Regex("[^a-z0-9]+"))
            .filter { it.length >= 3 && it !in STOPWORDS && it.any(Char::isLetter) }
            .distinct()
    }

    /** Quanto a criança gostou de um vídeo, de -1 (odiou) a +1 (amou), só pelos sinais. */
    fun affinity(stats: VideoStatsEntity?): Double {
        if (stats == null) return 0.0
        var a = 0.0
        if (stats.rating > 0) a += 1.0
        if (stats.rating < 0) a -= 1.2
        if (stats.playCount > 0) {
            val completion = stats.completedCount.toDouble() / stats.playCount
            val skip = stats.skipCount.toDouble() / stats.playCount
            a += 0.6 * completion - 0.8 * skip
            if (stats.completedCount >= 2) a += 0.3 // repetiu até o fim: sinal forte
        }
        return a.coerceIn(-1.5, 1.5)
    }

    fun buildProfile(videos: List<VideoEntity>, stats: Map<Long, VideoStatsEntity>): TasteProfile {
        val tokens = HashMap<String, Double>()
        val channels = HashMap<String, Double>()
        videos.forEach { v ->
            val a = affinity(stats[v.id])
            if (a == 0.0) return@forEach
            tokenize(v.title).forEach { t -> tokens[t] = (tokens[t] ?: 0.0) + a }
            v.channelOrAuthor?.trim()?.takeIf { it.isNotEmpty() && it != "YouTube" && it != "Dispositivo" }
                ?.let { c -> channels[c] = (channels[c] ?: 0.0) + a }
        }
        return TasteProfile(tokens, channels)
    }

    fun rank(
        videos: List<VideoEntity>,
        stats: Map<Long, VideoStatsEntity>,
        now: Long = System.currentTimeMillis()
    ): List<ScoredVideo> {
        if (videos.isEmpty()) return emptyList()
        val profile = buildProfile(videos, stats)
        val day = now / (24 * HOUR)

        return videos.map { v ->
            val s = stats[v.id]
            var score = 0.0
            val reasons = mutableListOf<Pair<Double, String>>()

            // 1) avaliação explícita
            when {
                (s?.rating ?: 0) > 0 -> { score += 3.0; reasons += 3.0 to "Gostou" }
                (s?.rating ?: 0) < 0 -> { score -= 6.0; reasons += 6.0 to "Não gostou" }
            }

            // 2) sinais implícitos
            if (s != null && s.playCount > 0) {
                val completion = s.completedCount.toDouble() / s.playCount
                val skip = s.skipCount.toDouble() / s.playCount
                val implicit = 1.5 * completion - 2.0 * skip + 0.4 * ln(1.0 + s.completedCount)
                score += implicit
                if (completion >= 0.6) reasons += implicit to "Costuma assistir até o fim"
                if (skip >= 0.5) reasons += -implicit to "Costuma pular"
            }

            // 3) semelhança de conteúdo com o que a criança gosta (sem contar o próprio vídeo)
            val own = affinity(s)
            val vTokens = tokenize(v.title)
            if (vTokens.isNotEmpty()) {
                val sum = vTokens.sumOf { t ->
                    val w = (profile.tokenWeights[t] ?: 0.0) - if (own != 0.0) own else 0.0
                    w
                }
                val sim = (sum / sqrt(vTokens.size.toDouble())).coerceIn(-3.0, 3.0)
                score += 0.8 * sim
                if (sim > 0.6) {
                    val best = vTokens.maxByOrNull { profile.tokenWeights[it] ?: 0.0 }
                    reasons += sim to "Parecido com vídeos de que gosta (\"$best\")"
                }
            }
            val ch = v.channelOrAuthor?.trim()
            val chWeight = ((ch?.let { profile.channelWeights[it] } ?: 0.0) - own).coerceIn(-3.0, 3.0)
            score += 0.9 * chWeight
            if (chWeight > 0.6) reasons += chWeight to "Gosta do canal $ch"

            // 4) novidade e anti-repetição
            if (s == null || s.playCount == 0) {
                score += 0.8
                reasons += 0.5 to "Ainda não assistiu"
                if (now - v.createdAt < 3 * 24 * HOUR) score += 0.5
            } else {
                val since = now - s.lastPlayedAt
                if (since < 2 * HOUR) score -= 1.5 else if (since < 24 * HOUR) score -= 0.5
            }

            // 5) um pouco de variedade a cada dia, determinística
            val jitter = (((v.id * 31 + day) * 2654435761L) ushr 16 and 0xFFFF) / 65535.0 * 0.3
            score += jitter

            val reason = reasons.maxByOrNull { it.first }?.second ?: "Do catálogo"
            ScoredVideo(v, score, reason)
        }.sortedByDescending { it.score }
    }
}
