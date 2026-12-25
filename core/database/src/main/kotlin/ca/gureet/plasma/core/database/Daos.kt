// SPDX-License-Identifier: GPL-3.0-or-later
package ca.gureet.plasma.core.database

import androidx.room.Dao
import androidx.room.Embedded
import androidx.room.Insert
import androidx.room.Query
import androidx.room.Relation
import androidx.room.Transaction
import androidx.room.Upsert
import kotlinx.coroutines.flow.Flow

@Dao
interface SourceDao {
    @Query("SELECT * FROM sources ORDER BY priority, addedAt")
    fun observeAll(): Flow<List<SourceEntity>>

    @Query("SELECT * FROM sources ORDER BY priority, addedAt")
    suspend fun all(): List<SourceEntity>

    @Query("SELECT * FROM sources WHERE id = :id")
    suspend fun get(id: String): SourceEntity?

    @Query("UPDATE sources SET enabled = :enabled WHERE id = :id")
    suspend fun setEnabled(id: String, enabled: Boolean)

    /** Playback for This Source (brief 4.20); the guide's time offset moves its programmes too, so it's set with them. */
    @Query(
        """
        UPDATE sources SET streamFormat = :streamFormat, bufferChoice = :bufferChoice, audioOutputChoice = :audioOutputChoice,
            catchupOffsetMinutes = :catchupOffsetMinutes, engineChoice = :engineChoice, useHub = :useHub, userAgent = :userAgent,
            referrer = :referrer, extraHeadersEnc = :extraHeadersEnc, udpxy = :udpxy
        WHERE id = :id
        """,
    )
    suspend fun setPlayback(
        id: String,
        streamFormat: String,
        bufferChoice: Int?,
        audioOutputChoice: Int?,
        catchupOffsetMinutes: Int,
        engineChoice: Int?,
        useHub: Boolean?,
        userAgent: String?,
        referrer: String?,
        extraHeadersEnc: String?,
        udpxy: String?,
    )

    @Upsert
    suspend fun upsert(source: SourceEntity)

    // Imports change a source a field or two at a time, so a channel refresh and a guide import
    // running together never write back each other's old copy.

    @Query("UPDATE sources SET channelsRefreshedAt = :at, lastError = NULL WHERE id = :id")
    suspend fun markChannelsRefreshed(id: String, at: Long)

    @Query("UPDATE sources SET lastError = :error WHERE id = :id")
    suspend fun markError(id: String, error: String)

    @Query(
        """
        UPDATE sources SET status = :status, expiresAt = :expiresAt, maxConnections = :maxConnections,
            activeConnections = :activeConnections, outputFormats = :outputFormats, serverTimeZone = :serverTimeZone
        WHERE id = :id
        """,
    )
    suspend fun markAccount(
        id: String,
        status: String?,
        expiresAt: Long?,
        maxConnections: Int?,
        activeConnections: Int?,
        outputFormats: String,
        serverTimeZone: String?,
    )

    @Query("UPDATE sources SET playlistGuideUrlsEnc = :sealed WHERE id = :id")
    suspend fun markPlaylistGuides(id: String, sealed: String?)

    /** Its groups and channels go with it (foreign keys); the guide and favorites are removed by the caller. */
    @Query("DELETE FROM sources WHERE id = :id")
    suspend fun delete(id: String)
}

/** A channel's new number, after numbering ran again for every source. */
data class NumberUpdate(val id: String, val number: Int, val numberReason: String, val wantedNumber: Int?)

/** A source's channel count. */
data class SourceChannelCount(val sourceId: String, val channels: Int)

/** A number for each source: its movies, its series or its days of catch-up (#189). */
data class SourceCount(val sourceId: String, val count: Int)

@Dao
abstract class ChannelDao {
    /** Every channel of the sources turned on, in number order. */
    @Query("SELECT c.* FROM channels c JOIN sources s ON s.id = c.sourceId WHERE s.enabled = 1 ORDER BY c.number")
    abstract fun observeAll(): Flow<List<ChannelEntity>>

    @Query("SELECT * FROM channels ORDER BY number")
    abstract suspend fun all(): List<ChannelEntity>

    /** A source's channels in the provider's order, as numbering reads them. */
    @Query("SELECT * FROM channels WHERE sourceId = :sourceId ORDER BY position")
    abstract suspend fun forSource(sourceId: String): List<ChannelEntity>

    @Query("SELECT * FROM channels WHERE id = :id")
    abstract suspend fun get(id: String): ChannelEntity?

    /**
     * Every channel of the sources turned on, in the order numbering goes through them: the
     * primary source first, each source in the provider's order (brief 5.2).
     */
    @Query("SELECT c.* FROM channels c JOIN sources s ON s.id = c.sourceId WHERE s.enabled = 1 ORDER BY s.priority, s.addedAt, c.position")
    abstract suspend fun inNumberingOrder(): List<ChannelEntity>

    /** The channels of the sources turned on that have [number]. */
    @Query("SELECT c.* FROM channels c JOIN sources s ON s.id = c.sourceId WHERE s.enabled = 1 AND c.number = :number")
    abstract suspend fun withNumber(number: Int): List<ChannelEntity>

    @Query("SELECT COUNT(*) FROM channels")
    abstract fun observeCount(): Flow<Int>

    /** Every logo the channels have, their sources' and the guide's, once each (#228). */
    @Query("SELECT logo FROM channels WHERE logo IS NOT NULL UNION SELECT guideLogo FROM channels WHERE guideLogo IS NOT NULL")
    abstract fun observeLogos(): Flow<List<String>>

    /** How many channels each source has, turned on or not (Portals & Playlists, brief 4.20). */
    @Query("SELECT sourceId, COUNT(*) AS channels FROM channels GROUP BY sourceId")
    abstract fun observeCountsBySource(): Flow<List<SourceChannelCount>>

    /** The most days of catch-up any of each source's channels has, turned on or not (the source's Library row, #189). */
    @Query("SELECT sourceId, COALESCE(MAX(catchupDays), 0) AS count FROM channels GROUP BY sourceId")
    abstract fun observeCatchUpDaysBySource(): Flow<List<SourceCount>>

    @Upsert
    protected abstract suspend fun upsertGroups(groups: List<GroupEntity>)

    @Upsert
    protected abstract suspend fun upsertChannels(channels: List<ChannelEntity>)

    /** The provider's groups an import didn't see; the user's own stay. */
    @Query("DELETE FROM channel_groups WHERE sourceId = :sourceId AND generation != :generation AND custom = 0")
    protected abstract suspend fun deleteOlderGroups(sourceId: String, generation: Long)

    @Query("DELETE FROM channels WHERE sourceId = :sourceId AND generation != :generation")
    protected abstract suspend fun deleteOlderChannels(sourceId: String, generation: Long)

    @Query("UPDATE channels SET number = :number, numberReason = :numberReason, wantedNumber = :wantedNumber WHERE id = :id")
    protected abstract suspend fun setNumber(id: String, number: Int, numberReason: String, wantedNumber: Int?)

    /**
     * Swaps in a source's new channels and groups in one transaction, so a failed import never
     * leaves a list half-written (brief 5.1), and renumbers other sources' channels where needed.
     * Hidden and locked flags are the caller's to carry over.
     */
    @Transaction
    open suspend fun replaceSource(
        sourceId: String,
        generation: Long,
        groups: List<GroupEntity>,
        channels: List<ChannelEntity>,
        renumbered: List<NumberUpdate> = emptyList(),
    ) {
        upsertGroups(groups)
        upsertChannels(channels)
        deleteOlderChannels(sourceId, generation)
        deleteOlderGroups(sourceId, generation)
        renumbered.forEach { setNumber(it.id, it.number, it.numberReason, it.wantedNumber) }
    }

    @Upsert
    protected abstract suspend fun upsertOverrides(overrides: List<NumberOverrideEntity>)

    @Query("DELETE FROM number_overrides")
    protected abstract suspend fun deleteChoices()

    /**
     * The user's numbers (brief 4.30): kept as overrides, so they survive refreshes, and given to
     * the channels now, in one transaction.
     */
    @Transaction
    open suspend fun choose(overrides: List<NumberOverrideEntity>, numbers: List<NumberUpdate>) {
        upsertOverrides(overrides)
        numbers.forEach { setNumber(it.id, it.number, it.numberReason, it.wantedNumber) }
    }

    /**
     * Gives channels new numbers in one transaction. [forgetChoices] drops the numbers the user
     * chose, when every channel is numbered afresh (brief 5.2).
     */
    @Transaction
    open suspend fun renumber(numbers: List<NumberUpdate>, forgetChoices: Boolean = false) {
        if (forgetChoices) deleteChoices()
        numbers.forEach { setNumber(it.id, it.number, it.numberReason, it.wantedNumber) }
    }

    @Query("UPDATE channels SET epgKey = NULL WHERE sourceId = :sourceId")
    protected abstract suspend fun clearEpgKeys(sourceId: String)

    @Query("UPDATE channels SET epgKey = :epgKey WHERE id = :id")
    protected abstract suspend fun setEpgKey(id: String, epgKey: String)

    @Query("UPDATE channels SET guideLogo = NULL WHERE sourceId = :sourceId")
    protected abstract suspend fun clearGuideLogos(sourceId: String)

    @Query("UPDATE channels SET guideLogo = :logo WHERE id = :id")
    protected abstract suspend fun setGuideLogo(id: String, logo: String)

    /**
     * Points a source's channels at the guide channels they were matched to (brief 5.3), with those
     * channels' [logos], by channel id.
     */
    @Transaction
    open suspend fun setEpgKeys(sourceId: String, keys: Map<String, String>, logos: Map<String, String> = emptyMap()) {
        clearEpgKeys(sourceId)
        clearGuideLogos(sourceId)
        keys.forEach { (channelId, epgKey) -> setEpgKey(channelId, epgKey) }
        logos.forEach { (channelId, logo) -> setGuideLogo(channelId, logo) }
    }

    @Query("UPDATE channels SET hidden = :hidden WHERE id = :id")
    abstract suspend fun setHidden(id: String, hidden: Boolean)

    @Query("UPDATE channels SET locked = :locked WHERE id = :id")
    abstract suspend fun setLocked(id: String, locked: Boolean)

    @Query("UPDATE channels SET hidden = :hidden WHERE id IN (:ids)")
    protected abstract suspend fun setHiddenIn(ids: List<String>, hidden: Boolean)

    @Query("UPDATE channels SET locked = :locked WHERE id IN (:ids)")
    protected abstract suspend fun setLockedIn(ids: List<String>, locked: Boolean)

    /** Hides channels, or shows them again, many at once (Edit in a Browser), as one change. */
    @Transaction
    open suspend fun setHiddenAll(ids: Collection<String>, hidden: Boolean) = ids.chunked(MAX_ARGUMENTS).forEach { setHiddenIn(it, hidden) }

    /** Locks channels with the PIN, or unlocks them, many at once (Edit in a Browser), as one change. */
    @Transaction
    open suspend fun setLockedAll(ids: Collection<String>, locked: Boolean) = ids.chunked(MAX_ARGUMENTS).forEach { setLockedIn(it, locked) }
}

/** The most ids one statement takes: the TV's SQLite may allow no more than 999 arguments. */
internal const val MAX_ARGUMENTS = 500

@Dao
interface GroupDao {
    /** Every group of the sources turned on, the primary source's first, each in the provider's order. */
    @Query("SELECT g.* FROM channel_groups g JOIN sources s ON s.id = g.sourceId WHERE s.enabled = 1 ORDER BY s.priority, g.position")
    fun observeAll(): Flow<List<GroupEntity>>

    @Query("SELECT * FROM channel_groups WHERE sourceId = :sourceId")
    suspend fun forSource(sourceId: String): List<GroupEntity>

    @Query("UPDATE channel_groups SET hidden = :hidden WHERE id = :id")
    suspend fun setHidden(id: String, hidden: Boolean)

    /** Locks the group with the PIN, or not; null leaves it to Lock Adult Groups (brief 5.12). */
    @Query("UPDATE channel_groups SET locked = :locked WHERE id = :id")
    suspend fun setLocked(id: String, locked: Boolean?)

    /** Makes the group kid-safe, or not; null leaves it to Kids Words (brief 5.11). */
    @Query("UPDATE channel_groups SET kidSafe = :kidSafe WHERE id = :id")
    suspend fun setKidSafe(id: String, kidSafe: Boolean?)
}

@Dao
abstract class ProgrammeDao {
    @Insert
    abstract suspend fun insertAll(programmes: List<ProgrammeEntity>)

    /** For the guide importer, which reads a stream on a background thread and writes as it goes. */
    @Insert
    abstract fun insertAllBlocking(programmes: List<ProgrammeEntity>)

    @Query("SELECT MAX(generation) FROM programmes WHERE sourceId = :sourceId")
    abstract suspend fun maxGeneration(sourceId: String): Long?

    /** Removes a source's guide except the import [generation] just wrote. */
    @Query("DELETE FROM programmes WHERE sourceId = :sourceId AND generation != :generation")
    abstract suspend fun deleteOtherGenerations(sourceId: String, generation: Long)

    /** Removes what a failed import wrote, leaving the guide as it was. */
    @Query("DELETE FROM programmes WHERE sourceId = :sourceId AND generation = :generation")
    abstract suspend fun deleteGeneration(sourceId: String, generation: Long)

    @Query("DELETE FROM programmes WHERE sourceId = :sourceId")
    abstract suspend fun deleteForSource(sourceId: String)

    /**
     * A new time offset for a source's guide (brief 5.16): its programmes move by the difference
     * at once, so the guide needn't be downloaded again. Imports read the new offset from then on.
     */
    @Transaction
    open suspend fun setGuideOffset(sourceId: String, minutes: Int) {
        val before = guideOffsetOf(sourceId) ?: return
        if (before == minutes) return
        writeGuideOffset(sourceId, minutes)
        shift(sourceId, (minutes - before) * MINUTE_MS)
    }

    @Query("SELECT epgOffsetMinutes FROM sources WHERE id = :sourceId")
    protected abstract suspend fun guideOffsetOf(sourceId: String): Int?

    @Query("UPDATE sources SET epgOffsetMinutes = :minutes WHERE id = :sourceId")
    protected abstract suspend fun writeGuideOffset(sourceId: String, minutes: Int)

    @Query("UPDATE programmes SET startAt = startAt + :deltaMs, endAt = endAt + :deltaMs WHERE sourceId = :sourceId")
    protected abstract suspend fun shift(sourceId: String, deltaMs: Long)

    /** Drops what ended before [before] (pruning, brief 5.3). */
    @Query("DELETE FROM programmes WHERE endAt < :before")
    abstract suspend fun prune(before: Long)

    /**
     * Everything on between [from] and [to], for every channel: each source's complete guide only,
     * never one that's still being written. As one query, which is what a window holds: the
     * screens read the same rows a few guide channels at a time ([forKeys] over [epgKeys]), since
     * Android runs a query again for each 2 MB of rows it hands over.
     */
    @Query(
        """
        SELECT p.* FROM programmes p JOIN sources s ON p.sourceId = s.id
        WHERE p.generation = s.guideGeneration AND p.startAt < :to AND p.endAt > :from
        ORDER BY p.epgKey, p.startAt
        """,
    )
    abstract fun observeWindow(from: Long, to: Long): Flow<List<ProgrammeEntity>>

    @Query(
        """
        SELECT p.* FROM programmes p JOIN sources s ON p.sourceId = s.id
        WHERE p.generation = s.guideGeneration AND p.epgKey = :epgKey AND p.startAt < :to AND p.endAt > :from
        ORDER BY p.startAt
        """,
    )
    abstract suspend fun forKey(epgKey: String, from: Long, to: Long): List<ProgrammeEntity>

    /**
     * Everything on between [from] and [to] on the guide channels [epgKeys] alone, by guide
     * channel: a few channels' worth of [observeWindow]. The cross join reads the programmes
     * first, each channel's on its own index, whatever SQLite would guess of the join.
     */
    @Query(
        """
        SELECT p.* FROM programmes p CROSS JOIN sources s ON p.sourceId = s.id
        WHERE p.generation = s.guideGeneration AND p.epgKey IN (:epgKeys) AND p.startAt < :to AND p.endAt > :from
        ORDER BY p.epgKey, p.startAt
        """,
    )
    abstract suspend fun forKeys(epgKeys: List<String>, from: Long, to: Long): List<ProgrammeEntity>

    /** Every guide channel with a programme, in the order [observeWindow] gives them: read from the index alone. */
    @Query("SELECT DISTINCT epgKey FROM programmes ORDER BY epgKey")
    abstract suspend fun epgKeys(): List<String>

    /**
     * What starts between [from] and [to] titled [title], whatever its case: a Record Series rule's
     * airings (brief 5.6).
     */
    @Query(
        """
        SELECT p.* FROM programmes p JOIN sources s ON p.sourceId = s.id
        WHERE p.generation = s.guideGeneration AND p.title = :title COLLATE NOCASE AND p.startAt >= :from AND p.startAt < :to
        ORDER BY p.startAt
        """,
    )
    abstract suspend fun titled(title: String, from: Long, to: Long): List<ProgrammeEntity>

    /** When the last programme of every complete guide ends: how far ahead the guide goes. */
    @Query("SELECT MAX(p.endAt) FROM programmes p JOIN sources s ON p.sourceId = s.id WHERE p.generation = s.guideGeneration")
    abstract fun observeLatestEnd(): Flow<Long?>

    @Query("UPDATE sources SET guideGeneration = :generation, guideRefreshedAt = :at, lastError = NULL WHERE id = :sourceId")
    protected abstract suspend fun markGuide(sourceId: String, generation: Long, at: Long)

    /** A guide that lists a programme twice keeps the first: one programme per channel and start. */
    @Query(
        """
        DELETE FROM programmes WHERE sourceId = :sourceId AND generation = :generation AND rowId NOT IN
        (SELECT MIN(rowId) FROM programmes WHERE sourceId = :sourceId AND generation = :generation GROUP BY epgKey, startAt)
        """,
    )
    protected abstract suspend fun deleteDuplicates(sourceId: String, generation: Long)

    /** Shows the guide import [generation] just finished, in place of the one before, in one step. */
    @Transaction
    open suspend fun commit(sourceId: String, generation: Long, at: Long) {
        deleteDuplicates(sourceId, generation)
        markGuide(sourceId, generation, at)
        deleteOtherGenerations(sourceId, generation)
    }

    @Query("SELECT COUNT(*) FROM programmes WHERE sourceId = :sourceId")
    abstract suspend fun countForSource(sourceId: String): Int
}

@Dao
interface ReminderDao {
    @Query("SELECT * FROM reminders WHERE profileId = :profileId ORDER BY startAt")
    fun observe(profileId: String): Flow<List<ReminderEntity>>

    @Upsert
    suspend fun upsert(reminder: ReminderEntity)

    @Query("DELETE FROM reminders WHERE id = :id")
    suspend fun remove(id: String)

    /** Reminders whose programme has started: done, or missed while Plasma was away. */
    @Query("DELETE FROM reminders WHERE startAt < :before")
    suspend fun removeStartedBefore(before: Long)

    @Query("DELETE FROM reminders WHERE substr(channelId, 1, length(:sourceId) + 1) = :sourceId || ':'")
    suspend fun removeForSource(sourceId: String)
}

@Dao
abstract class FavoriteDao {
    @Query("SELECT * FROM favorites WHERE profileId = :profileId ORDER BY position")
    abstract fun observe(profileId: String): Flow<List<FavoriteEntity>>

    @Query("SELECT * FROM favorites WHERE profileId = :profileId ORDER BY position")
    abstract suspend fun list(profileId: String): List<FavoriteEntity>

    /** Every profile's favorites, each profile's in its order. */
    @Query("SELECT * FROM favorites ORDER BY profileId, position")
    abstract fun observeEvery(): Flow<List<FavoriteEntity>>

    @Upsert
    protected abstract suspend fun upsertAll(favorites: List<FavoriteEntity>)

    @Query("DELETE FROM favorites WHERE profileId = :profileId AND channelId = :channelId")
    abstract suspend fun remove(profileId: String, channelId: String)

    /** Removes a channel's favorite kept under any of [channelIds]: a merged channel's ids on each of its sources (5.1). */
    @Query("DELETE FROM favorites WHERE profileId = :profileId AND channelId IN (:channelIds)")
    abstract suspend fun removeAll(profileId: String, channelIds: List<String>)

    /** Removes the favorites of a source's channels, whose ids start with "sourceId:". */
    @Query("DELETE FROM favorites WHERE channelId LIKE :sourceId || ':%'")
    abstract suspend fun removeForSource(sourceId: String)

    /**
     * Adds [channelId] at the end of the profile's favorites, unless the channel is one already:
     * kept under its own id or one of [sameChannel], a merged channel's ids on its other sources (5.1).
     */
    @Transaction
    open suspend fun add(profileId: String, channelId: String, sameChannel: Set<String>) {
        val current = list(profileId)
        if (current.any { it.channelId == channelId || it.channelId in sameChannel }) return
        upsertAll(listOf(FavoriteEntity(profileId, channelId, (current.maxOfOrNull { it.position } ?: 0) + 1)))
    }

    /**
     * Menu › Move (brief 5.2): the favorite kept under any of [channel] comes right after the first
     * one kept under any of [after], or first when that's null. A merged channel may be kept under
     * the ids of several of its sources (5.1), and they move together.
     */
    @Transaction
    open suspend fun move(profileId: String, channel: Set<String>, after: Set<String>?) {
        val ids = list(profileId).map { it.channelId }
        val carried = ids.filter { it in channel }
        val rest = ids.filter { it !in channel }
        val at = if (after == null) 0 else rest.indexOfFirst { it in after } + 1
        if (carried.isEmpty() || at == 0 && after != null) return
        upsertAll((rest.take(at) + carried + rest.drop(at)).mapIndexed { i, id -> FavoriteEntity(profileId, id, i + 1) })
    }

    /**
     * Live TV's Favorites: a channel taken out, and back in before it went from the list, is a
     * favorite again in the place it had, right after the one kept under any of [after] (first when
     * that's null), in one transaction. [channelId] and [sameChannel] are as for [add].
     */
    @Transaction
    open suspend fun putBack(profileId: String, channelId: String, sameChannel: Set<String>, after: Set<String>?) {
        add(profileId, channelId, sameChannel)
        move(profileId, sameChannel + channelId, after)
    }

    /**
     * Edit in a Browser: [channels] at the end of the profile's favorites, in their order, each as
     * [add] takes one (its id, and a merged channel's ids on its other sources); a channel that's a
     * favorite already stays where it is.
     */
    @Transaction
    open suspend fun addAll(profileId: String, channels: List<Pair<String, Set<String>>>) {
        val current = list(profileId)
        val kept = current.mapTo(HashSet()) { it.channelId }
        var position = current.maxOfOrNull { it.position } ?: 0
        val added = ArrayList<FavoriteEntity>()
        for ((channelId, sameChannel) in channels) {
            if (channelId in kept || sameChannel.any { it in kept }) continue
            kept += channelId
            added += FavoriteEntity(profileId, channelId, ++position)
        }
        if (added.isNotEmpty()) upsertAll(added)
    }

    /** Edit in a Browser: takes out the favorites kept under any of [channelIds], many at once. */
    @Transaction
    open suspend fun removeMany(profileId: String, channelIds: Collection<String>) = channelIds.chunked(MAX_ARGUMENTS).forEach { removeAll(profileId, it) }

    /**
     * Edit in a Browser's new order: [order] names favorites by the ids each may be kept under (a
     * merged channel's, 5.1), in the order wanted. They take the places those favorites had, in that
     * order, and favorites it doesn't name keep theirs.
     */
    @Transaction
    open suspend fun arrange(profileId: String, order: List<Set<String>>) {
        val ids = list(profileId).map { it.channelId }
        val rank = HashMap<String, Int>()
        order.forEachIndexed { i, channel -> channel.forEach { rank.putIfAbsent(it, i) } }
        // Stable: a channel kept under two of its sources' ids keeps those two in their order.
        val wanted = ids.filter { it in rank }.sortedBy { rank.getValue(it) }
        if (wanted.isEmpty()) return
        val next = wanted.iterator()
        val arranged = ids.map { if (it in rank) next.next() else it }
        if (arranged != ids) upsertAll(arranged.mapIndexed { i, id -> FavoriteEntity(profileId, id, i + 1) })
    }
}

@Dao
abstract class RecentChannelDao {
    @Query("SELECT * FROM recent_channels WHERE profileId = :profileId ORDER BY watchedAt DESC LIMIT :limit")
    abstract fun observe(profileId: String, limit: Int = RECENT_LIMIT): Flow<List<RecentChannelEntity>>

    @Upsert
    protected abstract suspend fun upsert(recent: RecentChannelEntity)

    @Query(
        """
        DELETE FROM recent_channels WHERE profileId = :profileId AND channelId NOT IN
            (SELECT channelId FROM recent_channels WHERE profileId = :profileId ORDER BY watchedAt DESC LIMIT :keep)
        """,
    )
    protected abstract suspend fun trim(profileId: String, keep: Int)

    @Query("DELETE FROM recent_channels WHERE channelId LIKE :sourceId || ':%'")
    abstract suspend fun removeForSource(sourceId: String)

    /** Records a channel as watched, keeping the last [RECENT_LIMIT] (brief 5.2). */
    @Transaction
    open suspend fun watched(profileId: String, channelId: String, at: Long) {
        upsert(RecentChannelEntity(profileId, channelId, at))
        trim(profileId, RECENT_LIMIT)
    }

    companion object {
        const val RECENT_LIMIT = 50
    }
}

@Dao
interface NumberOverrideDao {
    @Query("SELECT * FROM number_overrides")
    suspend fun all(): List<NumberOverrideEntity>

    @Upsert
    suspend fun upsert(override: NumberOverrideEntity)

    @Query("DELETE FROM number_overrides WHERE sourceId = :sourceId AND channelKey = :channelKey")
    suspend fun delete(sourceId: String, channelKey: String)

    @Query("DELETE FROM number_overrides WHERE sourceId = :sourceId")
    suspend fun deleteForSource(sourceId: String)
}

@Dao
interface SearchDao {
    /**
     * Programs in the guides in use that match [match], an FTS4 query, ending after [from] and
     * starting before [to]: what's on at [now] first, then the nearest to it. Only programs a
     * channel can show count: one that's neither hidden nor locked, and for a program that's over,
     * one whose archive still has it.
     */
    @Query(
        """
        SELECT p.* FROM programmes_fts
        JOIN programmes p ON p.rowId = programmes_fts.rowid
        JOIN sources s ON p.sourceId = s.id
        WHERE programmes_fts MATCH :match AND p.generation = s.guideGeneration AND p.endAt > :from AND p.startAt < :to
          AND EXISTS (
            SELECT 1 FROM channels c JOIN sources cs ON cs.id = c.sourceId
            WHERE c.epgKey = p.epgKey AND c.hidden = 0 AND c.locked = 0 AND cs.enabled = 1
              AND (p.endAt > :now OR (c.catchupDays > 0 AND p.startAt >= :now - c.catchupDays * 86400000))
          )
        ORDER BY (p.startAt <= :now AND p.endAt > :now) DESC, abs(p.startAt - :now)
        LIMIT :limit
        """,
    )
    suspend fun programmes(match: String, from: Long, to: Long, now: Long, limit: Int): List<ProgrammeEntity>
}

@Dao
abstract class SearchHistoryDao {
    /** The latest searches first. */
    @Query("SELECT text FROM search_history WHERE profileId = :profileId ORDER BY at DESC LIMIT :limit")
    abstract fun observe(profileId: String, limit: Int): Flow<List<String>>

    @Upsert
    abstract suspend fun upsert(entry: SearchHistoryEntity)

    @Query(
        """
        DELETE FROM search_history WHERE profileId = :profileId AND text NOT IN
        (SELECT text FROM search_history WHERE profileId = :profileId ORDER BY at DESC LIMIT :keep)
        """,
    )
    abstract suspend fun trim(profileId: String, keep: Int)

    /** Adds [entry], keeping the latest [keep] of its profile's searches. */
    @Transaction
    open suspend fun add(entry: SearchHistoryEntity, keep: Int) {
        upsert(entry)
        trim(entry.profileId, keep)
    }
}

/** Remember What Works per Channel (brief 5.1). */
@Dao
interface ChannelSourceMemoryDao {
    /** What's kept for a merged channel, under any of its candidates' ids. */
    @Query("SELECT * FROM channel_source_memory WHERE mergedChannelId IN (:ids)")
    suspend fun forAny(ids: List<String>): List<ChannelSourceMemoryEntity>

    @Query("SELECT * FROM channel_source_memory WHERE mergedChannelId IN (:ids)")
    fun observeAny(ids: List<String>): Flow<List<ChannelSourceMemoryEntity>>

    /** Every channel that remembers a source (Live TV's Switch Source, brief 4.35). */
    @Query("SELECT * FROM channel_source_memory WHERE preferredChannelId IS NOT NULL")
    fun observeRemembered(): Flow<List<ChannelSourceMemoryEntity>>

    @Upsert
    suspend fun upsert(memory: ChannelSourceMemoryEntity)

    @Query("DELETE FROM channel_source_memory WHERE mergedChannelId IN (:ids)")
    suspend fun delete(ids: List<String>)

    /** A source removed: what's kept about any channel it was part of goes too (brief 5.1). */
    @Query("DELETE FROM channel_source_memory WHERE instr(mergedChannelId, :prefix) = 1 OR instr(preferredChannelId, :prefix) = 1")
    suspend fun deleteForSource(prefix: String)
}

/** How each channel plays (brief 6.3): for now, the engine it has of its own (5.4.3). */
@Dao
interface ChannelPlaybackDao {
    @Query("SELECT * FROM channel_playback WHERE channelId = :channelId")
    suspend fun get(channelId: String): ChannelPlaybackEntity?

    @Upsert
    suspend fun upsert(playback: ChannelPlaybackEntity)

    /** Forget Players Chosen per Channel (5.4.3). Returns how many channels had one. */
    @Query("UPDATE channel_playback SET engine = NULL, engineReason = NULL, engineSetAt = NULL WHERE engine IS NOT NULL")
    suspend fun forgetEngines(): Int

    /** The channels with a sound of their own: a volume level, or decoded (5.4.6). */
    @Query("SELECT * FROM channel_playback WHERE volumeOffsetDb != 0 OR audioOutput IS NOT NULL ORDER BY channelId")
    fun observeSounds(): Flow<List<ChannelPlaybackEntity>>

    /** [channelId] sounds as the others do again: 0 dB, and its source's Audio Output. */
    @Query("UPDATE channel_playback SET volumeOffsetDb = 0, audioOutput = NULL WHERE channelId = :channelId")
    suspend fun resetSound(channelId: String)

    /** Reset All: returns how many channels had a sound of their own. */
    @Query("UPDATE channel_playback SET volumeOffsetDb = 0, audioOutput = NULL WHERE volumeOffsetDb != 0 OR audioOutput IS NOT NULL")
    suspend fun resetSounds(): Int

    /** A source removed: its channels' settings go with it. */
    @Query("DELETE FROM channel_playback WHERE instr(channelId, :prefix) = 1")
    suspend fun deleteForSource(prefix: String)

    /** The channels with a Picture Size of their own (4.10). */
    @Query("SELECT * FROM channel_playback WHERE pictureSize IS NOT NULL")
    fun observePictureSizes(): Flow<List<ChannelPlaybackEntity>>
}

private const val MINUTE_MS = 60_000L

/**
 * Each source's movies and series (brief 5.9). An import upserts what it reads, a thousand at a
 * time, then [commit] removes what it didn't see: titles never go missing while one runs, and a
 * failed import leaves the catalog as it was (6.4). Only sources that are turned on are read.
 */
@Dao
abstract class VodDao {
    /** Categories as an import read them: what the user chose for each (hidden, its name, its place) stays. */
    open suspend fun upsertCategories(categories: List<VodCategoryEntity>) = upsertCategoryImports(categories.map { it.asImport() })

    @Upsert(entity = VodCategoryEntity::class)
    protected abstract suspend fun upsertCategoryImports(categories: List<VodCategoryImport>)

    /** Movies as an import read them: a poster Plasma found in a movie's details stays (#81). */
    open suspend fun upsertMovies(movies: List<MovieEntity>) = upsertMovieImports(movies.map { it.asImport() })

    @Upsert(entity = MovieEntity::class)
    protected abstract suspend fun upsertMovieImports(movies: List<MovieImport>)

    /** Series as an import read them: a poster Plasma found in a series' details stays (#228). */
    open suspend fun upsertSeries(series: List<SeriesEntity>) = upsertSeriesImports(series.map { it.asImport() })

    @Upsert(entity = SeriesEntity::class)
    protected abstract suspend fun upsertSeriesImports(series: List<SeriesImport>)

    @Query("SELECT MAX(generation) FROM vod_categories WHERE sourceId = :sourceId")
    abstract suspend fun maxGeneration(sourceId: String): Long?

    /** The provider's categories an import didn't see; the user's own stay. */
    @Query("DELETE FROM vod_categories WHERE sourceId = :sourceId AND generation != :generation AND custom = 0")
    protected abstract suspend fun deleteOldCategories(sourceId: String, generation: Long)

    @Query("DELETE FROM movies WHERE sourceId = :sourceId AND generation != :generation")
    protected abstract suspend fun deleteOldMovies(sourceId: String, generation: Long)

    @Query("DELETE FROM series WHERE sourceId = :sourceId AND generation != :generation")
    protected abstract suspend fun deleteOldSeries(sourceId: String, generation: Long)

    /** The catalog was read at [at], whether or not it changed anything. */
    @Query("UPDATE sources SET vodRefreshedAt = :at, lastError = NULL WHERE id = :sourceId")
    abstract suspend fun markRefreshed(sourceId: String, at: Long)

    /** The import [generation] read the whole catalog: what it didn't see goes. */
    @Transaction
    open suspend fun commit(sourceId: String, generation: Long, at: Long) {
        deleteOldCategories(sourceId, generation)
        deleteOldMovies(sourceId, generation)
        deleteOldSeries(sourceId, generation)
        markRefreshed(sourceId, at)
    }

    /**
     * Marks the pictures [sourceId] gives [titles] or more of its movies, or of its series, as the
     * provider's stand-in for a poster it doesn't have, not a poster (brief 4.13, the owner's #81),
     * and unmarks the rest. A poster found in a movie's details that's one too is marked as well.
     * Pictures are kept as given, for Replace Placeholder Posters off.
     */
    @Transaction
    open suspend fun markStandInPosters(sourceId: String, titles: Int) {
        markSharedMoviePosters(sourceId, titles)
        unmarkMoviePosters(sourceId, titles)
        markSharedSeriesPosters(sourceId, titles)
        unmarkSeriesPosters(sourceId, titles)
        markStandInArt(sourceId, titles)
        markStandInSeriesArt(sourceId, titles)
    }

    @Query(
        """
        UPDATE movies SET standIn = 1 WHERE sourceId = :sourceId AND standIn = 0 AND poster IN
        (SELECT poster FROM movies WHERE sourceId = :sourceId AND poster IS NOT NULL GROUP BY poster HAVING COUNT(*) >= :titles)
        """,
    )
    protected abstract suspend fun markSharedMoviePosters(sourceId: String, titles: Int)

    @Query(
        """
        UPDATE movies SET standIn = 0 WHERE sourceId = :sourceId AND standIn = 1 AND (poster IS NULL OR poster NOT IN
        (SELECT poster FROM movies WHERE sourceId = :sourceId AND poster IS NOT NULL GROUP BY poster HAVING COUNT(*) >= :titles))
        """,
    )
    protected abstract suspend fun unmarkMoviePosters(sourceId: String, titles: Int)

    @Query(
        """
        UPDATE series SET standIn = 1 WHERE sourceId = :sourceId AND standIn = 0 AND poster IN
        (SELECT poster FROM series WHERE sourceId = :sourceId AND poster IS NOT NULL GROUP BY poster HAVING COUNT(*) >= :titles)
        """,
    )
    protected abstract suspend fun markSharedSeriesPosters(sourceId: String, titles: Int)

    @Query(
        """
        UPDATE series SET standIn = 0 WHERE sourceId = :sourceId AND standIn = 1 AND (poster IS NULL OR poster NOT IN
        (SELECT poster FROM series WHERE sourceId = :sourceId AND poster IS NOT NULL GROUP BY poster HAVING COUNT(*) >= :titles))
        """,
    )
    protected abstract suspend fun unmarkSeriesPosters(sourceId: String, titles: Int)

    /**
     * Marks a poster found in movies' details that is [sourceId]'s placeholder in its catalog, or
     * that [titles] or more of its movies' details give: the details' own placeholder.
     */
    @Query(
        """
        UPDATE movies SET artStandIn = 1 WHERE sourceId = :sourceId AND artStandIn = 0 AND art IN
        (SELECT art FROM movies WHERE sourceId = :sourceId AND art IS NOT NULL GROUP BY art HAVING COUNT(*) >= :titles
         UNION SELECT poster FROM movies WHERE sourceId = :sourceId AND standIn = 1)
        """,
    )
    protected abstract suspend fun markStandInArt(sourceId: String, titles: Int)

    /** [markStandInArt] for series' posters found in their details (#228). */
    @Query(
        """
        UPDATE series SET artStandIn = 1 WHERE sourceId = :sourceId AND artStandIn = 0 AND art IN
        (SELECT art FROM series WHERE sourceId = :sourceId AND art IS NOT NULL GROUP BY art HAVING COUNT(*) >= :titles
         UNION SELECT poster FROM series WHERE sourceId = :sourceId AND standIn = 1)
        """,
    )
    protected abstract suspend fun markStandInSeriesArt(sourceId: String, titles: Int)

    /** How many of [sourceId]'s series other than [seriesId] have [art] from their details (#228). */
    @Query("SELECT COUNT(*) FROM series WHERE sourceId = :sourceId AND art = :art AND id != :seriesId")
    abstract suspend fun seriesArtCount(sourceId: String, art: String, seriesId: String): Int

    /** [art] turned out to be a placeholder the details of many of [sourceId]'s series give (#228). */
    @Query("UPDATE series SET artStandIn = 1 WHERE sourceId = :sourceId AND art = :art AND artStandIn = 0")
    abstract suspend fun markSeriesArtStandIn(sourceId: String, art: String)

    /** What a series' own details said of its poster, at [at], as [setArt] keeps a movie's (#228). */
    @Query("UPDATE series SET art = :art, artStandIn = :standIn, artCheckedAt = :at WHERE id = :id")
    abstract suspend fun setSeriesArt(id: String, art: String?, standIn: Boolean, at: Long)

    /** A movie's details were looked for at [at] for its own poster, and couldn't be read (#228). */
    @Query("UPDATE movies SET artCheckedAt = :at WHERE id = :id")
    abstract suspend fun markArtChecked(id: String, at: Long)

    /** A series' details were looked for at [at] for its own poster, and couldn't be read (#228). */
    @Query("UPDATE series SET artCheckedAt = :at WHERE id = :id")
    abstract suspend fun markSeriesArtChecked(id: String, at: Long)

    /** How many of [sourceId]'s movies other than [movieId] have [art] from their details. */
    @Query("SELECT COUNT(*) FROM movies WHERE sourceId = :sourceId AND art = :art AND id != :movieId")
    abstract suspend fun artCount(sourceId: String, art: String, movieId: String): Int

    /** [art] turned out to be a placeholder the details of many of [sourceId]'s movies give. */
    @Query("UPDATE movies SET artStandIn = 1 WHERE sourceId = :sourceId AND art = :art AND artStandIn = 0")
    abstract suspend fun markArtStandIn(sourceId: String, art: String)

    /** The pictures [sourceId]'s catalog gives its movies as placeholders, not posters (#81). */
    @Query("SELECT DISTINCT poster FROM movies WHERE sourceId = :sourceId AND standIn = 1 AND poster IS NOT NULL")
    abstract suspend fun standInPosters(sourceId: String): List<String>

    /** The pictures [sourceId]'s catalog gives its series as placeholders. */
    @Query("SELECT DISTINCT poster FROM series WHERE sourceId = :sourceId AND standIn = 1 AND poster IS NOT NULL")
    abstract suspend fun standInSeriesPosters(sourceId: String): List<String>

    /** What a movie's own details said of its poster, at [at]: [art], or none, and whether it's a placeholder (#81). */
    @Query("UPDATE movies SET art = :art, artStandIn = :standIn, artCheckedAt = :at WHERE id = :id")
    abstract suspend fun setArt(id: String, art: String?, standIn: Boolean, at: Long)

    /**
     * [sourceId] is at another address now: the pictures read for its titles at the one before go,
     * as the server there has its own, and this TV may not reach the old ones any more. They're
     * the posters found in titles' details, looked for again from here on, and the pictures the
     * details name. The details and the catalog are due to be read again; what they have besides
     * stays until then, the episodes too, so Continue Watching keeps its place.
     */
    @Transaction
    open suspend fun forgetPictures(sourceId: String) {
        forgetMovieArt(sourceId)
        forgetSeriesArt(sourceId)
        forgetMovieDetailsPictures(sourceId)
        forgetSeriesDetailsPictures(sourceId)
        forgetStills(sourceId)
        markCatalogDue(sourceId)
    }

    @Query("UPDATE movies SET art = NULL, artStandIn = 0, artCheckedAt = NULL WHERE sourceId = :sourceId AND artCheckedAt IS NOT NULL")
    protected abstract suspend fun forgetMovieArt(sourceId: String)

    @Query("UPDATE series SET art = NULL, artStandIn = 0, artCheckedAt = NULL WHERE sourceId = :sourceId AND artCheckedAt IS NOT NULL")
    protected abstract suspend fun forgetSeriesArt(sourceId: String)

    @Query("UPDATE movie_details SET poster = NULL, backdrop = NULL, fetchedAt = 0 WHERE movieId IN (SELECT id FROM movies WHERE sourceId = :sourceId)")
    protected abstract suspend fun forgetMovieDetailsPictures(sourceId: String)

    @Query("UPDATE series_details SET backdrop = NULL, fetchedAt = 0 WHERE seriesId IN (SELECT id FROM series WHERE sourceId = :sourceId)")
    protected abstract suspend fun forgetSeriesDetailsPictures(sourceId: String)

    @Query("UPDATE episodes SET still = NULL WHERE still IS NOT NULL AND seriesId IN (SELECT id FROM series WHERE sourceId = :sourceId)")
    protected abstract suspend fun forgetStills(sourceId: String)

    /** [sourceId]'s movies and series are read again at the next refresh, however lately they were. */
    @Query("UPDATE sources SET vodRefreshedAt = NULL WHERE id = :sourceId")
    protected abstract suspend fun markCatalogDue(sourceId: String)

    @Query(
        """
        SELECT c.* FROM vod_categories c JOIN sources s ON s.id = c.sourceId
        WHERE s.enabled = 1 AND c.kind = :kind ORDER BY s.priority, s.addedAt, c.position
        """,
    )
    abstract fun observeCategories(kind: String): Flow<List<VodCategoryEntity>>

    @Query("SELECT m.categoryId AS categoryId, COUNT(*) AS count FROM movies m JOIN sources s ON s.id = m.sourceId WHERE s.enabled = 1 GROUP BY m.categoryId")
    abstract fun observeMovieCounts(): Flow<List<CategoryCount>>

    @Query("SELECT t.categoryId AS categoryId, COUNT(*) AS count FROM series t JOIN sources s ON s.id = t.sourceId WHERE s.enabled = 1 GROUP BY t.categoryId")
    abstract fun observeSeriesCounts(): Flow<List<CategoryCount>>

    /** How many movies each source has, turned on or not, as its channels are counted (#189). */
    @Query("SELECT sourceId, COUNT(*) AS count FROM movies GROUP BY sourceId")
    abstract fun observeMovieCountsBySource(): Flow<List<SourceCount>>

    /** How many series each source has, turned on or not (#189). */
    @Query("SELECT sourceId, COUNT(*) AS count FROM series GROUP BY sourceId")
    abstract fun observeSeriesCountsBySource(): Flow<List<SourceCount>>

    @Query("SELECT m.* FROM movies m JOIN sources s ON s.id = m.sourceId WHERE s.enabled = 1 AND m.categoryId = :categoryId ORDER BY m.position")
    abstract fun observeMoviesIn(categoryId: String): Flow<List<MovieEntity>>

    @Query("SELECT t.* FROM series t JOIN sources s ON s.id = t.sourceId WHERE s.enabled = 1 AND t.categoryId = :categoryId ORDER BY t.position")
    abstract fun observeSeriesIn(categoryId: String): Flow<List<SeriesEntity>>

    /** The movies the user put in their own category [categoryId], in the order they were put in. */
    @Query(
        """
        SELECT m.* FROM category_members c JOIN movies m ON m.id = c.itemId JOIN sources s ON s.id = m.sourceId
        WHERE s.enabled = 1 AND c.categoryId = :categoryId ORDER BY c.addedAt, c.rowid
        """,
    )
    abstract fun observeMoviesPicked(categoryId: String): Flow<List<MovieEntity>>

    /** The series the user put in their own category [categoryId]. */
    @Query(
        """
        SELECT t.* FROM category_members c JOIN series t ON t.id = c.itemId JOIN sources s ON s.id = t.sourceId
        WHERE s.enabled = 1 AND c.categoryId = :categoryId ORDER BY c.addedAt, c.rowid
        """,
    )
    abstract fun observeSeriesPicked(categoryId: String): Flow<List<SeriesEntity>>

    /** How many movies each of the user's own categories holds, those of sources turned on. */
    @Query(
        """
        SELECT c.categoryId AS categoryId, COUNT(*) AS count FROM category_members c JOIN movies m ON m.id = c.itemId
        JOIN sources s ON s.id = m.sourceId WHERE s.enabled = 1 GROUP BY c.categoryId
        """,
    )
    abstract fun observePickedMovieCounts(): Flow<List<CategoryCount>>

    /** How many series each of the user's own categories holds. */
    @Query(
        """
        SELECT c.categoryId AS categoryId, COUNT(*) AS count FROM category_members c JOIN series t ON t.id = c.itemId
        JOIN sources s ON s.id = t.sourceId WHERE s.enabled = 1 GROUP BY c.categoryId
        """,
    )
    abstract fun observePickedSeriesCounts(): Flow<List<CategoryCount>>

    /** Movies added since [since], newest first, at most [limit]: Recently Added (4.13). */
    @Query(
        """
        SELECT m.* FROM movies m JOIN sources s ON s.id = m.sourceId
        WHERE s.enabled = 1 AND m.addedAt >= :since ORDER BY m.addedAt DESC LIMIT :limit
        """,
    )
    abstract fun observeRecentMovies(since: Long, limit: Int): Flow<List<MovieEntity>>

    /** Series with an episode added since [since], latest first, at most [limit]: New Episodes (4.15). */
    @Query(
        """
        SELECT t.* FROM series t JOIN sources s ON s.id = t.sourceId
        WHERE s.enabled = 1 AND t.updatedAt >= :since ORDER BY t.updatedAt DESC LIMIT :limit
        """,
    )
    abstract fun observeRecentSeries(since: Long, limit: Int): Flow<List<SeriesEntity>>

    /** Movies whose name matches [match], an FTS4 query (Search, brief 5.10). */
    @Query(
        """
        SELECT m.* FROM movies_fts JOIN movies m ON m.rowId = movies_fts.rowid JOIN sources s ON s.id = m.sourceId
        WHERE movies_fts MATCH :match AND s.enabled = 1 LIMIT :limit
        """,
    )
    abstract suspend fun searchMovies(match: String, limit: Int): List<MovieEntity>

    /** Series whose name matches [match], an FTS4 query. */
    @Query(
        """
        SELECT t.* FROM series_fts JOIN series t ON t.rowId = series_fts.rowid JOIN sources s ON s.id = t.sourceId
        WHERE series_fts MATCH :match AND s.enabled = 1 LIMIT :limit
        """,
    )
    abstract suspend fun searchSeries(match: String, limit: Int): List<SeriesEntity>

    @Query("SELECT * FROM movies WHERE id = :id")
    abstract suspend fun movie(id: String): MovieEntity?

    @Query("SELECT * FROM series WHERE id = :id")
    abstract suspend fun series(id: String): SeriesEntity?

    @Query("SELECT COUNT(*) FROM movies WHERE sourceId = :sourceId")
    abstract suspend fun movieCount(sourceId: String): Int

    @Query("SELECT COUNT(*) FROM series WHERE sourceId = :sourceId")
    abstract suspend fun seriesCount(sourceId: String): Int

    @Query("SELECT * FROM vod_categories WHERE id = :id")
    abstract suspend fun category(id: String): VodCategoryEntity?

    /** [sourceId]'s categories its provider marked adult at the last refresh (#125). */
    @Query("SELECT id FROM vod_categories WHERE sourceId = :sourceId AND adult = 1")
    abstract suspend fun adultCategoryIds(sourceId: String): List<String>

    /** Whether the category [id] is one of the user's own; null when there's none. */
    @Query("SELECT custom FROM vod_categories WHERE id = :id")
    abstract fun observeCategoryOwn(id: String): Flow<Boolean?>

    @Query("SELECT * FROM movies WHERE id = :id")
    abstract fun observeMovie(id: String): Flow<MovieEntity?>

    @Query("SELECT * FROM series WHERE id = :id")
    abstract fun observeSeries(id: String): Flow<SeriesEntity?>

    /** Up to [limit] other movies of [categoryId], in the provider's order: More Like This (4.14). */
    @Query("SELECT * FROM movies WHERE categoryId = :categoryId AND id != :movieId ORDER BY position LIMIT :limit")
    abstract fun observeMoviesBeside(categoryId: String, movieId: String, limit: Int): Flow<List<MovieEntity>>

    @Upsert
    abstract suspend fun upsertMovieDetails(details: MovieDetailsEntity)

    /** Movies' details as an import read them with the catalog (a Stalker portal's). */
    @Upsert
    abstract suspend fun upsertAllMovieDetails(details: List<MovieDetailsEntity>)

    /** A movie's file, as its details name it; only that, so an import running meanwhile keeps its own. */
    @Query("UPDATE movies SET extension = :extension WHERE id = :id")
    abstract suspend fun setExtension(id: String, extension: String)

    @Query("SELECT * FROM movie_details WHERE movieId = :movieId")
    abstract suspend fun movieDetails(movieId: String): MovieDetailsEntity?

    @Query("SELECT * FROM movie_details WHERE movieId = :movieId")
    abstract fun observeMovieDetails(movieId: String): Flow<MovieDetailsEntity?>

    @Query("SELECT * FROM series_details WHERE seriesId = :seriesId")
    abstract suspend fun seriesDetails(seriesId: String): SeriesDetailsEntity?

    /** What a series' provider said of it, without its episodes: null until they've been read. */
    @Query("SELECT * FROM series_details WHERE seriesId = :seriesId")
    abstract fun observeSeriesDetails(seriesId: String): Flow<SeriesDetailsEntity?>

    /** How many seasons a series has and the years they cover, by its episodes as they were last read. */
    @Query(
        """
        SELECT COUNT(DISTINCT CASE WHEN season > 0 THEN season END) AS seasons, MIN(year) AS firstYear, MAX(year) AS lastYear
        FROM episodes WHERE seriesId = :seriesId
        """,
    )
    abstract suspend fun seriesSpan(seriesId: String): SeriesSpan

    /** The first of a series' episodes, the specials last, whose file its provider probed; null when none was. */
    @Query(
        """
        SELECT * FROM episodes WHERE seriesId = :seriesId AND COALESCE(
            video_codec, video_profile, video_width, video_height, video_frameRate, video_hdr,
            audio_codec, audio_channels, audio_language, audio_bitRate
        ) IS NOT NULL ORDER BY season = 0, position LIMIT 1
        """,
    )
    abstract suspend fun probedEpisode(seriesId: String): EpisodeEntity?

    /** A series' details with its episodes, read together, so one never shows without the other. */
    @Transaction
    @Query("SELECT * FROM series_details WHERE seriesId = :seriesId")
    abstract fun observeSeriesRead(seriesId: String): Flow<SeriesRead?>

    @Upsert
    protected abstract suspend fun upsertSeriesDetails(details: SeriesDetailsEntity)

    @Query("DELETE FROM episodes WHERE seriesId = :seriesId")
    protected abstract suspend fun deleteEpisodes(seriesId: String)

    @Insert
    protected abstract suspend fun insertEpisodes(episodes: List<EpisodeEntity>)

    /** A series as its provider just described it: its episodes are these now. */
    @Transaction
    open suspend fun replaceEpisodes(details: SeriesDetailsEntity, episodes: List<EpisodeEntity>) {
        deleteEpisodes(details.seriesId)
        insertEpisodes(episodes)
        upsertSeriesDetails(details)
    }

    /** Several series as an import read them with the catalog, their episodes and all, in one go. */
    @Transaction
    open suspend fun replaceAllEpisodes(series: List<Pair<SeriesDetailsEntity, List<EpisodeEntity>>>) {
        for ((details, episodes) in series) replaceEpisodes(details, episodes)
    }

    @Query("SELECT * FROM episodes WHERE seriesId = :seriesId ORDER BY position")
    abstract suspend fun episodes(seriesId: String): List<EpisodeEntity>

    @Query("SELECT * FROM episodes WHERE id = :id")
    abstract suspend fun episode(id: String): EpisodeEntity?
}

/** A series' seasons, the specials not counted, and the first and last year an episode of it aired. */
data class SeriesSpan(val seasons: Int, val firstYear: Int?, val lastYear: Int?)

/** A series as its provider last described it: what it said, and the episodes. */
data class SeriesRead(
    @Embedded val details: SeriesDetailsEntity,
    @Relation(parentColumn = "seriesId", entityColumn = "seriesId") val episodes: List<EpisodeEntity>,
)

/** Where each profile left movies and episodes, and which are watched (brief 5.9). */
@Dao
abstract class ResumeDao {
    @Upsert
    abstract suspend fun upsert(points: List<ResumePointEntity>)

    @Query("DELETE FROM resume_points WHERE profileId = :profileId AND kind = :kind AND contentId IN (:contentIds)")
    abstract suspend fun remove(profileId: String, kind: String, contentIds: List<String>)

    @Query("SELECT * FROM resume_points WHERE profileId = :profileId AND kind = :kind AND contentId IN (:contentIds)")
    abstract suspend fun points(profileId: String, kind: String, contentIds: List<String>): List<ResumePointEntity>

    @Query("SELECT * FROM resume_points WHERE profileId = :profileId AND kind = :kind AND contentId = :contentId")
    abstract fun observe(profileId: String, kind: String, contentId: String): Flow<ResumePointEntity?>

    /** Every movie, or every episode, the profile has started or marked. */
    @Query("SELECT * FROM resume_points WHERE profileId = :profileId AND kind = :kind")
    abstract fun observeAll(profileId: String, kind: String): Flow<List<ResumePointEntity>>

    @Query("SELECT * FROM resume_points WHERE profileId = :profileId AND kind = 'episode' AND seriesId = :seriesId")
    abstract fun observeSeries(profileId: String, seriesId: String): Flow<List<ResumePointEntity>>

    /**
     * What the profile played or marked since [since], the latest first, from the sources that
     * are on: what Continue Watching is made from (brief 5.9).
     */
    @Query(
        """
        SELECT r.* FROM resume_points r JOIN sources s ON s.id = r.sourceId
        WHERE r.profileId = :profileId AND r.updatedAt >= :since AND s.enabled = 1
        ORDER BY r.updatedAt DESC LIMIT :limit
        """,
    )
    abstract fun observeRecent(profileId: String, since: Long, limit: Int): Flow<List<ResumePointEntity>>

    /** Remove from Continue Watching, for a movie. */
    @Query("UPDATE resume_points SET hidden = 1 WHERE profileId = :profileId AND kind = 'movie' AND contentId = :movieId")
    abstract suspend fun hideMovie(profileId: String, movieId: String)

    /** Remove from Continue Watching, for a series: all its episodes, so none brings it back. */
    @Query("UPDATE resume_points SET hidden = 1 WHERE profileId = :profileId AND kind = 'episode' AND seriesId = :seriesId")
    abstract suspend fun hideSeries(profileId: String, seriesId: String)

    /** The series whose every episode, as last read, the profile has watched. */
    @Query(
        """
        SELECT e.seriesId FROM episodes e
        LEFT JOIN resume_points r ON r.profileId = :profileId AND r.kind = 'episode' AND r.contentId = e.id
        GROUP BY e.seriesId HAVING SUM(CASE WHEN r.watched = 1 THEN 1 ELSE 0 END) = COUNT(*)
        """,
    )
    abstract fun observeWatchedSeries(profileId: String): Flow<List<String>>
}

/** Each profile's My List (brief 5.9). */
@Dao
abstract class MyListDao {
    @Upsert
    abstract suspend fun add(entry: MyListEntity)

    @Query("DELETE FROM my_list WHERE profileId = :profileId AND kind = :kind AND contentId = :contentId")
    abstract suspend fun remove(profileId: String, kind: String, contentId: String)

    @Query("SELECT contentId FROM my_list WHERE profileId = :profileId AND kind = :kind")
    abstract fun observeIds(profileId: String, kind: String): Flow<List<String>>

    /** The profile's movies on My List, the latest added first, from the sources that are on. */
    @Query(
        """
        SELECT m.* FROM my_list l JOIN movies m ON m.id = l.contentId JOIN sources s ON s.id = m.sourceId
        WHERE l.profileId = :profileId AND l.kind = 'movie' AND s.enabled = 1 ORDER BY l.addedAt DESC
        """,
    )
    abstract fun observeMovies(profileId: String): Flow<List<MovieEntity>>

    /** The profile's series on My List, the latest added first. */
    @Query(
        """
        SELECT t.* FROM my_list l JOIN series t ON t.id = l.contentId JOIN sources s ON s.id = t.sourceId
        WHERE l.profileId = :profileId AND l.kind = 'series' AND s.enabled = 1 ORDER BY l.addedAt DESC
        """,
    )
    abstract fun observeSeries(profileId: String): Flow<List<SeriesEntity>>
}

/** Each profile's Jellyfin sign-in (brief 5.19). */
@Dao
interface JellyfinAccountDao {
    @Query("SELECT * FROM jellyfin_accounts WHERE profileId = :profileId")
    fun observe(profileId: String): Flow<JellyfinAccountEntity?>

    @Query("SELECT * FROM jellyfin_accounts WHERE profileId = :profileId")
    suspend fun get(profileId: String): JellyfinAccountEntity?

    @Upsert
    suspend fun upsert(account: JellyfinAccountEntity)

    @Query("DELETE FROM jellyfin_accounts WHERE profileId = :profileId")
    suspend fun delete(profileId: String)
}

/** The network folder recordings are copied to (brief 5.6). */
@Dao
interface NetworkFolderDao {
    @Query("SELECT * FROM network_folders WHERE id = :id")
    fun observe(id: String): Flow<NetworkFolderEntity?>

    @Query("SELECT * FROM network_folders WHERE id = :id")
    suspend fun get(id: String): NetworkFolderEntity?

    @Upsert
    suspend fun upsert(folder: NetworkFolderEntity)

    @Query("DELETE FROM network_folders WHERE id = :id")
    suspend fun delete(id: String)

    @Query("UPDATE network_folders SET freeBytes = :freeBytes, checkedAt = :at WHERE id = :id")
    suspend fun setFree(id: String, freeBytes: Long?, at: Long)
}

/** Recordings (brief 5.6): coming up, being written and done. */
@Dao
interface RecordingDao {
    @Query("SELECT * FROM recordings WHERE status != 'cancelled' ORDER BY startAt")
    fun observe(): Flow<List<RecordingEntity>>

    @Query("SELECT * FROM recordings WHERE id = :id")
    suspend fun get(id: String): RecordingEntity?

    /** The ones still to start, or being written, soonest first: what the alarms and the service follow. */
    @Query("SELECT * FROM recordings WHERE status IN ('scheduled', 'recording') ORDER BY startAt")
    suspend fun pending(): List<RecordingEntity>

    @Upsert
    suspend fun upsert(recording: RecordingEntity)

    @Query("DELETE FROM recordings WHERE id IN (:ids)")
    suspend fun delete(ids: List<String>)

    @Query("UPDATE recordings SET keep = :keep WHERE id = :id")
    suspend fun setKeep(id: String, keep: Boolean)

    @Query("UPDATE recordings SET positionMs = :positionMs, watched = :watched, watchedAt = :at WHERE id = :id")
    suspend fun setPosition(id: String, positionMs: Long, watched: Boolean, at: Long)

    /** The service started writing [id] to [path]. */
    @Query("UPDATE recordings SET status = 'recording', filePath = :path, recordedFrom = COALESCE(recordedFrom, :at) WHERE id = :id")
    suspend fun started(id: String, path: String, at: Long)

    /**
     * The service started writing [id] straight to the network folder, at [networkPath] there,
     * keeping what the share doesn't have yet in [spool] (Record To › Network folder, brief 5.6).
     */
    @Query(
        "UPDATE recordings SET status = 'recording', filePath = NULL, spoolPath = :spool, networkPath = :networkPath, " +
            "copyState = 'copying', copyError = NULL, recordedFrom = COALESCE(recordedFrom, :at) WHERE id = :id",
    )
    suspend fun startedOnShare(id: String, spool: String, networkPath: String, at: Long)

    /** Where [id] waits for the network folder on this TV; null once the share has all of it. */
    @Query("UPDATE recordings SET spoolPath = :spool WHERE id = :id")
    suspend fun setSpool(id: String, spool: String?)

    /** [size] bytes are written, the latest at [at]. */
    @Query("UPDATE recordings SET sizeBytes = :size, recordedTo = :at WHERE id = :id")
    suspend fun progress(id: String, size: Long, at: Long)

    @Query("UPDATE recordings SET interruptions = interruptions + 1 WHERE id = :id")
    suspend fun interrupted(id: String)

    /** It's over: "done" or "failed", with why when there's a [problem]. */
    @Query("UPDATE recordings SET status = :status, problem = :problem WHERE id = :id")
    suspend fun finished(id: String, status: String, problem: String?)

    /** Every recording [ruleId] set, coming up or done, oldest first. */
    @Query("SELECT * FROM recordings WHERE ruleId = :ruleId AND status != 'cancelled' ORDER BY startAt")
    suspend fun ofRule(ruleId: String): List<RecordingEntity>

    /** Done and watched before [before], and not kept: what Delete Watched Recordings lets go of. */
    @Query("SELECT * FROM recordings WHERE status = 'done' AND watched = 1 AND keep = 0 AND watchedAt > 0 AND watchedAt < :before")
    suspend fun watchedBefore(before: Long): List<RecordingEntity>

    /** Done, watched and not kept, the oldest watched first: what goes when space runs low. */
    @Query("SELECT * FROM recordings WHERE status = 'done' AND watched = 1 AND keep = 0 ORDER BY watchedAt")
    suspend fun watchedOldestFirst(): List<RecordingEntity>

    /** The recordings a rule set that are still to come, and its airings cancelled, for when the rule goes. */
    @Query("DELETE FROM recordings WHERE ruleId = :ruleId AND status IN ('scheduled', 'cancelled')")
    suspend fun removeScheduledOfRule(ruleId: String)

    /** A rule's airings that were cancelled, kept so that it doesn't set them again. */
    @Query("SELECT id FROM recordings WHERE ruleId = :ruleId AND status = 'cancelled'")
    suspend fun cancelledOfRule(ruleId: String): List<String>

    /** Copy to Network Folder: where a recording's copy is, and how it went (brief 5.6). */
    @Query("UPDATE recordings SET copyState = :state, networkPath = :networkPath, copyError = :error WHERE id = :id")
    suspend fun setCopy(id: String, state: String, networkPath: String?, error: String?)

    /** Done recordings waiting to be copied, or whose copy was cut short, oldest first. */
    @Query("SELECT * FROM recordings WHERE status = 'done' AND copyState IN ('waiting', 'copying') ORDER BY startAt")
    suspend fun toCopy(): List<RecordingEntity>

    /** A recording's copy is on the network folder, at [networkPath], since [at]. */
    @Query("UPDATE recordings SET copyState = 'copied', networkPath = :networkPath, copyError = NULL, copiedAt = :at WHERE id = :id")
    suspend fun copied(id: String, networkPath: String, at: Long)

    /** Its file on the drive is gone: it plays from the network folder (After Copying, brief 5.6). */
    @Query("UPDATE recordings SET filePath = NULL WHERE id = :id")
    suspend fun forgetFile(id: String)

    /** Its file moved to [path], as into Download/Plasma/Recordings (#161). */
    @Query("UPDATE recordings SET filePath = :path WHERE id = :id")
    suspend fun moveFile(id: String, path: String)

    /** Every recording with a file on a drive, being written or done. */
    @Query("SELECT * FROM recordings WHERE filePath IS NOT NULL")
    suspend fun withFiles(): List<RecordingEntity>

    /** Recordings copied to the network folder and still on the drive, the first copied first. */
    @Query("SELECT * FROM recordings WHERE copyState = 'copied' AND filePath IS NOT NULL ORDER BY copiedAt")
    suspend fun copiedOnDrive(): List<RecordingEntity>

    /** Copy to Network Folder turned off: what was waiting to be copied isn't any more. */
    @Query("UPDATE recordings SET copyState = 'none', copyError = NULL WHERE copyState IN ('waiting', 'copying')")
    suspend fun dropCopies()

    /** Cancelled airings that are over, which no rule would set again. */
    @Query("DELETE FROM recordings WHERE status = 'cancelled' AND endAt < :before")
    suspend fun forgetCancelledBefore(before: Long)
}

/** Record Series rules (brief 5.6). */
@Dao
interface RecordingRuleDao {
    @Query("SELECT * FROM recording_rules ORDER BY title COLLATE NOCASE")
    fun observe(): Flow<List<RecordingRuleEntity>>

    @Query("SELECT * FROM recording_rules ORDER BY title COLLATE NOCASE")
    suspend fun all(): List<RecordingRuleEntity>

    @Query("SELECT * FROM recording_rules WHERE id = :id")
    suspend fun get(id: String): RecordingRuleEntity?

    @Upsert
    suspend fun upsert(rule: RecordingRuleEntity)

    @Query("DELETE FROM recording_rules WHERE id = :id")
    suspend fun delete(id: String)
}

@Dao
abstract class ProfileDao {
    /** The profiles in their order on Who's Watching. */
    @Query("SELECT * FROM profiles ORDER BY position, createdAt")
    abstract fun observeAll(): Flow<List<ProfileEntity>>

    @Query("SELECT * FROM profiles ORDER BY position, createdAt")
    abstract suspend fun all(): List<ProfileEntity>

    @Query("SELECT * FROM profiles WHERE id = :id")
    abstract suspend fun get(id: String): ProfileEntity?

    @Upsert
    abstract suspend fun upsert(profile: ProfileEntity)

    /** The newest channel each profile watched, for Who's Watching's "Last watched". */
    @Query(
        """
        SELECT r.profileId AS profileId, r.channelId AS channelId FROM recent_channels r
        WHERE r.watchedAt = (SELECT MAX(o.watchedAt) FROM recent_channels o WHERE o.profileId = r.profileId)
        """,
    )
    abstract fun observeLastWatched(): Flow<List<ProfileChannel>>

    @Query("DELETE FROM profiles WHERE id = :id")
    protected abstract suspend fun deleteProfile(id: String)

    @Query("DELETE FROM favorites WHERE profileId = :id")
    protected abstract suspend fun deleteFavorites(id: String)

    @Query("DELETE FROM recent_channels WHERE profileId = :id")
    abstract suspend fun deleteRecents(id: String)

    @Query("DELETE FROM reminders WHERE profileId = :id")
    protected abstract suspend fun deleteReminders(id: String)

    @Query("DELETE FROM search_history WHERE profileId = :id")
    abstract suspend fun deleteSearches(id: String)

    @Query("DELETE FROM resume_points WHERE profileId = :id")
    abstract suspend fun deleteResumePoints(id: String)

    @Query("DELETE FROM my_list WHERE profileId = :id")
    protected abstract suspend fun deleteMyList(id: String)

    @Query("DELETE FROM jellyfin_accounts WHERE profileId = :id")
    protected abstract suspend fun deleteJellyfin(id: String)

    /** A profile goes, and everything it kept of its own with it, in one transaction. */
    @Transaction
    open suspend fun deleteWithAll(id: String) {
        deleteFavorites(id)
        deleteRecents(id)
        deleteReminders(id)
        deleteSearches(id)
        deleteResumePoints(id)
        deleteMyList(id)
        deleteJellyfin(id)
        deleteProfile(id)
    }
}

/** A profile and a channel: the one it watched last. */
data class ProfileChannel(val profileId: String, val channelId: String)

