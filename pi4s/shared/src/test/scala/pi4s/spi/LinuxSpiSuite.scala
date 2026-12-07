package pi4s.spi

import cats.effect.IO
import munit.CatsEffectSuite
import pi4s.HardwareError
import pi4s.linux.ffi.Syscalls

/** What can be checked without a Raspberry Pi: that the calls link and fail as
  * they should.
  */
class LinuxSpiSuite extends CatsEffectSuite {

  private val bus: SpiBus = SpiBus(99).fold(message => fail(message), identity)
  private val chipSelect: ChipSelect =
    ChipSelect(9).fold(message => fail(message), identity)
  private val config: SpiConfig =
    SpiConfig(SpiMode.Mode0, 1000000).fold(message => fail(message), identity)

  test("a bus that does not exist fails with the errno of the open") {
    LinuxSpi.spi(bus, chipSelect, config).use(_ => IO.unit).attempt.map {
      case Left(HardwareError.CallFailed(call, errno, _)) =>
        assertEquals(call, "open")
        assertEquals(errno, 2) // ENOENT
      case other => fail(s"Expected the open to fail, got $other")
    }
  }

  test(
    "a descriptor that is not a SPI device refuses the transfer, with its structs built"
  ) {
    // ENOTTY on Linux, ENODEV on macOS
    val fd =
      Syscalls.open("/dev/null").fold(failure => fail(failure.reason), identity)
    try {
      val outcome = Syscalls.spiTransfer(fd, Array[Byte](1, 2, 3))
      assert(
        outcome.left.exists(failure => Set(25, 19).contains(failure.errno)),
        outcome
      )
    } finally Syscalls.close(fd)
  }
}
