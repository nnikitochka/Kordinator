package su.nnedition.kord.util

import su.nnedition.kord.TestCaseUtils
import org.junit.rules.ExternalResource
import java.nio.file.Paths

/** Устанавливает и восстанавливает домашний каталог для тестов, которые от него зависят. */
class HomeRule : ExternalResource() {
    override fun before() {
        super.before()
        System.setProperty("kordinator.home", TestCaseUtils.kordinatorHomePathForTest())
        TestCaseUtils.cleanKordinatorHomeForTest()
    }

    override fun after() {
        FileUtil.delete(Paths.get(TestCaseUtils.kordinatorHomePathForTest()))
    }
}
