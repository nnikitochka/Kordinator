
package su.nnedition.kord.service.search;

import org.apache.lucene.analysis.TokenStream;
import org.apache.lucene.analysis.tokenattributes.CharTermAttribute;
import org.junit.Test;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.io.StringReader;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import static java.util.Arrays.asList;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.fail;

/**
 * Тестовый класс для Analyzer.
 * Эти тесты предназначены для наблюдения за текущим поведением
 * и влиянием обновления Lucene.
 */
public class AnalyzerFactoryTestCase {

    private AnalyzerFactory analyzerFactory = new AnalyzerFactory();

    /**
     * Проверка количества разделителей символов для каждого поля.
     */
    @Test
    public void testTokenCounts() {

        /*
         * Прежний Analyzer использует один и тот же Tokenizer для всех полей.
         * (Для сохранения целостности некоторые поля преобразуются в собственные входные строки.)
         * В результате правила обработки строк разбросаны и трудны для понимания.
         * PerFieldAnalyzerWrapper позволяет
         * использовать разные Analyzer (Tokenizer/Filter) для каждого поля.
         * Это позволяет согласованно управлять правилами разбора.
         * Также можно применять правила вроде "id3 delimiters Tokenizer" к отдельным полям.
         */

        // Количество слов без артиклей равно 7.
        String query = "The quick brown fox jumps over the lazy dog.";

        Arrays.stream(IndexType.values()).flatMap(i -> Arrays.stream(i.getFields())).forEach(n -> {
            List<String> terms = toTermString(n, query);
            switch (n) {

                /*
                 * В прежней реализации эти поля разбивают входную строку на 7 частей.
                 * Изначально разделять это поле не требуется.
                 */
                case FieldNames.FOLDER:
                case FieldNames.MEDIA_TYPE:
                case FieldNames.GENRE:
                    assertEquals("oneTokenFields : " + n, 7, terms.size());
                    break;

                /*
                 * Здесь должно получиться 7 частей.
                 */
                case FieldNames.ARTIST:
                case FieldNames.ALBUM:
                case FieldNames.TITLE:
                    assertEquals("multiTokenFields : " + n, 7, terms.size());
                    break;
                /*
                 * ID, FOLDER_ID, YEAR
                 * Это не проблема, так как входное значение не содержит разделителя.
                 */
                default:
                    assertEquals("oneTokenFields : " + n, 7, terms.size());
                    break;
            }
        });

    }

    /**
     * Подробные тесты обработки пунктуации.
     * Помимо обычных разделителей существует множество других.
     */
    @Test
    public void testPunctuation1() {

        String query = "B︴C";
        String expected = "b︴c";

        /*
         * XXX 3.x -> 8.x :
         * Определение пунктуации изменилось.
         */
        Arrays.stream(IndexType.values()).flatMap(i -> Arrays.stream(i.getFields())).forEach(n -> {
            List<String> terms = toTermString(n, query);
            switch (n) {

                /*
                 * В прежней реализации эти поля разбивают входную строку на 2 части.
                 * Изначально разделять это поле не требуется.
                 */
                case FieldNames.FOLDER:
                case FieldNames.GENRE:
                case FieldNames.MEDIA_TYPE:
                    assertEquals("tokenized : " + n, 1, terms.size());
                    assertEquals("tokenized : " + n, expected, terms.get(0));
                    break;

                /*
                 * Как следует обрабатывать эти поля?
                 * Обычно они отбрасываются.
                 */
                case FieldNames.ARTIST:
                case FieldNames.ALBUM:
                case FieldNames.TITLE:
                    assertEquals("tokenized : " + n, 1, terms.size());
                    assertEquals("tokenized : " + n, expected, terms.get(0));
                    break;
                /*
                 * ID, FOLDER_ID, YEAR
                 * Это не проблема, так как входное значение не содержит разделителя.
                 */
                default:
                    assertEquals("tokenized : " + n, 2, terms.size());
                    break;
            }
        });
    }

    /*
     * Подробные тесты обработки пунктуации.
     * Многие символы служат разделителями либо удаляются.
     */
    @Test
    public void testPunctuation2() {

        String query = "{'“『【【】】[︴○◎@ $〒→+]";
        Arrays.stream(IndexType.values()).flatMap(i -> Arrays.stream(i.getFields())).forEach(n -> {
            List<String> terms = toTermString(n, query);
            switch (n) {
                case FieldNames.FOLDER:
                case FieldNames.MEDIA_TYPE:
                case FieldNames.GENRE:
                case FieldNames.ARTIST:
                case FieldNames.ALBUM:
                case FieldNames.TITLE:
                    assertEquals("removed : " + n, 0, terms.size());
                    break;
                default:
                    assertEquals("removed : " + n, 0, terms.size());
            }
        });
    }

    /**
     * Подробные тесты обработки стоп-слов.
     *
     * @see org.apache.lucene.analysis.core.StopAnalyzer#ENGLISH_STOP_WORDS_SET
     */
    @Test
    public void testStopward() {

        /*
         * Прежнее поведение — удаление ENGLISH_STOP_WORDS_SET из потока токенов.
         * (Оставим открытым вопрос, соответствует ли это требованиям музыкального поиска.)
         */

        /*
         * Артикль.
         * Входит в ENGLISH_STOP_WORDS_SET.
         */
        String queryArticle = "a an the";

        /*
         * Набор, используемый по умолчанию как стоп-слова индекса.
         * Но эти слова не входят в ENGLISH_STOP_WORDS_SET.
         */
        String queryArticle4Index = "el la los las le les";

        /*
         * Слова, не являющиеся артиклями, в ENGLISH_STOP_WORDS_SET.
         * Стоп-слова необходимы для газет и документов,
         * но для названий песен их часто фильтруют слишком агрессивно.
         * Например, "we will rock you" нельзя найти по "will".
         */
        String queryStop = "and are as at be but by for if in into is it no not of on " //
                + "or such that their then there these they this to was will with";

        /*
         * Особые союзы, часто используемые в полях исполнителей.
         */
        String stopwordsForArtist = "by cv feat vs with";

        Arrays.stream(IndexType.values()).flatMap(i -> Arrays.stream(i.getFields())).forEach(n -> {
            List<String> articleTerms = toTermString(n, queryArticle);
            List<String> indexArticleTerms = toTermString(n, queryArticle4Index);
            List<String> stopedTerms = toTermString(n, queryStop);
            List<String> artistTerms = toTermString(n, stopwordsForArtist);

            switch (n) {

                case FieldNames.ALBUM:
                case FieldNames.TITLE:

                    // Удаляется, поскольку это стоп-слово.
                    assertEquals("article : " + n, 0, articleTerms.size());
                    // "la los" не удаляется (#1235).
                    assertEquals("sonic server index article: " + n, 2, indexArticleTerms.size());
                    // Не удаляется, поскольку это не стоп-слово.
                    assertEquals("non-article stop words : " + n, 30, stopedTerms.size());
                    // Не удаляется, поскольку это не стоп-слово.
                    assertEquals("stop words for artsist : " + n, 5, artistTerms.size());
                    break;

                case FieldNames.ARTIST:

                    // Удаляется, поскольку это стоп-слово.
                    assertEquals("article : " + n, 0, articleTerms.size());
                    // "la los" не удаляется (#1235).
                    assertEquals("sonic server index article: " + n, 2, indexArticleTerms.size());
                    // Не удаляется, поскольку это не стоп-слово (кроме by и with).
                    assertEquals("non-article stop words : " + n, 28, stopedTerms.size());
                    // Удаляется, поскольку это стоп-слово.
                    assertEquals("stop words for artsist : " + n, 0, artistTerms.size());
                    break;

                default:
                    fail(); // К полю без анализа это неприменимо
                    break;
            }
        });

    }

    /**
     * Простая проверка полноширинных символов.
     */
    @Test
    public void testFullWidth() {
        String query = "ＦＵＬＬ－ＷＩＤＴＨ";
        List<String> terms = toTermString(query);
        assertEquals(2, terms.size());
        assertEquals("full", terms.get(0));
        assertEquals("width", terms.get(1));
    }

    /**
     * Совместная проверка стоп-слов и полноширинных символов.
     */
    @Test
    public void testStopwardAndFullWidth() {

        /*
         * Слова this и is не удаляются, поскольку отличаются от стоп-слов по умолчанию.
         */
        String queryHalfWidth = "THIS IS FULL-WIDTH SENTENCES.";
        List<String> terms = toTermString(queryHalfWidth);
        assertEquals(5, terms.size());
        assertEquals("this", terms.get(0));
        assertEquals("is", terms.get(1));
        assertEquals("full", terms.get(2));
        assertEquals("width", terms.get(3));
        assertEquals("sentences", terms.get(4));

        /*
         * В прежней реализации полноширинная запись позволяет обойти фильтрацию стоп-слов.
         * Неясно, предусмотрено ли это требованиями.
         * (Проблема из-за неправильного порядка применения фильтров?
         * Или
         * это распространённая практика в англоязычных странах?)
         */
        String queryFullWidth = "ＴＨＩＳ　ＩＳ　ＦＵＬＬ－ＷＩＤＴＨ　ＳＥＮＴＥＮＣＥＳ.";
        terms = toTermString(queryFullWidth);
        /*
         * XXX 3.x -> 8.x :
         *
         * Это намеренное изменение, а не следствие обновления библиотеки.
         * Порядок фильтров исправлен,
         * поскольку прежнее поведение, вероятно, не было предусмотрено специально.
         */
        assertEquals(5, terms.size());
        assertEquals("this", terms.get(0));
        assertEquals("is", terms.get(1));
        assertEquals("full", terms.get(2));
        assertEquals("width", terms.get(3));
        assertEquals("sentences", terms.get(4));

    }

    /**
     * Тесты лигатур и диакритических знаков.
     * UAX#29 не учитывает определение непрактичных границ слов.
     * Для языков с особыми строками нужны примеры «реальных слов».
     * Модульное тестирование только лигатур и диакритических знаков невозможно.
     */
    @Test
    public void testAsciiFoldingStop() {

        String queryLigature = "Cæsar";
        String expectedLigature = "caesar";

        String queryDiacritical = "Café";
        String expectedDiacritical = "cafe";

        Arrays.stream(IndexType.values()).flatMap(i -> Arrays.stream(i.getFields())).forEach(n -> {
            List<String> termsLigature = toTermString(n, queryLigature);
            List<String> termsDiacritical = toTermString(n, queryDiacritical);
            switch (n) {

                /*
                 * Раскладывается в ожидаемую строку.
                 */
                case FieldNames.FOLDER:
                case FieldNames.MEDIA_TYPE:
                case FieldNames.GENRE:
                case FieldNames.ARTIST:
                case FieldNames.ALBUM:
                case FieldNames.TITLE:
                    assertEquals("Cæsar : " + n, 1, termsLigature.size());
                    assertEquals("Cæsar : " + n, expectedLigature, termsLigature.get(0));
                    assertEquals("Café : " + n, 1, termsDiacritical.size());
                    assertEquals("Café : " + n, expectedDiacritical, termsDiacritical.get(0));
                    break;

                // В прежней реализации поведение одинаково для всех полей.
                default:
                    assertEquals("Cæsar : " + n, 1, termsLigature.size());
                    assertEquals("Cæsar : " + n, expectedLigature, termsLigature.get(0));
                    assertEquals("Café : " + n, 1, termsDiacritical.size());
                    assertEquals("Café : " + n, expectedDiacritical, termsDiacritical.get(0));
                    break;

            }
        });

    }

    /**
     * Подробные тесты преобразования в нижний регистр.
     */
    @Test
    public void testLowerCase() {

        // Проверяем только работу фильтра и отдельные настройки.
        String query = "ABCDEFG";
        String expected = "abcdefg";

        Arrays.stream(IndexType.values()).flatMap(i -> Arrays.stream(i.getFields())).forEach(n -> {
            List<String> terms = toTermString(n, query);
            switch (n) {

                /*
                 * В прежней реализации преобразуется в нижний регистр. (Избыточная обработка?)
                 */
                case FieldNames.FOLDER:
                case FieldNames.MEDIA_TYPE:
                    assertEquals("lower : " + n, 1, terms.size());
                    assertEquals("lower : " + n, expected, terms.get(0));
                    break;

                /*
                 * В этих полях поиск выполняется по нижнему регистру.
                 */
                case FieldNames.GENRE:
                case FieldNames.ARTIST:
                case FieldNames.ALBUM:
                case FieldNames.TITLE:
                    assertEquals("lower : " + n, 1, terms.size());
                    assertEquals("lower : " + n, expected, terms.get(0));
                    break;

                // В прежней реализации поведение одинаково для всех полей.
                default:
                    assertEquals("lower : " + n, 1, terms.size());
                    assertEquals("lower : " + n, expected, terms.get(0));
                    break;

            }
        });
    }

    /**
     * Подробные тесты EscapeRequires.
     * Зарезервированная строка отбрасывается, если её специально не экранировать.
     * Для поиска это допустимо, если считать её зарезервированным стоп-словом.
     * Однако для пути к файлу это может стать проблемой.
     */
    @Test
    public void testLuceneEscapeRequires() {

        String queryEscapeRequires = "+-&&||!(){}[]^\"~*?:\\/";
        String queryFileUsable = "+-&&!(){}[]^~";

        Arrays.stream(IndexType.values()).flatMap(i -> Arrays.stream(i.getFields())).forEach(n -> {
            List<String> terms = toTermString(n, queryEscapeRequires);
            switch (n) {

                /*
                 * Будет удалено. (Нельзя различить каталог определённого шаблона?)
                 */
                case FieldNames.FOLDER:
                    assertEquals("escape : " + n, 0, terms.size());
                    terms = toTermString(n, queryFileUsable);
                    assertEquals("escape : " + n, 0, terms.size());
                    break;

                /*
                 * Будет удалено.
                 */
                case FieldNames.MEDIA_TYPE:
                case FieldNames.GENRE:
                case FieldNames.ARTIST:
                case FieldNames.ALBUM:
                case FieldNames.TITLE:
                    assertEquals("escape : " + n, 0, terms.size());
                    break;

                // Будет удалено.
                default:
                    assertEquals("escape : " + n, 0, terms.size());
                    break;

            }
        });

    }

    /**
     * Создаём пример, который наглядно показывает различия UAX 29.
     */
    @Test
    public void testUax29() {

        /*
         * Случай с использованием имени тестового ресурса
         */

        // Точка с запятой, запятая и дефис.
        String query = "Bach: Goldberg Variations, BWV 988 - Aria";
        List<String> terms = toTermString(query);
        assertEquals(6, terms.size());
        assertEquals("bach", terms.get(0));
        assertEquals("goldberg", terms.get(1));
        assertEquals("variations", terms.get(2));
        assertEquals("bwv", terms.get(3));
        assertEquals("988", terms.get(4));
        assertEquals("aria", terms.get(5));

        // Подчёркивания вокруг слов, ascii и точка с запятой.
        query = "_ID3_ARTIST_ Céline Frisch: Café Zimmermann";
        terms = toTermString(query);
        assertEquals(5, terms.size());

        /*
         * XXX 3.x -> 8.x : _id3_artist_　в UAX#29.
         * Из-за существенного влияния убираем лишние символы с помощью Filter.
         */
        assertEquals("id3_artist", terms.get(0));
        assertEquals("celine", terms.get(1));
        assertEquals("frisch", terms.get(2));
        assertEquals("cafe", terms.get(3));
        assertEquals("zimmermann", terms.get(4));

        // Подчёркивания вокруг слов и косые черты.
        query = "_ID3_ARTIST_ Sarah Walker/Nash Ensemble";
        terms = toTermString(query);
        assertEquals(5, terms.size());

        /*
         * XXX 3.x -> 8.x : _id3_artist_　в UAX#29.
         * Из-за существенного влияния убираем лишние символы с помощью Filter.
         */
        assertEquals("id3_artist", terms.get(0));
        assertEquals("sarah", terms.get(1));
        assertEquals("walker", terms.get(2));
        assertEquals("nash", terms.get(3));
        assertEquals("ensemble", terms.get(4));

        // Пробел
        assertEquals(asList("abc", "def"), toTermString(" ABC DEF "));
        assertEquals(asList("abc1", "def"), toTermString(" ABC1 DEF "));

        // Обрезка краёв и разделитель
        assertEquals(asList("abc", "def"), toTermString("+ABC+DEF+"));
        assertEquals(asList("abc", "def"), toTermString("|ABC|DEF|"));
        assertEquals(asList("abc", "def"), toTermString("!ABC!DEF!"));
        assertEquals(asList("abc", "def"), toTermString("(ABC(DEF("));
        assertEquals(asList("abc", "def"), toTermString(")ABC)DEF)"));
        assertEquals(asList("abc", "def"), toTermString("{ABC{DEF{"));
        assertEquals(asList("abc", "def"), toTermString("}ABC}DEF}"));
        assertEquals(asList("abc", "def"), toTermString("[ABC[DEF["));
        assertEquals(asList("abc", "def"), toTermString("]ABC]DEF]"));
        assertEquals(asList("abc", "def"), toTermString("^ABC^DEF^"));
        assertEquals(asList("abc", "def"), toTermString("\\ABC\\DEF\\"));
        assertEquals(asList("abc", "def"), toTermString("\"ABC\"DEF\""));
        assertEquals(asList("abc", "def"), toTermString("~ABC~DEF~"));
        assertEquals(asList("abc", "def"), toTermString("*ABC*DEF*"));
        assertEquals(asList("abc", "def"), toTermString("?ABC?DEF?"));
        assertEquals(asList("abc:def"), toTermString(":ABC:DEF:"));             // XXX 3.x -> 8.x : abc def -> abc:def
        assertEquals(asList("abc", "def"), toTermString("-ABC-DEF-"));
        assertEquals(asList("abc", "def"), toTermString("/ABC/DEF/"));
        /*
         * XXX 3.x -> 8.x : _abc_def_　в UAX#29.
         * Из-за существенного влияния убираем лишние символы с помощью Filter.
         */
        assertEquals(asList("abc_def"), toTermString("_ABC_DEF_"));             // XXX 3.x -> 8.x : abc def -> abc_def
        assertEquals(asList("abc", "def"), toTermString(",ABC,DEF,"));
        assertEquals(asList("abc.def"), toTermString(".ABC.DEF."));
        assertEquals(asList("abc", "def"), toTermString("&ABC&DEF&"));          // XXX 3.x -> 8.x : abc&def -> abc def
        assertEquals(asList("abc", "def"), toTermString("@ABC@DEF@"));          // XXX 3.x -> 8.x : abc@def -> abc def
        assertEquals(asList("abc'def"), toTermString("'ABC'DEF'"));

        // Обрезка краёв, разделитель и число
        assertEquals(asList("abc1", "def"), toTermString("+ABC1+DEF+"));
        assertEquals(asList("abc1", "def"), toTermString("|ABC1|DEF|"));
        assertEquals(asList("abc1", "def"), toTermString("!ABC1!DEF!"));
        assertEquals(asList("abc1", "def"), toTermString("(ABC1(DEF("));
        assertEquals(asList("abc1", "def"), toTermString(")ABC1)DEF)"));
        assertEquals(asList("abc1", "def"), toTermString("{ABC1{DEF{"));
        assertEquals(asList("abc1", "def"), toTermString("}ABC1}DEF}"));
        assertEquals(asList("abc1", "def"), toTermString("[ABC1[DEF["));
        assertEquals(asList("abc1", "def"), toTermString("]ABC1]DEF]"));
        assertEquals(asList("abc1", "def"), toTermString("^ABC1^DEF^"));
        assertEquals(asList("abc1", "def"), toTermString("\\ABC1\\DEF\\"));
        assertEquals(asList("abc1", "def"), toTermString("\"ABC1\"DEF\""));
        assertEquals(asList("abc1", "def"), toTermString("~ABC1~DEF~"));
        assertEquals(asList("abc1", "def"), toTermString("*ABC1*DEF*"));
        assertEquals(asList("abc1", "def"), toTermString("?ABC1?DEF?"));
        assertEquals(asList("abc1", "def"), toTermString(":ABC1:DEF:"));
        assertEquals(asList("abc1", "def"), toTermString(",ABC1,DEF,"));        // XXX 3.x -> 8.x : abc1,def -> abc1 def
        assertEquals(asList("abc1", "def"), toTermString("-ABC1-DEF-"));        // XXX 3.x -> 8.x : abc1-def -> abc1 def
        assertEquals(asList("abc1", "def"), toTermString("/ABC1/DEF/"));        // XXX 3.x -> 8.x : abc1/def -> abc1 def
        /*
         * XXX 3.x -> 8.x : _abc1_def_　в UAX#29.
         * Из-за существенного влияния убираем лишние символы с помощью Filter.
         */
        assertEquals(asList("abc1_def"), toTermString("_ABC1_DEF_"));
        assertEquals(asList("abc1", "def"), toTermString(".ABC1.DEF."));        // XXX 3.x -> 8.x : abc1.def -> abc1 def
        assertEquals(asList("abc1", "def"), toTermString("&ABC1&DEF&"));
        assertEquals(asList("abc1", "def"), toTermString("@ABC1@DEF@"));
        assertEquals(asList("abc1", "def"), toTermString("'ABC1'DEF'"));

    }

    /**
     * Особая обработка одинарных кавычек.
     */
    @Test
    public void testSingleQuotes() {

        /*
         * Культурная особенность, по-видимому связанная с конкретным языком.
         */
        String query = "This is Kordinator's analysis.";
        List<String> terms = toTermString(query);
        assertEquals(4, terms.size());
        assertEquals("this", terms.get(0));// Не удаляется, поскольку это не стоп-слово
        assertEquals("is", terms.get(1));// Не удаляется, поскольку это не стоп-слово
        assertEquals("kordinator", terms.get(2));
        assertEquals("analysis", terms.get(3));

        /*
         * XXX 3.x -> 8.x :
         * we ve -> we've
         */
        query = "We’ve been here before.";
        terms = toTermString(query);
        assertEquals(4, terms.size());
        assertEquals("we've", terms.get(0));
        assertEquals("been", terms.get(1));
        assertEquals("here", terms.get(2));
        assertEquals("before", terms.get(3));

        query = "LʼHomme";
        terms = toTermString(query);
        assertEquals(1, terms.size());
        assertEquals("lʼhomme", terms.get(0));

        query = "L'Homme";
        terms = toTermString(query);
        assertEquals(1, terms.size());
        assertEquals("l'homme", terms.get(0));

        query = "aujourd'hui";
        terms = toTermString(query);
        assertEquals(1, terms.size());
        assertEquals("aujourd'hui", terms.get(0));

        query = "fo'c'sle";
        terms = toTermString(query);
        assertEquals(1, terms.size());
        assertEquals("fo'c'sle", terms.get(0));

    }

    /*
     * Также существует фильтр, преобразующий грамматическое время так,
     * чтобы поиск соответствовал настоящему времени.
     */
    @Test
    public void testPastParticiple() {

        /*
         * Убеждаемся, что преобразования в настоящее время нет.
         */
        String query = "This is formed with a form of the verb \"have\" and a past participl.";
        List<String> terms = toTermString(query);
        assertEquals(11, terms.size());
        assertEquals("this", terms.get(0));// Не удаляется, поскольку это не стоп-слово
        assertEquals("is", terms.get(1));// Не удаляется, поскольку это не стоп-слово
        assertEquals("formed", terms.get(2));// Оставляем пассивную форму, а не "form"
        assertEquals("with", terms.get(3));// Не удаляется, поскольку это не стоп-слово
        assertEquals("form", terms.get(4));
        assertEquals("of", terms.get(5));
        assertEquals("verb", terms.get(6));
        assertEquals("have", terms.get(7));
        assertEquals("and", terms.get(8));// Не удаляется, поскольку это не стоп-слово
        assertEquals("past", terms.get(9));
        assertEquals("participl", terms.get(10));

    }

    /*
     * Также есть фильтры, преобразующие множественное число в единственное.
     */
    @Test
    public void testNumeral() {

        /*
         * Убеждаемся, что преобразования в единственное число нет.
         */

        String query = "books boxes cities leaves men glasses";
        List<String> terms = toTermString(query);
        assertEquals(6, terms.size());
        assertEquals("books", terms.get(0));// Оставляем числительное, не преобразуем в единственное число
        assertEquals("boxes", terms.get(1));
        assertEquals("cities", terms.get(2));
        assertEquals("leaves", terms.get(3));
        assertEquals("men", terms.get(4));
        assertEquals("glasses", terms.get(5));
    }

    @Test
    public void testGenre() {

        /*
         * Убеждаемся, что преобразования в единственное число нет.
         */

        String query = "{}";
        List<String> terms = toQueryTermString(FieldNames.GENRE, query);
        assertEquals(1, terms.size());
        assertEquals("{ }", terms.get(0));
    }

    private List<String> toTermString(String str) {
        return toTermString(null, str);
    }

    private List<String> toTermString(String field, String str) {
        List<String> result = new ArrayList<>();
        try {
            TokenStream stream = analyzerFactory.getAnalyzer().tokenStream(field,
                    new StringReader(str));
            stream.reset();
            while (stream.incrementToken()) {
                result.add(stream.getAttribute(CharTermAttribute.class).toString()
                        .replaceAll("^term\\=", ""));
            }
            stream.close();
        } catch (IOException e) {
            LoggerFactory.getLogger(AnalyzerFactoryTestCase.class)
                    .error("Error during Token processing.", e);
        }
        return result;
    }

    /*
     * Следует добавить в следующих версиях.
     */
    public void testWildCard() {
    }

    @SuppressWarnings("unused")
    private List<String> toQueryTermString(String field, String str) {
        List<String> result = new ArrayList<>();
        try {
            TokenStream stream = analyzerFactory.getQueryAnalyzer().tokenStream(field,
                    new StringReader(str));
            stream.reset();
            while (stream.incrementToken()) {
                result.add(stream.getAttribute(CharTermAttribute.class).toString()
                        .replaceAll("^term\\=", ""));
            }
            stream.close();
        } catch (IOException e) {
            LoggerFactory.getLogger(AnalyzerFactoryTestCase.class)
                    .error("Error during Token processing.", e);
        }
        return result;
    }

}
