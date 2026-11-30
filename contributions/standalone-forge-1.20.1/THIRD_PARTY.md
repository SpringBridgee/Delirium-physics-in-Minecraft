# Licences and credits

## This mod

The mod (`active-ragdoll-<version>.jar`) and the tools in this repository are licensed under the **GNU General Public
License version 3 only** (GPL-3.0-only), see [LICENSE](LICENSE). The source of every release is this repository's tag
of that version.

## Delirium

The mod drives **Delirium Physics** by PVCPC (https://github.com/PVCPC/delirium-physics), GPL-3.0-only, through its C
SDK (`delirium_physics.dll`) loaded at run time with JNA. `tools/getup-export` links Delirium's `delirium` and
`delirium-data` crates.

The `delirium_physics.dll` in this mod's releases is Delirium **0.9.3 with one patch**, the numbers file
(`nm_export_numbers`, and `nm_unlock` reading a numbers file). Its source: the `feat/numbers-file` branch of
https://github.com/SpringBridgee/delirium-physics. Delirium is a reverse-engineered port of NaturalMotion's Euphoria as
it runs in GTA IV; see its own README.

## Fabric and JNA

- **Fabric Loader** and **Fabric API** (https://fabricmc.net), Apache License 2.0
- **JNA** (https://github.com/java-native-access/jna), Apache License 2.0 / LGPL 2.1; the copy that comes with
  Minecraft is used

## Games

- **Grand Theft Auto IV** is Rockstar Games'. No files of it, and nothing made from them, come with this mod: every
  file Delirium needs is exported or read from your own copy, on your computer, and must not be shared.
- **Minecraft** is Mojang's and Microsoft's.
- NaturalMotion and euphoria are NaturalMotion's.

This mod and Delirium aren't affiliated with or endorsed by Rockstar Games, Take-Two Interactive, NaturalMotion,
Mojang or Microsoft.
