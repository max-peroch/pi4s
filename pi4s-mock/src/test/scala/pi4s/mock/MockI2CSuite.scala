package pi4s.mock

import cats.effect.IO
import munit.CatsEffectSuite
import pi4s.HardwareError
import pi4s.i2c.I2cAddress
import scodec.bits.ByteVector

class MockI2CSuite extends CatsEffectSuite {

  private val address: I2cAddress =
    I2cAddress(0x39).fold(message => fail(message), identity)

  test("records the transactions in order") {
    for {
      device <- MockI2C.make[IO](address)
      _      <- device.respondWith(ByteVector(0x50))
      _      <- device.respondWith(ByteVector(0x01, 0x02))
      _      <- device.write(ByteVector(0x80))
      _      <- device.read(1)
      _      <- device.writeRead(ByteVector(0x8c), 2)
      all    <- device.transactions
    } yield assertEquals(
      all,
      Vector(
        I2cTransaction.Write(ByteVector(0x80)),
        I2cTransaction.Read(1),
        I2cTransaction.WriteRead(ByteVector(0x8c), 2)
      )
    )
  }

  test("answers each read with the next queued response") {
    for {
      device <- MockI2C.make[IO](address)
      _      <- device.respondWith(ByteVector(0x0a))
      _      <- device.respondWith(ByteVector(0x0b, 0x0c))
      first  <- device.read(1)
      second <- device.writeRead(ByteVector(0x01), 2)
    } yield {
      assertEquals(first, ByteVector(0x0a))
      assertEquals(second, ByteVector(0x0b, 0x0c))
    }
  }

  test("a read with no response queued fails, and is still recorded") {
    for {
      device  <- MockI2C.make[IO](address)
      outcome <- device.read(1).attempt
      all     <- device.transactions
    } yield {
      assert(
        outcome.left.exists(_.isInstanceOf[HardwareError.Unexpected]),
        outcome
      )
      assertEquals(all, Vector(I2cTransaction.Read(1)))
    }
  }

  test("a response of another length fails and stays queued") {
    for {
      device  <- MockI2C.make[IO](address)
      _       <- device.respondWith(ByteVector(1, 2, 3))
      outcome <- device.read(2).attempt
      later   <- device.read(3)
    } yield {
      assert(outcome.isLeft)
      assertEquals(later, ByteVector(1, 2, 3))
    }
  }

  test("a read of no bytes is empty and consumes nothing") {
    for {
      device <- MockI2C.make[IO](address)
      _      <- device.respondWith(ByteVector(9))
      empty  <- device.read(0)
      next   <- device.read(1)
    } yield {
      assertEquals(empty, ByteVector.empty)
      assertEquals(next, ByteVector(9))
    }
  }
}
