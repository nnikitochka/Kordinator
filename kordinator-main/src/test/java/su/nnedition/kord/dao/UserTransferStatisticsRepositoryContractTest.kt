package su.nnedition.kord.dao

import org.junit.jupiter.api.Test
import su.nnedition.kord.dao.user.UserTransferStatisticsDao
import su.nnedition.kord.domain.user.TransferKind
import su.nnedition.kord.domain.user.UserTransferStatistics
import su.nnedition.kord.repository.user.UserTransferStatisticsRepository
import su.nnedition.kord.service.UserTransferStatisticsService
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class UserTransferStatisticsRepositoryContractTest {
    @Test
    fun aggregatesCountersPerAccountAndDoesNotInterruptTransferWhenRecordingFails() = LeafAccountRepositoryFixture().use { fixture ->
        val statistics: UserTransferStatisticsRepository = UserTransferStatisticsDao(fixture.source)
        assertEquals(listOf(UserTransferStatistics("owner", 0, 0, 0), UserTransferStatistics("reader", 0, 0, 0)), statistics.all())
        assertTrue(statistics.increment(fixture.owner, TransferKind.STREAM, 30).isSuccess)
        assertTrue(statistics.increment(fixture.owner, TransferKind.STREAM, 40).isSuccess)
        assertTrue(statistics.increment(fixture.owner, TransferKind.DOWNLOAD, 5_000_000_000L).isSuccess)
        assertTrue(statistics.increment(fixture.reader, TransferKind.UPLOAD, 12).isSuccess)
        assertTrue(statistics.increment(Long.MAX_VALUE, TransferKind.UPLOAD, 1).isFailure)

        val service = UserTransferStatisticsService(statistics)
        service.record(fixture.owner, TransferKind.STREAM, 0)
        service.record(fixture.owner, TransferKind.UPLOAD, -1)
        service.record(Long.MAX_VALUE, TransferKind.DOWNLOAD, 1)
        assertEquals(
            listOf(UserTransferStatistics("owner", 70, 5_000_000_000L, 0), UserTransferStatistics("reader", 0, 0, 12)),
            service.all(),
        )
    }
}
