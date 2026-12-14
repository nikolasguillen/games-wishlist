# CLAUDE.md — core:database

Room persistence layer. Room 2.8.5 (the latest release — there is no Room 3) with KSP, on the driver-based
API: `BundledSQLiteDriver` (`androidx.sqlite:sqlite-bundled`), set in `di/DatabaseKoin.kt`, with queries on
`Dispatchers.IO`. The SQLite version is the app's own, not the device's, and the same code runs on iOS.

**Do not use the `SupportSQLiteOpenHelper` types** — `SupportSQLiteDatabase`, `openHelper`,
`SupportSQLiteQuery`, `@RawQuery` over them. They have no iOS counterpart; raw SQL goes through
`SQLiteConnection` (`androidx.sqlite`).

## Schema changes — read this first

**The app is not published. Until the owner says it is, the database stays at `version = 1`, there are no
`Migration` objects, and `databaseModule` keeps `.fallbackToDestructiveMigration(true)`.** An entity change
just recreates the database on the next launch, and losing the local data is accepted.

So when you change an entity:

- **Do not bump `version`.** Bumping it is what makes a migration mandatory, and writing migrations
  against a schema that is still moving is wasted work. `docs/tech-debt.md` tracks this as the thing to
  settle before the first release.
- **Do regenerate the exported schema and commit it in the same commit.** It lands in
  `schemas/<database class FQN>/1.json` — `exportSchema = true` and `room.schemaLocation` in this module's
  build file keep it up to date; it is the diff a reviewer reads to see that a column moved. Until release
  it is a moving snapshot, not a frozen version. There must be exactly one directory in `schemas/`: renaming
  or moving the database class makes Room write a new one, and the old one has to be deleted by hand.

## Naming

- **A table's name is written once**, as `const val TABLE_NAME = "snake_case"` in its entity's `companion object`.
  `@Entity(tableName = <Name>.TABLE_NAME)` and every piece of SQL — `@Query`, `execSQL`, `invalidationTracker.createFlow`
  — refer to it through that constant (`"SELECT * FROM ${ListEntity.TABLE_NAME}"`), never through a literal. Room checks
  the names in a `@Query` at compile time, but not those in `createFlow` or `execSQL`, which fail only at runtime.
  Column names stay literal.
- Entities: `<Name>Entity` with an explicit snake_case table name —
  `GameEntity`("games"), `ListEntity`("wishlists"), `SearchHistoryEntity`("search_history"),
  `PlatformEntity`, `GenreEntity`, `CompanyEntity`, `EngineEntity`, `GameArtworkEntity`("game_artworks"),
  `TranslatedDescriptionEntity`("translated_descriptions") — keyed by subject type (`"game"`, `"character"`
  or `"developer"`, as text) + subject id + language tag, plus a hash
  of the source text so an IGDB summary that gets edited in place is re-translated instead of served stale,
  `RelatedGameEntity`("related_games") — a child table, not a cross-ref, because it carries the related
  game's own name and cover, `OwnedPlatformEntity`("owned_platforms") — one row per platform the user
  picked in Settings, where an empty table means "no filter", `DefaultWishlistEntity`("default_wishlist") —
  a single row, fixed primary key `0`, pointing at the user's default wishlist; its `RESTRICT` foreign key
  is what stops that list being deleted, `BackupSyncRecordEntity`("backup_sync_record") — a single row, fixed primary
  key `0`, describing the last backup this device made or restored, and `PairedAccountEntity`
  ("backup_paired_accounts") — one row per account the device has been paired with. Those two are the backup's own
  bookkeeping, not user data: never in `UserDataRows`, never cleared by a restore, never watched by the invalidation
  flow.
- Junction tables: `<A><B>CrossRef` — **no `Entity` suffix** — with `primaryKeys = [...]`.
  `GameListCrossRef`, `GamePlatformCrossRef`, `GameGenreCrossRef`, `GameCompanyCrossRef`,
  `GameEngineCrossRef`.
- Relation POJOs live in **`relation/`, not `entity/`** — `GameWithAllDetails`,
  `GamePlatformWithDetails`, `GameCompanyWithDetails`, `ListWithGameCount`. They are query results, not
  tables: what `entity/` contains is exactly what the exported schema lists.

Platforms, Genres, Companies and Engines are modelled as **many-to-many via CrossRef**. Artworks belong to
one game and are never shared, so they are a child table instead — with a `position` column, because
`@Relation` cannot sort and the gallery order is user-visible; it is restored in `GameMapper`.

**Do not add list-shaped columns.** There is no `List<String>` converter any more, and reintroducing one
is how the comma-joined `artworks`/`engines` columns happened in the first place.

## DAO conventions

- `@Dao interface`; `Flow<T>` for observation, `suspend` for one-shot reads and writes.
- `@Insert(onConflict = OnConflictStrategy.REPLACE)`.
- `@Transaction` is mandatory on any `@Query` returning a relation POJO.
- Multi-table writes are **default `@Transaction suspend fun` bodies declared in the interface itself** —
  see `GameDao.saveGame(...)` and `ListDao.deleteListWithGameRefs(...)`. Follow that pattern instead of
  orchestrating multiple DAO calls from the repository.
- Rows that mirror what the API returned for one game — the platform, genre, company and engine
  cross-refs, the artworks, the related games — are **deleted before being re-inserted** inside
  `saveGame`. A `REPLACE` insert alone would leave the leftovers of a shorter list behind. The lookup
  tables they point at (`platforms`, `genres`, `companies`, `engines`) are shared between games and are
  never cleared, and `GameListCrossRef` is the user's own data, so `saveGame` does not touch it either.
- **When persisting a game, always go through `GameDao.saveGame`** so platforms, genres, companies and
  cross-refs are written in one transaction.
- Naming: `getX()` for one-shot, `observeX()` for the Flow variant when a suspend twin exists.
- **`UserDataDao` is an `abstract class` on purpose, the one DAO that is.** A restore has to write every game through
  `GameDao.saveGame` inside the same transaction as clearing the user's data, and an interface cannot call another
  DAO. It takes the database as its only constructor parameter, and a nested `@Transaction` joins the outer one (a
  failure part-way rolls the clears back). Do not copy the pattern for a DAO that does not need it.
  `replaceUserData` clears and rewrites the lists, memberships, default pointer, owned platforms and the
  status/priority/notes on games; it does **not** touch search history, `lastViewedAt`, translations, the Discover
  caches or release reminders, which are not the user's data. It also writes the restore's `BackupSyncRecordEntity`
  through `BackupSyncDao.recordRestore`, inside the same transaction, so the restored data never looks like a change
  to back up.

## Other module facts

- Type converters live in a single `util/Converters.kt` (`class Converters`, `@TypeConverter` pairs named
  `fromX`/`toX`), registered via `@TypeConverters(Converters::class)` on the database class.
- The default wishlist's name and description are **not** this module's: the app supplies them as a
  `DefaultWishlistSeed`, and `databaseModule` inserts them with `connection.execSQL("INSERT INTO wishlists
  ...")` from `RoomDatabase.Callback.onCreate(SQLiteConnection)`, followed by the `default_wishlist` pointer
  row. That seed is the only writer of the row. The module has no resources of its own.
- Which database file to open is per platform: `databasePlatformModule` (`expect`) binds the
  `RoomDatabase.Builder<QuestLogDatabase>` and its I/O dispatcher, and the common `databaseModule` adds the
  driver, the seed and the DAOs. `QuestLogDatabaseConstructor` is `expect`: Room generates its `actual` for
  every target, so the database class carries `@ConstructedBy`. KSP runs once per target (`kspAndroid`,
  `kspIosArm64`, `kspIosSimulatorArm64`) in this module's `build.gradle.kts`; a new target needs its line there.
- `DATABASE_NAME` is a `const val` in the database class's companion object.

See `docs/tech-debt.md` for the known deviations in this module (missing DAO tests).
