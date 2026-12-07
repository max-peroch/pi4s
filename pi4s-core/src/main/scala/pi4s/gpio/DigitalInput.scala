package pi4s.gpio

import fs2.Stream

trait DigitalInput[F[_]] {
  def pin: Pin
  def read: F[Level]

  /** Every change of level from the moment of subscription, in order. */
  def edges: Stream[F, Edge]
}
