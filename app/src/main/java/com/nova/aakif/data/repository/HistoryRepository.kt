package com.nova.aakif.data.repository

import com.nova.aakif.data.local.CommandHistoryDao
import com.nova.aakif.data.local.CommandHistoryEntity
import kotlinx.coroutines.flow.Flow

class HistoryRepository(private val dao: CommandHistoryDao) {
    val recentHistory: Flow<List<CommandHistoryEntity>> = dao.observeRecent()

    suspend fun record(
        rawUtterance: String,
        cleanedUtterance: String,
        languageCode: String,
        engineUsed: String,
        actionSummary: String,
        succeeded: Boolean
    ) {
        dao.insert(
            CommandHistoryEntity(
                rawUtterance = rawUtterance,
                cleanedUtterance = cleanedUtterance,
                languageCode = languageCode,
                engineUsed = engineUsed,
                actionSummary = actionSummary,
                succeeded = succeeded
            )
        )
    }

    suspend fun delete(id: Long) = dao.deleteById(id)

    suspend fun clearAll() = dao.clearAll()
}
