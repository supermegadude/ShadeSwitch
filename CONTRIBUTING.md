# Contributing

This repository is a modified fork of [cybr47/ShadeSwitch](https://github.com/cybr47/ShadeSwitch). Changes
that would also help upstream are worth proposing there too.

Thanks for helping. ShadeSwitch runs inside System UI, so a bad hook can break someone's phone.
These rules keep it safe.

## Reporting
- **Bugs:** use the bug report template. Include the device model, One UI version, firmware,
  your preset or settings, the Quick Health Check (**Copy**) and the exported log
  (Advanced → Logs → **Export**).
- **Other One UI 9 devices:** this fork was physically tested only on a Galaxy S23 Ultra. A report
  from any other model helps, even if everything works: model, firmware, the Quick Health Check, and
  whether the Hook Inspector shows hooks *attached* by name or *found by structure*.
- **New One UI builds:** if the Hook Inspector shows a hook as *not on this build*, say which
  firmware it is. If you can, attach the class/method names from that build's System UI dex.
  Don't attach the APK, because it is Samsung's proprietary code.

## Building
JDK 17+, Android SDK platform 37, build-tools 37.0.0.
```sh
./gradlew :app:testDebugUnitTest :app:lintDebug :app:lintRelease :app:assembleDebug :app:assembleRelease
```
Lint must report no issues (targetSdk 37).

## Rules for code
Read [CLAUDE.md](CLAUDE.md) first. In short:
- Never throw into System UI. Resolve classes, methods and fields in try/catch, hook only after a
  target's whole contract resolves, catch inside interceptors and return `chain.proceed()`'s result.
- Only add class names you have seen in a real System UI dex. Put them in
  `core/HookTargets.java` as an extra candidate and record the source firmware in `docs/`.
- Resolve hook classes through `HookModule.resolveClass` with a `ClassContract`, so a moved class is
  still found by structure. Test the fallback with `adb shell setprop debug.shadeswitch.dexscan rescan`
  and a System UI restart, then clear the property.
- Never write static fields (Android 17 makes static finals unmodifiable) or write fields through JNI.
- New optimisations go in their own `HookModule` with a config switch, a Hook Inspector entry
  and, where it changes behaviour, a measurement that shows it helps. Don't skip frames, layout
  passes or tile refreshes. (The media-wave cap is the one exception: it replays the wave's last
  recorded drawing, so the view still draws every frame.)
- Add an entry to `core/OptimizationCatalog` for every new optimisation, probe or researched-and-rejected
  idea, with its layer, impact, visible change and the evidence.
- No blocking IPC on System UI's main thread. Track renderer objects by identity, never in a `HashMap`.
- `core/` stays free of Android imports and gets JVM unit tests.
- Don't change the application ID or package name.

## Pull requests
- One change per PR, with a description of what you tested and on which device and firmware.
- CI must pass (tests, lint, both APK builds).
- Performance claims need numbers: in-app benchmark or `scripts/qs-bench.sh compare`, several runs.

By contributing you agree that your contribution is licensed under the Apache License 2.0.
