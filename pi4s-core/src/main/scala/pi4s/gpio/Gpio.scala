package pi4s.gpio

import cats.effect.Resource

/** The GPIO lines of a chip. Each line is a `Resource`: it is released when the
  * scope ends, on error and on cancellation.
  */
trait Gpio[F[_]] {
  def digitalOutput(pin: Pin, initial: Level): Resource[F, DigitalOutput[F]]
  def digitalInput(pin: Pin, bias: Bias): Resource[F, DigitalInput[F]]
}
