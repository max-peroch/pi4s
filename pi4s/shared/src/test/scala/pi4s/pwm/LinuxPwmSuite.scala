package pi4s.pwm

import cats.effect.IO
import munit.CatsEffectSuite
import pi4s.HardwareError

/** What can be checked without a Raspberry Pi: that the calls link and fail as
  * they should.
  */
class LinuxPwmSuite extends CatsEffectSuite {

  private val channel: PwmChannel =
    PwmChannel(99, 0).fold(message => fail(message), identity)

  test("a chip that does not exist fails with the errno of the export") {
    LinuxPwm.pwm(channel).use(_ => IO.unit).attempt.map {
      case Left(HardwareError.CallFailed(call, errno, _)) =>
        assertEquals(call, "write(/sys/class/pwm/pwmchip99/export)")
        assertEquals(errno, 2) // ENOENT
      case other => fail(s"Expected the export to fail, got $other")
    }
  }
}
