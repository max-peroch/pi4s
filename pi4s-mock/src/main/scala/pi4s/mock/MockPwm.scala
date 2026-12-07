package pi4s.mock

import cats.MonadThrow
import cats.effect.Ref
import cats.syntax.all.*
import pi4s.HardwareError
import pi4s.pwm.{DutyCycle, Pwm}
import scala.concurrent.duration.FiniteDuration

/** A `Pwm` channel that records what it was asked, and refuses a period under a
  * nanosecond as the sysfs backend does.
  */
trait MockPwm[F[_]] extends Pwm[F] {

  /** Every `set` and `stop`, oldest first. */
  def history: F[Vector[PwmEvent]]

  /** The period and duty cycle the channel is outputting, or `None` before the
    * first `set` and after a `stop`.
    */
  def running: F[Option[(FiniteDuration, DutyCycle)]]
}

object MockPwm {

  def make[F[_]: {Ref.Make, MonadThrow}]: F[MockPwm[F]] =
    Ref.of[F, Vector[PwmEvent]](Vector.empty).map(new Impl[F](_))

  private final class Impl[F[_]](events: Ref[F, Vector[PwmEvent]])(using
      F: MonadThrow[F]
  ) extends MockPwm[F] {

    def set(period: FiniteDuration, dutyCycle: DutyCycle): F[Unit] =
      if (period.toNanos <= 0L)
        F.raiseError(
          HardwareError.InvalidArgument(
            s"A PWM period is at least 1 ns: $period"
          )
        )
      else events.update(_ :+ PwmEvent.Set(period, dutyCycle))

    def stop: F[Unit] = events.update(_ :+ PwmEvent.Stopped)

    def history: F[Vector[PwmEvent]] = events.get

    def running: F[Option[(FiniteDuration, DutyCycle)]] =
      events.get.map(_.lastOption.collect {
        case PwmEvent.Set(period, dutyCycle) =>
          (period, dutyCycle)
      })
  }
}
