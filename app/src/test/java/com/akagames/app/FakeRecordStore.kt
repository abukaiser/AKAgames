package com.akagames.app

import com.akagames.app.data.GameRecordStore
import com.akagames.app.data.ScoreDirection

class FakeRecordStore : GameRecordStore {
    val bests = mutableMapOf<String, Int>()
    val submissions = mutableListOf<Pair<String, Int>>()
    var lastPlayed: String? = null

    override suspend fun submitResult(gameId: String, value: Int, direction: ScoreDirection): Boolean {
        submissions += gameId to value
        val better = direction.isBetter(value, bests[gameId])
        if (better) bests[gameId] = value
        return better
    }

    override suspend fun markPlayed(gameId: String) {
        lastPlayed = gameId
    }

    override suspend fun increment(gameId: String): Int {
        val count = (bests[gameId] ?: 0) + 1
        bests[gameId] = count
        return count
    }
}
