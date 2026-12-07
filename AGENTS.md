# AGENTS.md

pi4s is a functional Scala 3 (Typelevel) library for Raspberry Pi I/O, cross-built for JVM, Scala.js and Scala Native. It is a redesign inspired by Pi4J, not a line-by-line port. It is open source (Apache 2.0).

Read [README.md](README.md) for what the library does. The style rules are in [`.claude/rules/`](.claude/rules): follow them. They are written with concrete `IO`, and the algebras, mocks and drivers are generic in `F[_]` (tagless final): read `IO` in a rule as `F` there, and ask for the weakest typeclass that does the job. The Linux backends are the exception: they are `IO`, because the Scala Native poller is. Tests use `IO` through `CatsEffectSuite`. `/scala-audit` reviews code against the rules.

## Goals

- Target Java 22+ on the JVM. Do not use APIs that need a newer JDK (`-release 22`).
- Pure, effect-polymorphic algebras (Cats Effect, fs2) for GPIO, I2C, SPI and PWM.
- Target Pi 4 and Pi 5 on Linux through kernel interfaces only. No JNI `.so` files, no libgpiod, no wiringPi, no Context/registry/ServiceLoader machinery.
- Every hardware handle is acquired as a `Resource[F, ...]` so release is guaranteed.

## Status

Everything below is written and passes its tests on JVM, Scala.js and Scala Native on a Mac, **but nothing has run on a Raspberry Pi**. The Linux code paths (real `/dev/gpiochipN`, `/dev/i2c-N`, `/dev/spidevX.Y`, `/sys/class/pwm`) are checked only for struct layout against the kernel headers and for clean failure on a missing or wrong device. Treat a first run on a Pi as the real test, especially:

- the Native GPIO edge wait (Cats Effect's `FileDescriptorPoller` on a GPIO line fd), and the JS one (koffi's async `poll`; tested on a pipe, not on a line);
- koffi on a Pi itself: its variadic `open` and `ioctl`, and the async `poll` on a pipe, are tested on aarch64 Linux in CI and on x86_64 macOS, but not against a device;
- the Linux values hardcoded in the JVM `Syscalls` (`O_CLOEXEC`, `O_NONBLOCK`, `EAGAIN`) and the `pollfd` layout;
- both drivers' register maps and coefficients, which are written from the datasheets from memory.

Not built yet: a remote backend for browsers (see below), orientation and interrupts on the MMA8451, a register-map `MockI2C`.

## Build layout

sbt-crossproject, Scala 3.9.0, sbt 2.1.2. Modules (each has `…JVM`, `…JS`, `…Native` sbt projects, such as `pi4sMockNative`):

| Module | Cross type | Purpose |
|---|---|---|
| `pi4s-core` | Pure (`src/`) | Algebras and opaque types. No platform code. |
| `pi4s-mock` | Pure (`src/`) | `Ref`/`Queue` backends for tests, on all platforms. |
| `pi4s-drivers` | Pure (`src/`) | Sensor drivers as `scodec` codecs over register maps, generic in `F`. Depends on core, and on mock in `Test`. |
| `pi4s` | Full | The Linux backends. `shared/` is all the platform-independent code; `jvm/`, `native/` and `js/` hold only each platform's `Syscalls` and `PlatformLineEvents`. |

`pi4s-otel4s` (Full; JVM tests only, since they read spans through the OpenTelemetry Java testkit) is `OtelPi(pi, tracer, meter): F[Pi[F]]`: a span per call (`pi4s.i2c.writeRead`, `pi4s.gpio.write`, …), metrics `pi4s.operation.duration`, `pi4s.operation.failures` and `pi4s.gpio.edges`. Attributes say where and how long, never what: bytes are not recorded.

`pi4s-smoketest` (Pure, not published) is the program to run on a Pi: `sbt pi4sSmoketestJVM/run` (`--wiring`, `--list`, `--only=`). Its tests use `LoopbackPi`, a simulated board. Run it first on a real Pi.

A `CrossType.Pure` module keeps sources in `src/`, not `shared/src/`.

Useful commands: `sbt "pi4sJVM/test" "pi4sNative/test"`, `sbt Test/compile scalafmtCheckAll`. Scalafmt runs on compile, and `-Wunused:all -Werror` is on, so an unused import fails the build. If sbt fails with `ClassNotFoundException: $Wrap…`, delete `project/target` and `project/project` (IntelliJ's sbt import leaves them stale).

## Core (`pi4s-core`)

- Algebras: `DigitalOutput[F]`, `DigitalInput[F]` (with `edges: Stream[F, Edge]`), `I2C[F]`, `Spi[F]`, `Pwm[F]`.
- Acquisition traits, each returning a `Resource`: `Gpio[F]`, `I2cAccess[F]`, `SpiAccess[F]`, `PwmAccess[F]`. `Pi[F]` extends all four.
- Opaque types with smart constructors returning `Either[String, _]`: `Pin`, `I2cBus`, `I2cAddress` (7 bits), `SpiBus`, `ChipSelect`, `DutyCycle` (0.0 to 1.0). `SpiConfig` and `PwmChannel` are `final class`es with a private constructor and the same kind of `apply`, because a case class's public constructor and `copy` would bypass the check. Enums: `Level`, `Edge` (`Edge.between(from, to)`), `Bias`, `SpiMode`. `scodec-bits` `ByteVector` for buffers.
- `HardwareError` (in package `pi4s`) is the one `Throwable` enum: `CallFailed(call, errno, reason)`, `NoChip`, `InvalidArgument`, `Unexpected`.

## Linux backends (`pi4s`)

| I/O | Interface | Entry point |
|---|---|---|
| GPIO | `ioctl` on `/dev/gpiochipN`, GPIO v2 uAPI. Edges are read from the line's fd. | `LinuxGpio.chip(path)`, `LinuxGpio.detect` |
| I2C | `/dev/i2c-N` with `ioctl(I2C_RDWR)` (messages carry the address, so no `I2C_SLAVE`) | `LinuxI2c.i2c(bus, address)` |
| SPI | `/dev/spidevX.Y`, `SPI_IOC_WR_*` to configure, `SPI_IOC_MESSAGE(1)` to transfer | `LinuxSpi.spi(bus, cs, config)` |
| PWM | File writes under `/sys/class/pwm` (export, period, duty_cycle, enable) | `LinuxPwm.pwm(channel)` |

`LinuxPi.detect` and `LinuxPi(gpioChipPath)` combine the four into one `Pi[IO]`. Do not build on sysfs GPIO, which is deprecated.

How the code is split:

- `shared/` is platform-independent, and all of it compiles for the three platforms (so no JDK 13 `ByteBuffer` calls: Scala.js lacks them). The backends are in the package of what they drive: `pi4s.gpio` (`LinuxGpio`, `LineOutput`, `LineInput`), `pi4s.i2c` (`LinuxI2c`), `pi4s.spi` (`LinuxSpi`), `pi4s.pwm` (`LinuxPwm`, `PwmPlan`) and `pi4s.LinuxPi`. What they share is in `pi4s.linux`: `Kernel` (suspends a syscall into `IO`, raising `HardwareError.CallFailed`; `call` for a quick `ioctl`, `blocking` for file I/O such as `open`, `close` and sysfs writes), `pi4s.linux.ffi` (the syscall layer) and `pi4s.linux.uapi` (`GpioV2`, `I2cDev`, `SpiDev`: kernel struct layouts and ioctl numbers as little-endian bytes, no syscalls).
- Each platform provides the same two objects with the same names, so the shared code is the same: `pi4s.linux.ffi.Syscalls` (`open`, `close`, `ioctl`, `read`, `writeText`, `setNonBlocking`, `i2cTransfer`, `spiTransfer`, and `poll` on the JVM, `pollAsync` on JS) and `pi4s.linux.ffi.PlatformLineEvents` (how a line's edges are waited for).
  - JVM: FFM (`java.lang.foreign`), `errno` captured by the linker, `open`/`fcntl`/`ioctl` declared variadic. Edges: `poll` with a 100 ms timeout on the blocking pool, so a cancelled stream stops within 100 ms. Tests run forked with `--enable-native-access=ALL-UNNAMED --illegal-native-access=deny`.
  - JS (Node.js only): [koffi](https://koffi.dev), a C FFI with prebuilt binaries (no compiler), `require`d, so the output is a CommonJS module (set in `build.sbt`) and `koffi` is a dev dependency in the root `package.json` (`npm ci --ignore-scripts`; the binary comes as a platform subpackage). `open`, `fcntl` and `ioctl` are variadic: koffi takes a type and a value for each extra argument. `errno` is `koffi.errno()`, and the codes are `koffi.os.errno`. The kernel's structs point to memory from `koffi.alloc`, which does not move; keep a reference to it until after the call (`Block.keepAlive`), as the docs do not say when it is freed. A call on the main thread holds Node's event loop for its duration (an `ioctl` on a bus is milliseconds); edges use `pollAsync`, on a worker thread, which cannot be variadic and has no caller `errno`. A browser has none of this: the library is Node.js only.
  - Native: `@extern` calls in `CLib`, constants from `scala.scalanative.posix`. Edges: the descriptor is non-blocking and registered with Cats Effect's `FileDescriptorPoller`, so waiting blocks no thread. Scala Native is single-threaded, so never block in a call that is not marked `@blocking`.
- The backends are `IO`, not generic in `F`, because the Native poller is an `IO`.
- An input's edges have one consumer: a second subscriber takes edges away from the first, and the kernel queues edges from the line request, not from the subscription.
- Scala.js drives the hardware on Node.js, through koffi. A browser cannot (no GPIO, no FFI): for one, the plan is a remote backend over fs2 sockets/WebSockets to a daemon on the Pi (could be a Scala Native binary running `LinuxPi`), or the mocks. `pi4s-core`, `pi4s-mock` and `pi4s-drivers` need none of this, and run in a browser.

## Mocks (`pi4s-mock`)

All take `Ref.Make` and `MonadThrow`, so they work with `IO` and `TestControl`.

- `MockDigitalOutput.make(pin, initial)`: records every level (`history`).
- `MockDigitalInput.make(pin, initial)`: `drive(level)` sets the level and queues an edge only on a change; `edges` reads the `Queue`.
- `MockI2C.make(address)`, `MockSpi.make`: record the transactions and answer each read with the next response queued by `respondWith`. A read with nothing queued, or of another length, fails with `HardwareError.Unexpected`. Strict on purpose, so a driver cannot quietly read zeros.
- `MockPwm.make`: `history` of `PwmEvent`s and `running`; refuses a period under 1 ns like the backend.

## Drivers (`pi4s-drivers`)

A driver is `Driver.resource(device: I2C[F], …): Resource[F, Driver[F]]` over an already-open device: it powers on and configures, and powers off when the scope ends. Register layouts are `scodec` codecs in a private `Registers` object; the maths is a pure object tested without a device. Tests use `MockI2C` under `TestControl.executeEmbed`, so waits cost nothing.

- `tsl2561`: TSL2561 light sensor (I2C 0x29, 0x39 or 0x49). `read` gives the two channels, `lux` gives `Option[Int]` (`None` when saturated). `Lux.calculate` is the datasheet's integer algorithm for the T/FN/CL packages.
- `mma8451`: MMA8451 accelerometer (I2C 0x1C or 0x1D). Checks `WHO_AM_I`, resets, configures, activates. `raw` gives 14-bit counts, `acceleration` gives g.

## Verifying kernel layouts

A wrong struct offset or ioctl number fails silently. Each layout is pinned in a suite (`GpioV2Suite`, `I2cDevSuite`, `SpiDevSuite`) to values printed by a C program against the kernel's own header: `scripts/gpio-layout/check.c` (GPIO), `i2c-check.c`, `spi-check.c`. On Linux, `gcc check.c && ./a.out`. When adding a struct or ioctl, add its check program and pin the numbers in a test.

## Pitfalls

- **Pi 5:** the RP1 `gpiochip` number differs across kernels. `LinuxGpio.detect` finds the header's chip by label (`pinctrl-rp1`, then `pinctrl-bcm2711`, `pinctrl-bcm2835`), not by index. Only a chip that does not exist (`ENOENT`) is skipped: a permission error surfaces instead of becoming "no chip".
- **PWM:** needs a `dtoverlay=pwm` (or `pwm-2chan`) in `config.txt`. A just-exported channel's files may not yet belong to the user (udev), so the first `set` retries for about 1 s. A period that shrinks must be written after the duty cycle (`PwmPlan`). `set` and `stop` take a `Mutex`, because the write order is worked out from the last period.
- **I2C and SPI** need the bus enabled (`dtparam=i2c_arm=on`, `dtparam=spi=on`) and the user in the `i2c` and `spi` groups. SPI transfers are limited by the kernel's `spidev` buffer (4096 bytes by default).
- **Cross-compiling Scala Native for aarch64:** build on the Pi or in CI with `clang --target`.
- **Timing:** not real-time. Use hardware PWM rather than software timing loops.
- **`export` is a Scala 3 keyword:** do not name a method `export`.
- **sbt in CI:** give it one quoted command, `sbt "a/test; b/test"`. As separate words, `sbt a/test b/test`, the thin client ran no test, and the job was still green. After a CI change, count the `Test run … finished` lines in the job's log: a green check is not proof that a test ran.
- **Licensing:** Pi4J is Apache-2.0 (confirm in its LICENSE). Keep attribution if copying struct definitions or logic.

## Reference material

- Pi4J FFM provider: https://www.pi4j.com/documentation/providers/ffm/
- Pi4J LinuxFS provider: https://www.pi4j.com/documentation/providers/linuxfs/
- Pi4J source: https://github.com/Pi4J/pi4j
- Kernel headers: `include/uapi/linux/gpio.h`, `i2c.h`, `i2c-dev.h`, `spi/spidev.h`.
- `TPMoyer/RaspberryPi-Scala-Java` is outdated (Scala 2.11, wiringPi, no Pi 5). Use only its TSL2561 lux and MMA8451 accelerometer examples as reference logic and as hardware smoke tests.
- Sibling projects with the same build and style: `serial4s`, `sound4s`, `modem4s`.

## Next steps

1. Run `LinuxPi` on a Pi 4 and a Pi 5 with a LED and button (GPIO), a TSL2561 and an MMA8451 (I2C), and a PWM channel. Fix what the Pi shows.
2. CI (`.github/workflows/ci.yml`) is green on Linux x86_64, Linux aarch64 and macOS, and its layout check (`scripts/gpio-layout/verify.sh`) has matched the real kernel headers on both architectures. That is still no hardware: only `/dev/null`, `/dev/zero` and missing files are used.
3. Add the remote backend, for browsers.
4. More drivers; a register-map `MockI2C` if a driver needs one.

## Claude configuration

- `.claude/rules/` holds the Scala, Cats Effect and fs2 coding rules. They load automatically for `*.scala` files. See `.claude/README.md`.
- Skills: `/scala-audit` runs a severity-tagged review against all rules, and `cellar` looks up the API of a dependency.
- `CLAUDE.md` only imports this file, as the guide for agents is `AGENTS.md` here, as in the other repos.
