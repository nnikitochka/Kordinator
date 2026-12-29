package su.nnedition.kord.dao;

import su.nnedition.kord.domain.Transcoding;
import org.junit.Before;
import org.junit.Test;

import java.util.List;

import static org.junit.Assert.assertEquals;

/**
 * Модульный тест {@link TranscodingDao}.
 *
 * @author Sindre Mehus
 */
public class TranscodingDaoTestCase extends DaoTestCase {

    @Before
    public void setUp() throws Exception {
        getJdbcHelper().update("delete from transcoding");
    }

    @Test
    public void testCreateTranscoding() {
        Transcoding transcoding = new Transcoding(null, "name", "sourceFormats", "targetFormat", "step1", "step2", "step3", false);
        daos().getTranscodingDao().createTranscoding(transcoding);

        Transcoding newTranscoding = daos().getTranscodingDao().getAllTranscodings().get(0);
        assertTranscodingEquals(transcoding, newTranscoding);
    }

    @Test
    public void testUpdateTranscoding() {
        Transcoding transcoding = new Transcoding(null, "name", "sourceFormats", "targetFormat", "step1", "step2", "step3", false);
        daos().getTranscodingDao().createTranscoding(transcoding);
        transcoding = daos().getTranscodingDao().getAllTranscodings().get(0);

        transcoding.setName("newName");
        transcoding.setSourceFormats("newSourceFormats");
        transcoding.setTargetFormat("newTargetFormats");
        transcoding.setStep1("newStep1");
        transcoding.setStep2("newStep2");
        transcoding.setStep3("newStep3");
        transcoding.setDefaultActive(true);
        daos().getTranscodingDao().updateTranscoding(transcoding);

        Transcoding newTranscoding = daos().getTranscodingDao().getAllTranscodings().get(0);
        assertTranscodingEquals(transcoding, newTranscoding);
    }

    @Test
    public void testDeleteTranscoding() {
        assertEquals("Wrong number of transcodings.", 0, daos().getTranscodingDao().getAllTranscodings().size());

        daos().getTranscodingDao().createTranscoding(new Transcoding(null, "name", "sourceFormats", "targetFormat", "step1", "step2", "step3", true));
        assertEquals("Wrong number of transcodings.", 1, daos().getTranscodingDao().getAllTranscodings().size());

        daos().getTranscodingDao().createTranscoding(new Transcoding(null, "name", "sourceFormats", "targetFormat", "step1", "step2", "step3", true));
        assertEquals("Wrong number of transcodings.", 2, daos().getTranscodingDao().getAllTranscodings().size());

        daos().getTranscodingDao().deleteTranscoding(daos().getTranscodingDao().getAllTranscodings().get(0).getId());
        assertEquals("Wrong number of transcodings.", 1, daos().getTranscodingDao().getAllTranscodings().size());

        daos().getTranscodingDao().deleteTranscoding(daos().getTranscodingDao().getAllTranscodings().get(0).getId());
        assertEquals("Wrong number of transcodings.", 0, daos().getTranscodingDao().getAllTranscodings().size());
    }

    private void assertTranscodingEquals(Transcoding expected, Transcoding actual) {
        assertEquals("Wrong name.", expected.getName(), actual.getName());
        assertEquals("Wrong source formats.", expected.getSourceFormats(), actual.getSourceFormats());
        assertEquals("Wrong target format.", expected.getTargetFormat(), actual.getTargetFormat());
        assertEquals("Wrong step 1.", expected.getStep1(), actual.getStep1());
        assertEquals("Wrong step 2.", expected.getStep2(), actual.getStep2());
        assertEquals("Wrong step 3.", expected.getStep3(), actual.getStep3());
        assertEquals("Wrong default active.", expected.isDefaultActive(), actual.isDefaultActive());
    }
}
