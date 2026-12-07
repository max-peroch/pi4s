package pi4s.gpio

trait DigitalOutput[F[_]] {
  def pin: Pin
  def write(level: Level): F[Unit]

  /** The level last written (the initial level before any write). */
  def read: F[Level]
}
