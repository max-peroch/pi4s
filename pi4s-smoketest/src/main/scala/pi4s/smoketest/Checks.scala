package pi4s.smoketest

import cats.effect.IO
import cats.syntax.all.*
import pi4s.Pi
import pi4s.drivers.mma8451.Mma8451
import pi4s.drivers.tsl2561.{Gain, IntegrationTime, Tsl2561}
import pi4s.gpio.{Bias, Edge, Level}
import pi4s.i2c.I2cAddress
import pi4s.pwm.DutyCycle
import pi4s.spi.{SpiConfig, SpiMode}
import scala.concurrent.duration.*
import scodec.bits.ByteVector

/** What to try on a board, and what a working one gives. Each check opens what
  * it needs as a `Resource`, so a failed one leaves nothing open for the next.
  */
object Checks {

  val gpioFollows = "gpio-output-input"
  val gpioEdges   = "gpio-edges"
  val pwmEdges    = "pwm-edges"
  val i2cId       = "i2c-bmp280-id"
  val spiId       = "spi-bmp280-id"
  val tsl2561     = "tsl2561"
  val mma8451     = "mma8451"

  val names: List[String] =
    List(gpioFollows, gpioEdges, pwmEdges, i2cId, spiId, tsl2561, mma8451)

  private val Settle    = 10.millis
  private val ToggleGap = 30.millis
  private val Toggles   = List(Level.High, Level.Low, Level.High, Level.Low)
  private val PwmPeriod = 10.millis
  private val PwmWindow = 500.millis

  /** The checks, with the ones that `--only` leaves out, and the boards that
    * were not asked for, planned as skipped.
    */
  def all(pi: Pi[IO], options: Options): List[Check] = {
    val wiring = options.wiring

    def check(name: String, description: String, action: IO[String]): Check =
      Check(
        name,
        description,
        if (options.only.forall(_.contains(name))) Check.Plan.Run(action)
        else Check.Plan.Skip("not in --only")
      )

    def optional(
        name: String,
        description: String,
        address: Option[I2cAddress],
        action: I2cAddress => IO[String]
    ): Check =
      address.fold(
        Check(
          name,
          description,
          Check.Plan.Skip(s"no board given: pass --$name=<I2C address>")
        )
      )(found => check(name, description, action(found)))

    List(
      check(
        gpioFollows,
        "an output drives the input it is jumpered to",
        followsCheck(pi, wiring)
      ),
      check(
        gpioEdges,
        "the edges of an output reach the input, in order",
        edgesCheck(pi, wiring)
      ),
      check(
        pwmEdges,
        "a PWM output makes edges at its period, and stops",
        pwmCheck(pi, wiring)
      ),
      check(
        i2cId,
        "a BMP280 or BME280 answers its chip id on I2C",
        i2cCheck(pi, wiring)
      ),
      check(
        spiId,
        "a BMP280 or BME280 answers its chip id on SPI",
        spiCheck(pi, wiring)
      ),
      optional(
        tsl2561,
        "a TSL2561 gives a light reading",
        options.tsl2561,
        lightCheck(pi, wiring, _)
      ),
      optional(
        mma8451,
        "an MMA8451 at rest feels about 1 g",
        options.mma8451,
        motionCheck(pi, wiring, _)
      )
    )
  }

  private def fail[A](reason: String): IO[A] =
    IO.raiseError(new CheckFailed(reason))

  private def expect[A](what: String, expected: A, actual: A): IO[Unit] =
    fail[Unit](s"$what: expected $expected, got $actual").unlessA(
      expected == actual
    )

  private def valid[A](made: Either[String, A]): IO[A] =
    IO.fromEither(made.left.map(new CheckFailed(_)))

  private def followsCheck(pi: Pi[IO], wiring: Wiring): IO[String] =
    pi.digitalOutput(wiring.gpioOut, Level.Low)
      .use(out =>
        pi.digitalInput(wiring.gpioIn, Bias.PullDown).use { in =>
          def inputAfter(level: Level): IO[Level] =
            out.write(level) >> IO.sleep(Settle) >> in.read
          for {
            high <- inputAfter(Level.High)
            low  <- inputAfter(Level.Low)
            _ <- expect("the input when the output is High", Level.High, high)
            _ <- expect("the input when the output is Low", Level.Low, low)
          } yield s"GPIO ${wiring.gpioIn.offset} followed GPIO ${wiring.gpioOut.offset}, High then Low"
        }
      )

  private def edgesCheck(pi: Pi[IO], wiring: Wiring): IO[String] =
    pi.digitalOutput(wiring.gpioOut, Level.Low)
      .use(out =>
        pi.digitalInput(wiring.gpioIn, Bias.Disabled).use { in =>
          // Independent: the output is driven while the input is watched
          val drive = IO.sleep(ToggleGap) >> Toggles
            .traverse_(level => out.write(level) >> IO.sleep(ToggleGap))
          val watch = in.edges
            .take(Toggles.size.toLong)
            .interruptAfter(2.seconds)
            .compile
            .toList
          (drive, watch)
            .parMapN((_, edges) => edges)
            .flatMap(edges =>
              expect(
                "the edges of the input",
                List(Edge.Rising, Edge.Falling, Edge.Rising, Edge.Falling),
                edges
              ).as(
                s"GPIO ${wiring.gpioIn.offset} saw Rising, Falling, Rising, Falling"
              )
            )
        }
      )

  private def pwmCheck(pi: Pi[IO], wiring: Wiring): IO[String] =
    pi.digitalInput(wiring.pwmIn, Bias.Disabled)
      .use(in =>
        pi.pwm(wiring.pwmChannel)
          .use(pwm =>
            for {
              duty    <- valid(DutyCycle(0.5))
              _       <- pwm.set(PwmPeriod, duty)
              running <- in.edges.interruptAfter(PwmWindow).compile.toList
              _       <- pwm.stop
              // What the kernel still holds from before the stop, then the quiet after it
              _     <- in.edges.interruptAfter(100.millis).compile.drain
              after <- in.edges.interruptAfter(200.millis).compile.toList
              rising   = running.count(_ == Edge.Rising)
              expected = (PwmWindow / PwmPeriod).toInt
              _ <- fail[Unit](
                s"$rising rising edges in $PwmWindow from a period of $PwmPeriod: about $expected expected"
              ).unlessA(
                rising >= expected * 7 / 10 && rising <= expected * 13 / 10
              )
              _ <- fail[Unit](s"${after.size} edges after the PWM was stopped")
                .unlessA(after.size <= 1)
            } yield s"$rising rising edges in $PwmWindow at a period of $PwmPeriod (about $expected expected), none once stopped"
          )
      )

  private val Bmp280IdRegister = 0xd0

  private def chipName(id: Int): Option[String] = id match {
    case 0x58 => Some("BMP280")
    case 0x60 => Some("BME280")
    case _    => None
  }

  private def chip(id: Option[Int], where: String): IO[String] =
    id match {
      case None        => fail("no byte came back")
      case Some(found) =>
        chipName(found).fold(
          fail[String](
            f"the chip id is 0x$found%02x: a BMP280 gives 0x58 and a BME280 0x60"
          )
        )(name => IO.pure(f"$name, id 0x$found%02x, $where"))
    }

  private def i2cCheck(pi: Pi[IO], wiring: Wiring): IO[String] =
    pi.i2c(wiring.i2cBus, wiring.bmp280Address)
      .use(_.writeRead(ByteVector(Bmp280IdRegister), 1))
      .flatMap(bytes =>
        chip(
          bytes.headOption.map(_ & 0xff),
          f"on I2C bus ${wiring.i2cBus.number} at 0x${wiring.bmp280Address.value}%02x"
        )
      )

  private def spiCheck(pi: Pi[IO], wiring: Wiring): IO[String] =
    valid(SpiConfig(SpiMode.Mode0, 1000000)).flatMap(config =>
      pi.spi(wiring.spiBus, wiring.spiChipSelect, config)
        // A read sets the top bit of the register; the id comes back in the second byte
        .use(_.transfer(ByteVector(Bmp280IdRegister | 0x80, 0x00)))
        .flatMap(in =>
          chip(
            in.lift(1).map(_ & 0xff),
            s"on SPI bus ${wiring.spiBus.number}, chip select ${wiring.spiChipSelect.number}"
          )
        )
    )

  private def lightCheck(
      pi: Pi[IO],
      wiring: Wiring,
      address: I2cAddress
  ): IO[String] =
    pi.i2c(wiring.i2cBus, address)
      .flatMap(Tsl2561.resource(_, Gain.X16, IntegrationTime.Ms402))
      .use(_.lux)
      .map {
        case Some(lux) => s"$lux lux"
        case None      =>
          "saturated: the sensor answers, and the light is brighter than it can measure at 402 ms and 16x"
      }

  private def motionCheck(
      pi: Pi[IO],
      wiring: Wiring,
      address: I2cAddress
  ): IO[String] =
    pi.i2c(wiring.i2cBus, address)
      .flatMap(Mma8451.resource(_))
      .use(_.acceleration)
      .flatMap { a =>
        val magnitude = Math.sqrt(a.x * a.x + a.y * a.y + a.z * a.z)
        val shown     =
          f"$magnitude%.2f g (x ${a.x}%.2f, y ${a.y}%.2f, z ${a.z}%.2f)"
        fail[String](s"$shown, not about 1 g: is the board still?")
          .unlessA(magnitude >= 0.8 && magnitude <= 1.2)
          .as(shown)
      }
}
