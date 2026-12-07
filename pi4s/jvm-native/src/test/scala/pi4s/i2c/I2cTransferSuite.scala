package pi4s.i2c

import munit.FunSuite
import pi4s.linux.ffi.Syscalls

/** The `I2C_RDWR` call, with its structs and pointers built, against a
  * descriptor that is not an I2C bus: the kernel refuses it (ENOTTY on Linux,
  * ENODEV on macOS) and nothing is read or written out of bounds.
  */
class I2cTransferSuite extends FunSuite {

  private val refused = Set(25, 19)

  private def refusedOnNull(write: Array[Byte], readLength: Int): Unit = {
    val fd =
      Syscalls.open("/dev/null").fold(failure => fail(failure.reason), identity)
    try {
      val outcome = Syscalls.i2cTransfer(fd, 0x39, write, readLength)
      assert(
        outcome.left.exists(failure => refused.contains(failure.errno)),
        outcome
      )
    } finally Syscalls.close(fd)
  }

  test("a write and a read, with a repeated start, reach the ioctl") {
    refusedOnNull(Array[Byte](1, 2), 4)
  }

  test("a write alone reaches the ioctl") {
    refusedOnNull(Array[Byte](1), 0)
  }

  test("a read alone reaches the ioctl") {
    refusedOnNull(Array.emptyByteArray, 2)
  }
}
