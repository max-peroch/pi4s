package pi4s.drivers.tsl2561

import munit.FunSuite
import scodec.bits.{BitVector, ByteVector}

class RegistersSuite extends FunSuite {

  test(
    "power on and off are writes to the control register, with the command bit"
  ) {
    assertEquals(Registers.powerOn, ByteVector(0x80, 0x03))
    assertEquals(Registers.powerOff, ByteVector(0x80, 0x00))
  }

  test("the channels are read as words, with the command and word bits") {
    assertEquals(Registers.broadbandCommand, ByteVector(0xac))
    assertEquals(Registers.infraredCommand, ByteVector(0xae))
  }

  test(
    "the timing register has the gain in bit 4 and the integration time in bits 1-0"
  ) {
    val write = (gain: Gain, integration: IntegrationTime) =>
      Registers.timingWrite(gain, integration)
    assertEquals(
      write(Gain.X1, IntegrationTime.Ms14),
      Right(ByteVector(0x81, 0x00))
    )
    assertEquals(
      write(Gain.X1, IntegrationTime.Ms101),
      Right(ByteVector(0x81, 0x01))
    )
    assertEquals(
      write(Gain.X1, IntegrationTime.Ms402),
      Right(ByteVector(0x81, 0x02))
    )
    assertEquals(
      write(Gain.X16, IntegrationTime.Ms14),
      Right(ByteVector(0x81, 0x10))
    )
    assertEquals(
      write(Gain.X16, IntegrationTime.Ms402),
      Right(ByteVector(0x81, 0x12))
    )
  }

  test("a channel is 16 bits, low byte first") {
    assertEquals(
      Registers.channel.decodeValue(BitVector(ByteVector(0xe8, 0x03))).toOption,
      Some(1000)
    )
  }
}
