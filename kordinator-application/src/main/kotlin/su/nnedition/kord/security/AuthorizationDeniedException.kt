package su.nnedition.kord.security

/** Не зависящий от фреймворка сигнал о том, что текущему вызывающему коду запрещено выполнять операцию. */
class AuthorizationDeniedException(message: String) : RuntimeException(message)
