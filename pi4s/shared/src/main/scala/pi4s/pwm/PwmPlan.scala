package pi4s.pwm

import scala.concurrent.duration.FiniteDuration

/** The writes under `/sys/class/pwm/pwmchipN/pwmM` that set a period and a duty
  * cycle, in the order the kernel accepts them: it refuses a duty cycle longer
  * than the period, so a period that shrinks is written after the duty cycle,
  * and one that grows before it.
  */
private[pwm] object PwmPlan {

  final case class Write(file: String, value: String)

  /** `previousPeriodNanos` is the period last set on the channel, if any. */
  def apply(
      previousPeriodNanos: Option[Long],
      period: FiniteDuration,
      dutyCycle: DutyCycle
  ): Either[String, List[Write]] = {
    val periodNanos = period.toNanos
    if (periodNanos <= 0L) Left(s"A PWM period is at least 1 ns: $period")
    else {
      val dutyNanos = Math.round(periodNanos.toDouble * dutyCycle.fraction)
      val newPeriod = Write("period", periodNanos.toString)
      val newDuty   = Write("duty_cycle", dutyNanos.toString)
      val shrinks   = previousPeriodNanos.exists(periodNanos < _)
      val ordered   =
        if (shrinks) List(newDuty, newPeriod) else List(newPeriod, newDuty)
      Right(ordered :+ Write("enable", "1"))
    }
  }
}
