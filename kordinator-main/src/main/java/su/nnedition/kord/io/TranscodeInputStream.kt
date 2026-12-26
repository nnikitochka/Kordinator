package su.nnedition.kord.io

import su.nnedition.kord.util.FileUtil
import org.apache.commons.io.IOUtils
import org.slf4j.Logger
import org.slf4j.LoggerFactory
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.nio.file.Files
import java.nio.file.Path
import java.util.stream.Collectors
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Подкласс [InputStream], обеспечивающий транскодирование на лету.
 * Экземпляры `TranscodeInputStream` можно соединять в цепочку, например для преобразования
 * из OGG в WAV, а затем в MP3.
 *
 * @param processBuilder Используется для создания внешнего процесса.
 * @param input Данные для передачи процессу. Может быть `null`.
 * @param tmpFile Временный файл, удаляемый при закрытии потока. Может быть `null`.
 */
class TranscodeInputStream(
    processBuilder: ProcessBuilder,
    private val input: InputStream?,
    private val tmpFile: Path?
) : InputStream() {
    init {
        LOG.info(
            "Starting transcoder: {}",
            processBuilder.command().stream().collect(Collectors.joining("][", "[", "]"))
        )
    }
    val process: Process? = processBuilder.start()
    private val closed = AtomicBoolean(false)
    private val processInputStream: InputStream = process!!.inputStream
    private val processOutputStream: OutputStream = process!!.outputStream

    /**
     * Создаёт транскодированный входной поток, запуская внешний процесс. Если `input` не равен null,
     * данные из него передаются команде.
     *
     * @throws IOException Если возникает ошибка ввода-вывода.
     */
    init {
        // Необходимо читать stderr процесса, иначе он может заблокироваться.
        val name: String = processBuilder.command().first()
        InputStreamReaderThread(process!!.errorStream, name, true).start()

        // Копируем данные в отдельном потоке
        if (input != null) {
            object : Thread("$name TranscodedInputStream copy thread") {
                override fun run() {
                    try {
                        IOUtils.copy(input, processOutputStream)
                    } catch (_: IOException) {
                        // Намеренно игнорируется. Возникает, если удалённый проигрыватель закрывает поток.
                    } finally {
                        FileUtil.closeQuietly(input)
                        FileUtil.closeQuietly(processOutputStream)
                    }
                }
            }.start()
        }
    }

    /**
     * @see InputStream.read
     */
    @Throws(IOException::class)
    override fun read(): Int {
        return processInputStream.read()
    }

    /**
     * @see InputStream.read
     */
    @Throws(IOException::class)
    override fun read(bytes: ByteArray): Int {
        return processInputStream.read(bytes)
    }

    /**
     * @see InputStream.read
     */
    @Throws(IOException::class)
    override fun read(bytes: ByteArray, off: Int, len: Int): Int {
        return processInputStream.read(bytes, off, len)
    }

    /**
     * @see InputStream.close
     */
    override fun close() {
        if (!closed.compareAndSet(false, true)) return
        process?.destroy()
        if (process?.isAlive == true) process.destroyForcibly()
        FileUtil.closeQuietly(input)
        FileUtil.closeQuietly(processInputStream)
        FileUtil.closeQuietly(processOutputStream)

        if (tmpFile != null) {
            try {
                Files.deleteIfExists(tmpFile)
            } catch (_: IOException) {
                LOG.warn("Failed to delete tmp file: $tmpFile")
            }
        }
    }

    companion object {
        private val LOG: Logger = LoggerFactory.getLogger(TranscodeInputStream::class.java)
    }
}
