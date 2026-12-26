package su.nnedition.kord.dao.catalog

import javax.sql.DataSource

class CatalogQueries(core: DataSource, ratings: DataSource) {
    internal val tracks = TrackQueries(core)
    internal val albums = AlbumQueries(core, ratings)
    internal val artists = ArtistQueries(core)
    internal val genres = GenreQueries(core)
}
