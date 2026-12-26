package su.nnedition.kord.domain.user

class AccountConflictException(cause: Throwable) : IllegalStateException("Account details conflict", cause)
