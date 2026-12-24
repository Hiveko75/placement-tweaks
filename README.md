# Placement Tweaks

Bedrock-like block placement for Minecraft (Fabric, client side). At the edge of a block you can place the next one in
front of you, below you or above you without aiming at its side. Hold the button to build a row, a bridge or a wall.

## Holding the button

- **Full blocks and slabs** build rows, bridges, floors and walls, and stay on the surface you started on.
  - On the ground a hold draws straight lines. The first two blocks set the direction, and a round sweep stays straight.
    Sweep back with the crosshair in front of the line for the next line. While you walk, the blocks follow the crosshair.
  - In flight the line keeps the direction you started in, also diagonal, even if you turn on the way. Release the button
    for a new direction.
  - At an edge, stand still and turn the view to build along it, then line by line outwards.
- **Every other block** (stairs, fences, panes, torches, carpets) is placed as soon as the crosshair reaches a new spot. It
  never goes on the side of a block from the same hold, except when you walk backwards, fly back or jump up. On one spot you
  get one block: for a second candle or layer of snow, click again.
- **Tools, buckets, armor stands, item frames and spawn eggs** are used once on each block. Each group has its own switch.
- Chests, doors, levers and other blocks that react to a click are left alone while the crosshair passes over them. Sneak to
  place on them. When your click opens a door, the rest of that hold does not touch what is behind it.
- **Fast block breaking** takes away the pause between two blocks while Attack is held. It is off by default, and a key for
  switching it can be set in Controls.

State on 24 Dec 2026: a prototype for Minecraft 26.4.1. It has been checked outside the game only (see
[REVIEW.md](REVIEW.md)); there is no release.

It takes the place of Reacharound and does not run beside it. The first start takes over the settings in
`config/reacharound.json`. A settings file that is damaged is kept as `placement-tweaks.json.damaged`, and the mod starts with
the defaults.

Accurate Block Placement is not needed beside it. If it is installed and switched on, the rows and the
fast placement of Placement Tweaks wait.

With Axiom, both also wait while Fast Place, Angel Placement, Replace Mode, Force Place, Tinker, Infinite Reach, a symmetry or a
builder tool is on. Bulldozer, No Clip, No Updates and Phantom change nothing for them. The rule about doors holds for Axiom's
Fast Place and Angel Placement too.

## Where it comes from

- **[Reacharound](https://github.com/spAnser/reacharound)** by spAnser, version 1.4.2. Placement Tweaks is a changed version
  of it: the settings screen, the crosshair mark and the outline are still mostly Reacharound's code.
- **[Quark](https://github.com/VazkiiMods/Quark)** by Vazkii, from which Reacharound's core was ported.
- **Changed by Hiveko** (2026): aiming in third person with Leawind's Third Person; rows, bridges, corners, slabs and
  walls while the button is held; working together with Axiom; the name.

[Accurate Block Placement Reborn](https://github.com/KadTheHunter/AccurateBlockPlacement-Reborn) has similar features, and it
is where the idea of placing on every new spot comes from. None of its code is in here.

spAnser and Vazkii have nothing to do with this version. Please report problems here, not to them.

## License

[Creative Commons Attribution-NonCommercial-ShareAlike 3.0](LICENSE.md), the license of Reacharound and Quark.
