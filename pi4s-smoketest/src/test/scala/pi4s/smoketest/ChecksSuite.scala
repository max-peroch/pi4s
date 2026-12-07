package pi4s.smoketest

import cats.effect.IO
import cats.effect.testkit.TestControl
import cats.syntax.all.*
import munit.CatsEffectSuite
import pi4s.i2c.{I2C, I2cAddress}
import pi4s.mock.{MockI2C, MockSpi}
import scala.concurrent.duration.*
import scodec.bits.ByteVector

class ChecksSuite extends CatsEffectSuite {

  private def options(args: String*): Options =
    Options.parse(args.toList).fold(message => fail(message), identity)

  private def address(value: Int): I2cAddress =
    I2cAddress(value).fold(message => fail(message), identity)

  private val defaults = options()

  private def board(
      gpioJumpered: Boolean = true,
      pwmJumpered: Boolean = true,
      i2c: Map[I2cAddress, I2C[IO]] = Map.empty,
      spi: MockSpi[IO]
  ): IO[LoopbackPi] =
    LoopbackPi.make(defaults.wiring, gpioJumpered, pwmJumpered, i2c, spi)

  /** The outcome of the check called `name`, in virtual time: its sleeps and
    * timeouts are free.
    */
  private def outcome(name: String, opts: Options)(
      make: MockSpi[IO] => IO[LoopbackPi]
  ): IO[Outcome] =
    TestControl.executeEmbed(
      for {
        spi   <- MockSpi.make[IO]
        pi    <- make(spi)
        check <- IO.fromOption(Checks.all(pi, opts).find(_.name == name))(
          new NoSuchElementException(name)
        )
        done <- Runner.execute(check, 15.seconds)
      } yield done
    )

  private def passed(found: Outcome): String = found match {
    case Outcome.Passed(detail) => detail
    case other                  => fail(s"Expected a pass, got $other")
  }

  private def failure(found: Outcome): String = found match {
    case Outcome.Failed(reason) => reason
    case other                  => fail(s"Expected a failure, got $other")
  }

  test("an output that is jumpered to an input is followed by it") {
    outcome(Checks.gpioFollows, defaults)(spi => board(spi = spi)).map(found =>
      assert(passed(found).contains("followed"))
    )
  }

  test("an input that does not follow its output fails, and says which level") {
    outcome(Checks.gpioFollows, defaults)(spi =>
      board(gpioJumpered = false, spi = spi)
    ).map(found =>
      assert(failure(found).contains("when the output is High"), found)
    )
  }

  test("the edges of an output reach its input, in order") {
    outcome(Checks.gpioEdges, defaults)(spi => board(spi = spi)).map(found =>
      assert(passed(found).contains("Rising, Falling, Rising, Falling"))
    )
  }

  test(
    "no edges reach an input that is not jumpered, and it is not left waiting"
  ) {
    outcome(Checks.gpioEdges, defaults)(spi =>
      board(gpioJumpered = false, spi = spi)
    ).map(found =>
      assert(failure(found).contains("the edges of the input"), found)
    )
  }

  test("a PWM that is jumpered makes the edges of its period, and stops") {
    outcome(Checks.pwmEdges, defaults)(spi => board(spi = spi)).map(found =>
      assert(passed(found).contains("none once stopped"), found)
    )
  }

  test("a PWM that is not jumpered makes no edge, and fails") {
    outcome(Checks.pwmEdges, defaults)(spi =>
      board(pwmJumpered = false, spi = spi)
    ).map(found => assert(failure(found).contains("0 rising edges"), found))
  }

  private def i2cBoard(answer: ByteVector*)(spi: MockSpi[IO]): IO[LoopbackPi] =
    for {
      sensor <- MockI2C.make[IO](defaults.wiring.bmp280Address)
      _      <- answer.toList.traverse_(sensor.respondWith)
      pi <- board(i2c = Map(defaults.wiring.bmp280Address -> sensor), spi = spi)
    } yield pi

  test("a BMP280 on I2C is recognised by its chip id") {
    outcome(Checks.i2cId, defaults)(i2cBoard(ByteVector(0x58))).map(found =>
      assert(passed(found).startsWith("BMP280"), found)
    )
  }

  test("a BME280 on I2C is recognised by its chip id") {
    outcome(Checks.i2cId, defaults)(i2cBoard(ByteVector(0x60))).map(found =>
      assert(passed(found).startsWith("BME280"), found)
    )
  }

  test("another chip id on I2C fails, and says what came back") {
    outcome(Checks.i2cId, defaults)(i2cBoard(ByteVector(0x00))).map(found =>
      assert(failure(found).contains("0x00"), found)
    )
  }

  test("no device on I2C fails with the error of the bus") {
    outcome(Checks.i2cId, defaults)(spi => board(spi = spi)).map(found =>
      assert(failure(found).contains("Remote I/O error"), found)
    )
  }

  test("a BMP280 on SPI is recognised by the second byte it clocks back") {
    outcome(Checks.spiId, defaults)(spi =>
      spi.respondWith(ByteVector(0x00, 0x58)) >> board(spi = spi)
    ).map(found => assert(passed(found).startsWith("BMP280"), found))
  }

  test("a SPI device that clocks back nothing fails") {
    outcome(Checks.spiId, defaults)(spi =>
      spi.respondWith(ByteVector(0x00, 0x00)) >> board(spi = spi)
    ).map(found => assert(failure(found).contains("0x00"), found))
  }

  test("a board that was not asked for is skipped, and says how to ask") {
    outcome(Checks.tsl2561, defaults)(spi => board(spi = spi)).map(found =>
      assert(
        found.isInstanceOf[Outcome.Skipped] && found.toString.contains(
          "--tsl2561"
        ),
        found
      )
    )
  }

  test("a TSL2561 that was asked for gives a lux reading") {
    val opts = options("--tsl2561=0x39")
    outcome(Checks.tsl2561, opts)(spi =>
      for {
        sensor <- MockI2C.make[IO](address(0x39))
        _      <- sensor.respondWith(ByteVector(0xe8, 0x03)) // 1000 counts
        _      <- sensor.respondWith(ByteVector(0x64, 0x00)) // 100 counts
        pi     <- board(i2c = Map(address(0x39) -> sensor), spi = spi)
      } yield pi
    ).map(found => assertEquals(passed(found), "28 lux"))
  }

  private def motionBoard(z: ByteVector)(spi: MockSpi[IO]): IO[LoopbackPi] =
    for {
      sensor <- MockI2C.make[IO](address(0x1d))
      _      <- sensor.respondWith(ByteVector(0x1a)) // WHO_AM_I
      _      <- sensor.respondWith(ByteVector(0x00)) // reset done
      _      <- sensor.respondWith(
        ByteVector(0x00, 0x00, 0x00, 0x00) ++ z
      ) // x, y, z
      pi <- board(i2c = Map(address(0x1d) -> sensor), spi = spi)
    } yield pi

  test("an MMA8451 at rest feels about 1 g") {
    outcome(Checks.mma8451, options("--mma8451=0x1d"))(
      motionBoard(ByteVector(0x40, 0x00))
    ).map(found => assert(passed(found).startsWith("1.00 g"), found))
  }

  test(
    "an MMA8451 that feels nothing fails, and asks whether the board is still"
  ) {
    outcome(Checks.mma8451, options("--mma8451=0x1d"))(
      motionBoard(ByteVector(0x00, 0x00))
    ).map(found => assert(failure(found).contains("still"), found))
  }

  test("--only leaves the others out, as skipped") {
    outcome(Checks.gpioEdges, options("--only=gpio-output-input"))(spi =>
      board(spi = spi)
    ).map(found => assertEquals(found, Outcome.Skipped("not in --only")))
  }

  test("every check has a name that --only and --list know") {
    TestControl.executeEmbed(
      MockSpi
        .make[IO]
        .flatMap(spi => board(spi = spi))
        .map(pi =>
          assertEquals(Checks.all(pi, defaults).map(_.name), Checks.names)
        )
    )
  }
}
