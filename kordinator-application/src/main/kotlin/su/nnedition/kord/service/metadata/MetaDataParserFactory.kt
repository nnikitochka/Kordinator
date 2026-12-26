package su.nnedition.kord.service.metadata

import java.nio.file.Path

/**
 * Фабрика для создания парсеров метаданных.
 */
class MetaDataParserFactory(
    parsers: MutableList<MetaDataParser>
) {
    private val parsers: List<MetaDataParser> = parsers.stream()
        .sorted(Comparator.comparingInt { it.getOrder() })
        .toList()

    /**
     * Возвращает парсер метаданных для указанного файла.
     * 
     * @param path Указанный файл.
     * @return Подходящий парсер или `null`, если парсер не найден.
     */
    fun getParser(path: Path?): MetaDataParser? {
        return parsers.stream()
            .filter { parser -> parser.isApplicable(path!!) }
            .findFirst().orElse(null)
    }
}
