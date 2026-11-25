package com.nikolasguillen.questlog.core.model

/**
 * Core domain model representing a video game within the application.
 *
 * This model is used throughout the app as the single source of truth for game data,
 * transformed from network responses or database entities.
 *
 * @property id Unique identifier for the game.
 * @property name The display name of the title.
 * @property description A detailed overview or plot summary.
 * @property releaseDate Formatted release date (e.g., "YYYY-MM-DD").
 * @property backgroundImage URL for the game's primary artwork or screenshot.
 * @property rating The average rating or calculated relevance score (0.0 to 100.0).
 * @property ratingCount Total number of community ratings used for popularity calculations.
 * @property hypes Number of users anticipating or "hyping" this game (useful for new titles).
 * @property metaCritic The official Metacritic score, if available.
 * @property platforms List of platforms this game is released on.
 * @property releaseDates Detailed release dates for each platform.
 * @property genres Categories the game belongs to (e.g., RPG, Adventure).
 * @property publishers Companies responsible for publishing the title.
 * @property developers Studio(s) that developed the game.
 * @property engines Game engines used (e.g., Unreal Engine).
 * @property isInAnyList Whether the game belongs to at least one list, the default wishlist or any other.
 * Derived, like [isWishlisted], and only filled by the detail read; every other read leaves it `false`.
 * @property gameType The classification of the game (e.g., Main Game, DLC, Remake).
 * @property notes User-provided personal notes about the game.
 * @property priority User-defined priority for acquiring or playing the game.
 * @property status Current status of the game in the user's collection (e.g., Want to Buy).
 * @property url The official web URL for the game (e.g. from IGDB).
 * @property lastViewedAt Timestamp of the last time the game was viewed.
 * @property detailsFetchedAt Timestamp of the last time this game's full detail was fetched from the
 * network, or `null` if it was only ever saved as a catalogue result (search, Discover). Tells apart a
 * row that has a description, per-platform dates and related games from one that never fetched them.
 */
data class Game(
    val id: Int,
    val name: String,
    val description: String = "",
    val releaseDate: String? = null,
    val backgroundImage: String? = null,
    val rating: Double = 0.0,
    val ratingCount: Int = 0,
    val hypes: Int = 0,
    val metaCritic: Int? = null,
    val platforms: List<Platform> = emptyList(),
    val releaseDates: List<ReleaseDate> = emptyList(),
    val genres: List<Genre> = emptyList(),
    val publishers: List<Company> = emptyList(),
    val developers: List<Company> = emptyList(),
    val engines: List<Engine> = emptyList(),
    val isWishlisted: Boolean = false,
    val isInAnyList: Boolean = false,
    val gameType: GameType = GameType.MAIN_GAME,
    val notes: String = "",
    val priority: Priority? = null,
    val status: GameStatus? = null,
    val url: String? = null,
    val lastViewedAt: Long? = null,
    val detailsFetchedAt: Long? = null,
    val dlcs: List<Game> = emptyList(),
    val expansions: List<Game> = emptyList(),
    val remakes: List<Game> = emptyList(),
    val remasters: List<Game> = emptyList(),
    val parentGame: Game? = null,
    val artworks: List<String> = emptyList()
)
