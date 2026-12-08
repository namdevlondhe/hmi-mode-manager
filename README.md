# hmi-mode-manager: statecharts for vehicle HMI modes, in Kotlin

![CI](https://github.com/namdevlondhe/hmi-mode-manager/actions/workflows/ci.yml/badge.svg)
[![JitPack](https://jitpack.io/v/namdevlondhe/hmi-mode-manager.svg)](https://jitpack.io/#namdevlondhe/hmi-mode-manager)
![AAOS](https://img.shields.io/badge/Android%20Automotive-OS-3DDC84?logo=android&logoColor=white)
![Kotlin](https://img.shields.io/badge/Kotlin-2.0-7F52FF?logo=kotlin&logoColor=white)
![Compose](https://img.shields.io/badge/Jetpack%20Compose-1.7-4285F4?logo=jetpackcompose&logoColor=white)
![License](https://img.shields.io/badge/license-MIT-blue)

A small **statechart library** for Kotlin (typed DSL, nested and parallel states, guards, entry/exit actions,
history, timers), the **HMI mode chart** of an invented head unit built with it, and a **Compose sample** that runs
the chart on Android Automotive OS from real vehicle HAL properties. The diagrams in this README are generated
from the code, and a test fails when they drift.

![Demo: the sample on the Android Automotive emulator, driven through the vehicle HAL](docs/demo.gif)

*Recorded on the Android Automotive emulator. Ignition, gear and speed are written into the emulator's vehicle HAL
and read by the app through `CarPropertyManager`. On the right, the chart's active states; on the left, which
transitions each event took. Shown: driving restrictions, the rear camera and its hold after shifting to drive,
the return to the previous app, and valet mode surviving an ignition cycle.*

- **Statecharts, not flat state machines.** Nested and parallel states, shallow history, labelled guards,
  entry/exit and transition actions, internal transitions and `after(...)` timers, with SCXML-style semantics.
- **Typed DSL.** States are an enum and events a sealed interface: inside `on<GearChanged> { }`, `event` is a
  `GearChanged`.
- **Checked when built.** Unknown targets, missing initial states, unreachable states, transitions hidden behind
  an earlier unguarded one: `statechart { }` throws once, listing every problem.
- **Diagrams from code.** `toPlantUml()` and `toMermaid()`. The chart below is generated, and checked by a test.
- **Testable timing.** `ManualScheduler` drives timers in virtual time; `StatechartRunner` runs a chart on
  coroutines and exposes the active states as a `StateFlow`.
- **Real AAOS wiring.** The sample reads `GEAR_SELECTION`, `PERF_VEHICLE_SPEED` and `IGNITION_STATE` through
  `CarPropertyManager`, applies UX restrictions while moving, and falls back to an on-screen simulator elsewhere.

## The HMI mode chart

While the ignition is on, three regions run in parallel. The rules are invented for this project.

| Region | States | Rules |
|---|---|---|
| **Driving** | Parked, Idling, Moving | From gear and speed. Moving restricts the UX: no video, no keyboard, shorter text. |
| **Screen** | Apps (Home, Media, Navigation) or RearCamera | Reverse always brings up the camera, and it cannot be closed while reversing. Shifting to D or N holds it for 8 s (or until 10 km/h, or Close), then returns to the app that was open (history). |
| **Access** | Owner or Valet | Valet mode starts only while parked, with a 4-digit PIN. It hides personal data and needs the PIN to end. Three wrong PINs lock PIN entry for 30 s. Valet mode survives an ignition cycle (history). |

<!-- hmi-modes:start -->
```mermaid
stateDiagram-v2
    %% Generated from the "HMI modes" statechart by hmi-mode-manager. Do not edit by hand.
    [*] --> Off
    Off
    state On {
        state Driving {
            [*] --> Parked
            Parked
            Idling
            Moving : Moving
            Moving : entry / restrict UX
            Moving : exit / lift UX restrictions
            Parked --> Idling : GearChanged [not P]
            Idling --> Parked : GearChanged [P]
            Idling --> Moving : SpeedChanged [speed > 0]
            Moving --> Idling : SpeedChanged [speed = 0]
            Moving --> Parked : GearChanged [P]
        }
        --
        state Screen {
            [*] --> Apps
            state Apps {
                [*] --> Home : history
                Home
                Media
                Navigation
            }
            state RearCamera {
                [*] --> CameraLive
                CameraLive
                CameraHold
                CameraLive --> CameraHold : GearChanged [D or N]
                CameraHold --> CameraLive : GearChanged [R]
            }
            Apps --> RearCamera : GearChanged [R]
            RearCamera --> Apps : GearChanged [P]
            RearCamera --> Apps : SpeedChanged [speed > 10 km/h] (from CameraHold)
            RearCamera --> Apps : CameraDismissed (from CameraHold)
            RearCamera --> Apps : after 8s (from CameraHold)
            note right of Apps
                AppSelected [Home] → Home
                AppSelected [Media] → Media
                AppSelected [Navigation] → Navigation
            end note
            note right of RearCamera
                entry / show camera
                exit / hide camera
            end note
        }
        --
        state Access {
            [*] --> Owner : history
            Owner
            state Valet {
                [*] --> ValetActive
                ValetActive : ValetActive
                ValetActive : ValetExitRequested / count wrong PIN
                PinLockout : PinLockout
                PinLockout : entry / reset attempts
                ValetActive --> PinLockout : ValetExitRequested [last attempt]
                PinLockout --> ValetActive : after 30s
            }
            Owner --> Valet : ValetRequested [parked and 4-digit PIN] / store PIN
            Valet --> Owner : ValetExitRequested [PIN matches] / clear PIN (from ValetActive)
            note right of Valet
                entry / hide personal data
                exit / show personal data
            end note
        }
    }
    Off --> On : IgnitionOn
    On --> Off : IgnitionOff
```
<!-- hmi-modes:end -->

The same chart as PlantUML: [`docs/hmi-modes.puml`](docs/hmi-modes.puml), rendered as
[`docs/hmi-modes.svg`](docs/hmi-modes.svg).

## Architecture

```mermaid
flowchart LR
    subgraph Libraries["Libraries (JitPack)"]
        SC["statechart<br/>DSL · validation · StateMachine<br/>PlantUML and Mermaid export"]
        CO["statechart-coroutines<br/>StatechartRunner<br/>StateFlow · timers on delay()"]
    end
    VM["vehicle-modes<br/>hmiModeChart() · HmiView<br/>ValetPin · HmiEffects"]
    subgraph Sample["sample (Android, Compose)"]
        Sig["VehicleSignals<br/>CarPropertyManager or simulator"]
        HVM["HmiViewModel"]
        UI["Head unit · state tree · step log"]
    end
    VHAL[("Vehicle HAL<br/>GEAR_SELECTION<br/>PERF_VEHICLE_SPEED<br/>IGNITION_STATE")]
    Docs["docs/hmi-modes.puml, .mmd<br/>README diagram"]
    CO --> SC
    VM --> SC
    VHAL --> Sig --> HVM
    HVM --> CO
    HVM --> VM
    HVM --> UI
    VM -.->|DiagramDocsTest| Docs
```

- `statechart` is plain Kotlin with no dependencies. `statechart-coroutines` adds kotlinx.coroutines.
- `vehicle-modes` holds the chart and nothing Android: it is tested on the JVM with virtual time.
- The sample's view model only translates. Vehicle signals and taps become events; every decision about modes
  is the chart's.

## Use the library

```kotlin
// settings.gradle.kts: maven("https://jitpack.io")
implementation("com.github.namdevlondhe.hmi-mode-manager:statechart:<tag>")
implementation("com.github.namdevlondhe.hmi-mode-manager:statechart-coroutines:<tag>") // optional
```

Part of the chart above (the full chart is in
[`HmiModeChart.kt`](vehicle-modes/src/main/kotlin/dev/namdev/hmimode/vehicle/HmiModeChart.kt)):

```kotlin
val chart: Statechart<HmiState, VehicleEvent> = statechart("HMI modes") {
    initial(Off)
    state(Off) {
        on<IgnitionOn> { goTo(On) }
    }
    parallel(On) {
        on<IgnitionOff> { goTo(Off) }
        state(Driving) { /* Parked, Idling, Moving */ }
        state(Screen) {
            initial(Apps)
            state(Apps) {
                initial(Home)
                history()                                   // come back to the app that was open
                on<GearChanged> {
                    guard("R") { event.gear == Gear.Reverse }
                    goTo(RearCamera)
                }
                state(Home); state(Media); state(Navigation)
            }
            state(RearCamera) {
                initial(CameraLive)
                onEntry("show camera") { effects.rearCamera(true) }
                onExit("hide camera") { effects.rearCamera(false) }
                state(CameraLive) {
                    on<GearChanged> {
                        guard("D or N") { event.gear == Gear.Drive || event.gear == Gear.Neutral }
                        goTo(CameraHold)
                    }
                }
                state(CameraHold) {
                    after(8.seconds) { goTo(Apps) }
                    on<CameraDismissed> { goTo(Apps) }
                }
            }
        }
        state(Access) { /* Owner, Valet */ }
    }
}
```

Run it on one thread, with a clock you control:

```kotlin
val clock = ManualScheduler()
val machine = chart.start(clock)
machine.send(IgnitionOn)
machine.send(GearChanged(Gear.Reverse))
machine.send(GearChanged(Gear.Drive))
machine.isActive(CameraHold)   // true
clock.advanceBy(8.seconds)
machine.isActive(Home)         // true: back to the app that was open
```

Or on coroutines, with events from any thread (a `CarPropertyManager` callback, say):

```kotlin
val runner = StatechartRunner(chart, viewModelScope)
runner.send(GearChanged(Gear.Reverse))
runner.configuration.collect { active -> render(HmiView.from(active)) }
runner.steps.collect { step -> log(step.trigger, step.transitions) }  // exited, entered, ignored
```

Mistakes are reported together, when the chart is built:

```text
InvalidStatechartException: Statechart "Test" has 2 problem(s):
  - A on Go: Nowhere is not a state of this chart
  - State Island can never be entered: no transition or initial leads to it
```

And diagrams come from the same definition: `chart.toPlantUml()`, `chart.toMermaid()`.

### Semantics

| Topic | Rule |
|---|---|
| Event processing | Run to completion. An event sent from an action is queued and handled after the current step. |
| Choosing a transition | The innermost active state with an enabled transition wins; within a state, the first declared. Each parallel region can take a transition for the same event. |
| Conflicts | If two enabled transitions would exit the same state, the one from the deeper source wins, else the first declared (as in SCXML). |
| Order within a step | Exit actions (innermost first), then transition actions, then entry actions (outermost first). |
| Guards | `guard(label) { }` can be repeated; all must pass. Labels appear in the diagrams. |
| Internal transitions | `on<E> { action(...) }` without `goTo`: no state is exited or entered. |
| Self and local transitions | A state that targets itself exits and re-enters. A compound state that targets its own child stays entered. |
| History | `history()` is shallow: entering the state resumes the child that was active when it was last exited. |
| Timers | `after(delay)` starts when the state is entered and is cancelled when it is exited. |
| Errors | If a guard or action throws, the exception propagates and the machine refuses further events. |

## Run the sample

Requires JDK 17 and the Android SDK (platform 35). On an Android Automotive emulator or device the sample reads
the vehicle HAL; on a phone or tablet (landscape) it shows a simulator with ignition, gear and speed controls.

```bash
./gradlew :sample:assembleDebug
adb install -r sample/build/outputs/apk/debug/sample-debug.apk
```

Speed is a runtime permission on Android Automotive, so allow it on first launch. Then drive the emulator's
vehicle HAL (this needs an image where `adb root` works):

```bash
adb root
VHAL=android.hardware.automotive.vehicle.IVehicle/default
adb shell dumpsys $VHAL --set 0x11400409 -i 4     # IGNITION_STATE = ON
adb shell dumpsys $VHAL --set 0x11400400 -i 2     # GEAR_SELECTION = REVERSE: rear camera
adb shell dumpsys $VHAL --set 0x11400400 -i 8     # DRIVE: the camera holds for 8 s
adb shell dumpsys $VHAL --set 0x11600207 -f 8.4   # PERF_VEHICLE_SPEED = 8.4 m/s (30 km/h): Moving
```

`cmd car_service inject-vhal-event` works for gear and ignition, but not for speed: speed is a continuous
property, and the emulator's HAL keeps republishing its own stored value. `dumpsys --set` changes that value.

`./scripts/record_demo.sh` re-records `docs/demo.gif` this way.

## Tests

```bash
./gradlew detekt unitTests                       # every module
./gradlew :vehicle-modes:test -DupdateDocs=true  # after changing the chart: regenerate docs/ and the README block
./gradlew :vehicle-modes:renderDiagrams          # docs/hmi-modes.svg (PlantUML, no Graphviz needed)
```

85 tests:

- **statechart (45, JVM):** validation (every problem reported, shadowed transitions, unreachable states),
  semantics (run to completion, innermost first, conflict resolution, exit/entry order, self and local
  transitions, failures), parallel regions and history, timers (cancelled on exit, restarted on re-entry),
  exact PlantUML and Mermaid output
- **statechart-coroutines (7, JVM):** ordering, timers in virtual time, events from many threads, `close()`
- **vehicle-modes (15, JVM):** the HMI rules end to end with recorded effects, plus the docs-sync test that
  compares `docs/` and the README block with the chart
- **sample (18, Robolectric):** VHAL value mapping, the view model (out-of-order signals, power-up in gear,
  camera hold on the coroutine clock, masked PINs) and the Compose screens for states reached by real events

## Project layout

```text
statechart/              DSL, validation, StateMachine, StepPlanner, ManualScheduler, export/ (PlantUML, Mermaid)
statechart-coroutines/   StatechartRunner
vehicle-modes/           hmiModeChart(), HmiView, ValetPin, HmiEffects, the docs-sync test
sample/                  head unit, state tree and step log in Compose; VehicleSignals (CarPropertyManager)
docs/                    hmi-modes.puml, .mmd, .svg (generated), demo.gif
scripts/                 record_demo.sh
```

## Why a statechart for HMI modes

Head-unit mode logic tends to spread as flags across callbacks: "if reversing and not in valet and the camera
was not dismissed…". A statechart keeps those rules in one place, makes impossible combinations impossible to
represent, and can be reviewed as a diagram by people who do not read Kotlin. Because the diagram is generated
from the running definition, the review is of the real behaviour.

The sample is built on [aaos-hmi-components](https://github.com/namdevlondhe/aaos-hmi-components) for its theme,
controls and UX restrictions.

## License

[MIT](LICENSE) © Namdev Londhe
