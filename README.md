<h1 align="center">Delirium Physics in Minecraft</h1>

<p align="center">
  <b>Active ragdolls for Minecraft’s humanoid mobs</b><br>
  <sub>Mobs stumble, brace and catch ledges. Choose one JAR for NeoForge 1.21.1 or Forge 1.20.1.</sub>
</p>

<p align="center">
  <a href="https://github.com/SpringBridgee/Delirium-physics-in-Minecraft/releases"><img src="https://img.shields.io/github/v/release/SpringBridgee/Delirium-physics-in-Minecraft?label=release&color=2ea44f" alt="Latest release"></a>
  <a href="https://github.com/SpringBridgee/Delirium-physics-in-Minecraft/releases/tag/v0.4.3-neoforge-1.21.1"><img src="https://img.shields.io/badge/NeoForge-1.21.1-e04e14" alt="NeoForge 1.21.1"></a>
  <a href="https://github.com/SpringBridgee/Delirium-physics-in-Minecraft/releases/tag/v0.4.3"><img src="https://img.shields.io/badge/Forge-1.20.1-40597d" alt="Forge 1.20.1"></a>
  <img src="https://img.shields.io/badge/Windows-x64-0078d4" alt="Windows x64">
  <a href="LICENSE"><img src="https://img.shields.io/github/license/SpringBridgee/Delirium-physics-in-Minecraft?color=blue" alt="License"></a>
</p>

<p align="center">
  <a href="https://github.com/SpringBridgee/Delirium-physics-in-Minecraft/releases/download/v0.4.3-neoforge-1.21.1/active-ragdoll-neoforge-1.21.1-0.4.3.jar"><b>Download for NeoForge 1.21.1</b></a>
  &nbsp;·&nbsp; <a href="https://github.com/SpringBridgee/Delirium-physics-in-Minecraft/releases/download/v0.4.3/active-ragdoll-forge-0.4.3.jar"><b>Download for Forge 1.20.1</b></a>
  &nbsp;·&nbsp; <a href="https://www.curseforge.com/minecraft/mc-mods/delirium-physics">CurseForge</a>
  &nbsp;·&nbsp; <a href="https://github.com/SpringBridgee/Delirium-physics-in-Minecraft/blob/1.21.1/docs/install.md"><b>NeoForge install guide</b></a>
  &nbsp;·&nbsp; <a href="docs/install.md"><b>Forge install guide</b></a>
  &nbsp;·&nbsp; <a href="#status">What works</a>
  &nbsp;·&nbsp; <a href="README.zh-CN.md">中文说明</a>
</p>

> **0.4.3** adds physical adult cows and six motion-captured get-ups. Use the zombie button on the pause screen to preview the model and adjust each integration.

| Minecraft | Loader | Java | Source branch | Windows x64 download |
| --- | --- | --- | --- | --- |
| 1.21.1 | NeoForge 21.1.262+ | 21 | [`1.21.1`](https://github.com/SpringBridgee/Delirium-physics-in-Minecraft/tree/1.21.1) | [NeoForge 0.4.3 JAR](https://github.com/SpringBridgee/Delirium-physics-in-Minecraft/releases/download/v0.4.3-neoforge-1.21.1/active-ragdoll-neoforge-1.21.1-0.4.3.jar) |
| 1.20.1 | Forge 47.2+ | 17 | [`main`](https://github.com/SpringBridgee/Delirium-physics-in-Minecraft/tree/main) | [Forge 0.4.3 JAR](https://github.com/SpringBridgee/Delirium-physics-in-Minecraft/releases/download/v0.4.3/active-ragdoll-forge-0.4.3.jar) |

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

<p align="center"><sub>With <a href="https://www.curseforge.com/minecraft/mc-mods/timeless-and-classics-zero">TACZ</a> installed, the body reacts to the weapon and the part hit, even on the ground.</sub></p>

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

[Delirium Physics](https://github.com/PVCPC/delirium-physics) brings Euphoria-style character physics to Minecraft. A mob can brace after a shove, catch an edge as it falls, or get back up after an explosion. Forge also offers animated locomotion with a handoff to physics on impact.

> [!IMPORTANT]
> **Put [active-ragdoll-forge-0.4.3.jar](https://github.com/SpringBridgee/Delirium-physics-in-Minecraft/releases/download/v0.4.3/active-ragdoll-forge-0.4.3.jar) in your instance’s `mods/` folder and launch Forge.** The mod unpacks and verifies the bundled physics engine offline. If you’re upgrading, remove the old Active Ragdoll JAR first. Keep your settings and local data. For multiplayer, install the same JAR on the server and every client.

> [!NOTE]
> **This project is almost 100% written by AI** ([Claude Code](https://claude.com/claude-code) and Codex). The author
> doesn't program: they decide what it should do, test it in the game and report back. Expect rough edges.
> If you can code, help is very welcome: pull requests for fixes, cleanups or new features are gladly accepted.

## Status

[Forge 0.4.3 changelog](CHANGELOG.md#forge-1201-v043) · [Installation and upgrades](docs/install.md) · [All releases](https://github.com/SpringBridgee/Delirium-physics-in-Minecraft/releases)

Minecraft Java 1.20.1 · Forge 47.2+ · 64-bit Java 17 · Windows x64 · x86-64-v3 CPU (including AVX2 and FMA). The details below cover Forge 1.20.1, tested mainly on headless servers. [NeoForge 1.21.1 guide](https://github.com/SpringBridgee/Delirium-physics-in-Minecraft/tree/1.21.1)

- **Physical drops** roll, collide and stack in a Rapier simulation. Choose ragdoll equipment or all drops and collect them by touch or with Use.
- **Swimming** adapts to water depth and body size. Mobs can turn their heads, attack and use crossbows during a stroke. Blood spreads and fades on the water.
- **Corpse equipment** keeps durability, enchantments and stains. Each hand has a 92% chance to release its stack with momentum shortly after death in new worlds. Right-click to loot the remaining gear one stack at a time. Vanishing still applies. Natural expiry clears unclaimed items by default. Set `expiredEquipment = "DROP"` in the world's `serverconfig/activeragdoll-equipment-server.toml` to release them. Manual `/ragdoll clear` releases remaining gear.
- Standing balance and stumbling; pushes, shoves and bumps; players walking into a body push it with theirs
- Hit reactions where you hit (fists, weapons), arrows that stay in the body with bleeding, explosions
- Forge continuous bleeding is enabled by default in new configurations. Disable it from the in-world mod menu or set `continuousBleeding = false` in the world’s `serverconfig/activeragdoll-server.toml`. Ordinary wounds then bleed for about 10–30 seconds and severed wounds for up to 45 seconds. Gravity drives surface trails up to one block long, stains clothing and armor, and feeds bounded ground pools. Wound timers and body/item stains are saved with the entity. Ground stains still use the client’s cleanup rules.
- Skeletons, strays and wither skeletons use black impact scars and bone debris matching their vanilla texture colors. Enable Skeleton Blood in the in-world mod menu or set `skeletonBlood = true` in the same server config to give new wounds the standard blood effects.
- [Six CMU motions](docs/dev.md#get-up-clips) cover face-down, face-up and side starts. A mob hit while rising can take a step to keep its balance.
- [Corpse leads](docs/corpse-leads.md) attach to individual body segments for dragging or suspension from fences. Fence ties survive chunk reload.
- On Forge, the bundled [Delirium SDK](native-patches/README.md) lets hard impacts with walls or the floor injure living ragdolls. A single landing is charged once across physics and vanilla fall damage.
- Forge has independent switches for explosion, blade and high-speed impact dismemberment. Collision and blast marks use the damage dealt to determine their size and density.
- The Forge Gravity Gun grabs the limb under the crosshair from up to 24 blocks away while Use is held. The grab point follows the aim with a damped pull. Swing and release to fling the body, or press Attack during the grip for a stronger push. Find it in Tools & Utilities or use `/give @s activeragdoll:gravity_gun`.
- Bracing against blocks while stumbling, grabbing and hanging from ledges while falling
- Bodies (dummies, living zombies, corpses) colliding with each other by body part
- Baby zombies have their own Delirium fit, with smaller limbs and the vanilla head proportions
- Physical walking turns with the path and adjusts foot placement on shallow terrain changes
- Limbs drawn as smooth bending meshes; held items and armour follow the physical body
- [Timeless and Classics Zero](https://www.curseforge.com/minecraft/mc-mods/timeless-and-classics-zero) (TACZ) adds weapon-specific reactions and shotgun volleys. Bullets can strike individual body parts on a prone target.
- **Skeletons** get the same body (thin limbs on their own skin), and draw their bow physically: both
  arms rise toward the target with the hands meeting in front, while the trunk stays with the balancer (no animation)
- Grounded mobs can turn toward a target and archers can strafe while aiming

## Known limits

- The standalone and local profiles can differ in proportions, impact reactions and recovery. Large turns may take several steps.
- Forge supports zombies, skeletons and their variants, piglins, illagers and adult cows. In-game coverage is limited for some mobs and Hundred Years War combinations. Gun tests use TACZ 1.2.0.
- Fabric 0.3.1 predates standalone support, skeletons and TACZ integration.

## Playing

Enter a world. On a fresh install, look for `Delirium Physics 100 ready (standalone` in `logs/latest.log`. This profile uses the [open no-game 0.9.3 data](native-patches/standalone/README.md) and built-in get-up poses. A complete local export still takes priority by default. See the [install guide](docs/install.md) to switch profiles.

With command permissions, use `/ragdoll` to spawn a dummy, `/ragdoll shove [strength]` to push nearby bodies and `/ragdoll clear` to remove loaded ragdolls and release their equipment.

## Developing

- The [developer guide](docs/dev.md) covers builds, testing, code layout and project conventions.
- [Optional local physics data](docs/data-setup.md) explains the files used by the local profile.

## Licence

The code is licensed under [GPL-3.0-only](LICENSE). See [THIRD_PARTY.md](THIRD_PARTY.md) for the separate CMU motion data terms and other third-party notices.
Not affiliated with or endorsed by Rockstar Games, Take-Two Interactive, NaturalMotion, Mojang or Microsoft.
