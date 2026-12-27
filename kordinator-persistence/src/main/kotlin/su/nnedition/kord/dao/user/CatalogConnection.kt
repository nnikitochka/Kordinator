package su.nnedition.kord.dao.user

import java.sql.Connection
import javax.sql.DataSource

/** При общем пуле читаем каталог в открытой транзакции, не занимая второе соединение. */
internal inline fun <T> DataSource.withCatalogConnection(
    accounts: DataSource,
    transaction: Connection,
    read: (Connection) -> T,
): T = if (this === accounts) read(transaction) else connection.use(read)
