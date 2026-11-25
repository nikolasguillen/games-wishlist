package com.nikolasguillen.questlog.core.data.repository

import com.nikolasguillen.questlog.core.data.local.WishlistCoverImageStorage
import com.nikolasguillen.questlog.core.data.mapper.toArtworkEntities
import com.nikolasguillen.questlog.core.data.mapper.toCachedGameCompanyCrossRefs
import com.nikolasguillen.questlog.core.data.mapper.toCachedGameEntity
import com.nikolasguillen.questlog.core.data.mapper.toCachedGameGenreCrossRefs
import com.nikolasguillen.questlog.core.data.mapper.toCachedGamePlatformCrossRefs
import com.nikolasguillen.questlog.core.data.mapper.toCompanyEntities
import com.nikolasguillen.questlog.core.data.mapper.toEngineEntities
import com.nikolasguillen.questlog.core.data.mapper.toEntity
import com.nikolasguillen.questlog.core.data.mapper.toCharacterProfile
import com.nikolasguillen.questlog.core.data.mapper.toDeveloper
import com.nikolasguillen.questlog.core.data.mapper.toDeveloperProfile
import com.nikolasguillen.questlog.core.data.mapper.toGame
import com.nikolasguillen.questlog.core.data.mapper.toGameCharacter
import com.nikolasguillen.questlog.core.data.mapper.toGameCompanyCrossRefs
import com.nikolasguillen.questlog.core.data.mapper.toGameEngineCrossRefs
import com.nikolasguillen.questlog.core.data.mapper.toGameGenreCrossRefs
import com.nikolasguillen.questlog.core.data.mapper.toGamePlatformCrossRefs
import com.nikolasguillen.questlog.core.data.mapper.toGenreEntities
import com.nikolasguillen.questlog.core.data.mapper.toPlatform
import com.nikolasguillen.questlog.core.data.mapper.toPlatformEntities
import com.nikolasguillen.questlog.core.data.mapper.toRelatedGameEntities
import com.nikolasguillen.questlog.core.data.mapper.toWishlistList
import com.nikolasguillen.questlog.core.database.dao.DiscoverCacheDao
import com.nikolasguillen.questlog.core.database.dao.GameDao
import com.nikolasguillen.questlog.core.database.dao.ListDao
import com.nikolasguillen.questlog.core.database.dao.PlatformDao
import com.nikolasguillen.questlog.core.database.dao.ReleaseNotificationDao
import com.nikolasguillen.questlog.core.database.dao.SearchHistoryDao
import com.nikolasguillen.questlog.core.database.entity.DiscoverLaneEntryEntity
import com.nikolasguillen.questlog.core.database.entity.GameListCrossRef
import com.nikolasguillen.questlog.core.database.entity.ListEntity
import com.nikolasguillen.questlog.core.database.entity.ReleaseNotificationEntity
import com.nikolasguillen.questlog.core.database.entity.SearchHistoryEntity
import com.nikolasguillen.questlog.core.domain.model.CoverImageUpdate
import com.nikolasguillen.questlog.core.domain.repository.GameRepository
import com.nikolasguillen.questlog.core.model.AppResult
import com.nikolasguillen.questlog.core.model.CharacterProfile
import com.nikolasguillen.questlog.core.model.Developer
import com.nikolasguillen.questlog.core.model.DeveloperProfile
import com.nikolasguillen.questlog.core.model.DiscoverLane
import com.nikolasguillen.questlog.core.model.Game
import com.nikolasguillen.questlog.core.model.GameCharacter
import com.nikolasguillen.questlog.core.model.GameType
import com.nikolasguillen.questlog.core.model.Platform
import com.nikolasguillen.questlog.core.model.RepositoryError
import com.nikolasguillen.questlog.core.model.WishlistIcon
import com.nikolasguillen.questlog.core.model.WishlistList
import com.nikolasguillen.questlog.core.network.IgdbApiService
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlin.time.Clock

/**
 * The autocomplete dropdown shows at most four games — with the keyboard open there is no room for
 * more once the recent queries and the "see all results" row are counted, so asking IGDB for ten
 * only spends rate budget on rows nobody sees.
 */
private const val SUGGESTIONS_LIMIT = 4

/**
 * IGDB Popularity API type ids used by the two Discover lanes (IGDB source, `external_popularity_source`
 * 121). "Want to Play" is anticipation — it drives the unreleased "Most anticipated" shelf; "Playing" is
 * who is in a game right now — it drives the already-released "Popular this month" shelf. Full IGDB set:
 * 1 = Visits, 2 = Want to Play, 3 = Playing, 4 = Played. Steam-source signals also exist (e.g.
 * 9 = Global Top Sellers, 10 = Most Wishlisted Upcoming) but cover only Steam games. Values are not
 * comparable across types, so each lane pins a single one.
 */
private const val POPULARITY_TYPE_WANT_TO_PLAY = 2
private const val POPULARITY_TYPE_PLAYING = 3

/**
 * IGDB's `release_dates.date_format` scalar for "to be announced" -- a platform release that has been
 * confirmed but has no date yet, as opposed to a game with no `release_dates` row at all. The same value
 * [com.nikolasguillen.questlog.core.model.DatePrecision.TBD] maps from in `GameMapper.fromIgdbDateFormat`;
 * keep the two in sync if IGDB's scale ever changes.
 */
private const val IGDB_DATE_FORMAT_TBD = 7

/**
 * Size of a Discover lane's candidate pool. A few ids drop out at hydration (filtered game types, the
 * release-window filter), so this is an upper bound on what a lane shows, not an exact count.
 */
private const val POPULARITY_POOL_LIMIT = 40

/**
 * "Want to play" ranks anticipation regardless of release status, so most of a [POPULARITY_POOL_LIMIT]
 * pool is already-released games that the `first_release_date > now` filter then discards -- a pool
 * sized for the other lane starves "Most anticipated" down to a handful of survivors. IGDB's `limit`
 * caps at 500, so there is headroom to size this well above what actually needs to survive.
 */
private const val POPULARITY_POOL_LIMIT_UPCOMING = 300

/**
 * Pool size for a lane once the user's platform filter is active. The filter cannot be pushed into the
 * ranking query (see `fetchPopularityRankedGames`), so it thins an already-ranked pool: a user who owns
 * one console drops most of a [POPULARITY_POOL_LIMIT] pool and is left with a near-empty shelf. The
 * upcoming lane already fetches [POPULARITY_POOL_LIMIT_UPCOMING] to survive its release-window filter
 * and needs no separate widening.
 */
private const val POPULARITY_POOL_LIMIT_FILTERED = 300

/**
 * Candidate pool for the personalised shelf. Far bigger than the shelf itself, and deliberately so:
 * `sort total_rating desc` puts thinly-rated games at the top, and the caller re-ranks the whole pool
 * before taking a shelf out of it. A narrow pool would hand the shelf to those games instead.
 */
private const val RECOMMENDED_POOL_LIMIT = 200

/**
 * Rating floor for the personalised shelf. Low on purpose: this only drops games whose score is one or
 * two votes -- a number that says nothing either way -- and it is not the defence against thin ratings.
 * That is the caller's weighted ranking, which demotes a 100-from-six-votes without excluding it, so a
 * niche or newly released game can still earn its place.
 */
private const val RECOMMENDED_MIN_RATING_COUNT = 3

/**
 * How far back the personalised genre shelf will look for candidates.
 *
 * `sort total_rating desc` over a whole genre is a ranking of the genre's all-time canon, so without a
 * window the shelf fills with the acclaimed classics of the 90s -- correct by score, useless as a
 * recommendation: the user is being offered a wishlist entry, not a history lesson, and the games that
 * actually score highest have had decades to accumulate votes. Bounding the *pool* is what fixes this, not
 * re-ranking it: the weighted ranking can only reorder what the query returned.
 *
 * This is the shelf's recency knob. Widen it and the canon creeps back in; narrow it and a quiet genre
 * runs out of candidates before it fills a shelf, which `GetDiscoverFeedUseCase` drops rather than
 * renders half-empty. A decade is wide enough to survive a narrow platform selection in a niche genre.
 */
private const val RECOMMENDED_RELEASE_WINDOW_YEARS = 10

/**
 * Seconds in a year, for [RECOMMENDED_RELEASE_WINDOW_YEARS]. Leap days are ignored on purpose: the window
 * is a fuzzy editorial cut-off measured in years, so being a few days off at the far end of it changes
 * nothing about which games the shelf shows.
 */
private const val SECONDS_PER_YEAR = 365L * 24 * 60 * 60

/**
 * How far back Search's genre browse looks. Tuning knob: it keeps the grid to games people are talking about
 * now rather than a genre's all-time canon, and a wider window lets older games back in. Two years still
 * fills a grid for every default genre (checked against IGDB: 62 to 289 games each); a niche genre can come
 * back thin, which the screen reports as an empty state naming the genre.
 */
private const val GENRE_BROWSE_RELEASE_WINDOW_YEARS = 2

/**
 * Fewest ratings a game needs to appear in Search's genre browse. Tuning knob: the browse is sorted by rating
 * count, so this only cuts the long tail of games almost nobody has rated. Raising it thins niche genres
 * first.
 */
private const val GENRE_BROWSE_MIN_RATING_COUNT = 10

/**
 * Page size of Search's genre browse: IGDB's cap, the same as a text search, so both give the filter sheet
 * the same amount of data.
 */
private const val GENRE_BROWSE_LIMIT = 500

/**
 * Candidate pool for the "More from <studio>" shelf. A studio's catalogue is far smaller than a whole
 * genre, so this is headroom rather than a page size -- matches [RECOMMENDED_POOL_LIMIT] for the same
 * reason that one does.
 */
private const val DEVELOPER_POOL_LIMIT = 200

/**
 * Page size for the platform catalogue sync. 500 is IGDB's hard `limit` cap, so the loop pages with
 * `offset` rather than assuming the catalogue fits in one response — it grows with every new console,
 * and a silent truncation would show up as platforms simply missing from the picker.
 */
private const val PLATFORM_PAGE_LIMIT = 500

/**
 * One saved game can contribute several `release_dates` rows (platform × region), and the endpoint caps a
 * response at 500, so the id list is chunked to stay well under that regardless of library size.
 */
private const val RADAR_GAME_ID_CHUNK_SIZE = 20

/**
 * Bounded concurrency for the chunked release-date refresh. Unconstrained `awaitAll` would fire every
 * chunk at once; this runs inside a background Worker where latency isn't user-visible, and IGDB's free
 * tier is rate-limited.
 */
private const val RADAR_REFRESH_CONCURRENCY = 3

/**
 * How long a cached generic Discover lane is served without a network call. Long enough that no
 * realistic session re-fetches, short enough that "Popular this month" does not drift -- both lanes rank
 * slow-moving signals, so one window covers both.
 */
private const val DISCOVER_LANE_CACHE_TTL = 6 * 60 * 60 * 1000L

/**
 * Page size for the queries that must return every game of a character or developer. 500 is IGDB's hard `limit`
 * cap, so the loop pages with `offset` rather than assuming one response is enough: Capcom alone has 509 games
 * once the editions are filtered out.
 */
private const val CREDITED_GAMES_PAGE_SIZE = 500

/**
 * Upper bound on the pages one credited-games lookup requests, so a runaway catalogue entry cannot loop for
 * ever. Ten pages are 5,000 games, about five times the largest studio seen (Konami, 871).
 */
private const val CREDITED_GAMES_MAX_PAGES = 10

/**
 * The fields a game card needs, exactly as the search query asks for them. The two credited-games queries
 * share it; the older queries above keep their own inline copies.
 */
private const val GAME_FIELDS =
    "name, url, game_type, summary, first_release_date, cover.url, total_rating, total_rating_count, " +
        "aggregated_rating, hypes, platforms.name, platforms.abbreviation, platforms.generation, " +
        "platforms.category, platforms.platform_family, genres.name, involved_companies.company.name, " +
        "involved_companies.developer, involved_companies.publisher"

internal class GameRepositoryImpl(
    private val apiService: IgdbApiService,
    private val gameDao: GameDao,
    private val listDao: ListDao,
    private val platformDao: PlatformDao,
    private val searchHistoryDao: SearchHistoryDao,
    private val discoverCacheDao: DiscoverCacheDao,
    private val releaseNotificationDao: ReleaseNotificationDao,
    private val coverImageStorage: WishlistCoverImageStorage
) : GameRepository {

    override suspend fun searchGames(query: String): AppResult<List<Game>> {
        return try {
            val excludedIds = GameType.noisyTypes.joinToString(",") { it.id.toString() }
            val queryText = """
                search "$query";
                fields name, url, game_type, summary, first_release_date, cover.url, total_rating, total_rating_count, aggregated_rating, hypes, platforms.name, platforms.abbreviation, platforms.generation, platforms.category, platforms.platform_family, genres.name, involved_companies.company.name, involved_companies.developer, involved_companies.publisher;
                where game_type != ($excludedIds) & version_parent = null;
                limit 500;
            """.trimIndent()
            val response = apiService.searchGames(queryText)
            AppResult.success(response.map { it.toGame() })
        } catch (e: Exception) {
            AppResult.failure(e.toRepositoryError())
        }
    }

    override suspend fun getRemoteSearchSuggestions(query: String): AppResult<List<Game>> {
        return try {
            val excludedIds = GameType.noisyTypes.joinToString(",") { it.id.toString() }
            val queryText = """
                fields name, cover.url, involved_companies.company.name, involved_companies.developer, involved_companies.publisher, first_release_date;
                where name ~ *"$query"* & version_parent = null & game_type != ($excludedIds);
                sort hypes desc;
                limit $SUGGESTIONS_LIMIT;
            """.trimIndent()
            val response = apiService.searchGames(queryText)
            AppResult.success(response.map { it.toGame() })
        } catch (e: Exception) {
            AppResult.failure(e.toRepositoryError())
        }
    }

    override suspend fun getPopularGames(platformIds: Set<Int>): AppResult<List<Game>> =
        getLane(DiscoverLane.POPULAR_THIS_MONTH) {
            fetchPopularityRankedGames(
                POPULARITY_TYPE_PLAYING,
                upcomingOnly = false,
                poolLimit = if (platformIds.isEmpty()) POPULARITY_POOL_LIMIT else POPULARITY_POOL_LIMIT_FILTERED,
                platformIds = platformIds
            )
        }

    override suspend fun getUpcomingGames(platformIds: Set<Int>): AppResult<List<Game>> =
        getLane(DiscoverLane.MOST_ANTICIPATED) {
            fetchPopularityRankedGames(
                POPULARITY_TYPE_WANT_TO_PLAY,
                upcomingOnly = true,
                poolLimit = POPULARITY_POOL_LIMIT_UPCOMING,
                platformIds = platformIds
            )
        }

    /**
     * Cache-first for a generic Discover lane. A fresh cached entry is served with no [fetch] call at
     * all; the stored `position` order is what the query in [DiscoverCacheDao.getLaneGames] restores, so
     * `MOST_ANTICIPATED`'s `position = 0` is the editorial hero pick, exactly as it is today when the
     * lane comes fresh off the network (see `DiscoverMapper.toDiscoverContentState`).
     *
     * A miss or a stale entry falls through to [fetch]. [fetch] never throws -- like every other method
     * in this repository, it maps its own exceptions to [AppResult.Failure] -- so a failure here is a
     * value, not a caught exception. When it fails and *any* cached copy exists (stale or not), that
     * copy is served instead of the failure: a screen "opened constantly" should not blank out because
     * one refresh attempt failed.
     */
    private suspend fun getLane(
        lane: DiscoverLane,
        fetch: suspend () -> AppResult<List<Game>>
    ): AppResult<List<Game>> {
        val fetchedAt = discoverCacheDao.getLaneFetchedAt(lane)
        val isFresh = fetchedAt != null && Clock.System.now().toEpochMilliseconds() - fetchedAt < DISCOVER_LANE_CACHE_TTL
        if (isFresh) {
            return AppResult.success(discoverCacheDao.getLaneGames(lane).map { it.toGame() })
        }

        return when (val result = fetch()) {
            is AppResult.Success -> {
                persistLane(lane, result.data)
                result
            }

            is AppResult.Failure -> {
                if (fetchedAt != null) {
                    AppResult.success(discoverCacheDao.getLaneGames(lane).map { it.toGame() })
                } else {
                    result
                }
            }
        }
    }

    /** Persists a lane's ranked result as the new cache, one transaction, replacing whatever was there. */
    private suspend fun persistLane(lane: DiscoverLane, games: List<Game>) {
        discoverCacheDao.replaceLane(
            lane = lane,
            fetchedAt = Clock.System.now().toEpochMilliseconds(),
            games = games.map { it.toCachedGameEntity() },
            entries = games.mapIndexed { position, game ->
                DiscoverLaneEntryEntity(lane = lane, gameId = game.id, position = position)
            },
            platforms = games.flatMap { it.toPlatformEntities() }.distinctBy { it.id },
            genres = games.flatMap { it.toGenreEntities() }.distinctBy { it.id },
            companies = games.flatMap { it.toCompanyEntities() }.distinctBy { it.id },
            platformRefs = games.flatMap { it.toCachedGamePlatformCrossRefs() },
            genreRefs = games.flatMap { it.toCachedGameGenreCrossRefs() },
            companyRefs = games.flatMap { it.toCachedGameCompanyCrossRefs() }
        )
    }

    override suspend fun getGamesByGenre(genreId: Int, platformIds: Set<Int>): AppResult<List<Game>> {
        return try {
            val excludedIds = GameType.noisyTypes.joinToString(",") { it.id.toString() }
            val platformFilter = platformIds.toPlatformFilter()
            val windowStart =
                Clock.System.now().toEpochMilliseconds() / 1000 - RECOMMENDED_RELEASE_WINDOW_YEARS * SECONDS_PER_YEAR
            // Coarse half of the recommendation: narrow to the genre and hand back a wide, roughly
            // good pool. Ordering it properly is the caller's job -- apicalypse cannot express a
            // rating weighted by how many people voted, so sorting happens locally on the pool.
            //
            // The window has no upper bound, so an unreleased game in the genre still qualifies. A game
            // with no first_release_date at all drops out, which the comparison does on its own: an
            // undated game cannot be told apart from one whose date was lost to history, and this shelf
            // is the wrong place to guess.
            val queryText = """
                fields name, url, game_type, summary, first_release_date, cover.url, total_rating, total_rating_count, aggregated_rating, hypes, platforms.name, platforms.abbreviation, platforms.generation, platforms.category, platforms.platform_family, genres.name, involved_companies.company.name, involved_companies.developer, involved_companies.publisher;
                where genres = ($genreId) & game_type != ($excludedIds) & version_parent = null & cover != null & total_rating_count >= $RECOMMENDED_MIN_RATING_COUNT & first_release_date > $windowStart$platformFilter;
                sort total_rating desc;
                limit $RECOMMENDED_POOL_LIMIT;
            """.trimIndent()
            AppResult.success(apiService.searchGames(queryText).map { it.toGame() })
        } catch (e: Exception) {
            AppResult.failure(e.toRepositoryError())
        }
    }

    override suspend fun getPopularGamesByGenre(genreId: Int): AppResult<List<Game>> {
        return try {
            val excludedIds = GameType.noisyTypes.joinToString(",") { it.id.toString() }
            val nowSeconds = Clock.System.now().toEpochMilliseconds() / 1000
            val windowStart = nowSeconds - GENRE_BROWSE_RELEASE_WINDOW_YEARS * SECONDS_PER_YEAR
            // "Popular" is how many people rated a game: IGDB's Popularity API ranks game ids with no genre
            // field to filter on, so total_rating_count is the one measure the query can both filter and
            // sort by. Both date bounds are set so only released games qualify; a game with no
            // first_release_date fails both comparisons and drops out, which is right for a grid of games
            // the user can play now. No platform clause: a browse is a search, and the filter sheet's
            // platform facet is how the user narrows it.
            val queryText = """
                fields name, url, game_type, summary, first_release_date, cover.url, total_rating, total_rating_count, aggregated_rating, hypes, platforms.name, platforms.abbreviation, platforms.generation, platforms.category, platforms.platform_family, genres.name, involved_companies.company.name, involved_companies.developer, involved_companies.publisher;
                where genres = ($genreId) & game_type != ($excludedIds) & version_parent = null & cover != null & total_rating_count >= $GENRE_BROWSE_MIN_RATING_COUNT & first_release_date <= $nowSeconds & first_release_date > $windowStart;
                sort total_rating_count desc;
                limit $GENRE_BROWSE_LIMIT;
            """.trimIndent()
            AppResult.success(apiService.searchGames(queryText).map { it.toGame() })
        } catch (e: Exception) {
            AppResult.failure(e.toRepositoryError())
        }
    }

    override suspend fun getGamesByDeveloper(companyId: Int, platformIds: Set<Int>): AppResult<List<Game>> {
        return try {
            val excludedIds = GameType.noisyTypes.joinToString(",") { it.id.toString() }
            val platformFilter = platformIds.toPlatformFilter()
            // No rating floor here, unlike getGamesByGenre: an unreleased title from a followed studio
            // has no ratings at all yet, and that is exactly what this shelf exists to surface. Sorted
            // by release date so a truncated pool still keeps the recent-and-upcoming end of the
            // catalogue rather than the studio's oldest games.
            val queryText = """
                fields name, url, game_type, summary, first_release_date, cover.url, total_rating, total_rating_count, aggregated_rating, hypes, platforms.name, platforms.abbreviation, platforms.generation, platforms.category, platforms.platform_family, genres.name, involved_companies.company.name, involved_companies.developer, involved_companies.publisher;
                where involved_companies.company = ($companyId) & game_type != ($excludedIds) & version_parent = null & cover != null$platformFilter;
                sort first_release_date desc;
                limit $DEVELOPER_POOL_LIMIT;
            """.trimIndent()
            AppResult.success(apiService.searchGames(queryText).map { it.toGame() })
        } catch (e: Exception) {
            AppResult.failure(e.toRepositoryError())
        }
    }

    override suspend fun searchCharacters(query: String): AppResult<List<GameCharacter>> {
        return try {
            val queryText = """
                search "$query";
                fields name, mug_shot.url;
                limit 100;
            """.trimIndent()
            AppResult.success(apiService.getCharacters(queryText).map { it.toGameCharacter() })
        } catch (e: Exception) {
            AppResult.failure(e.toRepositoryError())
        }
    }

    override suspend fun searchDevelopers(query: String): AppResult<List<Developer>> {
        return try {
            // `/companies` ignores `search`, so the name is matched with a contains filter instead. Requiring
            // `developed` keeps out the publishers and the catalogue's empty entries.
            val queryText = """
                fields name, logo.url, developed;
                where name ~ *"$query"* & developed != null;
                limit 500;
            """.trimIndent()
            AppResult.success(apiService.getCompanies(queryText).map { it.toDeveloper() })
        } catch (e: Exception) {
            AppResult.failure(e.toRepositoryError())
        }
    }

    override suspend fun getCharacterProfile(characterId: Int): AppResult<CharacterProfile> {
        return try {
            val queryText = """
                fields name, description, mug_shot.url, games;
                where id = $characterId;
            """.trimIndent()
            val row = apiService.getCharacters(queryText).firstOrNull()
                ?: return AppResult.failure(RepositoryError.Unknown())
            AppResult.success(row.toCharacterProfile())
        } catch (e: Exception) {
            AppResult.failure(e.toRepositoryError())
        }
    }

    override suspend fun getDeveloperProfile(developerId: Int): AppResult<DeveloperProfile> {
        return try {
            val queryText = """
                fields name, description, logo.url, start_date;
                where id = $developerId;
            """.trimIndent()
            val row = apiService.getCompanies(queryText).firstOrNull()
                ?: return AppResult.failure(RepositoryError.Unknown())
            AppResult.success(row.toDeveloperProfile())
        } catch (e: Exception) {
            AppResult.failure(e.toRepositoryError())
        }
    }

    override suspend fun getGamesByIds(gameIds: List<Int>): AppResult<List<Game>> {
        return try {
            // A chunk of at most one page of ids can match at most one page of games, so each chunk is a single
            // request. The chunks run one after the other: a long list is rare, and the rate budget is shared.
            val games = gameIds.chunked(CREDITED_GAMES_PAGE_SIZE).flatMap { chunk ->
                fetchCreditedGames(where = "id = (${chunk.joinToString(",")})", maxPages = 1)
            }
            AppResult.success(games)
        } catch (e: Exception) {
            AppResult.failure(e.toRepositoryError())
        }
    }

    override suspend fun getDevelopedGames(developerId: Int): AppResult<List<Game>> {
        return try {
            // Both conditions sit in one where clause, and IGDB applies them to the same involved_companies
            // element, so a game the company only published is not matched.
            val games = fetchCreditedGames(
                where = "involved_companies.company = $developerId & involved_companies.developer = true",
                maxPages = CREDITED_GAMES_MAX_PAGES
            )
            AppResult.success(games)
        } catch (e: Exception) {
            AppResult.failure(e.toRepositoryError())
        }
    }

    /**
     * Pages through the games matching [where], filtered like Search (no noisy game type, no edition), and
     * concatenates the pages. Stops at the first page shorter than [CREDITED_GAMES_PAGE_SIZE] or after
     * [maxPages]. A failure on any page propagates and fails the whole call: a partial list would show a wrong
     * game count.
     */
    private suspend fun fetchCreditedGames(where: String, maxPages: Int): List<Game> {
        val excludedIds = GameType.noisyTypes.joinToString(",") { it.id.toString() }
        val games = mutableListOf<Game>()
        for (page in 0 until maxPages) {
            val queryText = """
                fields $GAME_FIELDS;
                where $where & game_type != ($excludedIds) & version_parent = null;
                sort id asc;
                limit $CREDITED_GAMES_PAGE_SIZE;
                offset ${page * CREDITED_GAMES_PAGE_SIZE};
            """.trimIndent()
            val rows = apiService.searchGames(queryText)
            games += rows.map { it.toGame() }
            if (rows.size < CREDITED_GAMES_PAGE_SIZE) break
        }
        return games
    }

    /**
     * An empty selection is not a filter of "no platforms" -- the clause is dropped entirely, so the
     * feed stays wide open until the user picks something in Settings. Apicalypse parentheses mean
     * "contains at least one of", which is the ownership question being asked.
     */
    private fun Set<Int>.toPlatformFilter(): String =
        if (isEmpty()) "" else " & platforms = (${joinToString(",")})"

    /**
     * Backs both generic Discover lanes. The Popularity API ranks ids only, so rank first, then
     * hydrate on /games. [upcomingOnly] is the split the design asks for: unreleased "Most anticipated" vs
     * already-released "Popular this month". The hydrate call loses the popularity order, so it is
     * restored locally. Nothing is persisted -- these are catalogue results, not the user's games.
     *
     * [platformIds] can only be applied here, on the hydrate call: `/popularity_primitives` returns
     * game ids and a score and knows nothing about platforms, so the pool is ranked before it can be
     * filtered. That is what [POPULARITY_POOL_LIMIT_FILTERED] pays for.
     */
    private suspend fun fetchPopularityRankedGames(
        popularityType: Int,
        upcomingOnly: Boolean,
        poolLimit: Int,
        platformIds: Set<Int>
    ): AppResult<List<Game>> {
        return try {
            val primitivesQuery = """
                fields game_id, value;
                where popularity_type = $popularityType;
                sort value desc;
                limit $poolLimit;
            """.trimIndent()
            val rankedIds = apiService.getPopularityPrimitives(primitivesQuery).map { it.gameId }
            if (rankedIds.isEmpty()) return AppResult.success(emptyList())

            val excludedIds = GameType.noisyTypes.joinToString(",") { it.id.toString() }
            val idList = rankedIds.joinToString(",")
            val nowSeconds = Clock.System.now().toEpochMilliseconds() / 1000
            val releaseFilter = if (upcomingOnly) {
                // A game with no first_release_date is admitted only alongside an explicit TBD
                // release_dates row -- gating on first_release_date = null is what keeps a stale TBD
                // marker on an already-released game (a pending port, say) from resurrecting it: a past
                // timestamp fails this branch's precondition and also fails the future-date branch, so
                // there is no path back into the shelf for it. Without the gate, catalogue debris with a
                // date that was simply never recorded -- indistinguishable from "unannounced" by absence
                // alone -- would be let back in too; see the anticipated-lane research doc for the live
                // IGDB counts behind this.
                "(first_release_date > $nowSeconds | " +
                    "(first_release_date = null & release_dates.date_format = $IGDB_DATE_FORMAT_TBD))"
            } else {
                "first_release_date != null & first_release_date <= $nowSeconds"
            }
            val platformFilter = platformIds.toPlatformFilter()
            // cover != null: the feed is a grid of covers, so a game that cannot render one is no
            // use here -- and it doubles as a cheap floor that keeps most shovelware out.
            val gamesQuery = """
                fields name, url, game_type, summary, first_release_date, cover.url, total_rating, total_rating_count, aggregated_rating, hypes, platforms.name, platforms.abbreviation, platforms.generation, platforms.category, platforms.platform_family, genres.name, involved_companies.company.name, involved_companies.developer, involved_companies.publisher;
                where id = ($idList) & game_type != ($excludedIds) & version_parent = null & cover != null & $releaseFilter$platformFilter;
                limit $poolLimit;
            """.trimIndent()
            val games = apiService.searchGames(gamesQuery).map { it.toGame() }

            // /games returns ids in its own order; restore the popularity ranking.
            val rankByGameId = rankedIds.withIndex().associate { (index, id) -> id to index }
            val ranked = games.sortedBy { rankByGameId[it.id] ?: Int.MAX_VALUE }
            AppResult.success(ranked)
        } catch (e: Exception) {
            AppResult.failure(e.toRepositoryError())
        }
    }

    override suspend fun addSearchToHistory(query: String) {
        searchHistoryDao.insert(
            SearchHistoryEntity(
                query = query,
                timestamp = Clock.System.now().toEpochMilliseconds()
            )
        )
    }

    override fun getRecentSearchHistory(): Flow<List<String>> {
        return searchHistoryDao.getRecentSearches().map { it.map { entity -> entity.query } }
    }

    override suspend fun getFilteredSearchHistory(query: String): List<String> {
        return searchHistoryDao.filterRecentSearches(query).map { entity -> entity.query }
    }

    override suspend fun deleteSearchHistoryItem(query: String) {
        searchHistoryDao.delete(query)
    }

    override suspend fun clearSearchHistory() {
        searchHistoryDao.deleteAll()
    }

    override fun observeGameDetail(id: Int): Flow<Game?> {
        return combine(
            gameDao.observeGameById(id),
            gameDao.getListIdsForGame(id),
            listDao.observeDefaultListId()
        ) { entity, listIds, defaultListId ->
            // Both flags come from the same membership list, so a wishlisted game is always in a list.
            entity?.toGame()?.copy(isWishlisted = defaultListId in listIds, isInAnyList = listIds.isNotEmpty())
        }
    }

    override suspend fun refreshGameDetail(id: Int): AppResult<Unit> {
        return try {
            val localGame = gameDao.getGameById(id)
            val isWishlisted = gameDao.isGameInList(id, listDao.getDefaultListId())

            // A row written by a catalogue save has no description, no per-platform dates and no related
            // games: it satisfies "cached" without being a detail. Only a row this method itself filled counts.
            val game = if (localGame != null && localGame.game.detailsFetchedAt != null) {
                localGame.toGame().copy(isWishlisted = isWishlisted)
            } else {
                val queryText = """
                    fields name, url, game_type, summary, first_release_date, cover.url, total_rating, aggregated_rating, hypes, total_rating_count, platforms.name, platforms.abbreviation, platforms.generation, platforms.category, platforms.platform_family, release_dates.date, release_dates.platform.name, release_dates.date_format, genres.name, involved_companies.company.name, involved_companies.developer, involved_companies.publisher, game_engines.name,
                    dlcs.name, dlcs.cover.url, expansions.name, expansions.cover.url, remakes.name, remakes.cover.url, remasters.name, remasters.cover.url, parent_game.name, parent_game.cover.url, artworks.url, screenshots.url;
                    where id = $id;
                """.trimIndent()
                val networkGame = apiService.getGameDetail(queryText).first()
                networkGame.toGame().copy(isWishlisted = isWishlisted, detailsFetchedAt = Clock.System.now().toEpochMilliseconds())
            }

            // Update last viewed timestamp and save local
            val updatedGame = game.copy(lastViewedAt = Clock.System.now().toEpochMilliseconds())
            saveGameLocal(updatedGame)
            AppResult.success(Unit)
        } catch (e: Exception) {
            AppResult.failure(e.toRepositoryError())
        }
    }

    override fun getRecentlyViewedGames(): Flow<List<Game>> {
        return combine(
            gameDao.getRecentlyViewedGames(),
            gameDao.observeGameIdsInDefaultList()
        ) { entities, wishlistIds ->
            entities.map { it.toGame().copy(isWishlisted = it.game.id in wishlistIds) }
        }
    }

    override suspend fun removeRecentGame(gameId: Int) {
        gameDao.clearLastViewedAt(gameId)
    }

    override suspend fun clearRecentGames() {
        gameDao.clearAllLastViewedAt()
    }

    override fun getWishlistedGames(): Flow<List<Game>> {
        return gameDao.getWishlistedGames().map { entities ->
            entities.map { it.toGame().copy(isWishlisted = true) }
        }
    }

    override fun getWishlistedGameIds(): Flow<Set<Int>> {
        return gameDao.observeGameIdsInDefaultList().map { it.toSet() }
    }

    override suspend fun toggleWishlist(game: Game): Boolean {
        val defaultListId = listDao.getDefaultListId()
        val isWishlisted = gameDao.isGameInList(game.id, defaultListId)
        if (isWishlisted) {
            gameDao.deleteGameListCrossRef(GameListCrossRef(game.id, defaultListId))
            return false
        } else {
            saveGameIfAbsent(game)
            gameDao.insertGameListCrossRef(GameListCrossRef(game.id, defaultListId))
            return true
        }
    }

    override suspend fun updateGameDetails(game: Game) {
        saveGameLocal(game)
    }

    override fun getSavedGames(): Flow<List<Game>> {
        return combine(
            gameDao.getSavedGames(),
            gameDao.observeGameIdsInDefaultList()
        ) { entities, wishlistIds ->
            entities.map { it.toGame().copy(isWishlisted = it.game.id in wishlistIds) }
        }
    }

    override fun getReleaseNotificationGameIds(): Flow<Set<Int>> {
        return releaseNotificationDao.observeGameIds().map { it.toSet() }
    }

    override suspend fun setReleaseNotificationEnabled(gameId: Int, enabled: Boolean) {
        if (enabled) {
            releaseNotificationDao.upsert(ReleaseNotificationEntity(gameId = gameId))
        } else {
            releaseNotificationDao.delete(gameId)
        }
    }

    override suspend fun markReleaseNotificationDelivered(gameId: Int, releaseDate: Long) {
        releaseNotificationDao.markNotified(gameId, releaseDate)
    }

    override suspend fun getReleaseNotificationDeliveredDate(gameId: Int): Long? {
        return releaseNotificationDao.get(gameId)?.notifiedForDate
    }

    override fun getKnownPlatforms(): Flow<List<Platform>> {
        return platformDao.getKnownPlatforms().map { entities ->
            entities.map { it.toPlatform() }
        }
    }

    override suspend fun refreshSavedGameReleaseDates(): AppResult<Unit> {
        return try {
            val gameIds = gameDao.getSavedGameIds()
            if (gameIds.isEmpty()) return AppResult.success(Unit)

            val semaphore = Semaphore(RADAR_REFRESH_CONCURRENCY)
            val entries = coroutineScope {
                gameIds.chunked(RADAR_GAME_ID_CHUNK_SIZE).map { chunk ->
                    async {
                        semaphore.withPermit {
                            val queryText = """
                                fields id, game, platform.id, platform.name, date, date_format;
                                where game = (${chunk.joinToString(",")});
                                sort date asc;
                                limit 500;
                            """.trimIndent()
                            apiService.getReleaseDates(queryText)
                        }
                    }
                }.awaitAll().flatten()
            }

            val crossRefsWithPlatforms = entries.toGamePlatformCrossRefs()
            crossRefsWithPlatforms.mapNotNull { it.second }.forEach { gameDao.insertPlatformIfAbsent(it) }
            gameDao.upsertGamePlatformCrossRefs(crossRefsWithPlatforms.map { it.first })

            AppResult.success(Unit)
        } catch (e: Exception) {
            AppResult.failure(e.toRepositoryError())
        }
    }

    override suspend fun syncPlatformCatalog(): AppResult<Unit> {
        return try {
            var offset = 0
            while (true) {
                val queryText = """
                    fields name, abbreviation, generation, category, platform_family;
                    sort id asc;
                    limit $PLATFORM_PAGE_LIMIT;
                    offset $offset;
                """.trimIndent()
                val page = apiService.getPlatforms(queryText)
                if (page.isEmpty()) break

                platformDao.insertPlatforms(page.map { it.toPlatform().toEntity() })
                if (page.size < PLATFORM_PAGE_LIMIT) break
                offset += PLATFORM_PAGE_LIMIT
            }
            AppResult.success(Unit)
        } catch (e: Exception) {
            AppResult.failure(e.toRepositoryError())
        }
    }

    override fun getOwnedPlatformIds(): Flow<Set<Int>> {
        return platformDao.observeOwnedPlatformIds().map { it.toSet() }
    }

    /**
     * Clears the whole Discover lane cache before applying the change, so a cached lane can never
     * be served for a platform selection it was not fetched under. Order matters: a crash between the two
     * calls costs at most one unnecessary refetch, and can never leave a cache built for the previous
     * selection reachable.
     */
    override suspend fun toggleOwnedPlatform(platformId: Int) {
        discoverCacheDao.clearAll()
        platformDao.toggleOwnedPlatform(platformId)
    }

    /**
     * The Game handed in by the search grid or the Discover feed is a catalogue result: no per-platform
     * dates, no engines, no artworks, and none of the user's own fields. Writing it over a row that a
     * detail fetch already filled would wipe all of that, so an existing row is left exactly as it is.
     * A list reads its games through an inner join on the games table, so a cross-ref needs the row.
     */
    private suspend fun saveGameIfAbsent(game: Game) {
        if (!gameDao.gameExists(game.id)) {
            saveGameLocal(game)
        }
    }

    private suspend fun saveGameLocal(game: Game) {
        gameDao.saveGame(
            game = game.toEntity(),
            platforms = game.toPlatformEntities(),
            platformCrossRefs = game.toGamePlatformCrossRefs(),
            genres = game.toGenreEntities(),
            genreCrossRefs = game.toGameGenreCrossRefs(),
            companies = game.toCompanyEntities(),
            companyCrossRefs = game.toGameCompanyCrossRefs(),
            engines = game.toEngineEntities(),
            engineCrossRefs = game.toGameEngineCrossRefs(),
            artworks = game.toArtworkEntities(),
            relatedGames = game.toRelatedGameEntities()
        )
    }

    override fun getAllLists(): Flow<List<WishlistList>> {
        return listDao.getAllLists().map { entities ->
            entities.map { it.toWishlistList() }
        }
    }

    override fun observeDefaultListId(): Flow<Long> {
        return listDao.observeDefaultListId()
    }

    override suspend fun getDefaultListId(): Long {
        return listDao.getDefaultListId()
    }

    override suspend fun setDefaultList(listId: Long) {
        listDao.setDefaultList(listId)
    }

    override fun observeListById(listId: Long): Flow<WishlistList?> {
        return listDao.observeListById(listId).map { it?.toWishlistList() }
    }

    override fun getListIdsForGame(gameId: Int): Flow<List<Long>> {
        return gameDao.getListIdsForGame(gameId)
    }

    override suspend fun createList(
        name: String,
        description: String,
        icon: WishlistIcon?,
        coverImageUri: String?
    ): AppResult<Unit> {
        val coverImagePath = coverImageUri?.let { coverImageStorage.persist(it) }
        listDao.insertList(
            ListEntity(
                name = name,
                description = description,
                icon = icon,
                coverImagePath = coverImagePath
            )
        )
        return if (coverImageUri != null && coverImagePath == null) {
            AppResult.failure(RepositoryError.FileStorage)
        } else {
            AppResult.success(Unit)
        }
    }

    override suspend fun updateList(
        listId: Long,
        name: String,
        description: String,
        icon: WishlistIcon?,
        coverImage: CoverImageUpdate
    ): AppResult<Unit> {
        val existing = listDao.getListById(listId) ?: return AppResult.success(Unit)
        val oldPath = existing.coverImagePath
        val persistedPath = (coverImage as? CoverImageUpdate.Replace)?.let {
            coverImageStorage.persist(it.sourceUri)
        }
        val coverCopyFailed = coverImage is CoverImageUpdate.Replace && persistedPath == null
        val newPath = when (coverImage) {
            CoverImageUpdate.Keep -> oldPath
            CoverImageUpdate.Remove -> null
            // A failed copy keeps the previous cover instead of silently stripping it.
            is CoverImageUpdate.Replace -> persistedPath ?: oldPath
        }
        // @Update, never insertList: REPLACE would delete and re-insert the row, which the RESTRICT
        // foreign key of default_wishlist refuses for the default list.
        listDao.updateList(
            existing.copy(
                name = name,
                description = description,
                icon = icon,
                coverImagePath = newPath
            )
        )
        // The row goes first, as in deleteList: an orphaned file is invisible, whereas a surviving row
        // whose cover file is already gone would render as a broken list.
        if (oldPath != null && oldPath != newPath) coverImageStorage.delete(oldPath)
        return if (coverCopyFailed) {
            AppResult.failure(RepositoryError.FileStorage)
        } else {
            AppResult.success(Unit)
        }
    }

    override suspend fun deleteList(listId: Long) {
        val list = listDao.getListById(listId) ?: return
        // The row goes first: an orphaned file is invisible, whereas a surviving row whose
        // cover file is already gone would render as a broken list.
        listDao.deleteListWithGameRefs(list)
        list.coverImagePath?.let { coverImageStorage.delete(it) }
    }

    override suspend fun addGameToList(game: Game, listId: Long) {
        saveGameIfAbsent(game)
        gameDao.insertGameListCrossRef(GameListCrossRef(game.id, listId))
    }

    override suspend fun removeGameFromList(gameId: Int, listId: Long) {
        gameDao.deleteGameListCrossRef(GameListCrossRef(gameId, listId))
    }

    override fun getGamesByList(listId: Long): Flow<List<Game>> {
        return combine(
            gameDao.getGamesByListId(listId),
            gameDao.observeGameIdsInDefaultList()
        ) { entities, wishlistIds ->
            entities.map { it.toGame().copy(isWishlisted = it.game.id in wishlistIds) }
        }
    }
}
