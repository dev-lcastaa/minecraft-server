// Pregeneration competes with players for CPU, so Chunky only runs on an empty server.
PlayerEvents.loggedIn(event => {
  event.server.runCommandSilent('chunky pause')
})

PlayerEvents.loggedOut(event => {
  // Forge fires this before the leaving player is removed from the player list.
  var leaving = event.player.uuid
  var players = event.server.playerList.players
  for (var i = 0; i < players.size(); i++) {
    if (!players.get(i).uuid.equals(leaving)) return
  }
  event.server.runCommandSilent('chunky continue')
})
