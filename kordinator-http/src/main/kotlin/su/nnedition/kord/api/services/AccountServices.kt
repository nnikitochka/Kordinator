package su.nnedition.kord.api.services

import su.nnedition.kord.security.LocalAuthService
import su.nnedition.kord.security.PasswordRecoveryService
import su.nnedition.kord.service.UserAvatarService

class AccountServices(
    val auth: LocalAuthService? = null,
    val passwordRecovery: PasswordRecoveryService? = null,
    val avatars: UserAvatarService? = null,
)
