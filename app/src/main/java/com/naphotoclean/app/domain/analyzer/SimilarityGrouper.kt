package com.naphotoclean.app.domain.analyzer

/**
 * Lightweight descriptor used for perceptual similarity grouping.
 */
data class SimilarityCandidate(
    val mediaStoreId: Long,
    val dHash: Long,
    val sharpnessScore: Double,
    val sizeBytes: Long = 0L
)

data class SimilarityGroup(
    val groupId: String,
    val bestPhotoId: Long,
    val memberIds: List<Long>
)

/**
 * Groups visually similar photos whose 64-bit dHash Hamming distance is <= [maxHammingDistance]
 * using Disjoint Set Union (Union-Find), and identifies the sharpest photo in each group as best.
 */
object SimilarityGrouper {

    fun groupSimilar(
        candidates: List<SimilarityCandidate>,
        maxHammingDistance: Int = 10
    ): List<SimilarityGroup> {
        val n = candidates.size
        if (n < 2) return emptyList()

        val parent = IntArray(n) { it }
        val rank = IntArray(n)

        fun find(x: Int): Int {
            var root = x
            while (parent[root] != root) {
                parent[root] = parent[parent[root]]
                root = parent[root]
            }
            return root
        }

        fun union(a: Int, b: Int) {
            val ra = find(a)
            val rb = find(b)
            if (ra == rb) return
            when {
                rank[ra] < rank[rb] -> parent[ra] = rb
                rank[ra] > rank[rb] -> parent[rb] = ra
                else -> {
                    parent[rb] = ra
                    rank[ra]++
                }
            }
        }

        val hashes = LongArray(n) { candidates[it].dHash }
        for (i in 0 until n) {
            val hashI = hashes[i]
            for (j in i + 1 until n) {
                if (PerceptualHasher.hammingDistance(hashI, hashes[j]) <= maxHammingDistance) {
                    union(i, j)
                }
            }
        }

        val clusters = LinkedHashMap<Int, MutableList<SimilarityCandidate>>()
        for (i in 0 until n) {
            val root = find(i)
            clusters.getOrPut(root) { mutableListOf() }.add(candidates[i])
        }

        return clusters.values
            .filter { it.size >= 2 }
            .map { members ->
                val sortedMembers = members.sortedWith(
                    compareByDescending<SimilarityCandidate> { it.sharpnessScore }
                        .thenByDescending { it.sizeBytes }
                        .thenBy { it.mediaStoreId }
                )
                val bestId = sortedMembers.first().mediaStoreId
                SimilarityGroup(
                    groupId = "sim_$bestId",
                    bestPhotoId = bestId,
                    memberIds = sortedMembers.map { it.mediaStoreId }
                )
            }
            .sortedByDescending { it.memberIds.size }
    }

    /**
     * Builds a map from every candidate mediaStoreId to its assigned groupId (or null for singletons).
     */
    fun buildGroupAssignments(
        candidates: List<SimilarityCandidate>,
        maxHammingDistance: Int = 10
    ): Map<Long, String?> {
        val assignments = HashMap<Long, String?>(candidates.size)
        for (candidate in candidates) {
            assignments[candidate.mediaStoreId] = null
        }
        val groups = groupSimilar(candidates, maxHammingDistance)
        for (group in groups) {
            for (memberId in group.memberIds) {
                assignments[memberId] = group.groupId
            }
        }
        return assignments
    }
}
