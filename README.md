<h1 align="center">Delirium Physics in Minecraft</h1>

<p align="center">
  <b>GTA IV's Euphoria physics for Minecraft's mobs.</b><br>
  <sub>Bodies driven by muscles, not animations: they balance, stagger, grab ledges and fall on their own.</sub>
</p>

<p align="center">
  <a href="https://github.com/SpringBridgee/Delirium-physics-in-Minecraft/releases/latest"><img src="https://img.shields.io/github/v/release/SpringBridgee/Delirium-physics-in-Minecraft?label=release&color=2ea44f" alt="Latest release"></a>
  <img src="https://img.shields.io/badge/Minecraft-1.20.1-62b47a" alt="Minecraft 1.20.1">
  <img src="https://img.shields.io/badge/Forge-47.2%2B-e04e14" alt="Forge 47.2+">
  <img src="https://img.shields.io/badge/Windows-x64-0078d4" alt="Windows x64">
  <a href="LICENSE"><img src="https://img.shields.io/github/license/SpringBridgee/Delirium-physics-in-Minecraft?color=blue" alt="License"></a>
</p>

<p align="center">
  <a href="https://github.com/SpringBridgee/Delirium-physics-in-Minecraft/releases/latest"><b>Download</b></a>
  &nbsp;·&nbsp; <a href="docs/install.md"><b>Install guide</b></a>
  &nbsp;·&nbsp; <a href="#status">What works</a>
  &nbsp;·&nbsp; <a href="README.zh-CN.md">中文说明</a>
</p>

<p align="center">
  <img src="docs/media/hero.gif" width="640" alt="A zombie pushed off a wall grabs the edge, hangs on, then drops and lands">
  <br>
  <sub>Pushed off a wall, it reaches for the edge, hangs on, lets go. Not one frame of it is animated.</sub>
</p>

<table>
  <tr>
    <td width="50%" align="center" valign="top">
      <img src="docs/media/arrows.gif" width="100%" alt="A zombie hit by arrows staggers and fights to stay up">
      <br><b>Hit where it hurts</b>
      <br><sub>Each arrow pushes the part it strikes. It staggers, fights to stay up, and the arrows stay in.</sub>
    </td>
    <td width="50%" align="center" valign="top">
      <img src="docs/media/stairs.gif" width="100%" alt="A zombie shot at the top of the stairs tumbles down them">
      <br><b>Down the stairs</b>
      <br><sub>Shot at the top, it loses its footing and tumbles down every step.</sub>
    </td>
  </tr>
</table>

<h3 align="center">Guns</h3>

<p align="center"><sub>With <a href="https://www.curseforge.com/minecraft/mc-mods/timeless-and-classics-zero">TACZ</a> (optional add-on): GTA IV's own reaction for each gun type, headshots on the head, and a body on the ground can still be hit.</sub></p>

<table>
  <tr>
    <td width="33%" align="center" valign="top"><img src="docs/media/shotgun.gif" width="100%" alt="Shotgun"><br><sub><b>Shotgun</b></sub></td>
    <td width="33%" align="center" valign="top"><img src="docs/media/rifle.gif" width="100%" alt="Rifle"><br><sub><b>Rifle</b></sub></td>
    <td width="33%" align="center" valign="top"><img src="docs/media/pistol.gif" width="100%" alt="Pistol"><br><sub><b>Pistol</b></sub></td>
  </tr>
</table>

<p align="center"><sub><b>More</b></sub></p>

<table>
  <tr>
    <td width="25%" align="center" valign="top"><img src="docs/media/shove.gif" width="100%" alt="Shove"><br><sub>Shove</sub></td>
    <td width="25%" align="center" valign="top"><img src="docs/media/fire.gif" width="100%" alt="Fire"><br><sub>Fire</sub></td>
    <td width="25%" align="center" valign="top"><img src="docs/media/tnt.gif" width="100%" alt="TNT"><br><sub>TNT</sub></td>
    <td width="25%" align="center" valign="top"><img src="docs/media/golem.gif" width="100%" alt="Iron golem"><br><sub>Iron golem</sub></td>
  </tr>
</table>

<p align="center"><sub>All clips recorded in game; only cut and scaled down.</sub></p>

---

Active ragdolls for Minecraft's humanoid mobs, driven by [Delirium Physics](https://github.com/PVCPC/delirium-physics)
(a port of the Euphoria character physics as it runs in GTA IV). The body isn't animated: its muscles keep it standing,
so a zombie balances, stumbles, braces, grabs a ledge, falls and gets back up on its own when you push it, hit it,
shoot it with an arrow or blow it up.

> [!IMPORTANT]
> **You need your own copy of Grand Theft Auto IV: The Complete Edition for PC** (Steam, version 1.2.0.59). Delirium
> reads its numbers and the character from your game. Nothing of GTA IV comes with this mod, and the files you export
> from your game are for your computer only: never share them.

> [!NOTE]
> **This project is almost 100% written by AI** ([Claude Code](https://claude.com/claude-code) and Codex). The author
> doesn't program: they decide what it should do, test it in the game and report back. Expect rough edges.
> If you can code, help is very welcome: pull requests for fixes, cleanups or new features are gladly accepted.

## Status

[Forge v0.3.9 changelog](CHANGELOG.md#forge-v039)

Early and experimental. Minecraft 1.20.1 on Forge (0.3.9) or Fabric (0.3.1), Windows x64 only.

What works (checked by headless tests; in-game feel still being tried out):

- Standing balance and stumbling; pushes, shoves and bumps; players walking into a body push it with theirs
- Hit reactions where you hit (fists, weapons), arrows that stay in the body with bleeding, explosions
- Forge continuous bleeding is enabled by default in new configurations. Disable it from the in-world mod menu or set `continuousBleeding = false` in the world’s `serverconfig/activeragdoll-server.toml`. Ordinary wounds then bleed for about 10–30 seconds and severed wounds for up to 45 seconds. Gravity drives surface trails up to one block long, stains clothing and armor, and feeds bounded ground pools. Wound timers and body/item stains are saved with the entity. Ground stains still use the client’s cleanup rules.
- Forge corpse equipment: armor and held items remain on the ragdoll instead of rolling equipment drops. Right-click to take one equipped stack, preferring the targeted body region, then the remaining slots. Durability, enchantments and blood tags are preserved. A full inventory drops overflow at the player; corpse expiry releases unclaimed equipment. Vanishing still applies. Leads and offhand interactions are reserved and do not loot.
- Skeletons, strays and wither skeletons use black impact scars and bone debris matching their vanilla texture colors. Enable Skeleton Blood in the in-world mod menu or set `skeletonBlood = true` in the same server config to give new wounds the standard blood effects.
- Death into a ragdoll corpse; GTA IV's own get-up from the front or the back
- [Corpse leads](docs/corpse-leads.md) attach to individual body segments for dragging or suspension from fences. Fence ties survive chunk reload.
- On Forge, fast physical impacts with walls or the floor can injure living ragdolls and use the updated [Delirium SDK](native-patches/README.md). A single landing is charged once across physics and vanilla fall damage.
- Forge has independent switches for explosion, blade and high-speed impact dismemberment. Collision and blast marks use the damage dealt to determine their size and density.
- The Forge Gravity Gun grabs the limb under the crosshair from up to 24 blocks away while Use is held. The grab point follows the aim with a damped pull. Swing and release to fling the body, or press Attack during the grip for a stronger push. Find it in Tools & Utilities or use `/give @s activeragdoll:gravity_gun`.
- Bracing against blocks while stumbling, grabbing and hanging from ledges while falling
- Bodies (dummies, living zombies, corpses) colliding with each other by body part
- Baby zombies have their own Delirium fit, with smaller limbs and the vanilla head proportions
- Physical walking turns with the path and adjusts foot placement on shallow terrain changes
- Limbs drawn as smooth bending meshes; held items and armour follow the physical body
- Runs from a small numbers file once exported, so the GTA IV install can go (see [docs/install.md](docs/install.md))
- Forge only: guns from [Timeless and Classics Zero](https://www.curseforge.com/minecraft/mc-mods/timeless-and-classics-zero)
  (TACZ, optional) get GTA IV's own weapon reactions by gun type (pistol, SMG, rifle, sniper rifle), a shotgun's
  pellets land as one blast, headshots hit the head, and a body lying on the ground can still be shot
- Forge only: **skeletons** get the same body (thin limbs on their own skin), and draw their bow physically: both
  arms rise toward the target with the hands meeting in front, while the trunk stays with the balancer (no animation)
- Forge only: grounded mobs can turn toward a target and archers can strafe while aiming

Not yet / known issues:

- Large turns can still take several steps, especially when the target is behind the body
- Forge also supports husks, drowned, strays, wither skeletons, piglins, piglin brutes, zombified piglins, pillagers, vindicators, and evokers. In-game testing has focused on regular zombies and skeletons. The other listed mobs have had limited in-game testing and their ragdoll support is experimental.
- Fabric is behind Forge: no skeletons and no TACZ there; new features land on Forge first
- A hit zombie often clutches its neck (GTA IV's reach-for-wound reaction): may be toned down
- Walking into a ragdoll pushes it like a bulldozer
- The TACZ reactions are tuned headlessly and with TACZ 1.2.0 only; in-game feel still being tried out
- Ready in the SDK but not wired up yet: catching yourself on a fall, high falls, flinching, tackles, vehicle hits
  (minecarts, boats), the player's own bump reaction
- One headless test (`standingWoundedZombieCanStepAfterAHeadHit`) sometimes fails in the full suite with a
  release-profile SDK build; the dev-profile build passes

## Playing

For Forge singleplayer, put the release JAR in `mods` and the matching Windows x64 Delirium SDK
(`delirium_physics.dll`) in `config/activeragdoll`. Enter a world and click `/ragdoll-export` in chat.
Paste the path to the folder that directly contains `GTAIV.exe` and press Enter. See the
[installation guide](docs/install.md) for the files and setup steps.

After a successful export, the mod runs from the files on your computer. Keep the data exported from your own GTA IV
installation for local use.

In game: `/ragdoll` puts a test dummy in front of you, `/ragdoll shove [strength]` shoves the bodies near you,
`/ragdoll clear` removes them.

## Developing

- [docs/dev.md](docs/dev.md): building, tests, the code's layout and the conventions learned the hard way
- [docs/data-setup.md](docs/data-setup.md): what's read from GTA IV and what each file is for

## Licence

GPL-3.0-only, see [LICENSE](LICENSE). Delirium, Fabric, Forge, JNA and the games: [THIRD_PARTY.md](THIRD_PARTY.md).
Not affiliated with or endorsed by Rockstar Games, Take-Two Interactive, NaturalMotion, Mojang or Microsoft.

- Death hand release: each held stack independently has a 92% chance in new configurations to drop from the hand's current pose with its momentum shortly after death. Otherwise it stays available for corpse looting. Configure `heldItemReleaseChance` (0–1) in the world serverconfig `activeragdoll-equipment-server.toml`. Armor remains on the corpse.
