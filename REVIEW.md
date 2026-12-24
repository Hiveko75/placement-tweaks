> 24 Dec 2026: the mod is called **Placement Tweaks** now (id `placement-tweaks`, package `io.github.hiveko.placementtweaks`).
> The text below is from before the rename. There, "Reacharound" is this mod, except where it says "original Reacharound",
> and `-Dreacharound.trace` is now `-Dplacement-tweaks.trace`.

# Flight over gaps, 26.4.1

The straight-line change stopped upright logs and basalt after one block over air. A side click would have
turned the block. In single-player, the line can now continue from a matching block placed during the same
hold. The normal placement code chooses a hit that keeps the axis. Servers still require a usable face.

On a 12-block flight at 0.35 blocks per tick, oak logs and basalt each went from one block to 13 straight
or 17 diagonally, including the connecting blocks. Stone and slab positions stayed the same as in 6dc0f97.
The tests also cover horizontal logs, returning to solid ground, an unrelated log, and simulated server rules.

CheckMotion passed 47,724 motion, 865 block, 98,025 fast placement and 69,137 controller assertions.
CheckHooks passed 71 Axiom menu assertions and both Leawind registration orders. These checks use the
26.4.1 game library in isolation. Live flights and multiplayer still need testing.

# Fast placement and fixes, 24 Dec 2026

New since e266280. Checked outside the game only.

1. **FastPlacement** covers what ContinuousPlacement does not build rows of. It starts with the game's own click, remembers the
   hits of every frame (at most 12) and uses them in the next tick, at most six times per tick. A cell is tried once. Blocks of
   the same hold are no support, except the last one after the player has moved a block away from it.
2. **InteractionGuard**: when the clicked block reacts (a door opens), the rest of that hold can only click the same block, and
   no mob or item frame. It runs before Axiom's hooks in `startUseItem`, and it also wraps `useItemOn`: Axiom's Fast Place sends
   several clicks within one call, and the second goes through the door that the first one opened. A click sent from inside
   another click, such as Convenience Tweaks' on the second door of a pair, is let through.
3. **Settings file**: a file that is cut off, empty or holds a wrong value no longer stops the game. It is kept as
   `placement-tweaks.json.damaged`. Saving writes a new file first and then swaps it in.
4. **Rows**: a diagonal step off a full block beside the row is treated like one off a double slab, and a lying log no longer
   takes an existing bend that it cannot use.
5. **Fast block breaking**, off by default. The pause after the first block of a click stays.

`checks/FastCheck.java` uses the game's shapes and rays with five frames per tick: nine kinds of blocks swept at three speeds,
swept away, held still, bridged backwards and stacked while jumping, eight blocks that react, the door case, every item group
switched on and off, both hands, a changed slot, a refilled hand, sand over air, and the mod switched off. Doors, pairs of doors
and trapdoors really open in it, also with Axiom's Fast Place rebuilt from reading 6.2.1. It passes 55,617 assertions, and the
older checks pass as before (47,724 motion, 865 block, 36,654 controller). All mixins were applied to the
classes of 26.4.1 in memory, and each hook is where it should be. The same was done together with
the hooks of Axiom 6.2.1 and of Convenience Tweaks' double doors, in both load orders. Accurate Block Placement and Leawind were
not part of this run.

# Reacharound prototype 4 for Minecraft 26.4.1

Local branch `test/bedrock-placement-26.4.1-v4` starts at 4db26fa with the full uncommitted prototype 3 source copied in first. Compare working files with the v3 folder. The two branch tips alone have identical code. No mod build, installation or launch for v4.

## Four follow-up fixes after review of 90A2F9A8D7

The previous source failed each of the four new controller probes in isolation. On this revision, CheckMotion and CheckHooks passed 85,314 assertions on 26.4.1 (47,724 motion, 865 block, 36,654 controller including 384 sweep scenarios, 71 Axiom menu). Both registration orders ran the Leawind pick hook before ours at all three returns. The existing JOML Unsafe and missing Leawind refmap warnings appeared again. No full pack launch, live network, gravity or gameplay checks.

1. For a side click made before the player reaches the support, the block below the new cell must be replaceable both when the click is remembered and while approaching. A hop onto a wall block over solid ground leaves sweeping available. Standing on the original support at click time and continuing an active bridge are unchanged. Tests cover a changing floor, direct and shifted starts, four directions, the reach limit, and bridging back onto land.
2. While turning from a double slab to lower slabs, the controller remembers the landing separately from the next step. Sneak or Attack clears the step. Movement can resume from the old height if the double slab is still present, close and within reach. Tests pause before and during the crossing, release without moving and check for stale height after flight, moving away or changing the landing.
3. On a straight step from an unusable face, the controller searches adjacent safe faces before falling back to the existing placement rules. The simulated server cases check the actual clicked neighbour, both turn directions, all four headings, predicted and crossed steps, a chest and recovery when a safe face becomes available.
4. For upright logs in singleplayer, a full side block can connect a corner without being clicked. The hit still preserves the vertical axis. Tests check both axes, both sides together, no side, and a crafting table. Remote placement still needs a valid face. The motion grid also checks the physical backing face for every placement in bridgeCorners and diagonalExits.

## Seven corrections after the floor exit review

These changes follow the review of Reacharound-v4-exits-91D6E5CF43.txt. All checks below were isolated. We have no live results for this revision.

1. A side click from behind the lip or during a jump can start a bridge when the player stands on the clicked support or the first placed block. Flight or a successful sweep cancels the pending start. Tests cover direct and shifted starts from all four directions and landing on either slab half.
2. After Sneak or Attack, fresh movement can find an adjacent support even when the centre is already over air. If the previous support is too far away the controller checks usable neighbours and prefers one carrying the player. A stationary release alone places nothing. The delayed test also follows a player moving along the lip.
3. Walking an existing bridge now uses the same corner and support checks as leaving a floor. A diagonal can use a side block before placing underfoot. The tests cover backing up, stepping sideways and crossing while three requests are pending. The motion grid checks attachment faces during drift and retreat.
4. A partially completed bend remembers the original walking height. The controller test holds back the destination with a temporary obstruction after a slab merge. The motion grid allows only one placement, then waits up to four more ticks on the double slab before crossing. This simulates the slot limit independently of the server.
5. Delayed sweep hits still need the same face and plane, valid support, reach, visibility and collision checks. Each accepted hit can replay at the same aim and position. Live wall sweeps also count vertical movement. The controller tests translate the eye and target together to hold aim constant.
6. Only a usable face can serve as an existing bend. If the first bend cannot be placed, the other axis is tried. Tests include a chest, torch, mismatched slab, collision and two unusable sides.
7. The shifted ray fallback requires the player to be airborne. A grounded player above a lower slab row cannot force a step that way. The simulated jump tests now set upward velocity so the test player reports being airborne.

Walking off a raised floor or pillar still leaves a cell with solid ground immediately beneath it to ordinary placement. This rule governs starting a bridge from a floor. The behaviour of an already active bridge over ground is unchanged.

## Floor exits, previous v4

The previous corner revision missed a first step from (0.94, 0.94) to (1.05, 1.05) on the horizontal plane. It required a change on exactly one axis. A diagonal now uses one side block to connect the floor to the current foot cell. On a clear corner it uses the X step first, as in ordinary bridge movement. An existing side block can supply the bend.

The second failure occurred after sweeping two cells north. Together with the first click this filled the three outstanding requests. Crossing east from 0.90 to 1.05 before the reply lost the departure block. Walking now tracks the last support separately from per-tick movement. It checks the current foot and that support again before placing. Predictions still stop at three requests on foot. With only one slot the bend can go first. The handoff finishes once the destination has been placed, including when a predicted bend used the last slot just before crossing.

The original probes now give identical immediate and delayed straight paths and two adjacent steps in the diagonal case locally and with simulated replies. The expanded checks cover pauses, partial replies, collisions, existing sides, negative coordinates, stepping back, loss of support, changed cells, rejected placements, attacking, Sneak and release. A delayed placement can catch the player only while the support is close enough and the player is still at the floor height. This cannot guarantee protection from falls on a live server.

## Walking corners, previous v4 revision

The old prediction placed an extra block straight ahead on a north-to-east turn at 0.01 blocks per tick. The old support check still passed because the player had a block underfoot. Walking now projects one tick of horizontal movement, capped at one block. The fixed 0.53-block allowance is gone. The first deliberate click is unchanged. A turn after the prediction has already crossed the edge can still leave a block in place. Reacharound never removes it.

The one-tick change alone still produced an extra click after a delayed reply. While the three-request walking window is full, the controller now updates the feet position so that the wait does not become a long stride. On a level floor a shifted ray pointing along the old heading can no longer force a step. The jump fallback remains. If the centre crosses the lip on the first stride, the adjacent support just crossed supplies the face.

MotionCheck checks the exact L shape and support throughout 128 paths, covering all four headings, both turns, four speeds, two heights and an optional stop. ControllerCheck checks the ordered clicks for stone and lower slabs locally and with simulated replies. Other cases include leaving an earlier swept cell, an occupied step after a pillar, a conflicting ray and a first stride over the edge. Two earlier floor tests now check a wait followed by placement closer to the edge. The blocked slab test reaches the prediction threshold before removing the obstruction.

## Follow-up on the two open questions

**Axiom 6.2.1 context menu.** The Creative profile uses Hold for Use and Left Alt for Axiom. ContextMenuManager.open calls keyUse.setDown(false). That stopped all three original Hold cases. Minecraft's ToggleKeyMapping ignores the release in Toggle mode. Axiom's menu also leaves Gui.screen() empty. The old controller issued three placement attempts in three simulated menu ticks in each Toggle case.

Reacharound now reads ContextMenuManager.isActive(). Opening the menu ends the assisted gesture and discards queued targets. A fresh Use starts another gesture. The code leaves the player's toggle setting alone. The eight checks of walking, flying, sweeping and waiting for a reply in Hold and Toggle produced no placement attempts during the menu or from the old hold after closing it. A new gesture worked each time.

The test calls the installed Axiom manager's open and close methods with a test screen, mouse and client. It uses Minecraft's ToggleKeyMapping. A disposable JVM marks Axiom present and substitutes an empty list for the six other placement modes and symmetry. It does not exercise Axiom's whole event loop or draw its menu.

**Late server replies.** The previous controller lost cells in 46 of 168 stone sweep scenarios. For example, with the first click still pending, two sampled cells per tick and a four-tick acknowledgement delay, both walking and flying reached only four of the eight targeted cells. These are simulated reply delays. No live server timing was measured.

An established remote sweep can now keep up to 12 distinct pending cursor hits for up to 16 player ticks when the server window fills. This also covers a tick spent catching up. The controller checks the current surface, original support, target, reach, sight, collision and placement rules again. Each delayed step targets only its sampled cell. Releasing Use, opening the menu, a server refusal or interrupting the gesture discards the backlog. A full buffer, old samples, an invalid target or moving off the surface can still leave gaps. No request limit changed.

The revised controller matched the exact placement order in 384 scenarios. Tests used stone and lower slabs, on foot and in flight, with the first click pending or already confirmed. They traced either four diagonal cells or eight alternating steps across the same area, at one cell every two ticks, one per tick or two per tick. The tests used local play, fixed acknowledgement delays of 1, 2, 3, 4, 6 and 8 ticks, and uneven cumulative replies. Each run lasted 40 ticks including time on the last target. The tests also check interruption, changed supports, expiry, blocked cells and refusal.

## Corrections after the prototype 4 review

The original v4 failed all six new placement scenarios in the controller tests. I also reproduced the callback ordering problem by registering Reacharound first. The revised source passed those checks.

1. A side click now allows free flight along the clicked direction. The first successful sweep locks the plane at its current depth. A blocked attempt leaves flight free.
2. A flying sweep can reverse across occupied cells when the backing continues. Skipped cells spend no clicks and create no server requests. A missing support stops that sweep.
3. Both frame samples and live hits ignore side faces of blocks placed during this hold that differ from the selected face. This covers the start and earlier cells on all six surfaces. A fresh click starts a new set of positions.
4. After a sweep, movement alone can extend a flying row only when the crosshair misses. Motion while targeting a block or entity cannot trigger catch-up on the next miss.
5. Standing on the clicked support starts a walking bridge immediately. The later correction above also allows approaching the lip after the first click.
6. After a jump completes a double slab, the bridge starts with a lower slab. If that first step is obstructed, the controller still checks the landing as a double slab and can retry.
7. HeldUseMixin uses priority 1100 so its pick callback reads Leawind's result. The isolated order check covers both registration orders.

## What changed in v4

The first successful placement selects a backing face. Before a sweep, flying can move the row and its starting plane. Once a sweep places a block, top and bottom faces hold Y. A wall face holds X or Z. To change surface, release Use and start again. On a wall built one row at a time from above, each new row starts with a new click. A curved sweep across the ground can still leave an uneven perimeter.

The lock survives sideways movement, including flight. A sweep checks the backing on the original side even when the pointer touches another face. A vertical Reacharound start stays under held-use control and can continue on a matching upper or lower lip. This prevents a vanilla retry on the front face. A vertical lip does not use free flight prediction. The walked bridge handoff, horizontal reacharound and jump pillar remain separate actions.

Minecraft 26.4.1 calls `pick(float)` during a frame and again before key handling on a tick. The RETURN injection records block hits during an active gesture. It reuses Minecraft's pick and stores at most 12 current samples, merging consecutive hits on the same block face. Interaction runs only during held key handling. All samples share three placements per tick and the existing server limits. Current samples expire at the end of each tick except for the separate bounded list of delayed hits described above. Long straight flicks can still interpolate supported cells. A diagonal targets just the sampled cell. In flight, an intervening gap leaves placement to the movement path.

For comparison, the previous 26.4.1 clips showed protrusions at about 29.2 s with v3, 18.9 s with original Reacharound plus ABP, and 32.24 s with ABP alone. These were different gestures. The last event precedes the Axiom Fast Place icon change at 46.7 s. No recording yet shows v4.

## Earlier work retained from v3

1. A moving miss can switch a sweep to bridging only in the player's column or one horizontal step away. Feet must be 0.45 to 2.3 blocks above the target cell's base, the same height window used to continue walking. A more distant lip leaves the sweep available.
2. On foot, Sneak discards movement. In flight, Shift pauses placement and discards the change in height. On release a free row can catch up horizontally, even while hovering, at up to three steps per tick. After a sweep this requires a continuous miss. The next cell and its support must remain within reach. If they are too far away, fly back within reach or release Use and start again.
3. Every active walking tick resets the flight anchor, even when the prediction queue is full. Taking off cannot spend that walking distance.

## Five corrections after the second review

1. Flight tracks the position it has passed separately from the last successful placement. Each occupied cell costs one block of flight movement. The next clear cell still needs reach, sight, collision and support checks. A failed placement keeps its place in the row.
2. The movement component perpendicular to the surface is discarded. In v4 this continues for the entire sweep.
3. A player can walk off an earlier supported cell of the swept floor at the same height. On a moving miss from a platform, pillar or jump, the controller also checks a fresh horizontal target for the same hand. It keeps the original prediction queue. A blocked target or incompatible orientation can still prevent placement.
4. On foot, Sneak resets accumulated movement and the unfinished sweep. A stationary release does not extend the row.
5. Sand and gravel over free space use ordinary held Use. Supported falling blocks retain assistance. A disappearing falling block gives control back unless a recorded refusal or a safety stop already ended the gesture.

## Follow-up to Claude's prototype 3 review

I reproduced the rejection of grass blocks, sand, gravel, glass, oak leaves, ice, iron ore, netherrack and copper. A real bottom slab placement context also offered to merge into the earlier slab. The old sweep accepted it even though the row rejected that cell.

- The first click and repeats now share a cached check for inherited and direct Use handlers. A support must be a non-replaceable full collision cube or slab without a block entity or a custom Use handler. A block with a conditional handler can still be skipped even if it would pass this particular click. Other mods may also intercept interactions.
- A sweep needs a replaceable destination and support. A plant can use the ground below it. Looking back at an occupied slab allows free flight to continue before a sweep. A floor sweep can lead into a walked bridge once the player reaches the edge. A flying sweep cannot jump over a missing support to the far bank.
- A simulated straight flight at 1.1 blocks per tick reached 110 cells in 100 ticks with acknowledgements delayed by four ticks. That checks the queue and path in isolation. Real latency, server tick rate, turns, collision checks and diagonal sprint flight can change the result.
- Prototype 4 targets 26.4.1 exactly. The camera and continuous placement labels remain English only.

## Gesture rules

- Both calls to startUseItem in handleKeybinds arm the placement callback. Holding Use before a jump can therefore start assistance on a successful vanilla retry. Vanilla still controls the first successful click. The optional JVM flag `-Dreacharound.trace=true` distinguishes starts and assisted repeats by tick in the log.
- The successful hand owns the row, including offhand blocks with a tool in the main hand. Sneak pauses. Releasing Use ends the gesture. A menu, loss of focus, changed slot, empty stack or corrected placement stops the old gesture. Check that the next item never fires on the old hold.
- Walking follows the projected feet with a short lead. A turn need not cross a full block first. A backstep over existing cells does not end a bridge. A mob in the crosshair does not interrupt walking. Placement still checks collisions. Replaceable water and plants are eligible. Standing still cannot start a new step. A delayed exit can finish underfoot while stationary.
- A sweep has a budget of three placements per tick. Holding the same visible goal allows a longer sweep to continue. On foot, the code can restart on the aimed support across an occupied or unsupported cell. Flight requires continuous backing. Walking away from a wall after a sweep does not project another layer. Visibility checks the centre and exposed corners from the eyes.
- A horizontal slab row preserves its half. Jump building may complete a lower slab in place. Above an upper or double slab it starts a lower slab. Axes and facing are checked before a repeat. Turning so vanilla would rotate a directional block pauses that placement. On servers a log can also use another nearby face with the original axis. If no such face exists, placement pauses.
- Leawind can turn the player immediately when rotate-on-interact is on. The additional interaction event is now limited to a concrete placement attempt at most once every four player ticks. The camera direction measures turns even with camera aim off. ABP owns repeats when enabled. Axiom Fast Place, Angel Placement, Replace Mode, Tinker, Force Place, Infinite Reach and active symmetry suspend placement.
- Remote placement requires a known inert support or deliberate slab merge. The integrated server can use the fork's destination click if no safe face fits. Unknown or interactive supports and unsupported axes can prevent remote placement. A remote gesture permits three outstanding positions on foot and initially in flight. After a successful acknowledgement, flight allows up to six. That increases the number of predictions that may be corrected together. After vanilla handles an acknowledgement the controller checks each retired position, including the middle of a row. A refusal stops the gesture. This does not prevent server rejection, races, subsequent changes or falls. Releasing the key discards the gesture. Server rules still apply.
- The repository contains LICENSE.md headed CC BY-NC-SA 3.0. The inherited manifest said MIT. The prototype points to the supplied file and corrects Gradle's missing LICENSE path. No licence text was changed. Confirm upstream terms before distribution.

## Isolated verification

`checks/CheckMotion.ps1` runs JDK 25 source-file tests with the 26.4.1 game libraries. A stub provides the Fabric entrypoint and test settings. The source checks include both controllers and the three placement integrations. The tests exercise the motion and sweep code using a grid, placement contexts with a minimal test world, and simulated acknowledgements. They do not execute the Minecraft input loop, mixins, live integrations, network or renderer.

ControllerCheck runs the actual ContinuousPlacement callbacks, including repeat, update, place and endTick, in a separate JVM. Constructor-free doubles stand in for the client, player, level and game mode. Tests supply key state, hits and simulated server replies. Jump tests use changing vertical speed and check the game's block collision shapes against a simulated standing player. The slab starts during ascent from the floor. Jumping from an existing lower slab can clear another half step. Real camera picking, physics and packet timing still need gameplay checks.

The previous controller failed the new distant-edge, descent and takeoff cases. Resetting the flight anchor only inside walkingTarget also failed the delayed acknowledgement case. All four passed after the corrections.

83,717 assertions passed across 46,683 movement and related checks, 865 block and hand checks, 36,098 controller checks and 71 Axiom menu checks. This includes repeated per-tick assertions. The 384 sweep scenarios are included in the controller run. JOML emitted a deprecation warning about Unsafe.

`checks/CheckHooks.ps1 -Mods <profile mods folder>` checks registrations and bytecode targets with javap against 26.4.1 and the installed Axiom, ABP and Leawind files. PickOrderCheck then uses the installed Fabric Loader, Mixin and MixinExtras libraries to apply HeldUseMixin and Leawind's MinecraftInteractionMixin to Minecraft in memory. All three returns from pick(float) called Leawind first in both registration orders. The installed Leawind 3.0.3-beta configuration names a missing refmap, which produced a warning. Both hooks matched. The test inspects bytecode without running the transformed game or applying the rest of the pack.

The v3 test that switched from a floor to an unbacked wall within a hold failed under the new rule. The controller checks now start each face separately and explicitly test rejection and recovery. The motion checks also require the plane to survive additional flight steps. Other cases include stale supports, duplicate hits, overflows, rapid corners, a vertical lip and a delayed refusal.

## In-game tests after a separate build request

1. Check placement-tweaks 1.0.0 in the log. Start with ABP absent, conflicting Axiom modes off, Reacharound, held rows and camera aim on. Use the trace flag to distinguish an assisted repeat from vanilla. Compare with held rows off and the mod disabled.
2. In Survival over safe ground, bridge five blocks in each direction and turn 90 degrees. Try 10-degree drift either way, diagonal walking, backing up, pausing and moving forward. Repeat over water, through short grass, with mobs crossing the aim and a blocked cell. Fly straight and diagonally at two speeds.
3. Look down and hold Use before jumping, then reverse the order. Try low ceilings and both slab halves. Confirm the pillar has no air gaps. On horizontal bridges start from each half and watch for unrequested doubles.
4. Sweep towards and away from the player at a shallow angle, flick five cells, cross a hole, change floor to wall, step back and stand still. Check crafting tables, note blocks, rotated logs, quartz pillars, looms, observers, pistons and glazed terracotta. Watch for menus, note changes and rotation.
5. Put a pickaxe in the main hand and stone in the offhand. Try the offhand switch both ways. Tap Sneak, change slot, open a menu, lose focus and consume the last block.
6. Compare Leawind over either shoulder near a wall with first person and camera aim on and off. Check 3D outline and fill separately and together on both halves. Check the preview after a fast turn.
7. Test ABP on and off. Toggle each named Axiom mode separately, including mid-hold. Check vanilla interaction returns when a competing feature takes over.
8. On a server compare single clicks and holds on grass blocks, sand, glass and copper with Reacharound on and off. Sweep through short grass from a side angle. Check that a crafting table, chest or note block never activates on repeat.
9. Fly rows of bottom slabs, top slabs and stone while looking back at earlier cells. Cross a gap between banks at the same height and count missing blocks. Sweep onto a ledge, then walk over its edge above safe ground. Repeat in Leawind with rotate-on-interact on and off, watching for changes in heading and movement.
10. With permission on a test server, check latency, a refused middle block, spawn protection, occupied cells and normal Survival restrictions. Verify that outstanding requests remain bounded and that a fresh click recovers. Do not rely on the prototype for safe bridging.
11. Fly into one and then several existing blocks. Verify that only the first clear cell reached by movement is filled. Back away from a swept wall and rise above a swept floor. Check for an extra layer before moving sideways.
12. Walk off an earlier full block or slab of a swept floor. Try a pillar and a jump while the horizontal indicator is clear. Hold Sneak while approaching the lip and release it after stopping. Then move again.
13. Hold sand and gravel against a wall above water, air and solid ground. Compare the unsupported cases with ordinary Minecraft repeats. Check a support removed during a hold.
14. While walking and sweeping a raised floor, aim just past the far edge two or three blocks away, then back onto the platform. Check for a stray block and confirm that the sweep still works. Walk to the actual edge and bridge from there.
15. Fly forward with stone and then slabs. Hold Shift to descend for a few blocks and release it while hovering. Check that the row catches up horizontally without a downward step. Repeat beyond reach and come back.
16. Sweep a floor, look up and walk three blocks while holding Use. Double-tap Jump. Check for a burst on takeoff, then move one block in flight. Repeat with delayed server replies.

17. On a flat floor sweep left, turn one cell, then reverse quickly. Brush over the top of an earlier block. Check that the floor stays one layer thick. Start a wall with a fresh click on its vertical face. Repeat on each side and check for blocks sticking out at eye height.
18. On foot aim above the lip of a two-block wall. Place the next row while sweeping across the lip. Let the crosshair drop onto the front face, then raise it again. Repeat while flying backwards and sideways. Try a ceiling from below.
19. Compare a fast reversal at low and high frame rates. Stop on a distant target, then repeat while moving off it. Try a diagonal across an opening in flight, an intervening entity, release, loss of focus and a server correction between hits. Check the trace for more than three assisted placements in a tick.
20. Hover one and three blocks high. Click each horizontal face and fly four blocks in that direction with stone and slabs. Then start a wall sweep and back away. Check the wall stays one layer deep. Repeat while hovering 0.9 blocks above the target cell.
21. Sweep two blocks to the right, then one beyond the start to the left. Cross the sides of earlier blocks and repeat on all six faces, on foot and in flight. Compare continuous support with a missing middle support.
22. After a flying sweep, strafe while pointing at an earlier block, a chest and a mob. Aim into air without moving, then fly one block. Only the new movement should extend the row.
23. Jump from a full floor and place the lower slab on the way up. Land on the completed double slab. Walk forward over a safe gap. Check the next two slabs are lower halves. Repeat with an obstruction at the first step.
24. With competing placement modes off, open Axiom's Left Alt menu during walking, flight and a sweep. Try it while waiting for server replies. Keep Use held across closing the menu. Check for unwanted placements, then start a fresh click. Repeat with Toggle Use and return it to Hold.
25. On a server with delayed replies, sweep four diagonal cells and then an eight-cell staircase. Use stone and bottom slabs on foot and in flight. Compare immediate release with holding the final target. Watch for delayed clicks after aiming into air, changing slots, attacking or opening the Axiom menu. Compare with the local world.

26. Over safe ground hold Use for five blocks, turn at the centre of block five and continue for three. Inspect from above for a spur beyond the corner and for missing support. Turn left and right at minimum and normal speed, with and without pausing. Repeat with slabs, delayed replies and a turn off a swept floor while looking straight ahead. Compare with a late turn right at the lip.

27. Over safe ground step off all four corners of a raised platform diagonally while holding Use. Check for one bend and the block underfoot. Repeat with a side already present, and with upper and lower slabs.
28. On a test server with delay, sweep two blocks north and immediately step east off the starting cell. Repeat diagonally and pause just across the edge. Look for gaps, duplicates and extra blocks after backing up or releasing Use. Check that a rejected bend stops further placement.

29. Start about 1.3 blocks behind a lip while looking down about 45 degrees. Hold Use and walk forward. Repeat starting in a jump and starting a wall sweep before reaching the lip.
30. Sneak to the edge, release while stationary, then move. Repeat after tapping Attack during a delayed exit. Walk along the lip while replies are pending. Test an existing bridge with a diagonal step and a turn after backing up.
31. Complete a double slab underfoot and step diagonally into lower slabs with delayed replies. Pause on the landing and check for gaps. Try a chest on one side of the corner and leave the other side free.
32. With the mouse still, fly up a wall and move diagonally over a backed floor with delayed replies. Test in first person and with a detached Leawind camera. Walk past a lower slab row at full block height and confirm that a shifted miss adds nothing. Leave a raised floor over solid ground and check that walking alone adds no blocks.

33. Hold Use on the side of a one-block platform over flat ground, hop onto the new block and walk forward. Expect no row from walking. Sweep along the wall, then repeat at a real drop and check that a bridge can still reach land.
34. Turn diagonally from a double slab into lower slabs. With delayed replies, tap Sneak or Attack after the bend, release while still and then move. Check both the landing and the exact positions of the new slabs.
35. On a server step off a crafting table into a corner with stone on the other side. Check that the gap fills and the table stays closed. Try a chest instead of the stone.
36. In singleplayer turn a corner with upright logs with either side already solid. Expect just the destination log, still upright. Repeat with neither side present and check for one connecting log. On a server verify that a missing vertical face still prevents unsupported placement.
37. Hold Use with stairs, fences, panes, torches and carpets and sweep over a floor, towards you and away from you. Check for gaps and for blocks on the sides of new ones. Bridge backwards while sneaking, and jump up on a pillar of stairs.
38. Sweep with a torch over a chest, a crafting table and a lever. None may open or switch. Repeat while sneaking.
39. Click a trapdoor with another one behind it, and keep the button down. Only the first may move. Do the same with a door and a block in the hand.
40. Sweep with a shovel, a hoe, an axe, both kinds of buckets, armor stands, item frames and spawn eggs, with the switches on and off. Then a shovel in the main hand with torches in the off hand.
41. Switch fast block breaking on with a key and hold Attack in Survival and Creative. One short click must still take one block.
42. With Convenience Tweaks, open a double door with a door, stone and an empty hand, with Axiom's Fast Place and Angel Placement on
    and off. Both halves open, and nothing is placed or opened behind them, also on a long hold.
43. Select an Axiom builder tool with a block in the hand and hold Use. No block may be placed by hand.
44. On a server with some delay, sweep with stairs and check that no block disappears again.
45. Stand on the ground, one to three blocks from a wall, and build it five wide and five high: hold and sweep each line, then
    release. Lines three to five use the outline at the edge. No line may stop after its first blocks.
46. Stand still at the edge of a cliff, start at the left end and hold: sweep along the edge, then outwards and back, two or
    three lines. Nothing may go on top of the new blocks. Then walk off the edge with the button held: only a bridge under
    the feet. Repeat while hovering, and with a row started from below at the edge of a roof.
47. Stand on the ground, place two blocks of a line and sweep in a wide circle: one straight line, to both sides. Sweep back
    with the crosshair in front of it: the next line directly beside the first. Repeat with a quick and an unsteady hand.
48. Fly low with the crosshair on the ground, straight and diagonal, and turn for a moment: the line keeps its direction. Fly
    on over a cliff, and repeat high in the air. A diagonal has a block at every corner only where there is no ground.

A sweep interrupted by the player's body can still pause. Directional blocks may require a matching face. The existing multi-version workflow does not select this local test branch.

No live server or gameplay results yet.
