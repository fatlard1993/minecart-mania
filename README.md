# Minecart Mania

<a href="https://fatlard1993.github.io/ender-index/mod/github/fatlard1993/minecart-mania"><img src="https://fatlard1993.github.io/ender-index/badge.svg" alt="Listed on ender index" height="20"></a>

The railway made worth building: faster track that switches itself, a handbrake, chained carts, carts that lay track and dig, and a TNT cart that bores a tunnel.

## What This Mod Does

Vanilla's railway is one speed, one bend, and carts that do nothing but carry. This puts the speed in the track, gives the rider a lever, lets carts be coupled into trains, and turns three of the working carts into tools.

## Rails

**The track sets the pace.** A cart goes as fast as the rail under it allows:

| Rail | Made of | Top speed |
|---|---|---|
| Wooden rail | planks | 8 m/s, vanilla's |
| Rail | iron | 12 m/s |
| Copper powered rail | waxed copper | 16 m/s, with power |
| Powered rail | gold | 24 m/s, with power |

Detector rails, activator rails, the crossing and the junction are iron and run at iron's pace. Powered rails still need redstone to push; without it they brake, as gold does. Gold and copper powered rail laid end to end are one line, so power carries from one onto the other; an activator rail stays a line of its own.

**Powered, detector and activator rails curve.** Vanilla lays them straight only; here one laid round a corner, or shift-clicked to it, takes the curve and still does its job: a curved powered rail pushes, a curved detector lights under a cart, a curved activator activates it. Each drops as its straight rail.

**Rail Crossing.** Two lines cross at grade. A cart on either goes straight through. The crossing sets itself to whichever line a cart arrives on, so two lines never have to agree.

**Rail Junction.** A main line with a branch that merges onto it. A cart down the branch curves onto the main line, to the left of its travel or the right; a cart along the main line goes straight and never turns up the branch. Place it standing on the branch, facing the main line. Shift-click it to flip which way the branch merges, or power it: a signal arriving swings the branch to the other side and a signal leaving swings it back, the way redstone works a fork of vanilla curves. It is drawn as a switch: the branch's rails laid over the main line's, with the frog's gap where the branch crosses the near rail.

**Shift-click a rail** with an empty hand to step it through the shapes it could take. Only shapes whose both ends meet a rail are offered, and the one you choose is pinned: the next rail laid beside it cannot bend it back. A rail with redstone on it belongs to the redstone. This is the cure for a rail that insists on curving toward the wrong neighbour.

**Jumps.** A cart going fast enough off the sudden end of its track, with air beyond, leaves the end the way the track was going at the speed it had, and flies: on and down under gravity, held to no speed while it is in the air. Where there is rail under its flight it comes down on it and rides on, at the speed it came down with and with no fall for a rider; where there is not it lands and rolls free, as any cart off its rails does. The faster the run-in, the further the flight.

To build one:

1. Run gold or copper powered rail up to a single rising rail, or to the end of a level line, a climb or a ceiling, with nothing beyond.
2. Leave a gap.
3. Lay the landing beyond it lower than the end; a level landing at the height of a level end is a step the cart runs into.

How fast, and where it goes:

- Off the top of a slope that takes five metres a second, and it goes up along the slope.
- Off a level end, the foot of a slope, or the end of wall or ceiling track it takes more than the world's minecart speed (eight metres a second unless the server has changed it). Off a level end it carries on along its heading and drops; off the top of a climb up a wall it is thrown up and a little out from the wall; off the end of a wall run it goes on along the wall's line; off the end of a ceiling it goes on along the ceiling and falls away from it.
- Slower than that, nothing changes: a cart rolls off a level end and drops as it always has, and on wall or ceiling track it stops at the end as at buffers.
- It comes down on wall or ceiling track too, where it meets the track going along it: off the end of a wall run, across a gap, and onto the run carried on beyond it, a little lower, as a floor jump lands on floor rail. Track it flies across, the face of a climb or a ceiling it passes under, does not catch it, and nor does the end it has just left.
- A chained train goes over as one: each cart leaves the end in its turn, follows the same arc as the first, and stays its chain's length from the next the whole way, a furnace cart in the train and all, its throttle let off until the train is down; the carts still on the track run at the speed the first is flying, and the whole train comes down on the rail beyond still chained.
- An end that meets ground is not a jump, and nor is the top of a slope onto a ledge: the cart rolls onto it. An end against a wall stops the cart against it; a slope that goes on into more rail levels off as before; a loop of track has no end anywhere in it; and a train laying its own rail ahead waits at the end of what it has laid.

**Slime.** A cart coming down on a slime block is thrown back up at four fifths of the speed it fell at, and flies on at the speed it had, held to no speed, so a jump can bounce off a slime pad and come down on rail further on. A cart that runs into a slime block side-on bounces back off it: in the air, rolling free, or at the end of a line of track laid up to one, where it comes back down the line at four fifths of its speed. Beds bounce a cart too, a little less.

**Rails stand on nothing.** Bridges, trestles and spans over a ravine need no block under every sleeper.

**Rails have depth.** Every straight and sloped rail is drawn as sleepers with two rails standing on them, vanilla's included, and a curve is a quarter turn of short straights with the rails mitred at every joint.

- A run of curves, the staircase that is a diagonal line of track, is drawn as the straight diagonal it stands for on Pandorical clients, on a wall or a ceiling as on the floor, end to end from the straight it leaves to the straight it reaches, and where one diagonal turns into another the two lines meet at a corner; the cart still takes the steps.
- Where a diagonal meets a straight the two share one bend, half in each block, so both rails swing round together, and where it meets a slope, up or down, or the bend off the floor onto a wall, off a wall onto the ceiling or round an inside corner onto the next wall, that block takes its half of the bend, laid on the incline or round the bend.
- A curve on its own between two straights is a corner and keeps its bend.

**Recipes give twice vanilla's count**: thirty-two rails, twelve each of powered, detector and activator rails, two carts. Wooden rails are thirty-two from planks around a stick; copper powered rails are twelve from waxed copper blocks around a stick and redstone. The crossing is four rails around an iron ingot; the junction is three rails over an ingot over a rail; each makes two.

## Wall And Ceiling Track

![Track from the floor up a wall and back under a ceiling, a cart hanging from it with a rider, and track along a wall turning up it](screenshots/mounted-track-side.png)

**A rail held against a wall goes on the wall.** Looking up or down as you place it, it climbs; looking level, it runs along the wall. Held against the underside of a block it hangs from the ceiling, in any shape a floor rail takes. Held against another rail it is a floor rail as before, so a bridge still builds out from its last span.

**Track bends from one face to the next.** A floor rail under the foot of a climb becomes the bend up onto the wall, and the top of a climb bends over onto a ceiling rail laid beside it. Along a wall, a rail turns up or down where it meets a climb. Shift-click steps a wall or ceiling rail through its shapes, as on the floor.

**Carts ride all of it.** Up a climb a cart slows as it rises and rolls back down if it runs out of speed. Along a wall or a ceiling gravity neither slows nor speeds it, and it slows only as it would on floor rail. Under a ceiling it rides upside down, holding on at any speed. It takes a bend, floor to wall, wall to ceiling or one wall round onto the next, at the pace it came in at, a cart on its own and every cart of a chained train alike. Floor, wall, ceiling and back down the far wall is a loop; a jog of a block sideways along the ceiling brings the far wall down beside the way in, so the line leaves the loop under itself and runs on. Chained trains ride it as single carts do.

A powered rail on a climb lifts a cart from a standstill, and an unpowered one holds a cart where it is. A detector rail on a wall or ceiling lights while a cart is on it, powering the block it is fixed to and giving a comparator the cart's contents, and an activator rail there does to a cart what it does on the floor. Power runs along powered and activator track from the floor up the wall and over the ceiling.

At the end of a line a cart stops, as at buffers, unless it is going fast enough to fly off it (see Jumps). A cart can be set down on any of it, every rail runs at its own speed there, the handbrake works, and a furnace cart pushes along the track the way it was pushing when it got on.

A cart is drawn upside down or on end, with its rider; the rider's view turns too, unless they switch that off in Pandorical's settings.

Wall and ceiling track comes in iron, powered, wooden, copper powered, detector and activator rail. The crossing and the junction go on the floor only.

- Every kind curves wherever a floor rail can, and every kind takes every shape: on a ceiling it curves as on the floor, and on a wall it runs along, climbs, and turns between the two. Track bends round an inside corner from floor to wall, from wall to ceiling, and from one wall onto the next at the same height, and it wraps over an outside edge, up a wall onto the floor on top, round a pillar, or off a ceiling up its block's side, the cart turning at the edge.
- Laid into the corner where two walls meet, a rail takes the turn that joins the track on both, and track carried on along a wall into a corner turns it; a turn or a curve holds power, lights as a detector, and works a cart as an activator as the straight does, and a cart or a chained train rides round it.
- Going round from a wall onto the ceiling and down the next wall at an angle, a corner that turns up as it goes, is not a shape.
- Dropper and dispenser carts work on wall and ceiling track too, front, back, left and right taken from the way the cart is going and the face it rides: along a wall, left is up the wall. Rail laid forward carries the wall or ceiling line on; a torch or block beside the cart goes against the face the track is on, and what cannot (a torch beside a ceiling rail, a rail to the side) is not laid, the cart clicking empty instead.
- Lobbed TNT is thrown along the track and spares the face it runs on, as it spares the floor. A TNT cart is not lit by an activator rail on a wall or ceiling, since its bore would cut through the track it hangs from, and one set alight there by fire goes off as vanilla's does. A hopper cart there still gathers from above itself, not from off the face.

## Carts

**Speed hurts.** Above six metres a second a cart hurts and throws whatever stands in its way, harder the faster it goes, and past sixteen metres a second it keeps every bit of its momentum: a cart on a gold line does not notice a zombie.

**The handbrake.** Hold the Minecart Handbrake key, B by default, while riding, and the cart sheds speed until you let go, sparking and grinding as it does. In a chained train it brakes the whole train as hard as it brakes a cart on its own, and two riders braking brake it no harder than one.

**Chains.** Chain in hand, click one cart and then another, and they are linked: the chain is spent, the second cart snaps to the first's speed, and from then on they hold a little over a cart's length apart, one pulling or pushing the other, with a gap of air kept between them. Each cart takes a chain at either end, so click on down the line and it is a train. A train moves as one thing at one speed along its track, wherever each cart of it is: round a loop it can be on the floor, up the wall and upside down on the ceiling all at once, and goes round if it comes in fast enough, a furnace cart pushing it or not; too slow and it gets partway up and rolls back down as a train.

Chained carts pass through each other rather than bouncing, and neither can block the other. The chain hangs between them, under the carts, for Pandorical clients.

A cart with a chain held to it and nothing on the other end is on a leash: walk off with the chain in hand and it comes along after you at a walk, until you chain it to something or get too far away. Sneak and click a cart with a chain and it comes free of everything it was chained to, the chains dropping at your feet; break a chained cart and its chains drop with it.

**The furnace cart** has controls: an empty hand on it opens a panel with a four-notch throttle, a Turn around button and a switch that reads Running or Stopped. Notch four is the full pace of the rail it is on, where vanilla's furnace cart managed three quarters of a plain cart; each notch below takes a quarter off, and each notch above one burns fuel that much faster. Turn around flips the cart on the spot, push and motion both, and the panel shows the compass heading it is going or facing and how long its fire has left. A powered activator rail throws the switch, so a station can stop a train and start it again. The panel has a fuel slot under a furnace's flame: what is put in the slot stays there, and the cart takes one from it when the fire goes out and it is running, never while it is stopped. Anything a furnace burns will do, there or fed by hand, for the time it would burn in a furnace scaled the way vanilla scales coal for a cart; vanilla took coal and nothing else. Feeding it by hand no longer turns it: a furnace cart pushes the way its arrow points.

**Arrows.** An arrow lies flat over every furnace cart and working cart: the furnace's points the way it pushes, a dropper's or dispenser's the way it lays or throws, so a train reads at a glance. A cart set down by a player faces the way they are looking, along the rail.

**The working carts** are a dropper or a dispenser put together with a minecart on the crafting grid, and are set on a rail like any cart. The panel sets the side, front, back, left or right, and how often, every one to sixty-four blocks of travel, counted by where the cart stands and not by speed, so a parked cart jostled by its chain stays put. A new dropper cart works forward every block, a new dispenser cart forward every four. With block-tip installed, its tip names them as what they are rather than as chest carts.

**The dropper cart** lays what it carries. A dropper in a cart holds twenty-seven slots and, every so many blocks of travel, places one of the first thing in them to its front, back, left or right; a thing that is not a block is dropped there instead. Forward is the interesting one: rails laid one block ahead of a moving cart are a track that builds itself; a torch to the left every eight blocks is a lit tunnel. Laid rail keeps its line: a level run spans a drop, a falling run keeps falling, a climb goes on while there is ground to climb and levels off onto the plateau when there is not, and a wall ahead with room over it starts one. Track already there is driven over, not built on, a curve underfoot followed round, and a rail cart anywhere in a train looks past the carts ahead of it, up to eight blocks, for where the line ends. Right-click it for the slots and the controls; sneak-click for the bare chest. Break it and it comes back as itself.

**The dispenser cart** throws what it carries, every so many blocks of travel, in one of the four directions. What it throws best is TNT: lobbed ahead and up, lit short, and burst as a mining charge that spares the level of the rail it was thrown from and everything below, hurts nobody, and drops every block it takes. That makes it good for clearing soft ground and opening up the space over a line, not for driving one through stone: a charge spends itself in about a block of rock, and the rock at rail level is the part it spares. For a tunnel, see the boring rig below. Whatever it throws passes its own train by: an arrow or a firework flies through the carts and the crew riding them, and a splash potion, a lingering cloud, a bottle of water or a wind charge's blast touches everyone near but them.

**The TNT cart** bores, and only when lit: an activator rail or fire sets it off, and hitting a wall at speed does not, so a charge in a train or on a chain is a charge and not a fuse. Lit, it stops where it is, tips its nose down over the fuse, and then puts the whole charge forward: a tunnel three wide, three high and up to sixteen long from the rail it stopped on, floor kept, every block dropped, nothing standing near it hurt. How long is how fast it was going when it was lit: the full sixteen at the pace of the rail under it, two blocks from a standstill. The cart is spent, bar a handful of iron nuggets on the floor.

**A TNT train** sent over a powered activator rail goes off as one charge. Up to six TNT carts answer, the chain walked from the lead and stopping at the first cart that is not TNT; how many of those come depends on the pace they arrived at, from the lead alone at a crawl to all six at the rail's full speed. The rest of the train is unhooked and stops where it stands, and a furnace cart pushing it is set to Stopped. Each cart in the volley is flung to a spot of its own against the face, nose to the face, and they go off together on the lead's fuse: the bore is a block wider and higher and four deeper for each cart past the first, up to six wide, then eight deeper for each cart after that, the floor kept. The leavings are pooled, the chains between the carts going in as a nugget or two each, and some are forged back into ingots: one per cart past the first, and as many again on a good roll. A blast that clears a hundred and fifty blocks or more earns the nearest player within forty-eight blocks the Cut and Cover challenge.

**Carts come apart.** Any cart with a block in it splits on the crafting grid: the block is the result and the bare cart comes back as the crafting remainder, the way a bucket does. That covers the chest, furnace, hopper and TNT carts and both working carts.

## A Boring Rig

A train that drives a lit tunnel through stone and lays its own line along it. From the front:

1. **Four TNT carts.** Together they are one charge: a bore six wide, six high and twenty-eight long at the rail's full pace, from the rail up, the floor kept.
2. **A dropper cart of rails**, as it comes: forward, every block. A stack of rails is sixty-four blocks of line.
3. **A dropper cart of torches**, set Left and every 8 blocks.
4. **A furnace cart** at the back, pushing, on notch four, with fuel in its slot.

Chain them in that order, lay a short run of iron rail up to the face, and make the rail at the face an activator rail on a lever. Throw the lever and start the train from far enough back to reach full pace: the lead lights on the activator, the four carts slap against the face together, and the rest of the train stops where it stands with its furnace set to Stopped. When the charge has gone, throw the lever back, or the furnace crossing the rail is switched off again, and set the furnace Running on its panel. The train runs into the bore laying rail one block ahead of itself and a torch to its left every eight blocks, and stops at the far end against the rock.

What it is not: it bores once per charge, so another twenty-eight blocks is another four TNT carts brought up and the train backed off for a run at the face. It works on floor track only, and on the level: the bore runs straight ahead of the rail it was lit on. Every block it takes is dropped on the floor of the bore and stays there unless you bring a hopper cart or something else that gathers it. A furnace cart burns fuel four times as fast on notch four, so keep its slot stocked on a long drive. A train that reaches the face slowly lights fewer of its carts and bores a shorter, narrower tunnel. A dispenser cart lobbing TNT is no substitute for the charge: it clears a block of rock a throw, above rail level only, and a train that stalls against the face stops counting its distance and never throws again.

## Standing On Rails

A floor rail holds a player up, floating or not: a flat one is two pixels of deck, a sloped one a ramp of eight steps, so a bridge of rail is a bridge you can walk across and a trestle is a thing you can stand on to build the next span. Only players: carts, mobs and dropped items pass through rails exactly as they do in vanilla, so nothing about how a cart rides changes.

## The Mason Will Teach You

With [Village Quests](https://github.com/fatlard1993/village-quests) installed, a mason takes apprentices: seven lessons on what this mod changed that the game never mentions. Most are things you build near the mason, who comes and looks:

1. Six copper powered rails, and why: the rail sets the pace.
2. A rail sneak-clicked with an empty hand until it points where you want, and stays.
3. A rail on a wall or a ceiling.
4. Two carts chained into a train, and the handbrake.
5. A furnace cart with fuel in its slot, and its throttle.
6. A dropper cart full of rails, laying its own track.
7. A tunnel bored by a train of TNT carts.

The lessons are spaced by days, the mason keeps nothing, and finishing gets you a stack of copper powered rail for the next line.

## A Station In The Village

With [Village Builder](https://github.com/fatlard1993/village-builder) installed, a village that wants work can build a railway station, one at most, in its own wood and stone: a covered platform beside a short line of rail, open at both ends for you to carry on. In the middle of the line is a copper powered rail with a lever on the platform: off, it brakes a cart to a stop at the platform; on, it speeds a moving one on its way. At the back are benches, a chest of railway stores, and the stonecutter where the village's mason works.

## For server owners

### Pandorical

Minecart Mania registers its rails and carts through Pandorical's content sync, turns carts on wall and ceiling track through it, draws the chain through it, takes the handbrake key from it, builds the furnace and working cart panels with it, and tells it rails are solid. **Pandorical is required on the server.**

**The Pandorical mod must be installed client-side** for the rails and carts to look like themselves, for the handbrake and the chain. Without it the mod still works server-side: rails run at their speeds, junctions switch, carts dig and lay and hurt, but a vanilla client sees untextured rails, an iron cart, and has no brake. It sees the carts upright wherever they are, though the arrows over the furnace and working carts are item displays it draws too. Standing on rails needs Pandorical on the client, because a client has to predict the same floor the server holds you up with.

Everything runs on the game's new minecart movement, which this mod switches on for every world. That is the only physics that can go past eight metres a second.

### Mods that do the same job

Linkart links carts together, and Cammie's Minecart Tweaks changes their speed and links them too. Each is listed as a conflict in this mod's manifest, so the loader says so at startup.

### Development

Installing and the art pipeline are in [DEVELOPMENT.md](DEVELOPMENT.md).

### License

MIT, see [LICENSE](LICENSE).
