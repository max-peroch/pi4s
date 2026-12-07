package pi4s.i2c

import cats.effect.IO
import munit.CatsEffectSuite
import pi4s.HardwareError

/** What can be checked without a Raspberry Pi: that the calls link and fail as
  * they should.
  */
class LinuxI2cSuite extends CatsEffectSuite {

  private val bus: I2cBus = I2cBus(99).fold(message => fail(message), identity)
  private val address: I2cAddress =
    I2cAddress(0x39).fold(message => fail(message), identity)

  test("a bus that does not exist fails with the errno of the open") {
    LinuxI2c.i2c(bus, address).use(_ => IO.unit).attempt.map {
      case Left(HardwareError.CallFailed(call, errno, _)) =>
        assertEquals(call, "open")
        assertEquals(errno, 2) // ENOENT
      case other => fail(s"Expected the open to fail, got $other")
    }
  }
}
