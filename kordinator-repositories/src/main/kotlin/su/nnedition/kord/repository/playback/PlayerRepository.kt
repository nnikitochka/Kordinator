package su.nnedition.kord.repository.playback

import su.nnedition.kord.domain.Player

/** Доступ к сохранённым настройкам проигрывателей без состояния текущих очередей. */
interface PlayerRepository {
    fun getAllPlayers(): List<Player>
    fun getPlayersForUserAndClientId(username: String?, clientId: String?): List<Player>
    fun getPlayerById(id: Int): Player?
    fun createPlayer(player: Player?)
    fun deletePlayer(id: Int?)
    fun deleteOldPlayers(days: Int)
    fun updatePlayer(player: Player)
}
