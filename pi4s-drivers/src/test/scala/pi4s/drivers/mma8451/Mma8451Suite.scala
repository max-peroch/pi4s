package pi4s.drivers.mma8451

import cats.effect.IO
import cats.effect.testkit.TestControl
import munit.CatsEffectSuite
import pi4s.HardwareError
import pi4s.i2c.I2cAddress
import pi4s.mock.{I2cTransaction, MockI2C}
import scodec.bits.ByteVector

class Mma8451Suite extends CatsEffectSuite {

  private val address: I2cAddress =
    I2cAddress(0x1d).fold(message => fail(message), identity)

  // Virtual time: the waits cost nothing
  private def embedded[A](io: IO[A]): IO[A] = TestControl.executeEmbed(io)

  private val whoAmI   = ByteVector(0x1a)
  private val resetted = ByteVector(0x00)

  test(
    "verifies the device, resets it, configures it, activates it and puts it in standby"
  ) {
    embedded(
      for {
        device <- MockI2C.make[IO](address)
        _      <- device.respondWith(whoAmI)
        _      <- device.respondWith(resetted)
        _      <- Mma8451.resource(device).use(_ => IO.unit)
        all    <- device.transactions
      } yield assertEquals(
        all,
        Vector(
          I2cTransaction.WriteRead(ByteVector(0x0d), 1),
          I2cTransaction.Write(ByteVector(0x2b, 0x40)),
          I2cTransaction.WriteRead(ByteVector(0x2b), 1),
          I2cTransaction.Write(ByteVector(0x0e, 0x00)),
          I2cTransaction.Write(ByteVector(0x2b, 0x02)),
          I2cTransaction.Write(ByteVector(0x2a, 0x01)),
          I2cTransaction.Write(ByteVector(0x2a, 0x00))
        )
      )
    )
  }

  test("configures the range, the oversampling and the data rate it is given") {
    embedded(
      for {
        device <- MockI2C.make[IO](address)
        _      <- device.respondWith(whoAmI)
        _      <- device.respondWith(resetted)
        settings = Mma8451.Settings(
          FullScale.G8,
          DataRate.Hz100,
          Oversampling.Normal
        )
        _   <- Mma8451.resource(device, settings).use(_ => IO.unit)
        all <- device.transactions
      } yield assertEquals(
        all.slice(3, 6),
        Vector(
          I2cTransaction.Write(ByteVector(0x0e, 0x02)),
          I2cTransaction.Write(ByteVector(0x2b, 0x00)),
          I2cTransaction.Write(ByteVector(0x2a, 0x19))
        )
      )
    )
  }

  test(
    "a device that is not an MMA8451 is refused, before anything is written"
  ) {
    embedded(
      for {
        device  <- MockI2C.make[IO](address)
        _       <- device.respondWith(ByteVector(0x2a)) // an MMA8452
        outcome <- Mma8451.resource(device).use(_ => IO.unit).attempt
        all     <- device.transactions
      } yield {
        assert(
          outcome.left.exists(_.isInstanceOf[HardwareError.Unexpected]),
          outcome
        )
        assertEquals(all, Vector(I2cTransaction.WriteRead(ByteVector(0x0d), 1)))
      }
    )
  }

  test("polls until the reset bit clears") {
    embedded(
      for {
        device <- MockI2C.make[IO](address)
        _      <- device.respondWith(whoAmI)
        _      <- device.respondWith(ByteVector(0x40))
        _      <- device.respondWith(ByteVector(0x40))
        _      <- device.respondWith(resetted)
        _      <- Mma8451.resource(device).use(_ => IO.unit)
        all    <- device.transactions
      } yield assertEquals(
        all.count(_ == I2cTransaction.WriteRead(ByteVector(0x2b), 1)),
        3
      )
    )
  }

  test("a reset that never finishes fails, and the sensor is not activated") {
    embedded(
      for {
        device  <- MockI2C.make[IO](address)
        _       <- device.respondWith(whoAmI)
        _       <- List.fill(20)(device.respondWith(ByteVector(0x40))).sequence_
        outcome <- Mma8451.resource(device).use(_ => IO.unit).attempt
        all     <- device.transactions
      } yield {
        assert(
          outcome.left.exists(_.isInstanceOf[HardwareError.Unexpected]),
          outcome
        )
        assert(!all.contains(I2cTransaction.Write(ByteVector(0x2a, 0x01))))
      }
    )
  }

  test("reads the three axes in one burst and converts them to g") {
    embedded(
      for {
        device <- MockI2C.make[IO](address)
        _      <- device.respondWith(whoAmI)
        _      <- device.respondWith(resetted)
        _ <- device.respondWith(ByteVector(0x40, 0x00, 0xc0, 0x00, 0x20, 0x00))
        reading <- Mma8451.resource(device).use(_.acceleration)
        all     <- device.transactions
      } yield {
        assertEquals(reading, Acceleration(1.0, -1.0, 0.5))
        assertEquals(
          all.slice(6, 7),
          Vector(I2cTransaction.WriteRead(ByteVector(0x01), 6))
        )
      }
    )
  }

  test("the counts per g follow the range") {
    embedded(
      for {
        device <- MockI2C.make[IO](address)
        _      <- device.respondWith(whoAmI)
        _      <- device.respondWith(resetted)
        // +1024 and -512 counts, shifted left by two bits
        _ <- device.respondWith(ByteVector(0x10, 0x00, 0x00, 0x00, 0xf8, 0x00))
        reading <- Mma8451
          .resource(device, Mma8451.Settings(FullScale.G8))
          .use(_.acceleration)
      } yield assertEquals(reading, Acceleration(1.0, 0.0, -0.5))
    )
  }

  test("a reading in metres per second squared") {
    val metric = Acceleration(1.0, 0.0, -0.5).inMetersPerSecondSquared
    assertEqualsDouble(metric.x, 9.80665, 1e-9)
    assertEqualsDouble(metric.z, -4.903325, 1e-9)
  }

  test("puts the sensor in standby even when a read fails") {
    embedded(
      for {
        device  <- MockI2C.make[IO](address)
        _       <- device.respondWith(whoAmI)
        _       <- device.respondWith(resetted)
        outcome <- Mma8451.resource(device).use(_.raw).attempt
        all     <- device.transactions
      } yield {
        assert(outcome.isLeft)
        assertEquals(all.last, I2cTransaction.Write(ByteVector(0x2a, 0x00)))
      }
    )
  }
}
