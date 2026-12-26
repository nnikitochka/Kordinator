package su.nnedition.kord.runtime.migrations

import liquibase.change.custom.CustomTaskChange
import liquibase.database.Database
import liquibase.database.jvm.JdbcConnection
import liquibase.exception.ValidationErrors
import liquibase.resource.ResourceAccessor
import su.nnedition.kord.dao.TrackArtistWriter

class LinkTrackArtists : CustomTaskChange {
    override fun getConfirmationMessage() = "Linked existing tracks to artists"
    override fun setUp() = Unit
    override fun setFileOpener(resourceAccessor: ResourceAccessor) = Unit
    override fun validate(database: Database) = ValidationErrors()

    override fun execute(database: Database) {
        val connection = (database.connection as JdbcConnection).underlyingConnection
        TrackArtistWriter(connection).use { it.backfill() }
    }
}
