package pi4s.pwm

import cats.effect.Resource

/** The PWM channels. Each is a `Resource`: the channel is stopped and released
  * when the scope ends, on error and on cancellation.
  */
trait PwmAccess[F[_]] {
  def pwm(channel: PwmChannel): Resource[F, Pwm[F]]
}
