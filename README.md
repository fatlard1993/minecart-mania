# Minecart Mania

<a href="https://fatlard1993.github.io/ender-index/mod/github/fatlard1993/minecart-mania"><img src="https://fatlard1993.github.io/ender-index/badge.svg" alt="Get it on ender index"></a>

The railway made worth building: faster track that switches itself, a handbrake, chained carts, carts that lay track and dig, and a TNT cart that bores a tunnel.

![Track from the floor up a wall and back under a ceiling, a cart hanging from it with a rider, and track along a wall turning up it](screenshots/mounted-track-side.jpg)

## What this mod does

Vanilla's railway is one speed, one bend, and carts that do nothing but carry. This puts the speed in the track, gives the rider a lever, lets carts be coupled into trains, and turns three of the working carts into tools.

## What to know first

- **The track sets the pace.** A cart goes as fast as the rail under it allows: wooden rail 8 m/s, iron 12, copper powered rail 16 and gold powered rail 24, with power.
- **Powered, detector and activator rails curve**, and two new pieces, the **Rail Crossing** and the **Rail Junction**, cross and merge lines. **Shift-click a rail** with an empty hand to step it through the shapes it could take.
- **A rail held against a wall goes on the wall**, and held against the underside of a block it hangs from the ceiling. **Carts ride all of it.**
- **Jumps.** A cart going fast enough off the sudden end of its track, with air beyond, flies. **Rails stand on nothing.**
- **The handbrake.** Hold the Minecart Handbrake key, B by default, while riding.
- **Chains.** Chain in hand, click one cart and then another, and they are linked.
- **The furnace cart** has controls: an empty hand on it opens a panel with a four-notch throttle.
- **The dropper cart** lays what it carries, **the dispenser cart** throws what it carries, and **the TNT cart** bores.
- **Recipes give twice vanilla's count.**

## Learn more

- [Rails](docs/rails.md): each rail's speed, curves, the crossing and the junction, shaping track, how rails are drawn, the recipes, and standing on rails.
- [Jumps and slime](docs/jumps.md): how to build a jump, how fast a cart has to go, where it lands, and bouncing off slime.
- [Wall and ceiling track](docs/wall-and-ceiling.md): laying track on walls and ceilings, bending it between them, and what carts do there.
- [Carts](docs/carts.md): speed, the handbrake, chains and leashes, the furnace cart's panel, the working carts, the TNT cart and TNT trains, and taking carts apart.
- [A boring rig](docs/boring-rig.md): a train that bores a lit tunnel and lays its own line.
- [In the village](docs/village.md): the mason's seven lessons with Village Quests, and the railway station Village Builder builds.

## For server owners

### Pandorical

Minecart Mania needs [Fabric API](https://modrinth.com/mod/fabric-api) and **[Pandorical](https://github.com/fatlard1993/pandorical) on the server**.

**Players need Pandorical on their client too.** The rails and carts are blocks and items of the mod's own, and a game without Pandorical cannot join a server that has them. Pandorical is also what draws them, the handbrake and the chain, and what lets a client stand on rails, since it has to predict the same floor the server holds you up with.

Everything runs on the game's new minecart movement, which this mod switches on for every world. That is the only physics that can go past eight metres a second.

### Mods that do the same job

Linkart links carts together, and Cammie's Minecart Tweaks changes their speed and links them too. Each is listed as a conflict in this mod's manifest, so the loader says so at startup.

### Development

Installing and the art pipeline are in [DEVELOPMENT.md](DEVELOPMENT.md).

### License

MIT, see [LICENSE](LICENSE).
