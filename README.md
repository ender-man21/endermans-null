# Enderman's Null

Fabric mod for Minecraft 26.3 (client + server) that adds the **Null warriors** from the Unstable SMP lore:
an army bound to a **Totem of Null** and commanded from a menu opened with a key (default `G`).

## Features
- **Null Warrior**: a black-skinned humanoid with enchanted netherite gear (Flow trim), a random gibberish name,
  30 HP. It follows its owner, defends them and regenerates when left alone (faster near the owner).
- **Totem of Null** is a vanilla Totem of Undying enchanted with Curse of Vanishing (canon).
  Keep it in your inventory and summon warriors from the **Misc** tab of the army menu. Admin command: `/null totem give [player]`.
- **Summoning.** The Summon panel in the Misc tab shows a Soldier (3 Null points) and a General (10 points, the Hunters
  of the lore look the same). Buttons 1 / 5 / 10 summon that many in a wave around you, as many as your points and
  the army limit allow (default limit 20, config `maxArmy`).
- **Ranks (from the lore):** Soldier (netherite trim), General (redstone trim, name like `_9eKbKoC7tiq_`; you choose
  the rank when summoning) and a single Commander per totem (quartz trim, name `_________` (nine underscores), summoned with its own button
  in the menu (Attack section), the first summon costs 20 Null points, then he can be toggled on and off for free anywhere; if he dies,
  the next summon costs points again (dismissing and summoning him does not heal him: he returns with the health he had); he does not count towards the army limit). **Null points** (Soldier 3, General 10, Commander 20, Stasis 5) are stored in the Totem of Null itself (max 100, lost with the totem): +1 for every hostile mob killed by your army, +2 for your own kills. In the Misc tab, the **T** button next to a warrior swaps his shield for a totem for 5 points: when it pops he survives, teleports to the army's storage (even across dimensions) and takes his shield back.
  The commander has three modes, chosen in the Attack section of the menu: **Lead** (fights with the army, wields a mace, dive-bombs on elytra or, when he cannot take off, blinks above targets and smashes down), **Survey**
  (highlights enemies only for you: invisible on the ground, and under an open sky he takes off in armor and elytra and circles above you, occasionally boosting with fireworks) and **Protect** (guards you on his own and takes a would-be fatal blow
  for you, before a totem would pop).
- **Commander orders** (Commander tab, each can be switched off):
  - **Escort in flight**: when you glide on elytra, the Commander (in Lead or Protect, in Lead only if he has no target) takes off and flies beside and slightly behind you until you land. If he is far away (or stuck in an unloaded area) when you take off, he is brought to you in mid-air. Switching his mode in flight does not drop him: he keeps flying and lands safely. In Survey the air survey already keeps him above you.
  - **Whisper**: the Commander whispers to you in chat when strangers (other players) come close (distance and coordinates), when many hostile mobs gather around you, or when many warriors (or he himself) are badly hurt. Each kind has its own pause so chat does not fill up.
- **Rebellion.** If a dropped Totem of Null lies on the ground for 5 seconds, your Commander picks it up and the army
  rebels: it obeys nobody, camps around the Commander and attacks everything nearby, players included (config:
  `rebelsAttackPlayers`). Kill the Commander, he drops the totem, and whoever picks it up commands the army.
- **The army is bound to the totem.** Pass the totem to another player and the army obeys the new owner.
  If the totem disappears from the world (used, cursed away, destroyed), the army perishes.
- **Army menu** (key `G`, rebindable; Esc or Right Click closes it; a Totem of Null in your inventory is required). A normal screen: click everything.
  Four sections in the top right (**Commander**, **Attack**, **Move**, **Misc**). The Commander tab holds the summon/dismiss toggle, the commander modes, his status (where he is, health, mode) and the orders below.
  - **Move**: radial choice (follow, hold position, **follow cursor**: the army runs to where you look, up to 100 blocks; **chase target**: hunts whatever you hit; **scatter**: spreads out around you), formation
    (circle, square, wedge, line, column), distance (scroll, 3-16 blocks), **Call Null** (ender pearls fall where you look and the army teleports
    there, 30 s cooldown; the small buttons 1 / 5 / 10 call only that many warriors, the farthest first) and **Rest**.
  - **Attack**: behavior (passive, neutral, aggressive, raid, pacifist: pacifist warriors take damage but never fight back, handy for duels)
    and the **Hunt** panel: pick an online player (click the name, Shift for the previous one), set how many Generals go (+/-) and press Start. The Hunters (Generals of your army) appear on the horizon in a ring around the target, creep in along a spiral without attacking and then strike all at once (when one gets close, gets hit or after about 90 seconds). The hunt lasts until the target dies or you press Stop; the panel shows how many are alive and the distance to the target. Warriors attack whatever you hit (except in Passive and Pacifist).
  - **Misc**: split warriors into 3 groups (list of your warriors, click 1/2/3 to assign), army statistics and storage info (with a button to remove it). The "Orders to" selector (top left of the Attack and Move sections) sends mode, formation, behavior, distance and Call Null to everyone or to one group.
- **Rest and the storage.** Rest sends the army to the Null storage, a pile of six barrels that cannot be opened. If you have none, it is
  built where you look (Shift+click Rest builds a new one and removes the old one; one per army). Warriors wander 10-30 blocks around it and
  get missing or damaged gear back while they rest. Break any barrel and the whole storage disappears (no drops) and the army follows you again.
- **Wraiths.** Mercenary hunters of the lore: invisible forever (with potion particles), netherite armor with diamond Rib trim, random player-like names (like `Glowstone281`) that only show when they die. Loadouts cycle by number: every 3rd Wraith (3, 6, 9...) has a mace and elytra (dive bombing), the next one (4, 7...) a maxed Riptide III trident plus mace (the trident only launches them upward: in water directly, on land a water block appears under their feet for half a second; then they drop on the target with the mace), the rest a sword and the trident for a forward lunge. A fourth loadout (cycle is now four: 1 trident+sword, 2 bow+TNT cart, 3 mace+elytra, 4 trident+mace) stops, places a rail and a TNT minecart 4 blocks ahead, draws a real Power V / Flame bow and shoots the cart (config: wraithTntCarts, wraithTntBlockDamage - off by default). Wraiths may use ender pearls (long cooldown, limited range) and some spawn with a spare totem. They belong to no army and vanish when the hunt ends. Admins send them with `/null hunt <player> wraith [count]` (default 3). `/null summon <count> wraith` calls Wraiths into your own army instead: they stay with you, wear emerald Rib trim, and swim out of water with Riptide or an ender pearl.
- Admin commands: `/null hunt <player> wraith|hunters [count]`, `/null hunt stop [player]`, `/null summon [count] [soldier|general|wraith]`, `/null points add|remove <player> <amount>`, `/null totem give`, `/null config`, `/null debug [reset]`, `/null jamato`, `/null purgatory`.

## Config
`config/endermans-null.json` is created on the first launch. Edit the file and run `/null config reload`, or use
`/null config` (list), `/null config <name>` and `/null config <name> <value>` (admins); changes apply immediately. Settings: army limit, summon costs, the chance for gear to drop when a warrior dies (`gearDropPercent`, 0 by default),
General quota, cursor range, Call Null cooldown, whether Raid and a rebelled army attack players, target search range, Protect and
Survey ranges, whether a surveying commander is invulnerable, the commander smash cooldown and how many foes trigger the mace combo.

## Planned
More base mechanics, a better tunnel and more boss attacks.

## Building
Java 25, see `gradle.properties`. `./gradlew build`.

## License
All Rights Reserved, see the `LICENSE` file.

## Purgatory (beta)

A Nether boss structure from the Unstable SMP lore: the hall where JamatoP, the former leader of NULL, waits. It is **on by default** (set `purgatoryEnabled` to `false` to turn it off). JamatoP never dies: at zero health a second ordinary totem saves him, he vanishes, and the Totem of Null drops where he stood.

### Enabling it
1. The area is generated only on chunks that did not exist yet when Purgatory was enabled; on an old world it appears only in not-yet-generated Nether regions. The structure lives at configurable Nether coordinates (default X 9728, Z 9712, see `purgatoryX`,
   `purgatoryZ`) and is only placed on chunks **generated after you enable it**, so use a fresh world or a fresh Nether region.
   Adjust `purgatoryX`, `purgatoryZ` (rounded down to a multiple of 16) and `purgatoryZoneRadius` (default 1500) **before** the first start with Purgatory enabled:
   the first time Purgatory is enabled in a world these three values are locked into the world file `endermans-null-purgatory.json`
   and later config edits no longer move it.
2. To disable it, run `/null config purgatoryEnabled false` (or edit `config/endermans-null.json` and run `/null config reload`).
3. Run `/null purgatory`. It prints the entry point and a ready-to-use teleport command. Teleporting there generates the structure.
4. Fly or walk in, find JamatoP in his office (top of the hall) and right-click him to start the fight.

The zone around the structure is derived from the single `purgatoryZoneRadius` (full anomaly up to 1/6 of it, biome margin about 1/16,
vanilla-mob cleanup margin 1/5).

Boss tuning in the config: `jamatoWaveSize` (guards per wave, default 4), `jamatoBarrageScale` (multiplier of the pauses between cannon salvos,
default 1.0). All other fight numbers live in `JamatoParams.java`.

Other options: `purgatoryNoVanillaMobs` (default true: removes vanilla hostile mobs inside and around the structure), `bossHealth`
(default 400), `guardCap` (default 10), `guardSpawnSeconds` (default 4). Commands: `/null jamato status|kill|respawn`.

### Rebuilding the structure data
`tools/convert.py` turns the schematic into `purgatory.bin` and `purgatory_layout.json` (office, cell, arena, glass floor, roof level that the
mod reads at runtime). Put marker blocks into the schematic and the layout follows it, nothing in the code needs editing:
`command_block` = where JamatoP stands in the office, `chain_command_block` = where players are teleported before the floor breaks,
`repeating_command_block` = arena centre, two `structure_block`s = opposite corners of the glass floor placed one block above it.
Markers are replaced by air; missing markers keep the defaults from `tools/layout.py`.

### Known limitations
The tunnel out of the office is sealed (no schematic for it), lighting inside the structure is not recalculated, and the fight is hard for a
solo player.



## Portal Strike
Next to the "Call Null" button there is a Pearls / Portals switch (changes the button colour and behaviour, works in any dimension). In Portals mode lit Nether portals (4x5 with an obsidian frame) open around you, each releasing 1-3 warriors from the army (from any dimension, unloaded chunks included). The portals stay.


## GUI
Refreshed menu styling: frames with an inner line, double ring with markers, section headers with an accent line, corner ornaments.


## Group aggro
Soldiers and Generals fight as a group. A warrior that gets hit hits back (every behavior except Pacifist), and switches to whoever is hitting him if his current enemy is farther away. Warriors with no target help the rest of the army: they take whoever attacked a squadmate or the owner, or an enemy mob/player a squadmate is fighting, preferring the enemy with the fewest warriors already on it. Dead, far or long-unseen targets are dropped and the next one is picked at once. Passive and Hold units only defend themselves. Range: `assistRange` (default 24).

## Weapons: Orbital Wither Cannon
New Weapons tab. Look at a block and press Fire: one volley of the wither nuke (1296 blue wither skulls, the same 144 x 9 motion pattern as the original datapack) appears at a single point 70 blocks above the target and falls like a funnel. The shot uses the whole charge; it recharges by itself, but only while you are near your Null Chest (`cannonRechargeNeedsBase`, `cannonBaseRadius`, `cannonRechargeSeconds`). Works in every dimension and hits everything, including you and your army. Coordinates mode: type X Y Z and press Fire (the target area must be loaded). Options: `cannonEnabled`, `cannonHeight`, `cannonRange`, `cannonManualRange`.

## Weapons: Minecart bombing
Second button in the Weapons tab (same Look / Coordinates aiming as the cannon). Around the target, high in the sky, Null portals open one after another (a ring of up to `bombRadius` blocks, `bombHeight` above the target); TNT minecarts roll out of each portal and explode when they land (vanilla TNT minecart: the higher and faster, the bigger the blast). The portals open one by one with a short delay and stay afterwards, like the call portals. It uses its own charge, recharges only near your Null Chest, works in every dimension and hits everything. Options: `bombEnabled`, `bombRechargeSeconds`, `bombPortals`, `bombCartsPerPortal`, `bombCartInterval`, `bombPortalInterval`, `bombRadius`, `bombHeight`.

## API for other mods (experimental)
Package `enderman21.nullarmy.api`: `NullApi` (read: `armyIdOf`, `getWarriors`, `getWarrior`, `getBase`; orders: `follow`, `hold`, `scatter`, `rest`, `guardAt`, `setBehavior`, `setGroup`, `attack`), `NullApiEvents` (`WARRIOR_DIED`, `ARMY_REBELLED`) and `WarriorInfo`. Server side only, main thread. Orders go through an army id plus warrior UUIDs, never touch Commanders, Guards or the Boss, and are rate limited (`apiEnabled`, `apiOrdersPerSecond`). The signatures can change between versions.

## Hired Wraiths rebel
If the Totem of Null is lost, hired Wraiths (`/null summon <n> wraith`) no longer die with the army: they rebel and raid around their camp like a rebelled army (`rebelsAttackPlayers`). Getting the totem back ends the rebellion.

## Critical hits
Null warriors now land critical hits (+50% damage, crit particles and sound): they jump just before the strike and hit while falling, like a player. Maces keep their own smash mechanic. Config: critHits.


## Generals' firework crossbows
Misc tab: switch "Generals' crossbows" (off by default, per army). When on, Generals draw a crossbow and fire a salvo of two black firework rockets at targets 8-28 blocks away.

- **Stealth (Move tab).** Four buttons under Formation: Sneak (the army crouches), Ambush (invisible, armor stays on), Full (invisible, armor and weapons taken off) and Reveal (the warriors drink milk, become visible and put their gear back on). Orders, formations and following keep working. In Full a warrior reveals himself when he is hurt or his target is close. Wraiths and the Commander are not affected.
- **Commander.** A fifth switch in his tab, "Whisper: to chat", repeats his reports in chat as a vanilla whisper (`_________ whispers to you: ...`). His terminal now has a purple NULL look.
- Generals, Wraiths and Commanders turn to face their target before shooting or throwing a pearl, and fight with swords on the ground (maces only in the air).

- **Null Chest (base).** Press "Get Null Chest" in the Misc tab and place the chest anywhere: it becomes the army base. It is a real chest, opens like any chest, and can be broken (the base is simply removed, nothing is lost). Soldiers in Rest mode gather around it. It replaces the old barrel storage; placing a new one moves the base, and one army has one base.
- **Hauling.** When the army has a Null Chest within 48 blocks, idle soldiers (following you or resting) pick up loot lying on the ground and carry it to the chest. Soldiers also open doors now. Both can be tuned in the config (`lootHauling`, `haulRange`).
- **Groups.** The army now has 8 groups (the "Orders" row at the top of the menu: All, 1-8). Pick a group there and press Rename to give it a name (up to 16 characters). In the Misc list click the number box of a warrior to cycle his group (Shift+click goes back), and "Free -> N" puts every warrior without a group into the selected one. Orders, stealth and calls go to the selected group.
- Only one Null Chest per army: you cannot get or place a second one while the first still stands.

## Null Chest window
Right-click your own Null Chest to open the Stronghold window (tabs: Overview, Storage, Groups; button "Open chest" opens the plain chest). Shift + right click opens the plain chest directly.

The Null Chest is its own block (looks and sounds like a barrel, 54 slots). Old chests placed in v1.60-v1.65 keep working as bases.

## Work posts
In the Null Chest window, tab "Work", get the **Farm Post** (looks like a vanilla composter) or the **Build Post** (cartography table). Place a post where the work should happen and right-click it: set the radius (the work area is a square around the post, its border is shown with particles for a couple of seconds whenever it changes) and tick which groups work there. A group can work at several posts, a post can serve several groups, and a group works at the nearest post that has work.
- **Farm:** ripe crops (wheat, carrots, potatoes, beetroots) are harvested and replanted; prepare the farmland yourself.
- **Build Post (cartography table):** builds a schematic layer by layer. Put `.nbt` (vanilla structure) or `.schem` (Sponge) files into `.minecraft/schematics`; the post window lists them and uploads the picked file to the server. Set rotation (90 degree steps) and shift of the building corner relative to the post, press Outline to see the bounding box, then Start. Units of the chosen groups place blocks from where they stand (no walking) as long as the post is within `maxUnitBuildingRange`; materials are taken from the Null Chest storage and the window shows what is missing. Blocks that have no item (water, fire) and blocks that cannot be replaced are skipped; grass and leaves are replaced. Config: maxUnitBuildingRange, buildIntervalTicks, maxSchematicVolume, maxSchematicKb.
All drops go straight into the Null Chest. Combat interrupts work. The post window shows a status line explaining why a post is idle. Config: groupWork, workMaxRadius.

## Extra storage
Tab "Storage" in the Null Chest window has a radius control: ordinary chests and barrels within that radius (square, border shown with particles when you change it) count as part of the army's storage. Config: storageMaxRadius.

## Hotkeys
Unbound by default (Controls > Enderman's Null): Call Null (everyone / 1 / 5 / 10 units), next army behavior (cycles in a loop), call the Commander. Call hotkeys use the group and pearls/portals mode last selected in the menu.

## Command rods
Hold the left mouse button on a command in the menu (Call Null, formation, army behavior, Commander) to receive a single-use fishing rod named after it. Right-click with it to run the command once; the rod breaks right after, so it cannot be repaired or reused. Only its owner can use it. A short click still runs the command as usual.
