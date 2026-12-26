package su.nnedition.kord.api

import su.nnedition.kord.api.services.AccountServices
import su.nnedition.kord.api.services.AdminServices
import su.nnedition.kord.api.services.AuditServices
import su.nnedition.kord.api.services.CatalogServices
import su.nnedition.kord.api.services.LibraryServices
import su.nnedition.kord.api.services.MonitoringServices
import su.nnedition.kord.api.services.PlaybackServices
import su.nnedition.kord.api.services.UserMediaServices
import su.nnedition.kord.service.library.LibraryAdministrationService

/** Services available to HTTP routes. Request and application state live in Ktor. */
class ApiContext(
    val accounts: AccountServices = AccountServices(),
    val library: LibraryServices = LibraryServices(),
    val catalog: CatalogServices = CatalogServices(),
    val collection: UserMediaServices = UserMediaServices(),
    val playback: PlaybackServices = PlaybackServices(),
    val admin: AdminServices = AdminServices(),
    val monitoring: MonitoringServices = MonitoringServices(),
    val audit: AuditServices = AuditServices(),
) {
    internal val libraryAdministration = library.folders?.let {
        LibraryAdministrationService(it, accounts.auth, library.scans)
    }
}
