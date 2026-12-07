package pi4s.pwm

import scala.concurrent.duration.FiniteDuration

trait Pwm[F[_]] {

  /** Output `dutyCycle` of every `period` until the next `set` or `stop`. */
  def set(period: FiniteDuration, dutyCycle: DutyCycle): F[Unit]
  def stop: F[Unit]
}
