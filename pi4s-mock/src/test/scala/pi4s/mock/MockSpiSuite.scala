package pi4s.mock

import cats.effect.IO
import munit.CatsEffectSuite
import pi4s.HardwareError
import scodec.bits.ByteVector

class MockSpiSuite extends CatsEffectSuite {

  test("records the transfers and answers each with the next queued response") {
    for {
      device <- MockSpi.make[IO]
      _      <- device.respondWith(ByteVector(0x00, 0x03, 0xff))
      in     <- device.transfer(ByteVector(0x01, 0x80, 0x00))
      all    <- device.transfers
    } yield {
      assertEquals(in, ByteVector(0x00, 0x03, 0xff))
      assertEquals(all, Vector(ByteVector(0x01, 0x80, 0x00)))
    }
  }

  test("a transfer with no response queued fails, and is still recorded") {
    for {
      device  <- MockSpi.make[IO]
      outcome <- device.transfer(ByteVector(1)).attempt
      all     <- device.transfers
    } yield {
      assert(
        outcome.left.exists(_.isInstanceOf[HardwareError.Unexpected]),
        outcome
      )
      assertEquals(all, Vector(ByteVector(1)))
    }
  }

  test("a response as long as the bytes sent is required") {
    for {
      device  <- MockSpi.make[IO]
      _       <- device.respondWith(ByteVector(1, 2, 3))
      outcome <- device.transfer(ByteVector(1, 2)).attempt
    } yield assert(outcome.isLeft)
  }

  test("a transfer of no bytes is no message") {
    for {
      device <- MockSpi.make[IO]
      empty  <- device.transfer(ByteVector.empty)
      all    <- device.transfers
    } yield {
      assertEquals(empty, ByteVector.empty)
      assertEquals(all, Vector.empty[ByteVector])
    }
  }
}
