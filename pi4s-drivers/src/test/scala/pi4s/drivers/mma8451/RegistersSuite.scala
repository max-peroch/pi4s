package pi4s.drivers.mma8451

import munit.FunSuite
import scodec.bits.ByteVector

class RegistersSuite extends FunSuite {

  test("the range is in bits 1-0 of XYZ_DATA_CFG") {
    assertEquals(
      Registers.xyzDataCfgWrite(FullScale.G2),
      Right(ByteVector(0x0e, 0x00))
    )
    assertEquals(
      Registers.xyzDataCfgWrite(FullScale.G4),
      Right(ByteVector(0x0e, 0x01))
    )
    assertEquals(
      Registers.xyzDataCfgWrite(FullScale.G8),
      Right(ByteVector(0x0e, 0x02))
    )
  }

  test("the oversampling is in bits 1-0 of CTRL_REG2") {
    assertEquals(
      Registers.ctrlReg2Write(Oversampling.Normal),
      Right(ByteVector(0x2b, 0x00))
    )
    assertEquals(
      Registers.ctrlReg2Write(Oversampling.HighResolution),
      Right(ByteVector(0x2b, 0x02))
    )
    assertEquals(
      Registers.ctrlReg2Write(Oversampling.LowPower),
      Right(ByteVector(0x2b, 0x03))
    )
  }

  test("CTRL_REG1 has the data rate in bits 5-3 and the active bit in bit 0") {
    assertEquals(
      Registers.ctrlReg1Write(DataRate.Hz800, active = true),
      Right(ByteVector(0x2a, 0x01))
    )
    assertEquals(
      Registers.ctrlReg1Write(DataRate.Hz800, active = false),
      Right(ByteVector(0x2a, 0x00))
    )
    assertEquals(
      Registers.ctrlReg1Write(DataRate.Hz100, active = true),
      Right(ByteVector(0x2a, 0x19))
    )
    assertEquals(
      Registers.ctrlReg1Write(DataRate.Hz1_56, active = true),
      Right(ByteVector(0x2a, 0x39))
    )
  }

  test(
    "the reset is the reset bit of CTRL_REG2, and standby clears CTRL_REG1"
  ) {
    assertEquals(Registers.reset, ByteVector(0x2b, 0x40))
    assertEquals(Registers.standby, ByteVector(0x2a, 0x00))
  }

  test("a sample is 14 bits, signed, in the top of two bytes") {
    val decode = (bytes: ByteVector) =>
      Registers.acceleration.decodeValue(bytes.bits).toOption
    // +4096, -4096 and +2048 counts, shifted left by two bits
    assertEquals(
      decode(ByteVector(0x40, 0x00, 0xc0, 0x00, 0x20, 0x00)),
      Some(RawAcceleration(4096, -4096, 2048))
    )
  }

  test("the two low bits of a sample's second byte are not data") {
    assertEquals(
      Registers.acceleration
        .decodeValue(ByteVector(0x40, 0x03, 0x00, 0x00, 0x00, 0x00).bits)
        .toOption,
      Some(RawAcceleration(4096, 0, 0))
    )
  }

  test("the extremes of 14 bits") {
    assertEquals(
      Registers.acceleration
        .decodeValue(ByteVector(0x7f, 0xfc, 0x80, 0x00, 0xff, 0xfc).bits)
        .toOption,
      Some(RawAcceleration(8191, -8192, -1))
    )
  }

  test("data rates settle in a sample period, rounded up, and a millisecond") {
    import scala.concurrent.duration.*
    assertEquals(DataRate.Hz800.settle, 3.millis)
    assertEquals(DataRate.Hz100.settle, 11.millis)
    assertEquals(DataRate.Hz12_5.settle, 81.millis)
    assertEquals(DataRate.Hz1_56.settle, 643.millis)
  }
}
