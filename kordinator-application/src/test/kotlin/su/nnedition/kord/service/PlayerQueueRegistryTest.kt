package su.nnedition.kord.service

import org.junit.jupiter.api.Test
import org.mockito.Mockito
import su.nnedition.kord.domain.PlayQueue
import su.nnedition.kord.domain.Player
import su.nnedition.kord.repository.playback.PlayerRepository
import su.nnedition.kord.service.transcoding.TranscodingService
import kotlin.test.assertNotNull
import kotlin.test.assertNotSame
import kotlin.test.assertNull
import kotlin.test.assertSame

class PlayerQueueRegistryTest {
    @Test
    fun serviceAttachesOneQueuePerPlayerAndReleasesItOnDeletion() {
        val repository = Mockito.mock(PlayerRepository::class.java)
        Mockito.doAnswer { invocation ->
            invocation.getArgument<Player>(0).id = 42
            null
        }.`when`(repository).createPlayer(Mockito.any())
        val initial = Player()
        val loaded = Player().apply { id = 42 }
        val fromList = Player().apply { id = 42 }
        val fromClient = Player().apply { id = 42 }
        Mockito.`when`(repository.getPlayerById(42)).thenReturn(loaded)
        Mockito.`when`(repository.getAllPlayers()).thenReturn(listOf(fromList))
        Mockito.`when`(repository.getPlayersForUserAndClientId("user", "client")).thenReturn(listOf(fromClient))

        val service = service(repository)
        service.createPlayer(initial)
        val queue = assertNotNull(initial.playQueue)
        assertSame(queue, service.getPlayerById(42)?.playQueue)
        assertSame(queue, service.getAllPlayers().single().playQueue)
        assertSame(queue, service.getPlayersForUserAndClientId("user", "client").single().playQueue)

        service.removePlayerById(42)
        Mockito.verify(repository).deletePlayer(42)
        Mockito.`when`(repository.getPlayerById(42)).thenReturn(null)
        assertNull(service.getPlayerById(42))
        // Повторное использование идентификатора не должно восстановить старую очередь.
        val replacement = Player()
        service.createPlayer(replacement)
        assertNotSame(queue, replacement.playQueue)
    }

    @Test
    fun newRuntimeAndChangedRepositoryDoNotReuseOldQueues() {
        val firstRepository = Mockito.mock(PlayerRepository::class.java)
        val secondRepository = Mockito.mock(PlayerRepository::class.java)
        val firstPlayer = Player().apply { id = 7 }
        val secondPlayer = Player().apply { id = 7 }
        Mockito.`when`(firstRepository.getPlayerById(7)).thenReturn(firstPlayer)
        Mockito.`when`(secondRepository.getPlayerById(7)).thenReturn(secondPlayer)
        val firstRuntime = service(firstRepository)
        val firstQueue = assertNotNull(firstRuntime.getPlayerById(7)?.playQueue)
        val secondRuntime = service(secondRepository)
        val secondQueue = assertNotNull(secondRuntime.getPlayerById(7)?.playQueue)
        assertNotSame(firstQueue, secondQueue)

        firstRuntime.setPlayerDao(secondRepository)
        val changedQueue = assertNotNull(firstRuntime.getPlayerById(7)?.playQueue)
        assertNotSame(firstQueue, changedQueue)
        assertNotSame(secondQueue, changedQueue)
    }

    private fun service(repository: PlayerRepository): PlayerService {
        val transcoding = Mockito.mock(TranscodingService::class.java)
        Mockito.`when`(transcoding.allTranscodings).thenReturn(emptyList())
        return PlayerService(
            repository, Mockito.mock(StatusService::class.java), transcoding,
            PlayerQueueRegistry { PlayQueue { true } },
        )
    }
}
