// SPDX-License-Identifier: GPL-3.0-or-later
package ca.gureet.plasma.core.data

import android.content.Context
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.preferencesDataStoreFile
import ca.gureet.plasma.core.database.PlasmaDatabase
import ca.gureet.plasma.core.model.GuideSchedule
import ca.gureet.plasma.core.model.PlasmaClock
import ca.gureet.plasma.core.model.SettingsChoices
import ca.gureet.plasma.core.network.PlasmaHttp
import okhttp3.OkHttpClient
import java.io.File
import java.time.Duration
import java.time.Instant
import java.util.Base64
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/**
 * The data layer in one place, built once by the app: the database, the HTTP client, settings,
 * and the repositories the screens use.
 */
class PlasmaData(
    val database: PlasmaDatabase,
    val http: OkHttpClient,
    val settings: SettingsStore,
    secrets: SecretBox,
    private val clock: PlasmaClock,
    /** How long a backup's passphrase takes to turn into its key: tests take fewer rounds. */
    backupRounds: Int = BackupCrypto.ITERATIONS,
    /** Where playlists sent as files from a phone are kept (#122); none in tests that don't need it. */
    playlistFolder: File? = null,
    /**
     * Whether Plasma's first screen has what it shows (#127): until then, what a screen reads is
     * worked out where it's collected, and off the collector's thread after ([offMainOnce]).
     */
    started: () -> Boolean = { true },
    /** Where the pictures that don't load on this TV are kept between runs (#228); none in tests. */
    unloadablePicturesFile: File? = null,
    /** Where an earlier version kept them, deleted: its servers were named without their ports. */
    retiredPicturesFile: File? = null,
) {
    private val vault = Vault(secrets, settings)
    private val adbKeyLock = Mutex()

    /**
     * Plasma's ADB key (brief 5.13), as PKCS #8 bytes: [make] gives a new one the first time, and
     * it's kept sealed by the Keystore, so the TV, once paired, knows Plasma afterwards.
     */
    suspend fun adbKey(make: () -> ByteArray): ByteArray = adbKeyLock.withLock {
        settings.sealedAdbKey()?.let { sealed -> return@withLock Base64.getDecoder().decode(vault.open(sealed)) }
        make().also { fresh -> settings.setSealedAdbKey(vault.seal(Base64.getEncoder().encodeToString(fresh))) }
    }

    // Imports and Duplicate Numbers both number channels, so they take turns.
    private val numberingLock = Mutex()
    val sources = SourceRepository(database, vault, http, clock, kept = KeptPlaylists(playlistFolder))
    val importer = SourceImporter(database, sources, settings, vault, http, clock, numberingLock)
    val numbering = ChannelNumbering(database, settings, clock, numberingLock)
    /** Who's watching (brief 5.11): the repositories below keep each profile's own. */
    val profiles = ProfileRepository(database, settings, clock)

    /** Pictures that don't load on this TV (#228), as the picture loader and [pictureServers] find them. */
    val unloadablePictures = UnloadablePictures(
        store = unloadablePicturesFile?.let { UnloadablePictures.FileStore(it, retired = retiredPicturesFile) },
    )
    val channels = ChannelRepository(database, settings, vault, clock, profiles, unloadablePictures.known)
    val guide = GuideRepository(database)
    /** Now and next from an Xtream server, for channels the full guide doesn't cover (5.3). */
    val shortGuide = ShortGuide(database, sources, clock)
    val reminders = ReminderRepository(database, clock, profiles)
    val recordings = RecordingRepository(database, clock)
    val seriesRules = SeriesRules(recordings, guide, clock)
    val search = SearchRepository(database, clock, profiles)
    val archive = ArchiveRepository(sources, channels, guide, clock)
    val memory = SourceMemory(database, clock)
    val playback = ChannelPlaybackRepository(database, clock)
    val vod = VodRepository(database, sources, clock, profiles, settings.choices.map { SettingsChoices(it).replacePlaceholderPosters }, started = started, unloadable = unloadablePictures.known)

    /** A source's categories as the user arranges them (Settings › Portals & Playlists › Categories, the owner's ask of 1 November). */
    val categories = CategoryRepository(database, clock)

    // Movies' and series' posters are looked for four at a time together (#228).
    private val posterLookups = Semaphore(PosterFinder.WORKERS)

    /** Movies' own posters, looked for as they show with the provider's placeholder (the owner's #81). */
    val posters = PosterFinder(vod::lookUpPoster, vod::keepPosters, posterLookups)

    /** Series' own posters, as [posters] (#228). */
    val seriesPosters = PosterFinder(vod::lookUpSeriesPoster, vod::keepSeriesPosters, posterLookups)

    /** Posters looked for while the screensaver is up, a title at a time, through [posters] and [seriesPosters] (#228). */
    val posterSweep = PosterSweep(
        lists = vod::sweepLists,
        page = vod::sweepPage,
        find = { title -> if (title.series) seriesPosters.findNow(title.id) else posters.findNow(title.id) },
        lookedFor = vod::lookedFor,
        now = { clock.now().toEpochMilli() },
    )

    /** The servers the pictures are on, checked (#228). */
    val pictureServers = PictureServers(
        servers = database.pictures()::servers,
        ask = PictureServers.asking(http),
        unloadable = unloadablePictures,
        now = { clock.now().toEpochMilli() },
    )

    /** A source's channels, guide or catalog read again, for [pictureServers]: their times, as they change. */
    val sourcesRead: Flow<List<Long?>> = database.sources().observeAll()
        .map { list -> list.flatMap { listOf(it.channelsRefreshedAt, it.guideRefreshedAt, it.vodRefreshedAt) } }
        .distinctUntilChanged()
    val jellyfin = JellyfinAccounts(database, secrets, clock, profiles)
    val networkFolders = NetworkFolders(database, secrets, clock)

    /** Where the screensaver's photos come from on the network (#170), signed in to as [networkFolders] is. */
    val photoFolders = NetworkFolders(database, secrets, clock, NetworkFolders.PHOTOS)

    /** Back Up Settings and Restore from Backup (brief 5.17 and 5.18, #108). */
    val backups = Backups(database, settings, vault, clock, backupRounds)

    /**
     * Save on Edit (brief 4.20): runs [edit], which changes the source [id] and loads its channels
     * again, and puts the source back as it was if that fails ([SourceRepository.keepingOnFailure]).
     *
     * At another address, the pictures read for its movies and series at the old one are forgotten:
     * a poster found in a title's details is shown ahead of the catalog's for good, whatever the
     * server at the new address gives. Titles without a poster look for their own there, and the
     * catalog is due to be read again.
     */
    suspend fun <T> editSource(id: String, edit: suspend () -> T): T {
        val address = database.sources().get(id)?.server
        return sources.keepingOnFailure(id) {
            edit().also {
                if (database.sources().get(id)?.server != address) {
                    database.vod().forgetPictures(id)
                    posters.forget(id)
                    seriesPosters.forget(id)
                }
            }
        }
    }

    /**
     * Refreshes what's old (brief 5.1, 5.3 and 6.4): channels as often as Portals & Playlists ›
     * Refresh says (every 12 hours by default), or a playlist's own Advanced, the guide once a day
     * at the hour TV Guide › Update Every Day At says, and movies and series once a week. A
     * failure is noted on the source and the old data stays.
     */
    suspend fun refreshStale() {
        val now = clock.now()
        val chosen = SettingsChoices(settings.choices.first())
        val usual = chosen.refreshHours
        for (source in sources.all().filter { it.enabled }) {
            val every = channelsEvery(source.refreshHours ?: usual, source.channelsRefreshedAt)
            if (every != null && source.channelsRefreshedAt.olderThan(now, every)) attempt { importer.importChannels(source.id) }
            if (GuideSchedule.due(source.guideRefreshedAt, now, clock.zone, chosen.guideUpdateAt.hour)) attempt { importer.importGuide(source.id) }
            if (source.type.hasCatalog && source.vodRefreshedAt.olderThan(now, VOD_EVERY)) {
                attempt {
                    importer.importVod(source.id)
                    // Not read before from this address ([editSource]).
                    if (source.vodRefreshedAt == null) vod.loadContinuing(source.id)
                }
            }
            // A catalog read before stand-in posters were recognized has them marked now, not next week.
            if (source.type.hasCatalog) attempt { database.vod().markStandInPosters(source.id, StandIns.TITLES) }
        }
    }

    /**
     * How often channels refresh by themselves, every [hours]; null for only when asked (0), unless
     * they've never loaded.
     */
    private fun channelsEvery(hours: Int, refreshedAt: Instant?): Duration? = when (hours) {
        0 -> if (refreshedAt == null) Duration.ZERO else null
        else -> Duration.ofHours(hours.toLong())
    }

    private fun Instant?.olderThan(now: Instant, age: Duration) = this == null || Duration.between(this, now) >= age

    /** Runs an import whose failure the importer has already noted on the source. */
    private suspend fun attempt(block: suspend () -> Unit) {
        try {
            block()
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (failed: Exception) {
            // Noted on the source; the old data stays.
        }
    }

    companion object {
        val VOD_EVERY: Duration = Duration.ofDays(7)

        fun create(
            context: Context,
            userAgent: String,
            clock: PlasmaClock = PlasmaClock.System,
            started: () -> Boolean = { true },
        ): PlasmaData = PlasmaData(
            database = PlasmaDatabase.open(context),
            http = PlasmaHttp.client(userAgent),
            settings = SettingsStore(PreferenceDataStoreFactory.create { context.preferencesDataStoreFile("settings") }),
            secrets = KeystoreSecretBox(),
            clock = clock,
            playlistFolder = File(context.filesDir, "playlists"),
            started = started,
            // Not backed up with the app: they're this TV's network's, and a day old at most. The
            // first file named servers without their ports, and could hold servers given up for
            // reasons no longer counted: it's left behind.
            unloadablePicturesFile = File(context.noBackupFilesDir, "unloadable-pictures-2"),
            retiredPicturesFile = File(context.noBackupFilesDir, "unloadable-pictures"),
        )
    }
}
