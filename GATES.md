# Gates: WayOut DPI throttle detection + mitigation

OWNS: app/src/main/java/app/wayout/engine/Throttle.kt, app/src/main/java/app/wayout/engine/SpeedTest.kt, app/src/main/java/app/wayout/MainActivity.kt, app/src/test/java/app/wayout/ThrottleTest.kt, scripts/check-throttle-static.py, GATES.md

Scope: Add DPI speed-throttle detection to WayOut: a pure-JVM classifier over the existing speed-test phase samples (burst-then-plateau limiter signature), a verdict published on the finished test state, an evidence line in the speed sheet, and an opt-in tap-to-switch-exit mitigation that reuses the proven Engine.nextExit road.

- [x] W1: throttle detector is pure JVM and its unit test exercises the real API
  CHECK: python scripts/check-throttle-static.py detector
  EXPECT: detector static ok
  EVIDENCE: automatic-evidence=v1; definition-sha256=8e2e6a86e9cc830ee2542e22f45f8795eaa7620f9ffa962043d05109f91ecc2d; exit=0; EXPECT=matched; output-sha256=cfb3553f13280c1ce77c11f3ec89a59860e7dddb96eaa1df5387b1fe6797ac9d; output-bytes=20; shell=C:\Users\Administrator\AppData\Local\hermes\tools\git-2.56.1+1-win32-x64\usr\bin\bash.exe; cwd=C:\Users\Administrator\Documents\Tasks1\workspace_wayout\WayOut; path=a7c2248b68b2/57 entries

- [x] W2: speed test publishes a throttle verdict on the finished state
  CHECK: python scripts/check-throttle-static.py wiring
  EXPECT: wiring static ok
  EVIDENCE: automatic-evidence=v1; definition-sha256=341a041b887ee9508f3610a895793579902439853515f690d3b30ddf6b946aec; exit=0; EXPECT=matched; output-sha256=d16e4d9b82b9ac3af012b50a70f4a1195e9338b3c7e5461e2668b519042267e0; output-bytes=18; shell=C:\Users\Administrator\AppData\Local\hermes\tools\git-2.56.1+1-win32-x64\usr\bin\bash.exe; cwd=C:\Users\Administrator\Documents\Tasks1\workspace_wayout\WayOut; path=a7c2248b68b2/57 entries

- [x] W3: throttle mitigation reuses the proven Engine.nextExit road
  CHECK: python scripts/check-throttle-static.py mitigation
  EXPECT: mitigation static ok
  EVIDENCE: automatic-evidence=v1; definition-sha256=e4c4555d759c2f35266c32b617a6a3c1f9369e8831a3085d53f5ac43fcedb51c; exit=0; EXPECT=matched; output-sha256=834d54f61c128ce15dba7ca60f8d0c7961ca172848694868a29daf02465139b0; output-bytes=22; shell=C:\Users\Administrator\AppData\Local\hermes\tools\git-2.56.1+1-win32-x64\usr\bin\bash.exe; cwd=C:\Users\Administrator\Documents\Tasks1\workspace_wayout\WayOut; path=a7c2248b68b2/57 entries

- [ ] W4: gradle unit tests pass on the user's machine

ABANDON: W4 The user reserves compiling and live testing for their own machine and this task says a compiled build is not required; the detector ships with ThrottleTest.kt and the run protocol (./scripts/fetch-cores.sh, then ./gradlew :app:testDebugUnitTest) is handed to the user in the final report.
