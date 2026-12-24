# Placement Tweaks

Bedrock-like block placement for Minecraft (Fabric, client side). At the edge of a block you can place the next one in
front of you, below you or above you without aiming at its side. Hold the button to build a row, a bridge or a wall.

State on 24 Dec 2026: a prototype for Minecraft 26.4.1. It has been checked outside the game only (see
[REVIEW.md](REVIEW.md)); there is no release.

It takes the place of Reacharound and does not run beside it. The first start takes over the settings in
`config/reacharound.json`. Rows held with the button wait while Accurate Block Placement is switched on.

## Where it comes from

- **[Reacharound](https://github.com/spAnser/reacharound)** by spAnser, version 1.4.2. Placement Tweaks is a changed version
  of it: the settings screen, the crosshair mark and the outline are still mostly Reacharound's code.
- **[Quark](https://github.com/VazkiiMods/Quark)** by Vazkii, from which Reacharound's core was ported.
- **Changed by Hiveko** (2026): aiming in third person with Leawind's Third Person; rows, bridges, corners, slabs and
  walls while the button is held; working together with Axiom; the name.

[Accurate Block Placement Reborn](https://github.com/KadTheHunter/AccurateBlockPlacement-Reborn) has a similar feature.
None of its code is in here.

spAnser and Vazkii have nothing to do with this version. Please report problems here, not to them.

## License

[Creative Commons Attribution-NonCommercial-ShareAlike 3.0](LICENSE.md), the license of Reacharound and Quark.
