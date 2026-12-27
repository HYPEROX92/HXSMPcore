# SmpCore (Paper 26.3, Java 25)

## Build
- On your PC: install JDK 25 and Gradle 9.1+, then run `gradle build` in this folder.
- Without installing anything: upload this folder (including `.github`) to a GitHub repo,
  open Actions, run "build", and download the SmpCore artifact.

Put the jar from `build/libs` into the server's `plugins` folder and restart.

## Commands
/rtp [overworld|nether|end], /rtpq (again to leave), /tpa, /tpahere, /tpaccept,
/tpacancel, /block, /ignore, /unblock, /msg, /r, /home, /settings

## Notes
- Set a world border per dimension, or RTP can go millions of blocks out and grow your world files.
- Keep the keep_inventory game rule off, or respawn kits will stack up.
- Remove other plugins that provide the same commands.
- Region lookup sends player IPs to ip-api.com (free for non-commercial use). Disable in config.yml.
  Behind a proxy, enable IP forwarding.

## Added in 1.1.0
/ping, /leaderboard, /shardshop and the HX SMP menu (G key, or Esc screen).
Delete the old SmpCore jar before adding the new one, but keep the plugins/SmpCore folder.
Add the two new settings from the built-in config.yml to your old one if you want to change them.
