package pi4s.pwm

import munit.FunSuite
import scala.concurrent.duration.*

class PwmPlanSuite extends FunSuite {

  private def duty(fraction: Double): DutyCycle =
    DutyCycle(fraction).fold(message => fail(message), identity)

  private def plan(
      previous: Option[Long],
      period: FiniteDuration,
      fraction: Double
  ) =
    PwmPlan(previous, period, duty(fraction))
      .fold(message => fail(message), identity)

  test(
    "the first set writes the period, the duty cycle in nanoseconds, then enables"
  ) {
    assertEquals(
      plan(None, 20.millis, 0.075),
      List(
        PwmPlan.Write("period", "20000000"),
        PwmPlan.Write("duty_cycle", "1500000"),
        PwmPlan.Write("enable", "1")
      )
    )
  }

  test("a period that grows is written before the duty cycle") {
    assertEquals(
      plan(Some(1000000L), 2.millis, 0.5).map(_.file),
      List("period", "duty_cycle", "enable")
    )
  }

  test("a period that stays is written before the duty cycle") {
    assertEquals(
      plan(Some(2000000L), 2.millis, 0.5).map(_.file),
      List("period", "duty_cycle", "enable")
    )
  }

  test(
    "a period that shrinks is written after the duty cycle, which the kernel would refuse"
  ) {
    assertEquals(
      plan(Some(2000000L), 1.milli, 0.5).map(_.file),
      List("duty_cycle", "period", "enable")
    )
  }

  test("a duty cycle of 0 and of 1 are 0 and the whole period") {
    assertEquals(plan(None, 1.milli, 0.0)(1), PwmPlan.Write("duty_cycle", "0"))
    assertEquals(
      plan(None, 1.milli, 1.0)(1),
      PwmPlan.Write("duty_cycle", "1000000")
    )
  }

  test("a duty cycle is rounded to the nanosecond") {
    assertEquals(plan(None, 3.nanos, 0.5)(1), PwmPlan.Write("duty_cycle", "2"))
  }

  test("a period under a nanosecond is refused") {
    assert(PwmPlan(None, Duration.Zero, duty(0.5)).isLeft)
  }
}
