package su.nnedition.kord.runtime

import su.nnedition.kord.dao.UserDao
import su.nnedition.kord.security.CredentialEncoderRegistry
import su.nnedition.kord.service.media.MediaFolderService
import su.nnedition.kord.service.SecurityService
import su.nnedition.kord.service.SettingsService

/** Lazily assembles security components under the shared runtime lock. */
internal class RuntimeSecurityComposition(private val context: RuntimeCompositionContext) : RuntimeSecurityComponents {
    private var securityService: SecurityService? = null

    override fun createSecurityService(
        userDao: UserDao,
        settingsService: SettingsService,
        mediaFolderService: MediaFolderService,
        credentialEncoders: CredentialEncoderRegistry,
    ): SecurityService = synchronized(context.lock) {
        if (securityService == null) {
            securityService = RuntimeSecurityServiceFactory.createSecurityService(
                    userDao, settingsService, mediaFolderService, context.root.createCacheManager(), credentialEncoders)
        }
        return@synchronized securityService!!
    }
}
