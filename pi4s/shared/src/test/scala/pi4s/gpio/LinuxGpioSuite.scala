package pi4s.gpio

import pi4s.HardwareError
import cats.effect.IO
import munit.CatsEffectSuite

/** What can be checked without a Raspberry Pi: that the calls link and fail as
  * they should.
  */
class LinuxGpioSuite extends CatsEffectSuite {

  private val pin: Pin = Pin(17).fold(message => fail(message), identity)

  test("a chip that does not exist fails with the errno of the open") {
    val gpio = LinuxGpio.chip("/dev/pi4s-no-such-chip")
    gpio.digitalOutput(pin, Level.Low).use(_ => IO.unit).attempt.map {
      case Left(HardwareError.CallFailed(call, errno, _)) =>
        assertEquals(call, "open")
        assertEquals(errno, 2) // ENOENT
      case other => fail(s"Expected the open to fail, got $other")
    }
  }

  test("a path that is not a GPIO chip fails with the errno of the ioctl") {
    LinuxGpio
      .chip("/dev/null")
      .digitalInput(pin, Bias.Disabled)
      .use(_ => IO.unit)
      .attempt
      .map {
        case Left(HardwareError.CallFailed(call, _, _)) =>
          assertEquals(call, "ioctl(GPIO_V2_GET_LINE)")
        case other => fail(s"Expected the ioctl to fail, got $other")
      }
  }

  test("detecting the chip of the header fails where there is none") {
    LinuxGpio.detect.attempt.map {
      case Left(HardwareError.NoChip(_)) => ()
      case other => fail(s"Expected no chip, got $other")
    }
  }
}
