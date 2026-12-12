import shutil
import subprocess
import tomllib
import unittest
from pathlib import Path


ROOT = Path(__file__).resolve().parents[1]
SERVER_CONFIG = ROOT / "server-config/config/carryon-common.toml"
CLIENT_CONFIG = ROOT / "client-config/config/carryon-common.toml"
SERVER_SCRIPT = ROOT / "server-config/kubejs/server_scripts/carryon_weight_penalty.js"
CLIENT_SCRIPT = ROOT / "client-config/kubejs/server_scripts/carryon_weight_penalty.js"


class CarryOnCompatTest(unittest.TestCase):
    def test_common_config_is_mirrored_and_disables_player_pickup(self):
        server = tomllib.loads(SERVER_CONFIG.read_text())
        client = tomllib.loads(CLIENT_CONFIG.read_text())
        self.assertEqual(client, server)
        settings = server["settings"]
        self.assertFalse(settings["pickupPlayers"])
        self.assertTrue(settings["heavyEntities"])
        self.assertTrue(settings["heavyTiles"])

    def test_weight_penalty_script_is_mirrored(self):
        self.assertEqual(SERVER_SCRIPT.read_bytes(), CLIENT_SCRIPT.read_bytes())

    def test_heavy_carry_exhaustion_behavior(self):
        node = shutil.which("node")
        if not node:
            self.skipTest("Node.js is required for the Carry On event fixture")
        fixture = r"""
const fs = require('fs'), vm = require('vm'), assert = require('assert/strict');
const CarryType = {BLOCK: 'BLOCK', ENTITY: 'ENTITY', PLAYER: 'PLAYER'};
let callback;
const errors = [];
const context = {
  Java: {loadClass: name => {
    if (name.endsWith('CarryOnDataManager')) return {getCarryData: player => player.carry};
    if (name.endsWith('CarryOnData$CarryType')) return CarryType;
    if (name.endsWith('ModCapabilities')) return {PLAYER_THIRST: 'player-thirst'};
    throw new Error('Unexpected class: ' + name);
  }},
  PlayerEvents: {tick: fn => {callback = fn;}},
  console: {error: message => errors.push(message)}
};
vm.runInNewContext(fs.readFileSync(process.argv[1], 'utf8'), context);
assert.equal(typeof callback, 'function');

function data(type, {width = 0, height = 0, nbtLength = 0} = {}) {
  return {
    isCarrying(requested) { return requested === undefined ? type !== null : type === requested; },
    getEntity(level) {
      assert.equal(typeof level.isClientSide, 'boolean');
      return {getBbWidth: () => width, getBbHeight: () => height};
    },
    getNbt: () => ({toString: () => 'x'.repeat(nbtLength)})
  };
}
function player(carry, {tickCount = 20, client = false, thirst = {costs: [], addExhaustion(p, amount) {
  assert.equal(p, this.player);
  this.costs.push(amount);
}}, id = 'player'} = {}) {
  const foodCosts = [];
  const thirstCapability = thirst;
  const value = {
    carry, tickCount, level: {isClientSide: client},
    getFoodData: () => ({addExhaustion: amount => foodCosts.push(amount)}),
    getCapability: capability => {
      assert.equal(capability, 'player-thirst');
      return {orElse: fallback => thirstCapability || fallback};
    },
    getUUID: () => id
  };
  if (thirstCapability !== null) thirstCapability.player = value;
  return {value, foodCosts, thirst: thirstCapability};
}
function tick(value) { callback({player: value}); }

const largeEntity = player(data(CarryType.ENTITY, {width: 2, height: 1.75}));
tick(largeEntity.value);
assert.deepEqual(largeEntity.foodCosts, [0.02]);
assert.deepEqual(largeEntity.thirst.costs, [0.02]);

const fullBlock = player(data(CarryType.BLOCK, {nbtLength: 2500}));
tick(fullBlock.value);
assert.deepEqual(fullBlock.foodCosts, [0.03]);
assert.deepEqual(fullBlock.thirst.costs, [0.03]);

for (const ordinary of [
  player(data(CarryType.ENTITY, {width: 0.9, height: 1.4})),
  player(data(CarryType.BLOCK, {nbtLength: 999})),
  player(data(CarryType.PLAYER)),
  player(data(null)),
  player(data(CarryType.ENTITY), {tickCount: 19}),
  player(data(CarryType.ENTITY), {client: true})
]) {
  tick(ordinary.value);
  assert.deepEqual(ordinary.foodCosts, []);
  assert.deepEqual(ordinary.thirst.costs, []);
}

const missingThirst = player(data(CarryType.ENTITY, {width: 2, height: 1.75}), {
  thirst: null, id: 'missing-capability'
});
tick(missingThirst.value);
missingThirst.value.tickCount = 40;
tick(missingThirst.value);
assert.deepEqual(missingThirst.foodCosts, [0.02, 0.02]);
assert.equal(errors.length, 1);
"""
        result = subprocess.run(
            [node, "-e", fixture, str(SERVER_SCRIPT)],
            cwd=ROOT, capture_output=True, text=True,
        )
        self.assertEqual(result.returncode, 0, result.stdout + result.stderr)


if __name__ == "__main__":
    unittest.main()
