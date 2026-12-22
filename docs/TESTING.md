# AcademyCraft test evidence policy

Test counts are not feature-completion percentages. Release evidence must identify the layer that
was actually exercised:

1. **Unit/policy tests** execute isolated calculations, state policies, codecs, or ledgers.
2. **Resource and architecture checks** verify shipped assets and data files, and scan the compiled
   classes for project-wide rules (`ArchitectureRulesTest`). They do not prove rendering, input,
   networking, or gameplay parity.
3. **GameTests** execute server-side behavior in a generated Minecraft test world.
4. **Userdev client gates** launch a real client from compiled development classes and resources.
   Self-driven fixtures must be described as such and are not packaged-JAR black-box tests.
5. **Packaged gates** load a built JAR through a formal NeoForge client or server launch. The release
   JAR contains no test code, so gates that drive the game need the `-acceptance` JAR, which is the
   release content plus `src/gametest`. Loading alone does not prove a recipe, GUI, multiplayer, or
   skill workflow.
6. **External black-box parity tests** drive player-visible inputs from outside production code and
   assert authoritative server state plus rendered/audio output. Only this layer can close a full
   end-to-end parity row.

`BUILD-INFO.txt` records each layer separately. A passing JUnit aggregate includes resource checks
and must never be converted into an AcademyCraft behavior-completion claim. GameTest and
client/server gate claims must be regenerated for the exact release JAR; inherited results from an
older version are recorded as unverified, not copied forward.

## Where tests live

| Folder | Contents | Command |
| --- | --- | --- |
| `src/test` | JUnit; no running game | `./gradlew check` |
| `src/gametest` | GameTests, client gates, benchmarks | `./gradlew runGameTestServer` (every test must pass) |
| `src/auditTest` | opt-in adversarial probes | `scripts/run-audit-gametests.ps1` |

Tests must not assert on the text of `.java` files: that fails on harmless rewrites and passes when
the behavior breaks. Test the behavior, or add a rule to `ArchitectureRulesTest`.

`./gradlew check` also fails if test classes leak into the release JAR. `./gradlew acceptanceJar`
builds the JAR for packaged gates; never publish it.

`SkillLifecycleGoldenGameTests` compares what every sustained skill leaves behind after each way of
ending with `src/gametest/resources/golden/skill_lifecycle.txt`. After an intended change, run the
GameTests with `ACADEMY_GOLDEN_OUT=<file>`, replace the golden file with the output, and explain each
difference in the commit.

`PlayerAbilitySaveTest` does the same for player saves: old, damaged and current saves are loaded,
written back and compared with `src/test/resources/golden/player_saves.txt`. That file should only
change together with `PlayerAbilityDataCodec.DATA_VERSION` and a migration
(`ACADEMY_SAVES_OUT=<file>` writes a new one).

`MachineGoldenGameTests` does it for machines: placement, saves, menus, automation handlers and
generation rates of every machine are compared with `src/gametest/resources/golden/machines.txt`
(`ACADEMY_MACHINE_GOLDEN_OUT=<file>` writes a new one).

`WirelessSleepGameTests` replays the same random operations with sleeping wireless networks on and
off; the energy of every machine must match on every tick. A missing wake-up shows up there.

`ArchitectureRulesTest` lists the packages from the bottom layer to the top. Code may only use lower
layers. The remaining exceptions are counted in `UPWARD`; lower a number when you remove some, never
raise it.

## Clicking through the machine screens

`./gradlew runClientMachineGate` starts a real client, places every machine, opens and uses each screen
and saves screenshots. It needs any flat singleplayer world as `run/saves/JEIGate` and a
`run/options.txt`. Keep the game window focused: the mod ignores keys while it is not.

## Looking at effects

`./gradlew runClientVfxGate` creates a world, plays every effect preview and every effect that follows
a caster, saves five frames of each and exits (`-PvfxOnly=<prefix>` narrows the run). To compare two
builds, run both with their own `-PacceptanceRunRoot=<folder>` and look at the frames side by side:
a saved file proves nothing by itself. Randomly placed parts (arcs, rays of a barrage, particles)
differ between runs. In game, `/academy debug vfx <name>` plays one preview.

## Benchmarks

`./gradlew runServerBenchmark` and `./gradlew runClientBenchmark` create their own worlds, append
results to `benchmark-results.txt` under `run-benchmark/`, and exit. The client run also saves a
screenshot of each scene; `-PbenchOnly=<text>` runs only the scenes whose name contains the text.
Timings vary between runs and machines, so compare two builds on the same machine, back to back.

中文摘要：资源检查和架构规则只能防止误删和违反约定，不能证明游戏行为或视觉等价。测试不得断言
`.java` 源码的文字，应当测行为，或在 `ArchitectureRulesTest` 里加一条规则。GameTest 必须全部通过。
持续技能的收尾结果和 `skill_lifecycle.txt` 逐行比较，有意改动时用 `ACADEMY_GOLDEN_OUT` 重新生成并逐条说明差别。
玩家存档同样和 `player_saves.txt` 逐行比较；只有提高存档版本并写好迁移时才能改它。
机器的放置、存档、菜单和自动化接口和 `machines.txt` 逐行比较（用 `ACADEMY_MACHINE_GOLDEN_OUT` 重新生成）。
无线网络休眠由 `WirelessSleepGameTests` 对照检查，比较器跟随能量由 `MachineComparatorGameTests` 检查。包只能依赖下层，例外列在 `UPWARD` 里，只许减少。
特效改动用 `runClientVfxGate` 给新旧两版各截一套图，再并排看；存下了图片不代表画面正确。
正式 JAR 不含测试代码，需要自动操作游戏的打包验收改用 `acceptanceJar` 生成的 `-acceptance` JAR，
该文件不得发布。性能基准只在同一台机器上前后对比。
发布记录必须分别标注单元测试、GameTest、开发客户端门禁、正式 JAR 门禁和外部黑盒验收，
不得把测试数量直接换算成功能完成度。
