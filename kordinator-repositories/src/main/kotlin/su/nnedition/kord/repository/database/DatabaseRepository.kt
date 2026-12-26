package su.nnedition.kord.repository.database

import java.nio.file.Path

/** Логический экспорт и восстановление данных каталога и учётных записей. */
interface DatabaseRepository {
    fun exportDB(folder: Path): Boolean
    fun importDB(folder: Path)
}
