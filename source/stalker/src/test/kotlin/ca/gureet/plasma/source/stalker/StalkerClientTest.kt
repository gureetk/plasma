// SPDX-License-Identifier: GPL-3.0-or-later
package ca.gureet.plasma.source.stalker

import mockwebserver3.Dispatcher
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import mockwebserver3.RecordedRequest
import okhttp3.OkHttpClient
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import java.io.IOException
import java.time.Instant
import java.time.LocalDate
import java.util.concurrent.CopyOnWriteArrayList
import kotlin.random.Random
import kotlinx.coroutines.test.runTest

/** The portal client (brief 7.1) against a fake portal that answers as Ministra does. */
class StalkerClientTest {
    private val mac = "00:1A:79:4C:2E:91"

    /** A portal at [apiPath] that hands out tokens "tok1", "tok2"… and checks the box's on every call. */
    private class FakePortal(val apiPath: String = "/portal.php") : Dispatcher() {
        val requests = CopyOnWriteArrayList<RecordedRequest>()
        var validToken: String? = null
        private var issued = 0
        var profile = """{"js":{"id":"1","status":"0","blocked":"0","watchdog_timeout":88,"expire_billing_date":"0000-00-00 00:00:00"}}"""
        var mainInfo = """{"js":{"mac":"00:1A:79:4C:2E:91","phone":"2027-03-12"}}"""
        var allChannels = """
            {"js":{"total_items":3,"data":[
              {"id":"105","name":"Arena Sports 1","number":"105","cmd":"ffrt http://localhost/ch/105_","tv_genre_id":"4",
               "logo":"http://logos.example/arena1.png","xmltv_id":"arena1.example","tv_archive":"1","tv_archive_duration":"168"},
              {"id":"101","name":"Northline News","number":"101","cmd":"ffmpeg http://localhost/ch/101_","tv_genre_id":"7","logo":"/logos/northline.png",
               "enable_tv_archive":1,"tv_archive_duration":24},
              {"id":"108","name":"Courtside+","number":"","cmd":"auto http://localhost/ch/108_","tv_genre_id":"4","logo":"","tv_archive":"0"}
            ]}}
        """.trimIndent()
        var genres = """{"js":[{"id":"*","title":"All"},{"id":"4","title":"Sports"},{"id":"7","title":"News"}]}"""
        var orderedPages: List<String>? = null
        var epg = """
            {"js":{"data":{
              "105":[{"id":"9001","name":"Harbour City v Redmoor","descr":"Live","start_timestamp":"1793043900","stop_timestamp":"1793052000","mark_archive":"1"},
                     {"id":"9002","name":"Match of the Week Extra","start_timestamp":1793052000,"stop_timestamp":1793055600}],
              "101":false,
              "999":[{"id":"1","name":"Nobody's","start_timestamp":"1793043900","stop_timestamp":"1793052000"}]
            }}}
        """.trimIndent()
        var linkError = ""

        /** The day-by-day guide's pages (`get_simple_data_table`), by date; others get the archive's day. */
        var dayGuides: Map<String, List<String>> = emptyMap()

        // The video library (brief 5.9): pages of "All", a page for each category, seasons and episodes.
        var videoCategories = """{"js":[{"id":"*","title":"All"},{"id":"12","title":"Thrillers"},{"id":"14","title":"Series"}]}"""
        var serialCategories = """{"js":[{"id":"*","title":"All"},{"id":"21","title":"Drama"}]}"""
        var videoPages: Map<String, List<String>> = mapOf(
            "*" to listOf(
                """{"js":{"total_items":4,"max_page_items":2,"data":[
                  {"id":"7101","name":"Neon Tide","cmd":"/media/7101.mpg","has_files":1,"category_id":"12","screenshot_uri":"/screenshots/7101.jpg",
                   "description":"A harbour town, one long night.","actors":"Ana Reyes, Tom Hale","director":"Mia Stone","genres_str":"Thriller, Drama",
                   "year":"2026-02-14","time":"118","rating_imdb":"7.4","age":"13+","added":"2026-10-20 18:30:00","is_series":0,"series":[]},
                  {"id":"8101","name":"Atlas Station","cmd":"/media/8101.mpg","category_id":"14","series":["3",1,"2"],"time":"0","rating_imdb":"N/A"}]}}""",
                """{"js":{"total_items":4,"max_page_items":2,"data":[
                  {"id":"7101","name":"Neon Tide","cmd":"/media/7101.mpg","category_id":"12"},
                  {"id":"8201","name":"North Of","o_name":"North Of","cmd":"","category_id":"14","is_series":"1","year":"2025"}]}}""",
            ),
        )
        var seasons = """{"js":{"total_items":3,"max_page_items":14,"data":[
            {"id":"82011","video_id":"8201","name":"Season 1","season_number":"1","is_season":true},
            {"id":"82012","video_id":"8201","name":"S02","is_season":"1"},
            {"id":"82019","name":"Trailer"}]}}"""
        var episodes = """{"js":{"total_items":2,"max_page_items":14,"data":[
            {"id":"92002","name":"The Pass","series_number":"2","is_episode":1,"time":"52","cover":"http://img.example/s2e2.jpg"},
            {"id":"92001","name":"First Snow","series_number":1,"is_episode":true,"description":"Day one."}]}}"""
        var serialSeasons = """{"js":{"total_items":2,"max_page_items":14,"data":[
            {"id":"301","name":"Season 1","cmd":"/media/series/301.mpg","series":[1,2]},
            {"id":"302","name":"Season 2","season_number":2,"cmd":"/media/series/302.mpg","series":["1"]},
            {"id":"303","name":"Season 3","cmd":"/media/series/303.mpg","series":[]}]}}"""
        /** A portal that wants a login: the one it takes ("login:password"), or null for none. */
        var wantsLogin: String? = null
        private var authorized = false

        override fun dispatch(request: RecordedRequest): MockResponse {
            requests += request
            val url = request.url
            if (url.encodedPath != apiPath) return MockResponse(code = 404)
            val action = url.queryParameter("action")
            if (action == "handshake") {
                validToken = "tok${++issued}"
                return MockResponse(body = """{"js":{"token":"$validToken","random":"5d2b"}}""")
            }
            if (request.headers["Authorization"] != "Bearer $validToken") return MockResponse(body = "Authorization failed.")
            if (action == "do_auth") {
                authorized = "${url.queryParameter("login")}:${url.queryParameter("password")}" == wantsLogin
                return MockResponse(body = """{"js":$authorized}""")
            }
            if (wantsLogin != null && !authorized && action != "get_profile") return MockResponse(body = "Authorization failed.")
            val type = url.queryParameter("type")
            if (type == "vod" || type == "series") library(type, url)?.let { return it }
            return when (action) {
                "get_profile" -> MockResponse(body = profile)
                "get_main_info" -> MockResponse(body = mainInfo)
                "get_genres" -> MockResponse(body = genres)
                "get_all_channels" -> MockResponse(body = allChannels)
                "get_ordered_list" -> {
                    val page = url.queryParameter("p")!!.toInt()
                    MockResponse(body = orderedPages?.getOrNull(page - 1) ?: """{"js":{"total_items":0,"max_page_items":14,"data":[]}}""")
                }
                "get_epg_info" -> MockResponse(body = epg)
                "create_link" -> {
                    val id = url.queryParameter("cmd")!!.substringAfterLast('/').trimEnd('_').removeSuffix(".mpg")
                    val cmd = if (url.queryParameter("type") == "tv_archive") "auto http://stream.example/archive/$id.mpg?token=$validToken" else "ffmpeg http://stream.example/live/$id.ts?token=$validToken"
                    MockResponse(body = """{"js":{"id":"$id","cmd":"$cmd","streamer_id":0,"link_id":0,"load":0,"error":"$linkError"}}""")
                }
                "get_simple_data_table" -> dayGuides[url.queryParameter("date")]?.let { pages -> MockResponse(body = pages[url.queryParameter("p")!!.toInt() - 1]) } ?: MockResponse(
                    body = """{"js":{"total_items":2,"max_page_items":14,"data":[
                        {"id":"9000","start_timestamp":"1793040300","mark_archive":"1"},
                        {"id":"9001","start_timestamp":"1793043960","mark_archive":"1"}]}}""",
                )
                "get_events" -> MockResponse(body = """{"js":{"data":{"msgs":0}}}""")
                else -> MockResponse(code = 404)
            }
        }

        /** The video library's answers; null for the calls it shares with live TV. */
        private fun library(type: String, url: okhttp3.HttpUrl): MockResponse? {
            val empty = """{"js":{"total_items":0,"max_page_items":14,"data":[]}}"""
            return when (url.queryParameter("action")) {
                "get_categories" -> MockResponse(body = if (type == "vod") videoCategories else serialCategories)
                "get_ordered_list" -> {
                    val movie = url.queryParameter("movie_id")
                    val season = url.queryParameter("season_id")
                    val body = when {
                        type == "series" && movie != null -> serialSeasons
                        movie == null -> videoPages[url.queryParameter("category")]?.getOrNull(url.queryParameter("p")!!.toInt() - 1) ?: empty
                        season == null -> """{"js":{"total_items":1,"max_page_items":14,"data":[{"id":"70011","name":"Neon Tide.mkv"}]}}"""
                        season == "0" -> seasons
                        else -> episodes
                    }
                    MockResponse(body = body)
                }
                "create_link" -> {
                    val cmd = url.queryParameter("cmd")!!
                    val series = url.queryParameter("series").orEmpty()
                    // Files asked for apart come back as a path from the portal's own address.
                    val link = if (cmd.startsWith("/media/file_")) cmd + "?token=$validToken" else "http://stream.example/vod/${cmd.substringAfterLast('/')}?series=$series&token=$validToken"
                    MockResponse(body = """{"js":{"id":"1","cmd":"ffmpeg $link","error":"$linkError"}}""")
                }
                else -> null
            }
        }

        fun actions(): List<String?> = requests.map { it.url.queryParameter("action") }
    }

    private val server = MockWebServer()
    private val http = OkHttpClient()

    @After fun tearDown() = server.close()

    private fun portal(
        fake: FakePortal = FakePortal(),
        typed: String = "/c/",
        device: StalkerDevice = StalkerDevice(mac, timeZone = "Europe/London"),
        userAgent: String = StalkerClient.USER_AGENT,
        login: StalkerLogin? = null,
    ): Pair<FakePortal, StalkerClient> {
        server.dispatcher = fake
        server.start()
        val client = StalkerClient(http, StalkerPortal.of(server.url(typed).toString())!!, device, userAgent, login)
        return fake to client
    }

    @Test fun aPortalIsFoundHoweverItsTypedIn() {
        fun endpoints(text: String) = StalkerPortal.of(text)!!.endpoints.map { it.toString() }

        assertEquals(
            listOf("http://portal.example.net/portal.php", "http://portal.example.net/server/load.php", "http://portal.example.net/stalker_portal/server/load.php"),
            endpoints("portal.example.net/c/"),
        )
        assertEquals(
            listOf("http://portal.example.net:8080/stalker_portal/server/load.php", "http://portal.example.net:8080/portal.php"),
            endpoints("http://portal.example.net:8080/stalker_portal/c/"),
        )
        assertEquals("http://portal.example.net/portal.php", endpoints("http://portal.example.net/portal.php").first())
        assertEquals("http://portal.example.net:8080/stalker_portal/c/", StalkerPortal.of("http://portal.example.net:8080/stalker_portal/c/")!!.referer.toString())
        assertNull(StalkerPortal.of("not a portal"))
    }

    @Test fun macAddressesAreReadHoweverTheyreWritten() {
        assertEquals(mac, StalkerDevice.normalizeMac("00:1a:79:4c:2e:91"))
        assertEquals(mac, StalkerDevice.normalizeMac("00-1A-79-4C-2E-91"))
        assertEquals(mac, StalkerDevice.normalizeMac(" 001A794C2E91 "))
        assertNull(StalkerDevice.normalizeMac("00:1A:79:4C:2E"))
        assertNull(StalkerDevice.normalizeMac("00:1A:79:4C:2E:9G"))
        val made = StalkerDevice.newMac(Random(7))
        assertTrue(made, made.startsWith("00:1A:79:"))
        assertEquals(made, StalkerDevice.normalizeMac(made))
    }

    @Test fun signsInAsAMagBox() = runTest {
        val (fake, client) = portal()

        val account = client.connect()

        assertTrue(account.active)
        assertEquals(Instant.parse("2027-03-12T00:00:00Z"), account.expiresAt)
        assertEquals(88, account.watchdogSeconds)
        assertEquals(listOf("handshake", "get_profile", "get_main_info"), fake.actions())
        val handshake = fake.requests.first()
        assertTrue(handshake.headers["Cookie"]!!.startsWith("mac=00%3A1A%3A79%3A4C%3A2E%3A91; stb_lang=en; timezone=Europe%2FLondon"))
        assertTrue(handshake.headers["User-Agent"]!!.contains("MAG200"))
        assertEquals("Model: MAG250; Link: WiFi", handshake.headers["X-User-Agent"])
        assertEquals(server.url("/c/").toString(), handshake.headers["Referer"])
        assertNull(handshake.headers["Authorization"])
        val profile = fake.requests[1].url
        assertEquals("Bearer tok1", fake.requests[1].headers["Authorization"])
        assertEquals("MAG250", profile.queryParameter("stb_type"))
        assertEquals(13, profile.queryParameter("sn")!!.length)
    }

    @Test fun theRegisteredBoxsOwnDetailsGoWithItsProfile() = runTest {
        val box = StalkerDevice(
            mac, timeZone = "America/Toronto", model = "MAG254", serialNumber = "SN0123456789A",
            deviceId = "DEV1", deviceId2 = "DEV2", signature = "SIG",
        )
        val (fake, client) = portal(device = box, userAgent = "Custom agent")

        client.connect()

        val profile = fake.requests.first { it.url.queryParameter("action") == "get_profile" }
        assertEquals("MAG254", profile.url.queryParameter("stb_type"))
        assertEquals("SN0123456789A", profile.url.queryParameter("sn"))
        assertEquals("DEV1", profile.url.queryParameter("device_id"))
        assertEquals("DEV2", profile.url.queryParameter("device_id2"))
        assertEquals("SIG", profile.url.queryParameter("signature"))
        assertEquals("Custom agent", profile.headers["User-Agent"])
        assertEquals("Model: MAG254; Link: WiFi", profile.headers["X-User-Agent"])
        assertTrue(profile.headers["Cookie"]!!.endsWith("timezone=America%2FToronto"))
    }

    @Test fun aPortalThatWantsALoginGetsIt() = runTest {
        val fake = FakePortal().apply { wantsLogin = "family:s3cret" }
        val (_, client) = portal(fake, login = StalkerLogin("family", "s3cret"))

        client.connect()

        assertEquals(listOf("handshake", "get_profile", "do_auth", "get_main_info"), fake.actions())
        val auth = fake.requests.first { it.url.queryParameter("action") == "do_auth" }.url
        assertEquals("family", auth.queryParameter("login"))
        assertEquals("s3cret", auth.queryParameter("password"))
    }

    @Test fun aLoginThePortalTurnsDownSaysSo() = runTest {
        val fake = FakePortal().apply { wantsLogin = "family:s3cret" }
        val (_, client) = portal(fake, login = StalkerLogin("family", "wrong"))

        try {
            client.connect()
            fail("A wrong login signed in")
        } catch (expected: StalkerException.WrongLogin) {
            // As Add a Source says it.
        }
        assertEquals("StalkerLogin(…)", StalkerLogin("family", "s3cret").toString())
    }

    @Test fun findsAStalkerPortalUnderItsOwnPath() = runTest {
        val (fake, client) = portal(FakePortal(apiPath = "/stalker_portal/server/load.php"), typed = "/stalker_portal/c/")

        client.connect()

        assertEquals("/stalker_portal/server/load.php", fake.requests.first().url.encodedPath)
    }

    @Test fun readsChannelsGenresAndArchives() = runTest {
        val (_, client) = portal()

        assertEquals(listOf(StalkerGenre("4", "Sports"), StalkerGenre("7", "News")), client.genres())
        val channels = client.channels()

        assertEquals(listOf("105", "101", "108"), channels.map { it.id })
        val arena = channels[0]
        assertEquals(105, arena.number)
        assertEquals("ffrt http://localhost/ch/105_", arena.cmd)
        assertEquals("4", arena.genreId)
        assertEquals("arena1.example", arena.xmltvId)
        assertEquals("http://logos.example/arena1.png", arena.logo)
        // 168 hours is a week; Ministra's 24 hours is a day.
        assertEquals(7, arena.archiveDays)
        assertEquals(1, channels[1].archiveDays)
        assertEquals(server.url("/logos/northline.png").toString(), channels[1].logo)
        assertNull(channels[2].number)
        assertNull(channels[2].logo)
        assertNull(channels[2].archiveDays)
    }

    @Test fun readsThePortalsAdultMarks() = runTest {
        // `censored` on genres, channels, categories and titles (Lock Adult Groups, #125).
        val fake = FakePortal().apply {
            genres = """{"js":[{"id":"4","title":"Sports","censored":"0"},{"id":"9","title":"Late Night","censored":"1"}]}"""
            allChannels = """{"js":{"total_items":2,"data":[
              {"id":"105","name":"Arena Sports 1","cmd":"ffrt http://localhost/ch/105_","tv_genre_id":"4","censored":0},
              {"id":"301","name":"Velvet Room","cmd":"ffrt http://localhost/ch/301_","tv_genre_id":"4","censored":1}]}}"""
            videoCategories = """{"js":[{"id":"12","title":"Thrillers"},{"id":"19","title":"Late Night","censored":"1"}]}"""
        }
        val (_, client) = portal(fake)

        assertEquals(listOf(StalkerGenre("4", "Sports"), StalkerGenre("9", "Late Night", adult = true)), client.genres())
        assertEquals(listOf(false, true), client.channels().map { it.adult })
        assertEquals(listOf(StalkerCategory("12", "Thrillers"), StalkerCategory("19", "Late Night", adult = true)), client.videoCategories())
    }

    @Test fun aPortalThatOnlyListsChannelsPageByPageIsReadToTheEnd() = runTest {
        val fake = FakePortal().apply {
            allChannels = """{"js":{"data":false}}"""
            orderedPages = listOf(
                """{"js":{"total_items":3,"max_page_items":2,"data":[{"id":"1","name":"One","cmd":"ffmpeg http://localhost/ch/1_"},{"id":"2","name":"Two","cmd":"ffmpeg http://localhost/ch/2_"}]}}""",
                """{"js":{"total_items":3,"max_page_items":2,"data":[{"id":"3","name":"Three","cmd":"ffmpeg http://localhost/ch/3_"}]}}""",
            )
        }
        val (_, client) = portal(fake)

        assertEquals(listOf("One", "Two", "Three"), client.channels().map { it.name })
    }

    @Test fun linksAreAskedForAtPlayTimeAndTheBoxSignsInAgainWhenTheTokenLapses() = runTest {
        val (fake, client) = portal()
        client.connect()

        assertEquals("http://stream.example/live/105.ts?token=tok1", client.createLink("ffrt http://localhost/ch/105_"))

        // The portal let the token go: one more handshake, and the call goes through.
        fake.validToken = "lapsed"
        assertEquals("http://stream.example/live/105.ts?token=tok2", client.createLink("ffrt http://localhost/ch/105_"))
        assertEquals(2, fake.actions().count { it == "handshake" })
    }

    @Test fun aPortalWithNoLinkSaysWhy() = runTest {
        val (fake, client) = portal()
        fake.linkError = "limit"

        try {
            client.createLink("ffrt http://localhost/ch/105_")
            fail("Expected NoLink")
        } catch (noLink: StalkerException.NoLink) {
            assertEquals("limit", noLink.reason)
        }
    }

    @Test fun theGuideComesAChannelAtATime() = runTest {
        val (_, client) = portal()
        val guide = LinkedHashMap<String, List<StalkerProgramme>>()

        val channels = client.guide(hours = 24) { channelId, programmes -> guide[channelId] = programmes }

        assertEquals(3, channels)
        assertEquals(listOf("105", "101", "999"), guide.keys.toList())
        val (match, extra) = guide.getValue("105")
        assertEquals("Harbour City v Redmoor", match.title)
        assertEquals(Instant.ofEpochSecond(1_793_043_900), match.start)
        assertEquals(Instant.ofEpochSecond(1_793_052_000), match.end)
        assertEquals("9001", match.id)
        assertTrue(match.archived)
        assertFalse(extra.archived)
        // No programmes comes as false.
        assertEquals(emptyList<StalkerProgramme>(), guide.getValue("101"))
    }

    @Test fun anAnswerThatBreaksOffIsntTakenForTheWholeList() = runTest {
        val fake = FakePortal().apply {
            allChannels = """{"js":{"data":[{"id":"1","name":"One","cmd":"ffmpeg http://localhost/ch/1_"},{"id":"2","na"""
        }
        val (_, client) = portal(fake)

        try {
            client.channels()
            fail("Expected an IOException")
        } catch (brokenOff: IOException) {
            assertEquals("The portal's answer broke off", brokenOff.message)
        }
    }

    @Test fun pastDaysComeADayAndAPageAtATime() = runTest {
        val fake = FakePortal().apply {
            dayGuides = mapOf(
                "2026-10-20" to listOf(
                    """{"js":{"total_items":3,"max_page_items":2,"data":[
                      {"id":"8001","name":"Morning Desk","start_timestamp":"1792483200","stop_timestamp":"1792486800","mark_archive":"1"},
                      {"id":"8002","name":"Harbour City v Redmoor","start_timestamp":"1792486800","stop_timestamp":"1792494000","mark_archive":"1"}]}}""",
                    """{"js":{"total_items":3,"max_page_items":2,"data":[
                      {"id":"8003","name":"Late Edition","descr":"The day's news.","start_timestamp":"1792494000","stop_timestamp":"1792497600"}]}}""",
                ),
            )
        }
        val (_, client) = portal(fake)

        val day = client.dayGuide("105", LocalDate.parse("2026-10-20"))

        assertEquals(listOf("Morning Desk", "Harbour City v Redmoor", "Late Edition"), day.map { it.title })
        assertEquals("The day's news.", day[2].description)
        assertTrue(day[0].archived)
        assertEquals(listOf("2026-10-20"), fake.requests.filter { it.url.queryParameter("action") == "get_simple_data_table" }.map { it.url.queryParameter("date") }.distinct())
        // Days are the portal's: the box here is in Europe/London, an hour ahead of UTC in October.
        assertEquals(LocalDate.parse("2026-10-21"), client.today(Instant.parse("2026-10-20T23:30:00Z")))
    }

    @Test fun programmesPlayFromTheArchive() = runTest {
        val (_, client) = portal()

        // The guide says 23:05; the portal's archive has it from 23:06.
        val id = client.archivedProgramme("105", Instant.ofEpochSecond(1_793_043_900))
        assertEquals("9001", id)
        assertEquals("http://stream.example/archive/9001.mpg?token=tok1", client.archiveLink(id!!))
        assertNull(client.archivedProgramme("105", Instant.ofEpochSecond(1_793_000_000)))
    }

    @Test fun theWatchdogIsCalledInsideThePortalsTimeout() = runTest {
        val (fake, client) = portal()

        client.watchdog()
        // The profile gave 88 seconds.
        assertEquals(java.time.Duration.ofSeconds(58), client.watchdogInterval)

        assertEquals("get_events", fake.requests.last().url.queryParameter("action"))
        assertEquals("watchdog", fake.requests.last().url.queryParameter("type"))
    }

    @Test fun endDatesAreReadAsPortalsWriteThem() = runTest {
        val (fake, client) = portal()

        fake.mainInfo = """{"js":{"mac":"$mac","phone":"March 12, 2027, 12:00 am"}}"""
        assertEquals(Instant.parse("2027-03-12T00:00:00Z"), client.connect().expiresAt)

        fake.mainInfo = """{"js":{"mac":"$mac","phone":"Unlimited"}}"""
        assertEquals("Unlimited", client.connect().expiryText)
        assertNull(client.connect().expiresAt)

        fake.mainInfo = """{"js":{"mac":"$mac","phone":"+1 555 0100"}}"""
        fake.profile = """{"js":{"id":"1","blocked":"0","expire_billing_date":"2027-01-31 23:59:00"}}"""
        val account = client.connect()
        assertEquals(Instant.parse("2027-01-31T23:59:00Z"), account.expiresAt)
        assertNull(account.expiryText)
    }

    @Test fun aBlockedBoxARefusedOneAndAnAddressThatIsntAPortalSaySo() = runTest {
        val (fake, client) = portal()

        fake.profile = """{"js":{"id":"1","blocked":"1"}}"""
        expect<StalkerException.Blocked> { client.connect() }

        val nothing = StalkerClient(http, StalkerPortal.of(server.url("/elsewhere/c/").toString())!!, StalkerDevice(mac, timeZone = "UTC"))
        // Every endpoint answers 404: something's there, but not a portal.
        val elsewhere = FakePortal(apiPath = "/nowhere.php")
        server.dispatcher = elsewhere
        expect<StalkerException.NotStalker> { nothing.connect() }

        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest) = MockResponse(code = 401)
        }
        expect<StalkerException.Refused> { client.connect() }
    }

    @Test fun anEndpointThatRefusesEveryoneDoesntHideThePortalsOwn() = runTest {
        val fake = FakePortal(apiPath = "/stalker_portal/server/load.php")
        server.dispatcher = object : Dispatcher() {
            // A web server that forbids what isn't there, with the portal under its own path.
            override fun dispatch(request: RecordedRequest) =
                if (request.url.encodedPath == "/portal.php") MockResponse(code = 403) else fake.dispatch(request)
        }
        server.start()
        val client = StalkerClient(http, StalkerPortal.of(server.url("/").toString())!!, StalkerDevice(mac, timeZone = "UTC"))

        assertTrue(client.connect().active)
        assertEquals("/stalker_portal/server/load.php", fake.requests.first { it.url.queryParameter("action") == "get_profile" }.url.encodedPath)
    }

    @Test fun anAddressNothingAnswersAtCantBeReached() = runTest {
        server.start()
        val address = server.url("/c/").toString()
        server.close()
        val client = StalkerClient(http, StalkerPortal.of(address)!!, StalkerDevice(mac, timeZone = "UTC"))

        try {
            client.connect()
            fail("Expected an IOException")
        } catch (unreachable: IOException) {
            assertFalse(unreachable is StalkerException)
        }
    }

    @Test fun readsTheVideoLibraryWithEachTitlesDetails() = runTest {
        val (_, client) = portal()
        val categories = client.videoCategories()
        assertEquals(listOf(StalkerCategory("12", "Thrillers"), StalkerCategory("14", "Series")), categories)

        val videos = mutableListOf<StalkerVideo>()
        val count = client.videos(categories) { videos += it }

        // A title on two pages, as the list shifted while it was read, comes once.
        assertEquals(3, count)
        assertEquals(listOf("7101", "8101", "8201"), videos.map { it.id })
        val neon = videos[0]
        assertEquals(
            StalkerVideo(
                id = "7101",
                name = "Neon Tide",
                cmd = "/media/7101.mpg",
                categoryId = "12",
                poster = server.url("/screenshots/7101.jpg").toString(),
                plot = "A harbour town, one long night.",
                cast = "Ana Reyes, Tom Hale",
                director = "Mia Stone",
                genres = "Thriller, Drama",
                year = 2026,
                rating = 7.4f,
                age = "13+",
                durationSecs = 7_080,
                added = Instant.parse("2026-10-20T17:30:00Z"),
                fileApart = true,
            ),
            neon,
        )
        assertFalse(neon.isSeries)
        // A series with its episodes listed, and one whose seasons are asked for.
        assertEquals(listOf(1, 2, 3), videos[1].episodes)
        assertTrue(videos[1].isSeries)
        assertNull(videos[1].rating)
        assertNull(videos[1].durationSecs)
        assertTrue(videos[2].seasonsApart)
        assertNull(videos[2].cmd)
    }

    @Test fun aPortalThatWontListItsWholeLibraryIsReadCategoryByCategory() = runTest {
        val fake = FakePortal().apply {
            videoPages = mapOf(
                "12" to listOf("""{"js":{"total_items":1,"max_page_items":14,"data":[{"id":"7101","name":"Neon Tide","cmd":"/media/7101.mpg"}]}}"""),
                "14" to listOf("""{"js":{"total_items":1,"max_page_items":14,"data":[{"id":"8101","name":"Atlas Station","cmd":"/media/8101.mpg","series":[1]}]}}"""),
            )
        }
        val (_, client) = portal(fake)

        val names = mutableListOf<String>()
        client.videos(client.videoCategories()) { names += it.name }

        assertEquals(listOf("Neon Tide", "Atlas Station"), names)
    }

    @Test fun aSeriesSeasonsAndEpisodesComeWhenAskedFor() = runTest {
        val (_, client) = portal()

        // Only what the portal marks as a season; one without a number counts by its name.
        assertEquals(listOf(StalkerSeason("82011", 1, "Season 1"), StalkerSeason("82012", 2, "S02")), client.seasons("8201"))
        assertEquals(
            listOf(
                StalkerEpisode("92002", 2, "The Pass", "http://img.example/s2e2.jpg", null, 3_120),
                StalkerEpisode("92001", 1, "First Snow", null, "Day one.", null),
            ),
            client.episodes("8201", "82012"),
        )
        // The series module's seasons each play their episodes from one command; an empty one is left out.
        assertEquals(
            listOf(
                StalkerSerialSeason("301", 1, "Season 1", "/media/series/301.mpg", listOf(1, 2)),
                StalkerSerialSeason("302", 2, "Season 2", "/media/series/302.mpg", listOf(1)),
            ),
            client.serialSeasons("30"),
        )
        assertEquals(listOf(StalkerCategory("21", "Drama")), client.serialCategories())
    }

    @Test fun moviesAndEpisodesAreLinkedAtPlayTime() = runTest {
        val (fake, client) = portal()

        assertEquals("http://stream.example/vod/7101.mpg?series=&token=tok1", client.videoLink("/media/7101.mpg"))
        // An episode within a series' command.
        assertEquals("http://stream.example/vod/8101.mpg?series=2&token=tok1", client.videoLink("/media/8101.mpg", episode = 2))
        assertEquals("vod", fake.requests.last().url.queryParameter("type"))
        // A file asked for apart, and a link given as a path from the portal's address.
        val file = client.videoFile("7101")
        assertEquals("/media/file_70011.mpg", file)
        assertEquals(server.url("/media/file_70011.mpg").toString() + "?token=tok1", client.videoLink(file!!))

        fake.linkError = "nothing_to_play"
        expect<StalkerException.NoLink> { client.videoLink("/media/7101.mpg") }
    }

    @Test fun aMovieThatNeedsNoLinkPlaysFromItsOwnAddress() = runTest {
        val off = """"use_http_tmp_link":"0","use_load_balancing":0"""
        val (fake, client) = portal(
            FakePortal().apply {
                videoPages = mapOf(
                    "*" to listOf(
                        """{"js":{"total_items":8,"max_page_items":14,"data":[
                          {"id":"1","name":"Own address","cmd":"ffmpeg http://files.example/Neon Tide (2026).mkv","has_files":1,$off},
                          {"id":"2","name":"Needs a link","cmd":"ffmpeg http://files.example/2.mkv","use_http_tmp_link":"1","use_load_balancing":"0"},
                          {"id":"3","name":"Balanced","cmd":"ffmpeg http://files.example/3.mkv","use_http_tmp_link":"0","use_load_balancing":1},
                          {"id":"4","name":"Doesn't say","cmd":"ffmpeg http://files.example/4.mkv"},
                          {"id":"5","name":"A path","cmd":"/media/5.mpg",$off},
                          {"id":"6","name":"The portal's machine","cmd":"ffrt http://localhost/media/6.mpg",$off},
                          {"id":"7","name":"The portal's machine too","cmd":"ffrt http://127.0.0.1:8080/7.mpg",$off},
                          {"id":"8","name":"A series","cmd":"ffmpeg http://files.example/8.mkv","series":[1,2],$off}]}}""",
                    ),
                )
            },
        )
        val videos = mutableListOf<StalkerVideo>()
        client.videos(emptyList()) { videos += it }

        assertEquals("http://files.example/Neon%20Tide%20(2026).mkv", client.videoLink(videos[0].cmd!!))
        assertFalse(videos[0].fileApart)
        assertFalse("create_link" in fake.actions())
        // The others keep the portal's command, and it's asked for each one's link.
        assertEquals(
            listOf(
                "ffmpeg http://files.example/2.mkv",
                "ffmpeg http://files.example/3.mkv",
                "ffmpeg http://files.example/4.mkv",
                "/media/5.mpg",
                "ffrt http://localhost/media/6.mpg",
                "ffrt http://127.0.0.1:8080/7.mpg",
                "ffmpeg http://files.example/8.mkv",
            ),
            videos.drop(1).map { it.cmd },
        )
        client.videoLink(videos[1].cmd!!)
        assertEquals("create_link", fake.actions().last())
    }

    @Test fun aFileNameInALinkCanHaveSpaces() {
        assertEquals("http://files.example/1.mkv?token=a", StalkerClient.stripPlayerPrefix("ffmpeg http://files.example/1.mkv?token=a"))
        assertEquals("http://files.example/1.mkv", StalkerClient.stripPlayerPrefix(" http://files.example/1.mkv "))
        assertEquals("http://files.example/Neon%20Tide%20(2026).mkv?st=1", StalkerClient.stripPlayerPrefix("ffmpeg http://files.example/Neon Tide (2026).mkv?st=1"))
        assertEquals("http://files.example/Neon%20Tide.mkv", StalkerClient.stripPlayerPrefix("http://files.example/Neon Tide.mkv"))
        assertEquals("/media/Neon%20Tide.mkv", StalkerClient.stripPlayerPrefix("ffmpeg /media/Neon Tide.mkv"))
        assertEquals("/media/Neon%20Tide.mkv", StalkerClient.stripPlayerPrefix("/media/Neon Tide.mkv"))
        assertEquals("rtmp://files.example/1", StalkerClient.stripPlayerPrefix("ffmpeg rtmp://files.example/1"))
        assertEquals("", StalkerClient.stripPlayerPrefix(" "))
    }

    @Test fun runningTimesYearsAndSeasonNumbersAsPortalsWriteThem() {
        assertEquals(7_080, StalkerClient.secondsOf("118"))
        assertEquals(7_080, StalkerClient.secondsOf("01:58:00"))
        assertNull(StalkerClient.secondsOf("0"))
        assertNull(StalkerClient.secondsOf("soon"))
        assertEquals(2026, StalkerClient.yearOf("2026-02-14"))
        assertNull(StalkerClient.yearOf("N/A"))
        assertEquals(2, StalkerClient.seasonNumberIn("Season 2"))
        assertEquals(3, StalkerClient.seasonNumberIn("S03 (2019)"))
        assertNull(StalkerClient.seasonNumberIn("Specials 2019"))
    }

    @Test fun archiveLengthsInHoursOrDays() {
        assertEquals(7, StalkerClient.archiveDaysOf(168))
        assertEquals(1, StalkerClient.archiveDaysOf(24))
        assertEquals(7, StalkerClient.archiveDaysOf(7))
        assertEquals(2, StalkerClient.archiveDaysOf(36))
        assertNull(StalkerClient.archiveDaysOf(0))
        assertNull(StalkerClient.archiveDaysOf(null))
    }

    private suspend inline fun <reified T : Throwable> expect(block: () -> Unit) {
        try {
            block()
        } catch (error: Throwable) {
            if (error is T) return
            throw AssertionError("Expected ${T::class.simpleName}, got $error", error)
        }
        fail("Expected ${T::class.simpleName}")
    }
}
