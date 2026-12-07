package pi4s.drivers.tsl2561

import cats.effect.IO
import cats.effect.testkit.TestControl
import munit.CatsEffectSuite
import pi4s.i2c.I2cAddress
import pi4s.mock.{I2cTransaction, MockI2C}
import scodec.bits.ByteVector

class Tsl2561Suite extends CatsEffectSuite {

  private val address: I2cAddress =
    I2cAddress(0x39).fold(message => fail(message), identity)

  // Virtual time: the wait for the first integration costs nothing
  private def embedded[A](io: IO[A]): IO[A] = TestControl.executeEmbed(io)

  test("powers on, sets the timing, and powers off when the scope ends") {
    embedded(
      for {
        device <- MockI2C.make[IO](address)
        _      <- Tsl2561
          .resource(device, Gain.X16, IntegrationTime.Ms402)
          .use(_ => IO.unit)
        all <- device.transactions
      } yield assertEquals(
        all,
        Vector(
          I2cTransaction.Write(ByteVector(0x80, 0x03)),
          I2cTransaction.Write(ByteVector(0x81, 0x12)),
          I2cTransaction.Write(ByteVector(0x80, 0x00))
        )
      )
    )
  }

  test("waits for the first integration before it can be read") {
    TestControl
      .execute(
        for {
          device <- MockI2C.make[IO](address)
          _      <- Tsl2561
            .resource(device, Gain.X16, IntegrationTime.Ms402)
            .use(_ => IO.unit)
        } yield ()
      )
      .flatMap(control =>
        for {
          _     <- control.advanceAndTick(IntegrationTime.Ms402.settle.div(2))
          early <- control.results
          _     <- control.tickAll
          done  <- control.results
        } yield {
          assert(early.isEmpty)
          assert(done.isDefined)
        }
      )
  }

  test("reads the two channels as words and calculates the lux") {
    embedded(
      for {
        device <- MockI2C.make[IO](address)
        _      <- device.respondWith(ByteVector(0xe8, 0x03)) // 1000
        _      <- device.respondWith(ByteVector(0x64, 0x00)) // 100
        lux    <- Tsl2561
          .resource(device, Gain.X16, IntegrationTime.Ms402)
          .use(_.lux)
        all <- device.transactions
      } yield {
        assertEquals(lux, Some(28))
        assertEquals(
          all.slice(2, 4),
          Vector(
            I2cTransaction.WriteRead(ByteVector(0xac), 2),
            I2cTransaction.WriteRead(ByteVector(0xae), 2)
          )
        )
      }
    )
  }

  test("a saturated sensor has no lux, and its counts are still read") {
    embedded(
      for {
        device  <- MockI2C.make[IO](address)
        _       <- device.respondWith(ByteVector(0xff, 0xff))
        _       <- device.respondWith(ByteVector(0x10, 0x00))
        reading <- Tsl2561
          .resource(device, Gain.X16, IntegrationTime.Ms402)
          .use(_.read)
      } yield assertEquals(reading, Reading(65535, 16))
    )
  }

  test("powers off even when a read fails") {
    embedded(
      for {
        device  <- MockI2C.make[IO](address)
        outcome <- Tsl2561
          .resource(device, Gain.X1, IntegrationTime.Ms14)
          .use(_.read)
          .attempt
        all <- device.transactions
      } yield {
        assert(outcome.isLeft)
        assertEquals(all.last, I2cTransaction.Write(ByteVector(0x80, 0x00)))
      }
    )
  }
}
