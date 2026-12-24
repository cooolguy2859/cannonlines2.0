# CannonLines 2.0: Minecraft 26.3 port

**Status: build result is shown by the "Build CannonLines" workflow. Not tested in game.**

## Build
Push to a branch on GitHub (the "Build CannonLines" workflow runs and uploads the JAR),
or run `gradle build` with JDK 25 and Gradle 9.9 after placing the Ping Wheel JAR at
`src/main/resources/META-INF/jars/Ping-Wheel-1.13.1-fabric-26.3.jar`.

## Changed
- Yarn names replaced with Mojang names; Java 25; 26.3 Gradle settings.
- Both mixins listed in cannonlines.mixins.json: the glow mixin (ported) and a new
  DisconnectedScreen accessor. The old code looked up a private field by name, which
  I expect failed outside development, so network drops were never retried.
- Right Shift now opens the Auto-Reconnect menu (the README promised it; no key was registered).
- Display name "Cannon Lines" -> "CannonLines". Mod ID unchanged.
- Ping Wheel bundled as a nested JAR.

## Not in the 2.0 source (so not added)
Raid TNT detection, trajectory visuals, HUD editors, a Control Center screen.
`/cannon guide`, `/cannon turnon hp`, `/enemyhud` and `/cannon reach` only store a value;
nothing draws or reads it.

## Check in game
Slime trail, J highlight, key 1 ping, party join/ping with two players, /clafk,
reconnect after pulling the network, Right Shift menu, Ping Wheel.

`cannonlines-source/` is the old prototype, is not part of the build and was not changed.

The key 1 ping and party pings are drawn as a white diamond with the distance above it, instead of particles.

Slimes show their hitbox, and small popups above the hunger bar give the distance to the nearest cannon and raid TNT.

## Commands and HUD
`/enemy add|remove|list`, `/enemyhud` and `/alerthud` (`on|off|edit|reset|size <50-300>|move <x%> <y%>`), `/cannonlines on|off|length <1-500>|flip|clear|status`. Both panels are dragged and scrolled to resize in the editor, and are saved. Cannon lines are remembered until the cannon is seen to be gone. Keys are listed under CannonLines in Key Binds.
