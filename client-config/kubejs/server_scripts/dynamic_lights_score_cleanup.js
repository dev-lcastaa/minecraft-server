// Dynamic Lights caches per-entity scores (ts.dl.*). Vanilla only clears an entity's scores when it
// dies, so every entity that unloads with its chunk leaves entries behind. They piled up into tens of
// thousands that each autosave rewrites, lengthening the save hitch. Dynamic Lights recreates the
// entries when an entity is next near a player, so entries of unloaded entities are dropped.
var $DynLightUUID = Java.loadClass('java.util.UUID')
var $DynLightHolder = /^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}$/
// Half an autosave period, so cleanup never lands on the same tick as a save.
var $DynLightInterval = 6000
var $DynLightTicks = 3000

function dynLightCleanScores(server) {
  var scoreboard = server.getScoreboard()
  var levels = []
  var levelIterator = server.getAllLevels().iterator()
  while (levelIterator.hasNext()) levels.push(levelIterator.next())
  var holders = scoreboard.getTrackedPlayers().toArray()
  var removed = 0
  for (var i = 0; i < holders.length; i++) {
    var holder = String(holders[i])
    if (!$DynLightHolder.test(holder)) continue
    var uuid = $DynLightUUID.fromString(holder)
    var loaded = false
    for (var j = 0; j < levels.length && !loaded; j++) loaded = levels[j].getEntity(uuid) != null
    if (loaded) continue
    var objectives = scoreboard.getPlayerScores(holder).keySet().toArray()
    for (var k = 0; k < objectives.length; k++) {
      if (String(objectives[k].getName()).indexOf('ts.dl.') != 0) continue
      scoreboard.resetPlayerScore(holder, objectives[k])
      removed++
    }
  }
  return removed
}

ServerEvents.loaded(event => {
  console.info('Dynamic Lights cleanup removed ' + dynLightCleanScores(event.server) + ' stale scores')
})

ServerEvents.tick(event => {
  if (++$DynLightTicks < $DynLightInterval) return
  $DynLightTicks = 0
  dynLightCleanScores(event.server)
})
