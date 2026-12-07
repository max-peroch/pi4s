package pi4s.mock

import cats.effect.IO
import munit.CatsEffectSuite
import pi4s.HardwareError
import pi4s.pwm.DutyCycle
import scala.concurrent.duration.*

class MockPwmSuite extends CatsEffectSuite {

  private def duty(fraction: Double): DutyCycle =
    DutyCycle(fraction).fold(message => fail(message), identity)

  test("is not running before the first set") {
    MockPwm.make[IO].flatMap(_.running).assertEquals(None)
  }

  test("runs at the period and duty cycle last set") {
    for {
      pwm     <- MockPwm.make[IO]
      _       <- pwm.set(20.millis, duty(0.05))
      _       <- pwm.set(20.millis, duty(0.1))
      running <- pwm.running
    } yield assertEquals(running, Some((20.millis, duty(0.1))))
  }

  test("is not running after a stop, and records it") {
    for {
      pwm     <- MockPwm.make[IO]
      _       <- pwm.set(1.milli, duty(0.5))
      _       <- pwm.stop
      running <- pwm.running
      history <- pwm.history
    } yield {
      assertEquals(running, None)
      assertEquals(
        history,
        Vector(PwmEvent.Set(1.milli, duty(0.5)), PwmEvent.Stopped)
      )
    }
  }

  test("a period under a nanosecond fails, and is not recorded") {
    for {
      pwm     <- MockPwm.make[IO]
      outcome <- pwm.set(Duration.Zero, duty(0.5)).attempt
      history <- pwm.history
    } yield {
      assert(
        outcome.left.exists(_.isInstanceOf[HardwareError.InvalidArgument]),
        outcome
      )
      assertEquals(history, Vector.empty[PwmEvent])
    }
  }
}
