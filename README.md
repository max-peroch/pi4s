# pi4s

Raspberry Pi I/O for the Typelevel ecosystem: GPIO, I2C, SPI and PWM as
[cats-effect](https://typelevel.org/cats-effect/) and [fs2](https://fs2.io)
programs, with every line, bus and channel a `Resource`. It is a redesign
inspired by [Pi4J](https://pi4j.com), not a port, and it talks to the Linux
kernel directly: no JNI, no libgpiod, no wiringPi.

> **Status: not tested on a Raspberry Pi yet.** Everything compiles and passes
> its tests on the JVM, Scala Native and Scala.js, and the kernel structs are
> checked against the kernel's own headers, but no line, bus or channel has been
> driven on a real board. Expect to fix what the first run shows. Not published
> yet.

| Platform     | Hardware backend                                         | Mocks and drivers |
|--------------|----------------------------------------------------------|-------------------|
| JVM          | FFM (`java.lang.foreign`), Java 22 or later              | yes               |
| Scala Native | `extern` calls, on Scala Native 0.5                      | yes               |
| Scala.js     | Node.js only, through [koffi](https://koffi.dev) (a C FFI, no compiler) | yes |

| Module         | What it is                                                                   |
|----------------|------------------------------------------------------------------------------|
| `pi4s-core`    | The algebras (`DigitalOutput`, `DigitalInput`, `I2C`, `Spi`, `Pwm`), `Pi[F]` |
| `pi4s`         | The Linux backends, and `LinuxPi`, for the JVM and Scala Native              |
| `pi4s-mock`    | In-memory devices for tests, on all three platforms                          |
| `pi4s-drivers` | Sensor drivers over `I2C[F]`: TSL2561 (light), MMA8451 (acceleration)        |

## Example

```scala
import cats.effect.{IO, IOApp}
import pi4s.LinuxPi
import pi4s.gpio.{Level, Pin}
import scala.concurrent.duration.*

object Blink extends IOApp.Simple {

  def run: IO[Unit] =
    for {
      pi  <- LinuxPi.detect
      pin <- IO.fromEither(Pin(17).left.map(IllegalArgumentException(_)))
      _   <- pi
        .digitalOutput(pin, Level.Low)
        .use(led => led.write(Level.High) >> IO.sleep(1.second) >> led.write(Level.Low))
    } yield ()
}
```

A driver takes an open `I2C[F]`, so it runs against a real bus or a mock:

```scala
import cats.effect.IO
import pi4s.Pi
import pi4s.drivers.tsl2561.{Gain, IntegrationTime, Tsl2561}
import pi4s.i2c.{I2cAddress, I2cBus}

def lux(pi: Pi[IO]): IO[Option[Int]] =
  for {
    bus     <- IO.fromEither(I2cBus(1).left.map(IllegalArgumentException(_)))
    address <- IO.fromEither(I2cAddress(0x39).left.map(IllegalArgumentException(_)))
    lux     <- pi
      .i2c(bus, address)
      .flatMap(Tsl2561.resource(_, Gain.X16, IntegrationTime.Ms402))
      .use(_.lux)
  } yield lux
```

`lux` is `None` when the sensor is saturated: the counts then say nothing about
how bright the light is.

Edges of an input are a stream, `DigitalInput.edges`. It has one consumer: a
second subscriber takes edges away from the first.

## On the Pi

- **GPIO** needs your user in the `gpio` group. `LinuxPi.detect` finds the
  header's chip by its label, so it works on a Pi 4 and a Pi 5.
- **I2C** needs `dtparam=i2c_arm=on` in `config.txt` and the `i2c` group.
- **SPI** needs `dtparam=spi=on` and the `spi` group. A transfer is limited by
  the kernel's `spidev` buffer, 4096 bytes by default.
- **PWM** needs an overlay, `dtoverlay=pwm` or `pwm-2chan`.
- **Timing** is not real-time. Use hardware PWM rather than software timing.
- The JVM needs `--enable-native-access=ALL-UNNAMED`.
- Scala.js runs on Node.js (64-bit), and your program brings `koffi`: `npm install koffi`. The output must be a CommonJS module. There is nothing to compile on the Pi.
- Scala Native needs clang to build. Build on the Pi or in CI with
  `clang --target`.

## Telemetry

`pi4s-otel4s` wraps any `Pi` with [otel4s](https://typelevel.org/otel4s/): `OtelPi(pi, tracer, meter)` gives a `Pi` whose every call is a span (`pi4s.i2c.writeRead`, `pi4s.gpio.write`, ...), with the duration, the failures and the edges counted as metrics. The bytes of a transfer are never recorded, only their length.

## Smoke test on a Pi

`pi4s-smoketest` is a program that drives each backend on real hardware and prints a pass, fail or skip per check. Wire GPIO 24 to GPIO 25 and PWM channel 0 to GPIO 23 with jumpers, and a BMP280 on I2C bus 1 (0x76) and SPI bus 0. A TSL2561 or an MMA8451 adds a check each.

```
sbt "pi4sSmoketestJVM/run --wiring"   # print the wiring
sbt "pi4sSmoketestJVM/run --list"     # list the checks
sbt "pi4sSmoketestJVM/run"            # run them all
```

The exit code is 0 when no check failed, 1 when one failed or there is no GPIO chip, and 2 for bad arguments. Options: `--only=name`, `--tsl2561=0x39`, `--mma8451=0x1d`, `--help`.

## Building

```
npm ci --ignore-scripts  # koffi, for the Scala.js tests
sbt testFull            # JVM, Scala.js (needs Node) and Scala Native (needs clang)
sbt "pi4sJVM/test"      # one platform of one module
CC=gcc scripts/gpio-layout/verify.sh   # on Linux: the kernel's struct layouts
```

The tests run without a Raspberry Pi: against the mocks, against files that
exist on every machine, and against the kernel layouts.

See [AGENTS.md](AGENTS.md) for how the code is organised and the pitfalls.

## License

Apache 2.0. See [LICENSE](LICENSE).
